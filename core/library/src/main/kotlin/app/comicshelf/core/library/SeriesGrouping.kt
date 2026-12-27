package app.comicshelf.core.library

import kotlin.math.abs

/**
 * Um comic já com série e número decididos.
 * Com [folderKey], a coleção é a subpasta onde está (uma pasta = uma coleção);
 * sem ela (correção manual, ou ficheiro solto na raiz da fonte), agrupa-se pelo nome da série.
 */
data class GroupInput(
    val id: String,
    val series: String,
    val number: String?,
    val volume: Int?,
    val year: Int?,
    val folderKey: String? = null,
    val folderName: String? = null,
)

/** Uma coleção: [key] estável para guardar estado (scroll, etc.), [name] para mostrar. */
data class SeriesGroup(val key: String, val name: String, val items: List<GroupInput>) {
    val numbers: List<String?> get() = items.map { it.number }
}

object SeriesGrouping {
    /** Anos mais afastados do que isto, com números repetidos, indicam volumes diferentes. */
    private const val YEAR_GAP = 6

    /** Chave para comparar nomes: ignora maiúsculas, pontuação, "The" inicial e "and"/"&". */
    fun normalizeKey(series: String): String =
        series.lowercase()
            .replace(Regex("""\band\b"""), "&")
            .replace(Regex("""^the\s+"""), "")
            .replace(Regex("""[^\p{L}\p{N}&]+"""), "")

    fun group(items: List<GroupInput>): List<SeriesGroup> {
        val (inFolders, loose) = items.partition { it.folderKey != null }
        val folderGroups = inFolders.groupBy { it.folderKey!! }.map { (key, list) ->
            SeriesGroup("folder|$key", list.first().folderName ?: list.first().series, sortIssues(list))
        }
        // Um comic corrigido à mão para o nome de uma pasta junta-se a essa coleção.
        val byName = folderGroups.groupBy { normalizeKey(it.name) }.filterValues { it.size == 1 }.mapValues { it.value[0] }
        val (joining, rest) = loose.partition { it.volume == null && byName.containsKey(normalizeKey(it.series)) }
        val merged = folderGroups.map { g ->
            val extra = joining.filter { normalizeKey(it.series) == normalizeKey(g.name) }
            if (extra.isEmpty()) g else g.copy(items = sortIssues(g.items + extra))
        }
        return (merged + groupByName(rest)).sortedWith(compareBy<SeriesGroup> { normalizeKey(it.name) }.thenBy { it.name })
    }

    private fun sortIssues(list: List<GroupInput>): List<GroupInput> =
        list.sortedWith(compareBy<GroupInput, String?>(IssueNumber.comparator) { it.number }.thenBy { it.year ?: 0 }.thenBy { it.series })

    private fun groupByName(items: List<GroupInput>): List<SeriesGroup> {
        val buckets = items.groupBy { normalizeKey(it.series) to it.volume }
        val result = mutableListOf<SeriesGroup>()
        for ((bucketKey, bucket) in buckets) {
            val (norm, volume) = bucketKey
            // No ComicInfo.xml o "Volume" é muitas vezes o ano de início (2016): mostra-se entre parênteses.
            val baseName = displayBase(bucket) + (volume?.let { if (it >= 1000) " ($it)" else " v$it" } ?: "")
            val clusters = splitByDistantYears(bucket)
            for (cluster in clusters) {
                val minYear = cluster.mapNotNull { it.year }.minOrNull()
                val name = if (clusters.size > 1 && minYear != null) "$baseName ($minYear)" else baseName
                val sorted = sortIssues(cluster)
                val key = "$norm|${volume ?: ""}|${if (clusters.size > 1) minYear ?: "" else ""}"
                result += SeriesGroup(key, name, sorted)
            }
        }
        return result
    }

    /** Grafia mais comum do nome (desempate: a primeira por ordem alfabética). */
    private fun displayBase(bucket: List<GroupInput>): String =
        bucket.groupingBy { it.series.trim() }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .first().key

    /**
     * Não separa por ano sozinho (o ano é o do número): `Batman 404 (1987)` e `Batman 420 (1988)` ficam juntos.
     * Só separa quando o mesmo número aparece com anos distantes (ex.: `Batman 1 (1940)` e `Batman 1 (2011)`).
     */
    private fun splitByDistantYears(bucket: List<GroupInput>): List<List<GroupInput>> {
        val numbered = bucket.mapNotNull { it.number }
        if (numbered.size == numbered.toSet().size) return listOf(bucket)

        class Cluster(val items: MutableList<GroupInput>, var lastYear: Int?)
        val clusters = mutableListOf<Cluster>()
        val ordered = bucket.sortedWith(compareBy<GroupInput> { it.year ?: Int.MAX_VALUE }.thenBy(IssueNumber.comparator) { it.number })
        for (item in ordered) {
            val fits = clusters.filter { c ->
                val nearYear = c.lastYear == null || item.year == null || abs(item.year - c.lastYear!!) <= YEAR_GAP
                val same = c.items.firstOrNull { it.number != null && it.number == item.number }
                // Um número repetido no mesmo ano (variante, cópia) fica na mesma coleção.
                val numberFree = same == null || same.year == null || item.year == null || abs(same.year - item.year) <= 1
                nearYear && numberFree
            }
            val target = fits.minByOrNull { c -> if (c.lastYear == null || item.year == null) 0 else abs(item.year - c.lastYear!!) }
            if (target != null) {
                target.items += item
                if (item.year != null) target.lastYear = maxOf(target.lastYear ?: item.year, item.year)
            } else {
                clusters += Cluster(mutableListOf(item), item.year)
            }
        }
        return clusters.map { it.items }
    }
}

object NumberRanges {
    /** "1-7, 9-12"; números não inteiros (1.MU, 5a) aparecem um a um, por ordem. */
    fun format(numbers: List<String?>): String {
        val distinct = numbers.filterNotNull().distinct().sortedWith(IssueNumber.comparator)
        val parts = mutableListOf<String>()
        var runStart: Int? = null
        var runEnd: Int? = null
        fun flush() {
            val s = runStart ?: return
            parts += if (s == runEnd) "$s" else "$s-$runEnd"
            runStart = null
            runEnd = null
        }
        for (n in distinct) {
            val i = n.toIntOrNull()
            if (i != null) {
                if (runEnd != null && i == runEnd!! + 1) runEnd = i else { flush(); runStart = i; runEnd = i }
            } else {
                flush()
                parts += n
            }
        }
        flush()
        return parts.joinToString(", ")
    }
}
