package app.comicshelf.core.archive

import android.os.ParcelFileDescriptor
import android.system.Os
import android.system.OsConstants
import app.comicshelf.core.model.ArchiveFormat
import app.comicshelf.core.model.ComicInfo
import app.comicshelf.core.model.PageEntry
import app.comicshelf.core.model.PageNames
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import me.zhanghai.android.libarchive.ArchiveException

/**
 * CBR (RAR4 e RAR5), CBT e CB7 através do libarchive.
 *
 * RAR não tem acesso aleatório fiável (arquivos "solid"), por isso:
 * 1. uma passagem rápida lê só os cabeçalhos para saber as páginas;
 * 2. uma passagem em segundo plano extrai cada página para a cache, pela ordem do arquivo,
 *    e cada uma fica disponível assim que está pronta.
 */
class LibArchiveComic private constructor(
    private val pfd: ParcelFileDescriptor,
    override val format: ArchiveFormat,
    override val pages: List<PageEntry>,
    private val dir: File,
    private val onExtracted: () -> Unit,
    private val onClosed: () -> Unit,
) : ComicArchive {

    private val indexByName: Map<String, Int> = pages.withIndex().associate { it.value.path to it.index }
    private val ready = List(pages.size) { CompletableDeferred<File>() }
    private val comicInfoFile = CompletableDeferred<File?>()
    private val _readyCount = MutableStateFlow(0)
    override val readyCount: StateFlow<Int> = _readyCount

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val extractJob: Job = scope.launch {
        extractAll()
        onExtracted()
    }

    init {
        // O descritor só fecha quando a extração parar (não se fecha a meio de uma chamada nativa).
        extractJob.invokeOnCompletion { runCatching { pfd.close() } }
    }

    override suspend fun openPage(index: Int): InputStream {
        val deferred = ready.getOrNull(index)
            ?: throw ComicArchiveException(ComicArchiveException.Kind.IO, "Página $index não existe")
        val file = deferred.await()
        return withContext(Dispatchers.IO) { FileInputStream(file) }
    }

    override suspend fun comicInfo(): ComicInfo? {
        val file = comicInfoFile.await() ?: return null
        return withContext(Dispatchers.IO) {
            runCatching { FileInputStream(file).use { ComicInfoParser.parse(it) } }.getOrNull()
        }
    }

    private val closed = AtomicBoolean(false)

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        scope.cancel()
        // Só depois de a extração parar mesmo; fora da thread da interface, porque mexe em ficheiros.
        CoroutineScope(Dispatchers.IO).launch {
            extractJob.join()
            onClosed()
        }
    }

    private fun extractAll() {
        val archive = newReader()
        try {
            Os.lseek(pfd.fileDescriptor, 0, OsConstants.SEEK_SET)
            Archive.readOpenFd(archive, pfd.fd, BLOCK_SIZE)
            while (scope.isActive) {
                val entry = Archive.readNextHeader(archive)
                if (entry == 0L) break
                val name = entryName(entry)
                val index = indexByName[name]
                when {
                    index != null && !ready[index].isCompleted -> extractPage(archive, index)
                    name.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true) &&
                        !comicInfoFile.isCompleted -> {
                        val out = File(dir, "ComicInfo.xml")
                        writeEntry(archive, out)
                        comicInfoFile.complete(out)
                    }
                    else -> Archive.readDataSkip(archive)
                }
            }
            failRemaining(ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Página em falta no arquivo"))
        } catch (e: Exception) {
            failRemaining(ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Erro a extrair o arquivo", e))
        } finally {
            comicInfoFile.complete(null)
            runCatching { Archive.readFree(archive) }
        }
    }

    private fun extractPage(archive: Long, index: Int) {
        val out = File(dir, "$index.img")
        val expected = pages[index].size
        try {
            if (out.exists() && expected >= 0 && out.length() == expected) {
                // Já estava na cache de uma abertura anterior.
                Archive.readDataSkip(archive)
            } else {
                writeEntry(archive, out)
            }
            ready[index].complete(out)
            _readyCount.update { it + 1 }
        } catch (e: Exception) {
            // Uma página estragada não estraga as outras: marca-a e continua.
            ready[index].completeExceptionally(
                ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Página $index danificada", e),
            )
        }
    }

    private fun writeEntry(archive: Long, out: File) {
        val tmp = File(dir, out.name + ".tmp")
        ParcelFileDescriptor.open(
            tmp,
            ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE,
        ).use { Archive.readDataIntoFd(archive, it.fd) }
        if (!tmp.renameTo(out)) throw java.io.IOException("Não foi possível gravar ${out.name}")
    }

    private fun failRemaining(error: Exception) {
        ready.forEach { if (!it.isCompleted) it.completeExceptionally(error) }
    }

    companion object {
        private const val BLOCK_SIZE = 64L * 1024

        fun open(
            pfd: ParcelFileDescriptor,
            format: ArchiveFormat,
            cacheDir: File,
            onExtracted: () -> Unit,
            onClosed: () -> Unit,
        ): LibArchiveComic {
            val pages = scanEntries(Input.Fd(pfd)).first
            if (pages.isEmpty()) {
                throw ComicArchiveException(ComicArchiveException.Kind.NO_PAGES, "O arquivo não tem imagens")
            }
            return LibArchiveComic(pfd, format, pages, cacheDir, onExtracted, onClosed)
        }

        /**
         * Para indexar: extrai só a primeira página (capa) e o ComicInfo.xml, e para logo que os tiver.
         * Devolve (número de páginas, ficheiro da capa, ficheiro do ComicInfo).
         */
        fun inspect(pfd: ParcelFileDescriptor, tmpDir: File): Triple<Int, File, File?> = inspect(Input.Fd(pfd), tmpDir)

        /** O mesmo, a ler de um canal (ficheiro na NAS): só lê o arquivo até à capa e ao ComicInfo.xml. */
        fun inspect(channel: SeekableByteChannel, tmpDir: File): Triple<Int, File, File?> = inspect(Input.Channel(channel), tmpDir)

        private fun inspect(input: Input, tmpDir: File): Triple<Int, File, File?> {
            val (pages, infoPath) = scanEntries(input)
            if (pages.isEmpty()) throw ComicArchiveException(ComicArchiveException.Kind.NO_PAGES, "O arquivo não tem imagens")
            tmpDir.mkdirs()
            val coverFile = File(tmpDir, "cover.img")
            val infoFile = File(tmpDir, "ComicInfo.xml")
            var coverDone = false
            var infoDone = infoPath == null
            val archive = newReader()
            try {
                openReader(archive, input)
                while (!(coverDone && infoDone)) {
                    val entry = Archive.readNextHeader(archive)
                    if (entry == 0L) break
                    val name = entryName(entry)
                    when {
                        !coverDone && name == pages[0].path -> { writeTo(archive, coverFile); coverDone = true }
                        !infoDone && name == infoPath -> { writeTo(archive, infoFile); infoDone = true }
                        else -> Archive.readDataSkip(archive)
                    }
                }
            } finally {
                runCatching { Archive.readFree(archive) }
            }
            if (!coverDone) throw ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Capa ilegível")
            return Triple(pages.size, coverFile, infoFile.takeIf { infoPath != null && it.exists() })
        }

        private fun writeTo(archive: Long, out: File) {
            ParcelFileDescriptor.open(
                out,
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE,
            ).use { Archive.readDataIntoFd(archive, it.fd) }
        }

        /** Primeira passagem: só cabeçalhos. Devolve as páginas e o caminho do ComicInfo.xml, se houver. */
        private fun scanEntries(input: Input): Pair<List<PageEntry>, String?> {
            val archive = newReader()
            try {
                openReader(archive, input)
                val found = mutableListOf<PageEntry>()
                var comicInfo: String? = null
                while (true) {
                    val entry = Archive.readNextHeader(archive)
                    if (entry == 0L) break
                    if (ArchiveEntry.isEncrypted(entry)) {
                        throw ComicArchiveException(ComicArchiveException.Kind.ENCRYPTED, "Arquivo protegido por palavra-passe")
                    }
                    val name = entryName(entry)
                    val type = ArchiveEntry.filetype(entry)
                    val isFile = !ArchiveEntry.filetypeIsSet(entry) || type == ArchiveEntry.AE_IFREG
                    if (isFile && comicInfo == null && name.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true)) {
                        comicInfo = name
                    }
                    if (isFile && PageNames.isPage(name)) {
                        val size = if (ArchiveEntry.sizeIsSet(entry)) ArchiveEntry.size(entry) else -1L
                        found += PageEntry(name, size)
                    }
                    Archive.readDataSkip(archive)
                }
                return found.distinctBy { it.path }.sortedWith(compareBy(PageNames.naturalOrder) { it.path }) to comicInfo
            } finally {
                runCatching { Archive.readFree(archive) }
            }
        }

        /** De onde o libarchive lê: um descritor local ou um canal com acesso direto (SMB). */
        private sealed interface Input {
            class Fd(val pfd: ParcelFileDescriptor) : Input
            class Channel(val channel: SeekableByteChannel) : Input
        }

        private fun openReader(archive: Long, input: Input) {
            when (input) {
                is Input.Fd -> {
                    Os.lseek(input.pfd.fileDescriptor, 0, OsConstants.SEEK_SET)
                    Archive.readOpenFd(archive, input.pfd.fd, BLOCK_SIZE)
                }
                is Input.Channel -> {
                    val ch = input.channel
                    ch.position(0)
                    val buffer = ByteBuffer.allocateDirect(BLOCK_SIZE.toInt())
                    Archive.readSetCallbackData(archive, ch)
                    Archive.readSetReadCallback<SeekableByteChannel>(archive) { _, c ->
                        buffer.clear()
                        val n = try { c.read(buffer) } catch (e: IOException) {
                            throw ArchiveException(Archive.ERRNO_FATAL, "Erro de leitura", e)
                        }
                        if (n < 0) buffer.limit(0) else buffer.flip()
                        buffer
                    }
                    Archive.readSetSkipCallback<SeekableByteChannel>(archive) { _, c, request ->
                        val target = minOf(c.position() + request, c.size())
                        val skipped = target - c.position()
                        c.position(target)
                        skipped
                    }
                    Archive.readSetSeekCallback<SeekableByteChannel>(archive) { _, c, offset, whence ->
                        val target = when (whence) {
                            OsConstants.SEEK_SET -> offset
                            OsConstants.SEEK_CUR -> c.position() + offset
                            OsConstants.SEEK_END -> c.size() + offset
                            else -> throw ArchiveException(Archive.ERRNO_FATAL, "whence inválido")
                        }
                        c.position(target)
                        target
                    }
                    Archive.readOpen1(archive)
                }
            }
        }

        private fun newReader(): Long {
            val archive = Archive.readNew()
            Archive.setCharset(archive, "UTF-8".toByteArray())
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            return archive
        }

        private fun entryName(entry: Long): String =
            ArchiveEntry.pathnameUtf8(entry)
                ?: ArchiveEntry.pathname(entry)?.let { String(it, Charsets.UTF_8) }
                ?: ""
    }
}
