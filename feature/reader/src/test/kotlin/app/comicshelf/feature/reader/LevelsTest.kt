package app.comicshelf.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelsTest {
    private fun hist(vararg ranges: Pair<IntRange, Int>) = IntArray(256).also { h ->
        ranges.forEach { (r, n) -> r.forEach { h[it] += n } }
    }

    @Test fun fadedScanIsStretched() {
        // Preto acinzentado (40) e papel amarelado (210).
        val l = Levels.fromHistogram(hist(40..60 to 100, 100..200 to 20, 195..210 to 200))
        assertNotNull(l); l!!
        assertTrue(l.low in 35..45)
        assertTrue(l.high in 205..212)
    }

    @Test fun fullRangeIsLeftAlone() {
        assertNull(Levels.fromHistogram(hist(0..255 to 10)))
    }

    @Test fun flatPageIsLeftAlone() {
        assertNull(Levels.fromHistogram(hist(120..140 to 100)))
    }

    @Test fun darkArtKeepsItsDarkness() {
        // Página escura de propósito: não se clareia o "branco" 120 até 255.
        val l = Levels.fromHistogram(hist(10..120 to 50))
        if (l != null) assertTrue(l.high >= 185)
    }

    @Test fun strengthIsLimited() {
        val l = Levels.fromHistogram(hist(70..75 to 100, 180..185 to 100))!!
        assertTrue(l.scale <= 1.81f)
    }

    @Test fun matrixMapsLowToBlackAndHighToWhite() {
        val l = Levels(40, 210)
        val m = l.matrix()
        assertEquals(0f, 40 * m[0] + m[4], 0.01f)
        assertEquals(255f, 210 * m[0] + m[4], 0.01f)
    }

    @Test fun histogramUsesLuminance() {
        val h = Levels.histogram(intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt()))
        assertEquals(1, h[0]); assertEquals(2, h[255])
    }
}
