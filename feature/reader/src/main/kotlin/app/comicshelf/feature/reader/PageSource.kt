package app.comicshelf.feature.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageDecoder
import android.graphics.Rect
import android.graphics.RectF
import android.util.Size
import app.comicshelf.core.archive.ComicArchive
import app.comicshelf.core.archive.PageRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** De onde vêm os píxeis das páginas: imagens num arquivo, ou PDF desenhado. */
interface PageSource {
    /** Tamanho original da página (píxeis; pontos no PDF), ou null se ilegível. */
    suspend fun size(index: Int): Size?

    /** A página inteira, reduzida para caber em [boxW]×[boxH]. */
    suspend fun decodeFit(index: Int, boxW: Int, boxH: Int): Bitmap

    /** Só uma [region] (em coordenadas de [size]) com mais detalhe, para o zoom. Null se não for possível. */
    suspend fun decodeRegion(index: Int, region: RectF, outW: Int, outH: Int): Bitmap?

    fun close()
}

fun pageSourceFor(archive: ComicArchive): PageSource =
    if (archive is PageRenderer) PdfPageSource(archive) else ImagePageSource(archive)

private class ImagePageSource(private val archive: ComicArchive) : PageSource {
    private val regionLock = Mutex()
    private var regionPage = -1
    private var regionDecoder: BitmapRegionDecoder? = null

    override suspend fun size(index: Int): Size? = withContext(Dispatchers.IO) {
        runCatching {
            archive.openPage(index).use { input ->
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, o)
                if (o.outWidth > 0 && o.outHeight > 0) Size(o.outWidth, o.outHeight) else null
            }
        }.getOrNull()
    }

    override suspend fun decodeFit(index: Int, boxW: Int, boxH: Int): Bitmap {
        val bytes = archive.openPage(index).use { it.readBytes() }
        return withContext(Dispatchers.Default) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
                val iw = info.size.width
                val ih = info.size.height
                // Nunca acima do necessário: uma página 3000x4600 teria ~55 MB.
                val s = min(1f, min(boxW.toFloat() / iw, boxH.toFloat() / ih))
                decoder.setTargetSize(max(1, (iw * s).roundToInt()), max(1, (ih * s).roundToInt()))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
    }

    override suspend fun decodeRegion(index: Int, region: RectF, outW: Int, outH: Int): Bitmap? = regionLock.withLock {
        withContext(Dispatchers.IO) {
            val decoder = if (regionPage == index) regionDecoder else {
                regionDecoder?.recycle()
                regionDecoder = runCatching { archive.openPage(index).use { BitmapRegionDecoder.newInstance(it) } }.getOrNull()
                regionPage = index
                regionDecoder
            } ?: return@withContext null
            val rect = Rect(
                region.left.toInt().coerceIn(0, decoder.width),
                region.top.toInt().coerceIn(0, decoder.height),
                region.right.roundToInt().coerceIn(0, decoder.width),
                region.bottom.roundToInt().coerceIn(0, decoder.height),
            )
            if (rect.isEmpty) return@withContext null
            var sample = 1
            while (rect.width() / (sample * 2) >= outW && rect.height() / (sample * 2) >= outH) sample *= 2
            runCatching {
                decoder.decodeRegion(rect, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }

    override fun close() {
        if (regionLock.tryLock()) {
            regionDecoder?.recycle()
            regionDecoder = null
            regionLock.unlock()
        }
    }
}

private class PdfPageSource(private val pdf: PageRenderer) : PageSource {
    override suspend fun size(index: Int): Size? =
        runCatching { pdf.pageSize(index).let { Size(it.first, it.second) } }.getOrNull()

    override suspend fun decodeFit(index: Int, boxW: Int, boxH: Int): Bitmap {
        val (pw, ph) = pdf.pageSize(index)
        val s = min(boxW.toFloat() / pw, boxH.toFloat() / ph)
        return pdf.render(index, max(1, (pw * s).roundToInt()), max(1, (ph * s).roundToInt()))
    }

    override suspend fun decodeRegion(index: Int, region: RectF, outW: Int, outH: Int): Bitmap? =
        runCatching { pdf.render(index, outW, outH, region) }.getOrNull()

    override fun close() = Unit
}
