package app.comicshelf.core.archive

import android.os.ParcelFileDescriptor
import app.comicshelf.core.model.ArchiveFormat
import app.comicshelf.core.model.ComicInfo
import app.comicshelf.core.model.PageEntry
import app.comicshelf.core.model.PageNames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipFile
import java.io.FileInputStream
import java.io.InputStream
import java.nio.channels.SeekableByteChannel

/** CBZ lido com acesso direto a cada página sobre um [SeekableByteChannel] (ficheiro local ou, mais tarde, SMB). */
class CbzArchive private constructor(
    private val zip: ZipFile,
    private val entries: List<ZipArchiveEntry>,
    private val onClose: () -> Unit,
) : ComicArchive {

    override val format = ArchiveFormat.ZIP
    override val pages = entries.map { PageEntry(it.name, it.size) }
    override val readyCount: StateFlow<Int> = MutableStateFlow(pages.size)

    override suspend fun openPage(index: Int): InputStream = withContext(Dispatchers.IO) {
        val entry = entries.getOrNull(index)
            ?: throw ComicArchiveException(ComicArchiveException.Kind.IO, "Página $index não existe")
        try {
            zip.getInputStream(entry)
        } catch (e: Exception) {
            throw ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Página $index ilegível", e)
        }
    }

    override suspend fun comicInfo(): ComicInfo? = withContext(Dispatchers.IO) {
        val entry = zip.entries.asSequence()
            .firstOrNull { it.name.substringAfterLast('/').equals("ComicInfo.xml", ignoreCase = true) }
            ?: return@withContext null
        runCatching { zip.getInputStream(entry).use { ComicInfoParser.parse(it) } }.getOrNull()
    }

    override fun close() {
        runCatching { zip.close() }
        onClose()
    }

    companion object {
        fun open(pfd: ParcelFileDescriptor): CbzArchive = open(FileInputStream(pfd.fileDescriptor).channel) { pfd.close() }

        fun open(channel: SeekableByteChannel, onClose: () -> Unit = {}): CbzArchive {
            val zip = ZipFile.builder().setSeekableByteChannel(channel).get()
            if (zip.entries.asSequence().any { it.isEncrypted() }) {
                zip.close()
                throw ComicArchiveException(ComicArchiveException.Kind.ENCRYPTED, "CBZ protegido por palavra-passe")
            }
            val pages = zip.entries.asSequence()
                .filter { !it.isDirectory && PageNames.isPage(it.name) }
                .sortedWith(compareBy(PageNames.naturalOrder) { it.name })
                .toList()
            if (pages.isEmpty()) {
                zip.close()
                throw ComicArchiveException(ComicArchiveException.Kind.NO_PAGES, "O CBZ não tem imagens")
            }
            return CbzArchive(zip, pages, onClose)
        }

        private fun ZipArchiveEntry.isEncrypted() = generalPurposeBit.usesEncryption()
    }
}
