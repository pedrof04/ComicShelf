package app.comicshelf.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class NameParserTest {
    private fun check(file: String, series: String, number: String?, volume: Int? = null, year: Int? = null, folder: String? = null) {
        val p = NameParser.parse(file, folder)
        assertEquals("série de $file", series, p.series)
        assertEquals("número de $file", number, p.number)
        assertEquals("volume de $file", volume, p.volume)
        if (year != null) assertEquals("ano de $file", year, p.year)
    }

    // Casos de referência. A série guarda-se sem o ano; o ano só entra no nome mostrado
    // quando é preciso separar volumes (ver SeriesGroupingTest).
    @Test fun planCases() {
        check("Cable & Deadpool 001 (2004) (Digital).cbz", "Cable & Deadpool", "1", year = 2004)
        check("Batman #404 (1987).cbr", "Batman", "404", year = 1987)
        check("Amazing Spider-Man v5 001 (2018).cbz", "Amazing Spider-Man", "1", volume = 5, year = 2018)
        check("Amazing Spider-Man Annual 01 (1964).cbr", "Amazing Spider-Man Annual", "1", year = 1964)
        check("Avengers 001.MU (2017).cbz", "Avengers", "1.MU", year = 2017)
        check("Shadowman 000.cbz", "Shadowman", "0")
        check("Uncanny X-Men -01 (1997).cbr", "Uncanny X-Men", "-1", year = 1997)
        check("52 012 (2006).cbz", "52", "12", year = 2006)
        check("Batman - The Killing Joke (1988).cbz", "Batman - The Killing Joke", null, year = 1988)
    }

    @Test fun commonVariants() {
        check("X-Men_2099_001_(1993)_(c2c).cbr", "X-Men 2099", "1", year = 1993)
        check("Saga Vol. 2 012 (2013) [Digital] (Zone-Empire).cbz", "Saga", "12", volume = 2)
        check("Batman 404 - Year One Part 1 (1987).cbz", "Batman", "404")
        check("Daredevil #181 - Roulette.cbz", "Daredevil", "181")
        check("Watchmen 03 (of 12) (1986).cbz", "Watchmen", "3")
        check("The Walking Dead 100 (2012-07).cbz", "The Walking Dead", "100", year = 2012)
        check("Batman 12.1 (2012).cbz", "Batman", "12.1")
    }

    @Test fun folderWhenFileNameIsOnlyANumber() {
        check("001.cbz", "Hellboy", "1", folder = "Hellboy (1994)")
        check("Batman 404 (1987).cbz", "Batman", "404", folder = "Outra pasta")
    }

    @Test fun issueNumberOrder() {
        val sorted = listOf("10", "2", "1.MU", "-1", "1", "0", null).sortedWith(IssueNumber.comparator)
        assertEquals(listOf("-1", "0", "1", "1.MU", "2", "10", null), sorted)
    }
}
