package app.comicshelf.core.archive

import app.comicshelf.core.model.ArchiveFormat
import app.comicshelf.core.model.ComicInfo
import app.comicshelf.core.model.PageEntry
import kotlinx.coroutines.flow.StateFlow
import java.io.Closeable
import java.io.InputStream

interface ComicArchive : Closeable {
    val format: ArchiveFormat

    /** Páginas já filtradas e em ordem natural. */
    val pages: List<PageEntry>

    /** Quantas páginas já se podem abrir sem esperar (CBZ: todas; CBR: à medida que se extraem). */
    val readyCount: StateFlow<Int>

    /** Abre a página [index]. Num CBR pode suspender até a página estar extraída. */
    suspend fun openPage(index: Int): InputStream

    suspend fun comicInfo(): ComicInfo?
}

/** Falha ao abrir ou ler um arquivo. [kind] serve para a interface escolher a mensagem. */
class ComicArchiveException(
    val kind: Kind,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    enum class Kind { UNSUPPORTED, CORRUPT, ENCRYPTED, NO_PAGES, IO }
}
