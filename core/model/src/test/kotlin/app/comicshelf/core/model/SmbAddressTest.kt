package app.comicshelf.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SmbAddressTest {
    @Test fun plainHost() {
        assertEquals(SmbAddress("100.64.0.1", null, "comics", ""), SmbAddress.parse(" 100.64.0.1 ", "comics"))
    }

    @Test fun smbUrlWithShareAndPath() {
        assertEquals(SmbAddress("100.64.0.1", null, "comics", ""), SmbAddress.parse("smb://100.64.0.1", "comics"))
        assertEquals(SmbAddress("nas", null, "media", "Comics/DC"), SmbAddress.parse("smb://nas/media/Comics/DC/"))
        assertEquals(SmbAddress("nas", null, "media", ""), SmbAddress.parse("SMB://user@nas/media"))
    }

    @Test fun windowsPath() {
        assertEquals(SmbAddress("nas", null, "media", "Comics"), SmbAddress.parse("\\\\nas\\media\\Comics"))
    }

    @Test fun fieldsWinOverAddress() {
        assertEquals(SmbAddress("nas", null, "outra", "X"), SmbAddress.parse("smb://nas/media/Comics", "outra", "X"))
        assertEquals(SmbAddress("nas", null, "media", "Comics"), SmbAddress.parse("nas", "/media/Comics"))
    }

    @Test fun port() {
        assertEquals(SmbAddress("nas.tail1234.ts.net", 4450, "c", ""), SmbAddress.parse("nas.tail1234.ts.net:4450", "c"))
        assertEquals(SmbAddress("fd7a::1", null, "c", ""), SmbAddress.parse("fd7a::1", "c"))
    }
}
