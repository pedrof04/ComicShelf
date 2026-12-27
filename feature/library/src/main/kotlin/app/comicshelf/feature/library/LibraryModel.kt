package app.comicshelf.feature.library

import app.comicshelf.core.data.LibraryRow
import app.comicshelf.core.data.PinnedShelf
import app.comicshelf.core.library.GroupInput
import app.comicshelf.core.library.NumberRanges
import app.comicshelf.core.library.SeriesGrouping

enum class ReadState { UNREAD, READING, READ }

/** Um comic na biblioteca, já com série e número decididos (correção manual > ComicInfo.xml > nome > pasta). */
data class ComicItem(
    val row: LibraryRow,
    val shelfKey: String,
    val shelfName: String,
    val number: String?,
    val title: String?,
    val state: ReadState,
    /** 0..1, para a barra fina na capa. */
    val progress: Float,
) {
    val fingerprint: String get() = row.fingerprint

    /** Só existe na NAS, sem cópia no tablet: precisa de rede para abrir. */
    val remoteOnly: Boolean get() = !row.hasLocal && row.downloadFile == null

    /** Tem uma cópia transferida da NAS (que se pode remover). */
    val downloaded: Boolean get() = row.downloadFile != null

    /** "Batman #404"; sem número, o título ou a série. */
    val displayTitle: String get() = number?.let { "$shelfName #$it" } ?: title ?: shelfName

    /** Etiqueta curta numa linha da coleção. */
    val shortLabel: String get() = number?.let { "#$it" } ?: title ?: shelfName
}

/** Uma linha da biblioteca: uma coleção. [ranges] é o texto "1-7, 9-12". */
data class Shelf(val key: String, val name: String, val ranges: String, val items: List<ComicItem>)

data class LibraryModel(
    val shelves: List<Shelf>,
    val continueReading: List<ComicItem>,
    /** Todos, por ordem A-Z de coleção e número. */
    val all: List<ComicItem>,
) {
    private val shelfByKey = shelves.associateBy { it.key }

    fun shelf(key: String): Shelf? = shelfByKey[key]

    /**
     * Coleções afixadas que existem agora, pela ordem em que foram afixadas. Procura pela chave e, se ela
     * já não existir, pelo nome (só quando há uma única coleção com esse nome).
     */
    fun pinned(pins: List<PinnedShelf>): List<Shelf> = pins.mapNotNull(::resolve).distinctBy { it.key }

    /** Afixa a coleção, ou desafixa-a se já estiver afixada. */
    fun togglePin(pins: List<PinnedShelf>, shelf: Shelf): List<PinnedShelf> {
        val others = pins.filter { resolve(it)?.key != shelf.key }
        return if (others.size < pins.size) others else pins + PinnedShelf(shelf.key, shelf.name)
    }

    private fun resolve(pin: PinnedShelf): Shelf? = shelfByKey[pin.key]
        ?: shelves.filter { SeriesGrouping.normalizeKey(it.name) == SeriesGrouping.normalizeKey(pin.name) }.singleOrNull()

    /** O número seguinte da mesma coleção, para sugerir no fim do comic. */
    fun next(fingerprint: String): ComicItem? {
        val item = all.firstOrNull { it.fingerprint == fingerprint } ?: return null
        val items = shelfByKey[item.shelfKey]?.items ?: return null
        val i = items.indexOfFirst { it.fingerprint == fingerprint }
        return items.getOrNull(i + 1)
    }

    fun search(query: String): List<ComicItem> {
        val q = SeriesGrouping.normalizeKey(query)
        if (q.isEmpty()) return emptyList()
        return all.filter { item ->
            SeriesGrouping.normalizeKey(item.shelfName + " " + (item.title ?: "") + " " + item.number.orEmpty()).contains(q) ||
                SeriesGrouping.normalizeKey(item.row.fileName).contains(q)
        }
    }

    companion object {
        val EMPTY = LibraryModel(emptyList(), emptyList(), emptyList())

        fun build(rows: List<LibraryRow>): LibraryModel {
            val byId = rows.associateBy { it.fingerprint }
            val inputs = rows.map { r ->
                val manual = r.overrideSeries != null
                // Uma subpasta = uma coleção, salvo correção manual. Ficheiros soltos na raiz agrupam-se pelo nome.
                val useFolder = !manual && !r.inRoot && r.folderId.isNotEmpty()
                GroupInput(
                    id = r.fingerprint,
                    series = r.overrideSeries ?: r.infoSeries ?: r.parsedSeries,
                    number = if (manual) r.overrideNumber else r.infoNumber ?: r.parsedNumber,
                    volume = if (useFolder) null else r.infoVolume ?: r.parsedVolume,
                    year = r.parsedYear,
                    folderKey = if (useFolder) "${r.sourceId}/${r.folderId}" else null,
                    folderName = if (useFolder) r.folderName else null,
                )
            }
            val shelves = SeriesGrouping.group(inputs).map { g ->
                val items = g.items.map { input ->
                    val r = byId.getValue(input.id)
                    val state = when {
                        r.progressFinished == true -> ReadState.READ
                        r.progressPage != null -> ReadState.READING
                        else -> ReadState.UNREAD
                    }
                    val total = (r.progressTotal ?: r.pageCount).coerceAtLeast(1)
                    ComicItem(
                        row = r,
                        shelfKey = g.key,
                        shelfName = g.name,
                        number = input.number,
                        title = r.infoTitle ?: r.parsedTitle,
                        state = state,
                        progress = ((r.progressPage ?: 0) + 1).toFloat() / total,
                    )
                }
                Shelf(g.key, g.name, NumberRanges.format(g.items.map { it.number }), items)
            }
            val all = shelves.flatMap { it.items }
            val reading = all.filter { it.state == ReadState.READING }.sortedByDescending { it.row.progressUpdatedAt ?: 0 }
            return LibraryModel(shelves, reading, all)
        }

    }
}
