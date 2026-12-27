package app.comicshelf.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ArchiveFormatTest {
    private fun bytes(vararg b: Int) = ByteArray(b.size) { b[it].toByte() }

    @Test fun zip() = assertEquals(ArchiveFormat.ZIP, ArchiveFormat.detect(bytes(0x50, 0x4B, 3, 4, 0, 0)))
    @Test fun emptyZip() = assertEquals(ArchiveFormat.ZIP, ArchiveFormat.detect(bytes(0x50, 0x4B, 5, 6)))
    @Test fun rar4() = assertEquals(ArchiveFormat.RAR4, ArchiveFormat.detect("Rar!".toByteArray() + bytes(0x1A, 7, 0, 0xCF)))
    @Test fun rar5() = assertEquals(ArchiveFormat.RAR5, ArchiveFormat.detect("Rar!".toByteArray() + bytes(0x1A, 7, 1, 0)))
    @Test fun sevenZip() = assertEquals(ArchiveFormat.SEVEN_ZIP, ArchiveFormat.detect(bytes(0x37, 0x7A, 0xBC, 0xAF, 0x27, 0x1C)))
    @Test fun pdf() = assertEquals(ArchiveFormat.PDF, ArchiveFormat.detect("%PDF-1.7".toByteArray()))

    @Test fun tar() {
        val h = ByteArray(512)
        "ustar".toByteArray().copyInto(h, 257)
        assertEquals(ArchiveFormat.TAR, ArchiveFormat.detect(h))
    }

    @Test fun unknownAndShort() {
        assertEquals(ArchiveFormat.UNKNOWN, ArchiveFormat.detect(ByteArray(0)))
        assertEquals(ArchiveFormat.UNKNOWN, ArchiveFormat.detect(bytes(0x50, 0x4B)))
        assertEquals(ArchiveFormat.UNKNOWN, ArchiveFormat.detect("hello world".toByteArray()))
    }
}
