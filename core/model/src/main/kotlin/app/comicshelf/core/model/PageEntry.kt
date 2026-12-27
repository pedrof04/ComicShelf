package app.comicshelf.core.model

/** Uma página dentro de um arquivo: caminho interno e tamanho descomprimido (-1 se desconhecido). */
data class PageEntry(val path: String, val size: Long)

/** Metadados de ComicInfo.xml (ComicRack). Só os campos usados nesta fase. */
data class ComicInfo(
    val series: String? = null,
    val number: String? = null,
    val volume: Int? = null,
    val title: String? = null,
)
