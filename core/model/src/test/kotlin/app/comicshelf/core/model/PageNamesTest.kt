package app.comicshelf.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageNamesTest {
    @Test fun naturalOrderPutsTwoBeforeTen() {
        val sorted = listOf("p10.jpg", "p2.jpg", "p1.jpg", "P3.jpg").sortedWith(PageNames.naturalOrder)
        assertEquals(listOf("p1.jpg", "p2.jpg", "P3.jpg", "p10.jpg"), sorted)
    }

    @Test fun naturalOrderWithFoldersAndZeros() {
        val sorted = listOf("ch 2/010.jpg", "ch 10/001.jpg", "ch 2/9.jpg", "ch 2/009.jpg")
            .sortedWith(PageNames.naturalOrder)
        assertEquals(listOf("ch 2/9.jpg", "ch 2/009.jpg", "ch 2/010.jpg", "ch 10/001.jpg"), sorted)
    }

    @Test fun pageFilter() {
        assertTrue(PageNames.isPage("Comic/001.jpg"))
        assertTrue(PageNames.isPage("002.WEBP"))
        assertFalse(PageNames.isPage("__MACOSX/Comic/._001.jpg"))
        assertFalse(PageNames.isPage("Comic/.hidden.jpg"))
        assertFalse(PageNames.isPage(".thumbs/001.jpg"))
        assertFalse(PageNames.isPage("ComicInfo.xml"))
        assertFalse(PageNames.isPage("Thumbs.db"))
        assertFalse(PageNames.isPage("Comic/"))
    }
}
