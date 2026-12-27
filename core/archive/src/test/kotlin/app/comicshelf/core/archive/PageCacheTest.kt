package app.comicshelf.core.archive

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PageCacheTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun comic(name: String, size: Int, usedAt: Long) {
        val dir = File(tmp.root, name).apply { mkdirs() }
        File(dir, "0.img").writeBytes(ByteArray(size))
        dir.setLastModified(usedAt)
    }

    private fun left() = tmp.root.list()!!.toSet()

    @Test fun removesOldestUntilItFits() {
        comic("a", 300, 1_000); comic("b", 300, 3_000); comic("c", 300, 2_000)
        PageCache.trim(tmp.root, 600, emptySet())
        assertEquals(setOf("b", "c"), left())
    }

    @Test fun openComicIsKeptEvenOverTheLimit() {
        comic("aberto", 900, 1_000); comic("b", 100, 2_000)
        PageCache.trim(tmp.root, 500, setOf("aberto"))
        assertEquals(setOf("aberto"), left())
        // Ao fechar deixa de estar protegido e o limite cumpre-se.
        PageCache.trim(tmp.root, 500, emptySet())
        assertEquals(emptySet<String>(), left())
    }

    @Test fun underTheLimitNothingIsRemoved() {
        comic("a", 300, 1_000); comic("b", 200, 2_000)
        PageCache.trim(tmp.root, 500, emptySet())
        assertEquals(setOf("a", "b"), left())
    }
}
