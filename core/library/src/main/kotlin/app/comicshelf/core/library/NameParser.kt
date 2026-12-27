package app.comicshelf.core.library

/** Resultado de ler um nome de ficheiro de comic. */
data class ParsedName(
    val series: String,
    val number: String?,
    /** Volume explícito (`v5`, `Vol. 2`). */
    val volume: Int?,
    /** Ano entre parênteses: normalmente o do número, não o do início da série. */
    val year: Int?,
    val title: String?,
)

/**
 * Lê série, número, volume e ano de nomes como `Cable & Deadpool 001 (2004) (Digital).cbz`.
 * Regras gerais (convenções habituais de ComicRack/Mylar), não ajustadas a uma coleção em particular.
 */
object NameParser {
    private val extension = Regex("""\.(cbz|cbr|cbt|cb7|zip|rar|tar|7z|pdf)$""", RegexOption.IGNORE_CASE)
    private val bracketed = Regex("""\(([^)]*)\)|\[([^]]*)]|\{([^}]*)\}""")
    private val yearInside = Regex("""^\s*((?:19|20)\d{2})(?:[-/]\d{1,2}(?:[-/]\d{1,2})?)?\s*$""")
    private val volumeToken = Regex("""(?i)(?:^|\s)(?:v|vol\.?|volume)\s*(\d{1,4})(?=\s|$)""")
    private val ofCount = Regex("""(?i)\s+\(?of\s+\d+\)?$""")
    private const val NUM = """-?\d+(?:\.\d+)?(?:\.[A-Za-z][A-Za-z0-9]*|[a-z])?"""
    private val numberThenTitle = Regex("""^(.*?)\s+#?($NUM)\s+-\s+(.+)$""")
    private val numberAtEnd = Regex("""^(.*?)\s+#?($NUM)$""")
    private val hashNumber = Regex("""^(.*?)\s*#($NUM)\b\s*(?:-\s*(.+))?.*$""")

    fun parse(fileName: String, folderName: String? = null): ParsedName {
        var name = fileName.substringAfterLast('/').replace(extension, "")
        name = name.replace('_', ' ')

        // Tira tudo o que está entre parênteses/parênteses retos, guardando o primeiro ano.
        var year: Int? = null
        name = bracketed.replace(name) { m ->
            val inside = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()
            if (year == null) yearInside.matchEntire(inside)?.let { year = it.groupValues[1].toInt() }
            " "
        }
        name = name.replace(Regex("""\s+"""), " ").trim().trimEnd('-', ' ')
        name = name.replace(ofCount, "")

        // Volume explícito.
        var volume: Int? = null
        volumeToken.find(name)?.let { m ->
            volume = m.groupValues[1].toInt()
            name = (name.substring(0, m.range.first) + " " + name.substring(m.range.last + 1)).replace(Regex("""\s+"""), " ").trim()
        }

        var series = name
        var number: String? = null
        var title: String? = null
        val withTitle = numberThenTitle.matchEntire(name)
        val atEnd = numberAtEnd.matchEntire(name)
        val hash = hashNumber.matchEntire(name)
        when {
            withTitle != null && withTitle.groupValues[1].isNotBlank() -> {
                series = withTitle.groupValues[1]; number = withTitle.groupValues[2]; title = withTitle.groupValues[3]
            }
            atEnd != null && atEnd.groupValues[1].isNotBlank() -> {
                series = atEnd.groupValues[1]; number = atEnd.groupValues[2]
            }
            hash != null && hash.groupValues[1].isNotBlank() -> {
                series = hash.groupValues[1]; number = hash.groupValues[2]; title = hash.groupValues[3].ifBlank { null }
            }
        }
        series = series.trim().trimEnd('-', ',', ' ')

        // Volume escrito na série, sem espaço antes do número: "Amazing Spider-Man v5" já foi tratado; aqui só limpeza.
        if (series.isBlank() || series.all { it.isDigit() || it == ' ' } && number == null && folderName != null) {
            // Nome só com o número ("001.cbz"): a série vem da pasta.
            val folder = folderName?.let { parse(it) }
            if (folder != null && folder.series.isNotBlank()) {
                if (number == null && series.isNotBlank()) number = series
                return ParsedName(folder.series, number?.let(IssueNumber::normalize), volume ?: folder.volume, year ?: folder.year, title)
            }
        }
        return ParsedName(
            series = series,
            number = number?.let(IssueNumber::normalize),
            volume = volume,
            year = year,
            title = title?.trim()?.ifBlank { null },
        )
    }
}
