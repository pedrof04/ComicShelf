package app.comicshelf.feature.reader

/**
 * O que aparece no ecrã de uma vez.
 * - [full]: uma página sozinha a ocupar o ecrã (modo uma página, ou página dupla já digitalizada).
 * - [left]/[right]: duas páginas lado a lado; uma delas pode faltar (capa sozinha, página órfã).
 */
data class Spread(val left: Int? = null, val right: Int? = null, val full: Int? = null) {
    val pages: List<Int> get() = listOfNotNull(full, left, right)
    val isPair: Boolean get() = full == null
    operator fun contains(page: Int) = page == full || page == left || page == right
}

object Spreads {
    /**
     * @param aspects largura/altura de cada página; `null` se ainda não se sabe (assume-se vertical).
     * @param twoUp duas páginas (tablet na horizontal).
     */
    fun build(aspects: List<Float?>, twoUp: Boolean): List<Spread> {
        if (!twoUp) return aspects.indices.map { Spread(full = it) }
        fun isWide(i: Int) = (aspects[i] ?: 0f) > 1f

        val result = mutableListOf<Spread>()
        var i = 0
        while (i < aspects.size) {
            when {
                isWide(i) -> { result += Spread(full = i); i++ }
                // A capa fica sozinha, do lado direito, como num livro.
                i == 0 -> { result += Spread(right = 0); i++ }
                i + 1 < aspects.size && !isWide(i + 1) -> { result += Spread(left = i, right = i + 1); i += 2 }
                // Seguida de uma página dupla, ou a última: fica sozinha à esquerda.
                else -> { result += Spread(left = i); i++ }
            }
        }
        return result
    }

    fun indexOfPage(spreads: List<Spread>, page: Int): Int =
        spreads.indexOfFirst { page in it }.coerceAtLeast(0)
}
