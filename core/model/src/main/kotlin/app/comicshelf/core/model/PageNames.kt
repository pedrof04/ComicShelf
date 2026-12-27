package app.comicshelf.core.model

/** Regras para decidir que entradas de um arquivo são páginas e por que ordem aparecem. */
object PageNames {
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "avif", "heic", "heif", "jxl")

    /** Verdadeiro se a entrada é uma imagem visível (ignora `__MACOSX`, ficheiros ocultos e não-imagens). */
    fun isPage(path: String): Boolean {
        val parts = path.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return false
        if (parts.any { it == "__MACOSX" || it.startsWith(".") }) return false
        val name = parts.last()
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in imageExtensions
    }

    /** Ordenação natural: `2` antes de `10`, sem distinguir maiúsculas. */
    val naturalOrder: Comparator<String> = Comparator { a, b -> compareNatural(a, b) }

    fun compareNatural(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                val si = i
                val sj = j
                while (i < a.length && a[i].isDigit()) i++
                while (j < b.length && b[j].isDigit()) j++
                val na = a.substring(si, i).trimStart('0')
                val nb = b.substring(sj, j).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
                // Mesmo valor: menos zeros à esquerda primeiro, para uma ordem estável.
                val z = (i - si) - (j - sj)
                if (z != 0) return z
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }
}
