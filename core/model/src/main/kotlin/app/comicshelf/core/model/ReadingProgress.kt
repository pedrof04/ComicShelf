package app.comicshelf.core.model

/**
 * Onde se ficou num comic. Liga-se ao [fingerprint], não ao caminho.
 * [updatedAt] em milissegundos UTC e [deviceId] servem para a futura sincronização com Linux.
 */
data class ReadingProgress(
    val fingerprint: String,
    val page: Int,
    val total: Int,
    val finished: Boolean,
    val updatedAt: Long,
    val deviceId: String,
)
