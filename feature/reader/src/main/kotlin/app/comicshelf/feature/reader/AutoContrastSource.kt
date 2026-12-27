package app.comicshelf.feature.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.util.Size
import java.util.concurrent.ConcurrentHashMap

/** Aplica o contraste automático por cima de outra fonte de páginas. Não fecha a fonte original. */
internal class AutoContrastSource(private val inner: PageSource) : PageSource {
    /** Níveis por página (Optional para guardar também "não mexer"). */
    private val levels = ConcurrentHashMap<Int, Optional>()

    private class Optional(val value: Levels?)

    override suspend fun size(index: Int): Size? = inner.size(index)

    override suspend fun decodeFit(index: Int, boxW: Int, boxH: Int): Bitmap {
        val bitmap = inner.decodeFit(index, boxW, boxH)
        val l = levels.getOrPut(index) { Optional(measure(bitmap)) }.value ?: return bitmap
        return apply(bitmap, l)
    }

    override suspend fun decodeRegion(index: Int, region: RectF, outW: Int, outH: Int): Bitmap? {
        val l = levels[index]?.value ?: levels.getOrPut(index) {
            // Com zoom, mede-se a página inteira (pequena) para a região ter a mesma correção.
            val small = inner.decodeFit(index, 300, 450)
            Optional(measure(small)).also { small.recycle() }
        }.value
        val bitmap = inner.decodeRegion(index, region, outW, outH) ?: return null
        return if (l == null) bitmap else apply(bitmap, l)
    }

    override fun close() = Unit

    private fun measure(bitmap: Bitmap): Levels? {
        // Amostra reduzida: chega para o histograma e é rápida.
        val step = maxOf(1, maxOf(bitmap.width, bitmap.height) / 400)
        val w = bitmap.width / step
        val h = bitmap.height / step
        if (w == 0 || h == 0) return null
        val sample = if (step == 1) bitmap else Bitmap.createScaledBitmap(bitmap, w, h, false)
        val pixels = IntArray(sample.width * sample.height)
        sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
        if (sample !== bitmap) sample.recycle()
        return Levels.fromHistogram(Levels.histogram(pixels))
    }

    private fun apply(bitmap: Bitmap, l: Levels): Bitmap {
        val out = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(l.matrix())) }
        Canvas(out).drawBitmap(bitmap, 0f, 0f, paint)
        bitmap.recycle()
        return out
    }
}
