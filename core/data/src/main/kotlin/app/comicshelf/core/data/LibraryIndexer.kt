package app.comicshelf.core.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import app.comicshelf.core.archive.ComicArchives
import app.comicshelf.core.archive.ComicInspector
import app.comicshelf.core.archive.Inspection
import app.comicshelf.core.source.SmbSession
import app.comicshelf.core.library.IssueNumber
import app.comicshelf.core.library.NameParser
import app.comicshelf.core.model.ErrorLog
import app.comicshelf.core.source.LocalFolderScanner
import app.comicshelf.core.source.RemoteFile
import java.io.File

/**
 * Indexação incremental: só abre ficheiros novos ou alterados (tamanho ou data diferentes).
 * Só lê os comics; nunca os altera, move ou apaga.
 */
internal class LibraryIndexer(
    private val context: Context,
    private val dao: LibraryDao,
    private val progress: ProgressRepository,
) {
    suspend fun run(force: Boolean, onProgress: suspend (done: Int, total: Int) -> Unit) {
        reparseOld()
        val sources = dao.allSources()
        // NAS: se estiver desligada, mantém-se o índice que já existe (a biblioteca abre na mesma).
        val smb = sources.filter { it.type == LibraryRepository.TYPE_SMB }.mapNotNull { source ->
            val session = runCatching { SmbSession.open(SmbSourceConfig.fromJson(source.config).toParams()) }
                .onFailure { ErrorLog.record("Ligar à NAS ${source.name}", it) }
                .getOrNull() ?: return@mapNotNull null
            val files = runCatching { session.scan() }
                .onFailure { ErrorLog.record("Ler a NAS ${source.name}", it); session.close() }
                .getOrNull() ?: return@mapNotNull null
            Triple(source, session, files)
        }
        val work = sources.filter { it.type == LibraryRepository.TYPE_LOCAL }.mapNotNull { source ->
            val tree = Uri.parse(source.config)
            if (!LocalFolderScanner.hasAccess(context, tree)) return@mapNotNull null
            val files = runCatching { LocalFolderScanner.scan(context, tree) }
                .onFailure { ErrorLog.record("Ler a pasta ${source.name}", it) }
                .getOrNull() ?: return@mapNotNull null
            Triple(source, tree, files)
        }
        val total = work.sumOf { it.third.size } + smb.sumOf { it.third.size }
        var done = 0
        onProgress(0, total)
        for ((source, session, files) in smb) {
            session.use {
                val known = dao.locationsOf(source.id).associateBy { it.path }
                for (file in files) {
                    val old = known[file.path]
                    val unchanged = old != null && old.size == file.size && old.modified == file.modified &&
                        coverFile(old.fingerprint).exists()
                    if (force || !unchanged) {
                        runCatching { indexRemoteFile(source.id, session, file, old) }
                            .onFailure { ErrorLog.record("Indexar da NAS ${file.name}", it) }
                    } else if (old!!.folderId != file.folderId || old.folderName != file.folder || old.inRoot != file.inRoot) {
                        dao.upsertLocation(old.copy(folderId = file.folderId, folderName = file.folder, inRoot = file.inRoot))
                    }
                    done++
                    if (done % 5 == 0 || done == total) onProgress(done, total)
                }
                val present = files.mapTo(HashSet()) { it.path }
                known.keys.filter { it !in present }.forEach { dao.deleteLocation(source.id, it) }
            }
        }
        for ((source, tree, files) in work) {
            val known = dao.locationsOf(source.id).associateBy { it.path }
            for (file in files) {
                val old = known[file.path]
                val unchanged = old != null && old.size == file.size && old.modified == file.modified &&
                    coverFile(old.fingerprint).exists()
                if (force || !unchanged) {
                    runCatching { indexFile(source.id, tree, file, old) }
                        .onFailure { ErrorLog.record("Indexar ${file.name}", it) }
                } else if (old!!.folderId != file.folderId || old.folderName != file.folder || old.inRoot != file.inRoot) {
                    // Só a pasta mudou (ou falta, numa BD antiga): atualiza sem abrir o ficheiro.
                    dao.upsertLocation(old.copy(folderId = file.folderId, folderName = file.folder, inRoot = file.inRoot))
                }
                done++
                if (done % 5 == 0 || done == total) onProgress(done, total)
            }
            // Ficheiros que já não existem: esquece só a localização (o progresso fica).
            val present = files.mapTo(HashSet()) { it.path }
            known.keys.filter { it !in present }.forEach { dao.deleteLocation(source.id, it) }
        }
    }

    /** Ficheiro na NAS: lê só o necessário por acesso direto; PDF tem de ser transferido para um temporário. */
    private suspend fun indexRemoteFile(sourceId: Long, session: SmbSession, file: RemoteFile, old: LocationEntity?) {
        val fingerprint = session.openChannel(file.path).use { channel ->
            val fp = ComicArchives.fingerprint(channel)
            if (dao.comic(fp) == null || !coverFile(fp).exists()) {
                val tmp = File(context.cacheDir, "inspect-remote")
                val inspection = ComicInspector.inspect(channel, tmp, COVER_WIDTH) ?: run {
                    val copy = File(context.cacheDir, "inspect-remote.pdf")
                    try {
                        copy.outputStream().use { out -> session.download(file.path, out) {} }
                        ComicInspector.inspect(context, Uri.fromFile(copy), COVER_WIDTH)
                    } finally {
                        copy.delete()
                    }
                }
                saveComic(fp, file, inspection)
            }
            fp
        }
        finishLocation(sourceId, file, fingerprint, old)
    }

    private suspend fun indexFile(sourceId: Long, tree: Uri, file: RemoteFile, old: LocationEntity?) {
        val uri = LocalFolderScanner.documentUri(tree, file.path)
        val fingerprint = ComicArchives.fingerprint(context, uri)
        if (dao.comic(fingerprint) == null || !coverFile(fingerprint).exists()) {
            saveComic(fingerprint, file, ComicInspector.inspect(context, uri, COVER_WIDTH))
        }
        finishLocation(sourceId, file, fingerprint, old)
    }

    private suspend fun saveComic(fingerprint: String, file: RemoteFile, inspection: Inspection) {
        run {
            saveCover(inspection.cover, fingerprint)
            val parsed = NameParser.parse(file.name, file.folder)
            val info = inspection.comicInfo
            dao.upsertComic(
                ComicEntity(
                    fingerprint = fingerprint,
                    fileName = file.name,
                    folderName = file.folder,
                    parsedSeries = parsed.series,
                    parsedNumber = parsed.number,
                    parsedVolume = parsed.volume,
                    parsedYear = parsed.year,
                    parsedTitle = parsed.title,
                    infoSeries = info?.series,
                    infoNumber = info?.number?.let(IssueNumber::normalize),
                    infoVolume = info?.volume,
                    infoTitle = info?.title,
                    pageCount = inspection.pageCount,
                    format = inspection.format.name,
                    addedAt = System.currentTimeMillis(),
                    parserVersion = PARSER_VERSION,
                ),
            )
        }
    }

    private suspend fun finishLocation(sourceId: Long, file: RemoteFile, fingerprint: String, old: LocationEntity?) {
        // Mesmo ficheiro com conteúdo alterado (ex.: tags editadas): leva o progresso e a correção.
        if (old != null && old.fingerprint != fingerprint) {
            progress.transfer(old.fingerprint, fingerprint)
            if (dao.override(fingerprint) == null) {
                dao.override(old.fingerprint)?.let { dao.upsertOverride(it.copy(fingerprint = fingerprint)) }
            }
        }
        dao.upsertLocation(
            LocationEntity(sourceId, file.path, fingerprint, file.size, file.modified, file.folderId, file.folder, file.inRoot),
        )
    }

    /** Quando as regras do parser mudam, volta a ler os nomes guardados sem abrir os ficheiros. */
    private suspend fun reparseOld() {
        for (c in dao.comicsParsedBefore(PARSER_VERSION)) {
            val p = NameParser.parse(c.fileName, c.folderName)
            dao.upsertComic(
                c.copy(
                    parsedSeries = p.series, parsedNumber = p.number, parsedVolume = p.volume,
                    parsedYear = p.year, parsedTitle = p.title, parserVersion = PARSER_VERSION,
                ),
            )
        }
    }

    private fun coverFile(fingerprint: String) = LibraryRepository.coverFile(context, fingerprint)

    private fun saveCover(bitmap: Bitmap, fingerprint: String) {
        val file = coverFile(fingerprint)
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "$fingerprint.tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        bitmap.recycle()
        tmp.renameTo(file)
    }

    companion object {
        /** Aumentar quando as regras do [NameParser] mudarem. */
        const val PARSER_VERSION = 1
        const val COVER_WIDTH = 400
    }
}
