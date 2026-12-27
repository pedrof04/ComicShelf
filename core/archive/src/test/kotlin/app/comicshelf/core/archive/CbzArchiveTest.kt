package app.comicshelf.core.archive

import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream
import org.apache.commons.compress.utils.SeekableInMemoryByteChannel
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

/** CBZ gerado no próprio teste: nunca usar comics reais no repositório. */
class CbzArchiveTest {
    private fun cbz(vararg names: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipArchiveOutputStream(out).use { zip ->
            names.forEach { name ->
                zip.putArchiveEntry(ZipArchiveEntry(name))
                zip.write(name.toByteArray())
                zip.closeArchiveEntry()
            }
        }
        return out.toByteArray()
    }

    @Test fun listsOnlyPagesInNaturalOrderAndReadsThem() = runBlocking {
        val bytes = cbz("10.jpg", "__MACOSX/._1.jpg", "2.jpg", "ComicInfo.xml", "1.png", ".hidden.jpg")
        CbzArchive.open(SeekableInMemoryByteChannel(bytes)).use { archive ->
            assertEquals(listOf("1.png", "2.jpg", "10.jpg"), archive.pages.map { it.path })
            assertEquals("2.jpg", archive.openPage(1).use { String(it.readBytes()) })
        }
    }

    @Test(expected = ComicArchiveException::class)
    fun noPagesFails() {
        CbzArchive.open(SeekableInMemoryByteChannel(cbz("readme.txt")))
    }
}
