package app.comicshelf.core.library

/** Números de comic: texto como "1", "0", "-1", "1.MU", "12.1", "5a". */
object IssueNumber {
    private val leading = Regex("""^(-?)(\d+)(.*)$""")

    /** Tira zeros à esquerda: "001" -> "1", "000" -> "0", "-01" -> "-1", "001.MU" -> "1.MU". */
    fun normalize(raw: String): String {
        val m = leading.matchEntire(raw.trim()) ?: return raw.trim()
        val (sign, digits, rest) = m.destructured
        return sign + (digits.trimStart('0').ifEmpty { "0" }) + rest
    }

    /** Valor para ordenar; null se o número não começa por algarismos. */
    fun sortValue(number: String): Double? {
        val m = Regex("""^-?\d+(\.\d+)?""").find(number) ?: return null
        return m.value.toDoubleOrNull()
    }

    /** Ordena por valor numérico e depois pelo texto ("1" < "1.MU" < "2"). */
    val comparator: Comparator<String?> = Comparator { a, b ->
        when {
            a == null && b == null -> 0
            a == null -> 1
            b == null -> -1
            else -> {
                val va = sortValue(a)
                val vb = sortValue(b)
                when {
                    va != null && vb != null && va != vb -> va.compareTo(vb)
                    va != null && vb == null -> -1
                    va == null && vb != null -> 1
                    else -> a.compareTo(b, ignoreCase = true)
                }
            }
        }
    }
}
