package app.comicshelf.feature.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.Size
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** Texturas já do tamanho do ecrã. */
sealed interface TexKey {
    /** Página ajustada (fit) a uma caixa w×h, com fundo escuro. */
    data class Page(val page: Int, val w: Int, val h: Int) : TexKey

    /** Verso de uma página sozinha: papel claro com a imagem esbatida. */
    data class Back(val page: Int, val w: Int, val h: Int, val alphaPct: Int) : TexKey

    /** Duas páginas lado a lado numa só textura (para virar o ecrã inteiro). */
    data class Pair(val left: Int?, val right: Int?, val w: Int, val h: Int) : TexKey
}

internal const val READER_BACKGROUND = 0xFF1B1A19.toInt()
internal const val PAPER = 0xFFF1ECE2.toInt()
private const val THUMB_W = 120
private const val THUMB_H = 180
private const val MAX_THUMBS = 80

/**
 * Descodifica páginas para texturas e guarda só as que estão perto da página atual.
 * Os mapas são estado do Compose: o desenho volta a correr quando uma textura fica pronta.
 */
class PageTextures(
    private val source: PageSource,
    private val scope: CoroutineScope,
    private val onError: (String, Throwable) -> Unit,
) {
    val ready = mutableStateMapOf<TexKey, Bitmap>()
    val failedPages = mutableStateMapOf<Int, Boolean>()
    val sizes = mutableStateMapOf<Int, Size>()
    val thumbs = mutableStateMapOf<Int, Bitmap>()
    private val thumbOrder = LinkedHashMap<Int, Unit>(16, 0.75f, true)
    private val jobs = HashMap<TexKey, Job>()
    private val thumbJobs = HashMap<Int, Job>()
    private val decodeLimit = Semaphore(2)

    /** Tamanho atual da área de leitura (atualizado ao desenhar). */
    var screenW = 1
    var screenH = 1

    fun get(key: TexKey): Bitmap? {
        ready[key]?.let { return it }
        request(key)
        return null
    }

    fun request(key: TexKey) {
        if (ready.containsKey(key) || jobs[key]?.isActive == true) return
        jobs[key] = scope.launch {
            val bitmap = try {
                decodeLimit.withPermit { build(key) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                onError("Falha a descodificar $key", e)
                keyPages(key).forEach { failedPages[it] = true }
                null
            }
            if (bitmap != null) ready[key] = bitmap
        }
    }

    /** Liberta tudo o que não esteja em [keep]. */
    fun retainOnly(keep: Set<TexKey>) {
        ready.keys.filter { it !in keep }.forEach { ready.remove(it) }
        jobs.entries.removeAll { (k, j) -> if (k !in keep) { j.cancel(); true } else !j.isActive }
    }

    suspend fun loadSize(page: Int) {
        source.size(page)?.let { sizes[page] = it }
    }

    /** Miniatura para a barra do leitor; só se guardam as [MAX_THUMBS] mais recentes. */
    fun requestThumb(page: Int) {
        if (thumbs.containsKey(page)) { thumbOrder[page] = Unit; return }
        if (thumbJobs[page]?.isActive == true) return
        thumbJobs[page] = scope.launch {
            val bitmap = runCatching { decodeLimit.withPermit { source.decodeFit(page, THUMB_W, THUMB_H) } }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull() ?: return@launch
            thumbs[page] = bitmap
            thumbOrder[page] = Unit
            while (thumbOrder.size > MAX_THUMBS) {
                val oldest = thumbOrder.keys.first()
                thumbOrder.remove(oldest)
                thumbs.remove(oldest)
            }
        }
    }

    private fun keyPages(key: TexKey): List<Int> = when (key) {
        is TexKey.Page -> listOf(key.page)
        is TexKey.Back -> listOf(key.page)
        is TexKey.Pair -> listOfNotNull(key.left, key.right)
    }

    private suspend fun build(key: TexKey): Bitmap = when (key) {
        is TexKey.Page -> {
            val image = source.decodeFit(key.page, key.w, key.h)
            compose(key.w, key.h, READER_BACKGROUND) { c -> drawFit(c, image, box(0, 0, key.w, key.h), null) }
        }
        is TexKey.Back -> {
            val image = source.decodeFit(key.page, key.w, key.h)
            val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (key.alphaPct * 255 / 100).coerceIn(0, 255) }
            compose(key.w, key.h, PAPER) { c -> drawFit(c, image, box(0, 0, key.w, key.h), p) }
        }
        is TexKey.Pair -> {
            val half = key.w / 2
            val left = key.left?.let { source.decodeFit(it, half, key.h) }
            val right = key.right?.let { source.decodeFit(it, half, key.h) }
            compose(key.w, key.h, READER_BACKGROUND) { c ->
                left?.let { drawFit(c, it, box(0, 0, half, key.h), null) }
                right?.let { drawFit(c, it, box(half, 0, key.w, key.h), null) }
            }
        }
    }

    private fun box(l: Int, t: Int, r: Int, b: Int) = RectF(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat())

    private suspend fun compose(w: Int, h: Int, background: Int, draw: (Canvas) -> Unit): Bitmap =
        withContext(Dispatchers.Default) {
            val bitmap = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(background)
            draw(canvas)
            bitmap
        }

    private fun drawFit(canvas: Canvas, image: Bitmap, box: RectF, paint: Paint?) {
        canvas.drawBitmap(image, null, fitRect(image.width, image.height, box), paint ?: Paint(Paint.FILTER_BITMAP_FLAG))
        image.recycle()
    }
}

/** Retângulo onde uma imagem iw×ih fica dentro de [box], centrada e sem deformar. */
internal fun fitRect(iw: Int, ih: Int, box: RectF): RectF {
    val s = min(box.width() / iw, box.height() / ih)
    val w = iw * s
    val h = ih * s
    val left = box.left + (box.width() - w) / 2f
    val top = box.top + (box.height() - h) / 2f
    return RectF(left, top, left + w, top + h)
}
