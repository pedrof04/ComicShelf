package app.comicshelf.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesGroupingTest {
    private var n = 0
    private fun c(series: String, number: String?, year: Int? = null, volume: Int? = null) =
        GroupInput("id${n++}", series, number, volume, year)

    @Test fun yearOfTheIssueDoesNotSplitSeries() {
        val groups = SeriesGrouping.group(listOf(c("Batman", "404", 1987), c("Batman", "420", 1988), c("batman", "405", 1987)))
        assertEquals(1, groups.size)
        assertEquals("Batman", groups[0].name)
        assertEquals(listOf("404", "405", "420"), groups[0].numbers)
    }

    @Test fun repeatedNumbersWithDistantYearsSplit() {
        val groups = SeriesGrouping.group(
            listOf(c("Batman", "1", 1940), c("Batman", "2", 1940), c("Batman", "1", 2011), c("Batman", "2", 2012)),
        )
        assertEquals(listOf("Batman (1940)", "Batman (2011)"), groups.map { it.name })
    }

    @Test fun repeatedNumberSameYearStaysTogether() {
        val groups = SeriesGrouping.group(listOf(c("Batman", "1", 2016), c("Batman", "1", 2016), c("Batman", "2", 2016)))
        assertEquals(1, groups.size)
    }

    @Test fun explicitVolumeSplitsAndShows() {
        val groups = SeriesGrouping.group(
            listOf(c("Amazing Spider-Man", "1", 2018, volume = 5), c("Amazing Spider-Man", "1", 1963)),
        )
        assertEquals(listOf("Amazing Spider-Man", "Amazing Spider-Man v5"), groups.map { it.name })
    }

    @Test fun spellingVariantsMerge() {
        val groups = SeriesGrouping.group(listOf(c("Cable and Deadpool", "1"), c("Cable & Deadpool", "2"), c("Cable & Deadpool", "3")))
        assertEquals(1, groups.size)
        assertEquals("Cable & Deadpool", groups[0].name)
    }

    @Test fun ranges() {
        assertEquals("1-7, 9-12", NumberRanges.format(listOf("1", "2", "3", "4", "5", "6", "7", "9", "10", "11", "12")))
        assertEquals("0-3", NumberRanges.format(listOf("3", "0", "1", "2", "2")))
        assertEquals("-1, 1, 1.MU, 2", NumberRanges.format(listOf("2", "1.MU", "1", "-1", null)))
        assertEquals("", NumberRanges.format(listOf(null)))
    }
}

class FolderGroupingTest {
    private fun c(id: String, series: String, number: String?, folder: String? = null, year: Int? = null) =
        GroupInput(id, series, number, null, year, folderKey = folder, folderName = folder?.substringAfterLast('/'))

    @Test fun aFolderIsOneCollectionWhateverTheFileNamesSay() {
        val groups = SeriesGrouping.group(
            listOf(
                c("1", "Absolute Batman", "1", "DC/Absolute Batman", 2024),
                c("2", "Absolute Batman 2025 Annual", "1", "DC/Absolute Batman", 2025),
                c("3", "Abs. Batman", "2", "DC/Absolute Batman", 2024),
                c("4", "Absolute Batman", "1", "DC/Absolute Batman", 2030),
            ),
        )
        assertEquals(1, groups.size)
        assertEquals("Absolute Batman", groups[0].name)
        assertEquals(listOf("1", "2", "4", "3"), groups[0].items.map { it.id })
    }

    @Test fun twoFoldersSameNameStaySeparate() {
        val groups = SeriesGrouping.group(listOf(c("1", "Batman", "1", "A/Batman"), c("2", "Batman", "1", "B/Batman")))
        assertEquals(2, groups.size)
    }

    @Test fun looseFilesGroupByNameAndManualCorrectionJoinsFolder() {
        val groups = SeriesGrouping.group(
            listOf(
                c("1", "Saga", "1", "Image/Saga"),
                c("2", "Saga", "2"),
                c("3", "Hellboy", "1"),
                c("4", "Hellboy", "2"),
            ),
        )
        assertEquals(listOf("Hellboy", "Saga"), groups.map { it.name })
        assertEquals(listOf("1", "2"), groups[1].items.map { it.id })
    }
}
