package app.comicshelf.core.archive

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import app.comicshelf.core.model.ArchiveFormat
import app.comicshelf.core.model.ComicInfo
import app.comicshelf.core.model.PageEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.InputStream

/** Comics que se desenham em vez de se descodificarem (PDF): devolvem um bitmap, não um stream. */
interface PageRenderer {
    /** Tamanho da página em unidades da fonte (pontos, no PDF). */
    suspend fun pageSize(index: Int): Pair<Int, Int>

    /** Desenha a [region] da página (inteira se null) num bitmap [outW]×[outH]. */
    suspend fun render(index: Int, outW: Int, outH: Int, region: RectF? = null): Bitmap
}

/** PDF com o `PdfRenderer` do Android. Só abre uma página de cada vez, daí o [Mutex]. */
class PdfComic private constructor(
    private val pfd: ParcelFileDescriptor,
    private val renderer: PdfRenderer,
) : ComicArchive, PageRenderer {

    private val lock = Mutex()
    private val sizes = arrayOfNulls<Pair<Int, Int>>(renderer.pageCount)
    @Volatile private var closed = false

    override val format = ArchiveFormat.PDF
    override val pages = List(renderer.pageCount) { PageEntry("page-${it + 1}", -1) }
    override val readyCount: StateFlow<Int> = MutableStateFlow(pages.size)

    override suspend fun openPage(index: Int): InputStream =
        throw ComicArchiveException(ComicArchiveException.Kind.UNSUPPORTED, "PDF desenha-se com render()")

    override suspend fun comicInfo(): ComicInfo? = null

    override suspend fun pageSize(index: Int): Pair<Int, Int> {
        sizes[index]?.let { return it }
        return withPage(index) { page -> (page.width to page.height).also { sizes[index] = it } }
    }

    override suspend fun render(index: Int, outW: Int, outH: Int, region: RectF?): Bitmap = withPage(index) { page ->
        val bitmap = Bitmap.createBitmap(outW.coerceAtLeast(1), outH.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val r = region ?: RectF(0f, 0f, page.width.toFloat(), page.height.toFloat())
        val m = Matrix().apply {
            postTranslate(-r.left, -r.top)
            postScale(outW / r.width(), outH / r.height())
        }
        page.render(bitmap, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        bitmap
    }

    private suspend fun <T> withPage(index: Int, block: (PdfRenderer.Page) -> T): T = lock.withLock {
        withContext(Dispatchers.IO) {
            if (closed) throw ComicArchiveException(ComicArchiveException.Kind.IO, "PDF fechado")
            try {
                renderer.openPage(index).use(block)
            } catch (e: ComicArchiveException) {
                throw e
            } catch (e: Exception) {
                throw ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Página $index do PDF ilegível", e)
            }
        }
    }

    override fun close() {
        // Espera que a página aberta termine: nunca fecha o renderer a meio de um render.
        CoroutineScope(Dispatchers.IO).launch { lock.withLock { doClose() } }
    }

    private fun doClose() {
        if (closed) return
        closed = true
        runCatching { renderer.close() }
        runCatching { pfd.close() }
    }

    companion object {
        fun open(pfd: ParcelFileDescriptor): PdfComic {
            val renderer = try {
                PdfRenderer(pfd)
            } catch (e: SecurityException) {
                throw ComicArchiveException(ComicArchiveException.Kind.ENCRYPTED, "PDF protegido por palavra-passe", e)
            }
            if (renderer.pageCount == 0) {
                renderer.close()
                throw ComicArchiveException(ComicArchiveException.Kind.NO_PAGES, "O PDF não tem páginas")
            }
            return PdfComic(pfd, renderer)
        }
    }
}
