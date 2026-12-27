package app.comicshelf.feature.reader

import kotlin.math.min

/**
 * Contraste automático: estica os níveis de uma página entre o preto e o branco reais da digitalização.
 * Só corrige digitalizações desbotadas (preto acinzentado, branco amarelado); não mexe em páginas
 * escuras ou claras de propósito, nem em páginas quase lisas.
 */
internal data class Levels(val low: Int, val high: Int) {
    val scale: Float get() = 255f / (high - low)

    /** Matriz 4×5 para `ColorMatrix`: c' = (c − low) × scale, em cada canal. */
    fun matrix(): FloatArray {
        val s = scale
        val t = -low * s
        return floatArrayOf(
            s, 0f, 0f, 0f, t,
            0f, s, 0f, 0f, t,
            0f, 0f, s, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )
    }

    companion object {
        private const val CLIP = 0.005
        /** Não escurece pretos acima disto nem clareia brancos abaixo disto (arte escura/clara de propósito). */
        private const val MAX_LOW = 70
        private const val MIN_HIGH = 185
        private const val MAX_SCALE = 1.8f

        /** null = deixar a página como está. [histogram] tem 256 contagens de luminância. */
        fun fromHistogram(histogram: IntArray): Levels? {
            val total = histogram.sum()
            if (total == 0) return null
            val clip = (total * CLIP).toLong()
            var acc = 0L
            var low = 0
            while (low < 255 && acc + histogram[low] <= clip) { acc += histogram[low]; low++ }
            acc = 0L
            var high = 255
            while (high > 0 && acc + histogram[high] <= clip) { acc += histogram[high]; high-- }
            if (high - low < 40) return null // página quase lisa
            low = min(low, MAX_LOW)
            high = maxOf(high, MIN_HIGH)
            // Limita a força da correção.
            if (255f / (high - low) > MAX_SCALE) {
                val mid = (low + high) / 2f
                val half = 255f / MAX_SCALE / 2f
                low = (mid - half).toInt().coerceAtLeast(0)
                high = (mid + half).toInt().coerceAtMost(255)
            }
            if (low <= 3 && high >= 252) return null // já usa a gama toda
            return Levels(low, high)
        }

        /** Histograma de luminância de pixéis ARGB. */
        fun histogram(pixels: IntArray): IntArray {
            val h = IntArray(256)
            for (p in pixels) {
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                h[(r * 299 + g * 587 + b * 114) / 1000]++
            }
            return h
        }
    }
}
