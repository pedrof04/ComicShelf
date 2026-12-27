package app.comicshelf.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class SpreadsTest {
    private val tall = 0.65f
    private val wide = 1.3f

    @Test fun onePageMode() {
        assertEquals(listOf(Spread(full = 0), Spread(full = 1)), Spreads.build(listOf(tall, wide), twoUp = false))
    }

    @Test fun coverAloneThenPairs() {
        assertEquals(
            listOf(Spread(right = 0), Spread(left = 1, right = 2), Spread(left = 3, right = 4)),
            Spreads.build(List(5) { tall }, twoUp = true),
        )
    }

    @Test fun lastOrphanAlone() {
        assertEquals(
            listOf(Spread(right = 0), Spread(left = 1, right = 2), Spread(left = 3)),
            Spreads.build(List(4) { tall }, twoUp = true),
        )
    }

    @Test fun widePageAloneAndResyncs() {
        // 0 capa | 1-2 | 3 sozinha (a seguir vem a dupla) | 4 dupla | 5-6
        val aspects = listOf(tall, tall, tall, tall, wide, tall, tall)
        assertEquals(
            listOf(
                Spread(right = 0), Spread(left = 1, right = 2), Spread(left = 3),
                Spread(full = 4), Spread(left = 5, right = 6),
            ),
            Spreads.build(aspects, twoUp = true),
        )
    }

    @Test fun wideCover() {
        assertEquals(listOf(Spread(full = 0), Spread(left = 1, right = 2)), Spreads.build(listOf(wide, tall, tall), true))
    }

    @Test fun unknownAspectCountsAsTall() {
        assertEquals(listOf(Spread(right = 0), Spread(left = 1, right = 2)), Spreads.build(listOf(null, null, null), true))
    }

    @Test fun indexOfPage() {
        val s = Spreads.build(List(5) { tall }, twoUp = true)
        assertEquals(0, Spreads.indexOfPage(s, 0))
        assertEquals(1, Spreads.indexOfPage(s, 2))
        assertEquals(2, Spreads.indexOfPage(s, 3))
    }
}
