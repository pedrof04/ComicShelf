package app.comicshelf.core.archive

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import app.comicshelf.core.model.ArchiveFormat
import app.comicshelf.core.model.ComicInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.channels.SeekableByteChannel
import kotlin.math.roundToInt

/** O que a indexação precisa de um comic. */
class Inspection(val format: ArchiveFormat, val pageCount: Int, val comicInfo: ComicInfo?, val cover: Bitmap)

/** Leitura rápida para indexar: nunca extrai o arquivo inteiro. Só lê; nunca altera o ficheiro. */
object ComicInspector {

    suspend fun inspect(context: Context, uri: Uri, coverWidth: Int): Inspection = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw ComicArchiveException(ComicArchiveException.Kind.IO, "openFileDescriptor devolveu null")
        try {
            when (val format = ComicArchives.detect(pfd)) {
                ArchiveFormat.ZIP -> CbzArchive.open(pfd).use { a ->
                    val bytes = a.openPage(0).use { it.readBytes() }
                    Inspection(format, a.pages.size, a.comicInfo(), decodeCover(bytes, coverWidth))
                }
                ArchiveFormat.RAR4, ArchiveFormat.RAR5, ArchiveFormat.SEVEN_ZIP, ArchiveFormat.TAR -> pfd.use {
                    val tmp = File(context.cacheDir, "inspect").apply { deleteRecursively(); mkdirs() }
                    try {
                        val (count, coverFile, infoFile) = LibArchiveComic.inspect(it, tmp)
                        val info = infoFile?.let { f -> runCatching { FileInputStream(f).use(ComicInfoParser::parse) }.getOrNull() }
                        Inspection(format, count, info, decodeCover(coverFile.readBytes(), coverWidth))
                    } finally {
                        tmp.deleteRecursively()
                    }
                }
                ArchiveFormat.PDF -> PdfComic.open(pfd).use { pdf ->
                    val (pw, ph) = pdf.pageSize(0)
                    val cover = pdf.render(0, coverWidth, (coverWidth * ph.toFloat() / pw).roundToInt().coerceAtLeast(1))
                    Inspection(format, pdf.pages.size, null, cover)
                }
                ArchiveFormat.UNKNOWN -> throw ComicArchiveException(ComicArchiveException.Kind.UNSUPPORTED, "Não é um comic")
            }
        } catch (e: ComicArchiveException) {
            runCatching { pfd.close() }
            throw e
        } catch (e: Exception) {
            runCatching { pfd.close() }
            throw ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Arquivo danificado ou ilegível", e)
        }
    }

    /**
     * Inspeção a partir de um canal (ficheiro na NAS), sem o transferir inteiro.
     * Devolve null para PDF: o `PdfRenderer` precisa do ficheiro local, e quem chama deve transferi-lo.
     */
    suspend fun inspect(channel: SeekableByteChannel, tmpDir: File, coverWidth: Int): Inspection? = withContext(Dispatchers.IO) {
        try {
            when (val format = ComicArchives.detect(channel)) {
                ArchiveFormat.ZIP -> CbzArchive.open(channel).use { a ->
                    val bytes = a.openPage(0).use { it.readBytes() }
                    Inspection(format, a.pages.size, a.comicInfo(), decodeCover(bytes, coverWidth))
                }
                ArchiveFormat.RAR4, ArchiveFormat.RAR5, ArchiveFormat.SEVEN_ZIP, ArchiveFormat.TAR -> {
                    tmpDir.deleteRecursively()
                    try {
                        val (count, coverFile, infoFile) = LibArchiveComic.inspect(channel, tmpDir)
                        val info = infoFile?.let { f -> runCatching { FileInputStream(f).use(ComicInfoParser::parse) }.getOrNull() }
                        Inspection(format, count, info, decodeCover(coverFile.readBytes(), coverWidth))
                    } finally {
                        tmpDir.deleteRecursively()
                    }
                }
                ArchiveFormat.PDF -> null
                ArchiveFormat.UNKNOWN -> throw ComicArchiveException(ComicArchiveException.Kind.UNSUPPORTED, "Não é um comic")
            }
        } catch (e: ComicArchiveException) {
            throw e
        } catch (e: Exception) {
            throw ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Arquivo danificado ou ilegível", e)
        }
    }

    /** Capa com a largura pedida, descodificada já reduzida. */
    private fun decodeCover(bytes: ByteArray, width: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) throw ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Capa ilegível")
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: throw ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Capa ilegível")
        if (decoded.width <= width) return decoded
        val scaled = Bitmap.createScaledBitmap(decoded, width, (decoded.height * width.toFloat() / decoded.width).roundToInt(), true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }
}
