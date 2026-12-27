package app.comicshelf.core.data

import org.junit.Assert.assertEquals
import org.junit.Test

class MergeTest {
    private data class P(val fp: String, val page: Int, val at: Long)

    private fun merge(existing: List<P>, incoming: List<P>) = Merge.newest(existing, incoming, { it.fp }, { it.at })

    @Test fun newerIncomingWinsOlderIsKept() {
        val local = listOf(P("a", 5, 100), P("b", 9, 300))
        val result = merge(local, listOf(P("a", 12, 200), P("b", 1, 200), P("c", 3, 50)))
        assertEquals(listOf(P("a", 12, 200), P("c", 3, 50)), result)
    }

    @Test fun tieKeepsLocal() {
        assertEquals(emptyList<P>(), merge(listOf(P("a", 5, 100)), listOf(P("a", 7, 100))))
    }

    @Test fun duplicatesInFileKeepNewest() {
        assertEquals(listOf(P("a", 9, 30)), merge(emptyList(), listOf(P("a", 1, 10), P("a", 9, 30), P("a", 4, 20))))
    }
}
