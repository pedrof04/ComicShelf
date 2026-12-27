package app.comicshelf.feature.library

import app.comicshelf.core.data.LibraryRow
import app.comicshelf.core.data.PinnedShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryModelTest {
    private fun row(
        fp: String,
        series: String,
        number: String?,
        infoSeries: String? = null,
        overrideSeries: String? = null,
        overrideNumber: String? = null,
        page: Int? = null,
        finished: Boolean? = null,
        updatedAt: Long? = null,
        folder: String = "",
    ) = LibraryRow(
        fingerprint = fp, fileName = "$series $number.cbz", parsedSeries = series, parsedNumber = number,
        parsedVolume = null, parsedYear = null, parsedTitle = null, infoSeries = infoSeries, infoNumber = null,
        infoVolume = null, infoTitle = null, pageCount = 20, overrideSeries = overrideSeries, overrideNumber = overrideNumber,
        progressPage = page, progressTotal = page?.let { 20 }, progressFinished = finished, progressUpdatedAt = updatedAt,
        sourceId = 1, path = fp, sourceConfig = "content://x",
        folderId = folder, folderName = folder, inRoot = folder.isEmpty(),
        hasLocal = true, downloadFile = null, downloadPinned = null,
    )

    @Test fun priorityOverrideThenComicInfoThenName() {
        val m = LibraryModel.build(
            listOf(
                row("a", "Batmn", "1", overrideSeries = "Batman", overrideNumber = "1"),
                row("b", "Bat", "2", infoSeries = "Batman"),
                row("c", "Batman", "3"),
            ),
        )
        assertEquals(1, m.shelves.size)
        assertEquals("Batman", m.shelves[0].name)
        assertEquals("1-3", m.shelves[0].ranges)
    }

    @Test fun nextIssueAndContinueReading() {
        val m = LibraryModel.build(
            listOf(
                row("1", "Saga", "1", page = 19, finished = true, updatedAt = 1),
                row("2", "Saga", "2", page = 5, finished = false, updatedAt = 3),
                row("x", "Hellboy", "1", page = 2, finished = false, updatedAt = 5),
                row("3", "Saga", "3"),
            ),
        )
        assertEquals("2", m.next("1")?.fingerprint)
        assertEquals("3", m.next("2")?.fingerprint)
        assertNull(m.next("3"))
        assertEquals(listOf("x", "2"), m.continueReading.map { it.fingerprint })
        assertEquals(ReadState.READ, m.all.first { it.fingerprint == "1" }.state)
        assertEquals("Saga #2", m.all.first { it.fingerprint == "2" }.displayTitle)
    }

    @Test fun subfolderIsTheCollection() {
        val m = LibraryModel.build(
            listOf(
                row("1", "Absolute Batman", "1", folder = "Absolute Batman"),
                row("2", "Absolute Batman Annual", "1", folder = "Absolute Batman"),
                row("3", "Absolute Batman", "2", infoSeries = "Batman", folder = "Absolute Batman"),
                row("4", "Saga", "1"),
            ),
        )
        assertEquals(listOf("Absolute Batman", "Saga"), m.shelves.map { it.name })
        assertEquals(3, m.shelves[0].items.size)
        assertEquals("Absolute Batman #2", m.all.first { it.fingerprint == "3" }.displayTitle)
    }

    @Test fun pinnedShelvesKeepPinOrderAndToggle() {
        val m = LibraryModel.build(listOf(row("1", "Batman", "1"), row("2", "Hellboy", "1"), row("3", "Saga", "1")))
        val (batman, _, saga) = m.shelves
        val pins = m.togglePin(m.togglePin(emptyList(), saga), batman)
        assertEquals(listOf("Saga", "Batman"), m.pinned(pins).map { it.name })
        assertEquals(listOf("Batman"), m.pinned(m.togglePin(pins, saga)).map { it.name })
    }

    @Test fun pinSurvivesWhenTheCollectionMovesFolder() {
        val before = LibraryModel.build(listOf(row("1", "Saga", "1", folder = "Saga")))
        val pins = before.togglePin(emptyList(), before.shelves[0])
        // Outra chave, o mesmo nome (como ao passar da pasta do tablet para a NAS).
        val after = LibraryModel.build(listOf(row("1", "Saga", "1"), row("2", "Hellboy", "1")))
        assertEquals(listOf("Saga"), after.pinned(pins).map { it.name })
        assertEquals(emptyList<PinnedShelf>(), after.togglePin(pins, after.pinned(pins)[0]))
    }

    @Test fun pinOfMissingCollectionIsIgnored() {
        val m = LibraryModel.build(listOf(row("1", "Saga", "1")))
        assertEquals(emptyList<Shelf>(), m.pinned(listOf(PinnedShelf("folder|9/x", "Outra"))))
    }

    @Test fun search() {
        val m = LibraryModel.build(listOf(row("1", "Cable & Deadpool", "1"), row("2", "Batman", "404")))
        assertEquals(listOf("1"), m.search("cable").map { it.fingerprint })
        assertEquals(listOf("2"), m.search("404").map { it.fingerprint })
    }
}
