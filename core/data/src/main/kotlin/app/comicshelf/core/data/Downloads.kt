package app.comicshelf.core.data

import android.content.Context
import android.net.Uri
import app.comicshelf.core.source.SmbSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Uso atual da cache de cópias da NAS. */
data class DownloadUsage(val bytes: Long, val count: Int, val limitBytes: Long)

/**
 * Cópias de comics da NAS no tablet. A app só **lê** da NAS; as cópias ficam numa pasta da app
 * com limite de espaço: apagam-se primeiro as abertas há mais tempo, nunca as mantidas à mão.
 */
class Downloads internal constructor(
    private val context: Context,
    private val dao: LibraryDao,
) {
    private val dir = File(context.noBackupFilesDir, "downloads").apply { mkdirs() }
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)

    var limitBytes: Long
        get() = prefs.getLong("limitBytes", DEFAULT_LIMIT)
        set(value) { prefs.edit().putLong("limitBytes", value).apply() }

    fun usage(): Flow<DownloadUsage> = dao.downloadsFlow().map { list ->
        DownloadUsage(list.sumOf { it.size }, list.size, limitBytes)
    }

    /** Ficheiro da cópia, se existir. */
    suspend fun localCopy(fingerprint: String): File? {
        val d = dao.download(fingerprint) ?: return null
        val f = File(dir, d.fileName)
        if (!f.exists()) { dao.deleteDownload(fingerprint); return null }
        return f
    }

    suspend fun touch(fingerprint: String) {
        dao.download(fingerprint)?.let { dao.upsertDownload(it.copy(lastOpenedAt = System.currentTimeMillis())) }
    }

    /** Transfere da NAS (se ainda não houver cópia). [onProgress] recebe (bytes, total). */
    suspend fun download(fingerprint: String, onProgress: (Long, Long) -> Unit = { _, _ -> }): File = withContext(Dispatchers.IO) {
        localCopy(fingerprint)?.let { return@withContext it }
        val remote = dao.remoteLocation(fingerprint) ?: throw IOException("Este comic não está em nenhuma NAS")
        val params = SmbSourceConfig.fromJson(remote.config).toParams()
        val ext = remote.path.substringAfterLast('.', "cbz").lowercase()
        val target = File(dir, "$fingerprint.$ext")
        val part = File(dir, "$fingerprint.part")
        val job = currentCoroutineContext()[Job]
        try {
            SmbSession.open(params).use { session ->
                FileOutputStream(part).use { out ->
                    session.download(remote.path, out) { bytes ->
                        if (job?.isActive == false) throw CancellationException()
                        onProgress(bytes, remote.size)
                    }
                }
            }
            if (!part.renameTo(target)) throw IOException("Não foi possível gravar a cópia")
        } finally {
            part.delete()
        }
        val now = System.currentTimeMillis()
        dao.upsertDownload(DownloadEntity(fingerprint, target.name, target.length(), false, now, now))
        enforceLimit(keep = fingerprint)
        target
    }

    suspend fun setPinned(fingerprint: String, pinned: Boolean) {
        dao.download(fingerprint)?.let { dao.upsertDownload(it.copy(pinned = pinned)) }
    }

    /** Apaga só a cópia da app; nunca toca no original (na NAS ou numa pasta do tablet). */
    suspend fun remove(fingerprint: String) = withContext(Dispatchers.IO) {
        dao.download(fingerprint)?.let { File(dir, it.fileName).delete() }
        dao.deleteDownload(fingerprint)
    }

    suspend fun clearUnpinned() = withContext(Dispatchers.IO) {
        dao.allDownloads().filter { !it.pinned }.forEach { remove(it.fingerprint) }
    }

    suspend fun enforceLimit(keep: String? = null) = withContext(Dispatchers.IO) {
        val all = dao.allDownloads()
        var total = all.sumOf { it.size }
        val candidates = all.filter { !it.pinned && it.fingerprint != keep }.sortedBy { it.lastOpenedAt }
        for (d in candidates) {
            if (total <= limitBytes) break
            remove(d.fingerprint)
            total -= d.size
        }
    }

    fun fileUri(file: File): Uri = Uri.fromFile(file)

    companion object {
        const val DEFAULT_LIMIT = 5L * 1024 * 1024 * 1024
    }
}
