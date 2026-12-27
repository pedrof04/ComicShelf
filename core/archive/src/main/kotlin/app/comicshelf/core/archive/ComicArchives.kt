package app.comicshelf.core.archive

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import app.comicshelf.core.model.ArchiveFormat
import app.comicshelf.core.model.Fingerprint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest

object ComicArchives {

    /** Abre um comic a partir de um Uri do SAF. O formato vem dos primeiros bytes, nunca da extensão. */
    suspend fun open(context: Context, uri: Uri): ComicArchive = withContext(Dispatchers.IO) {
        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (e: Exception) {
            throw ComicArchiveException(ComicArchiveException.Kind.IO, "Não foi possível abrir o ficheiro", e)
        } ?: throw ComicArchiveException(ComicArchiveException.Kind.IO, "openFileDescriptor devolveu null")

        try {
            val format = detect(pfd)
            when (format) {
                ArchiveFormat.ZIP -> CbzArchive.open(pfd)
                ArchiveFormat.RAR4, ArchiveFormat.RAR5, ArchiveFormat.SEVEN_ZIP, ArchiveFormat.TAR ->
                    openExtracted(context, uri, pfd, format)
                ArchiveFormat.PDF -> PdfComic.open(pfd)
                ArchiveFormat.UNKNOWN -> throw ComicArchiveException(
                    ComicArchiveException.Kind.UNSUPPORTED, "Formato não suportado: $format",
                )
            }
        } catch (e: Throwable) {
            runCatching { pfd.close() }
            throw if (e is ComicArchiveException) e else
                ComicArchiveException(ComicArchiveException.Kind.CORRUPT, "Arquivo danificado ou ilegível", e)
        }
    }

    /** Fingerprint do conteúdo (ver [Fingerprint]); lê só o início e o fim do ficheiro. */
    suspend fun fingerprint(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r")
            ?: throw ComicArchiveException(ComicArchiveException.Kind.IO, "openFileDescriptor devolveu null")
        pfd.use {
            val channel = FileInputStream(it.fileDescriptor).channel
            Fingerprint.compute(channel.size()) { position, buffer -> channel.read(ByteBuffer.wrap(buffer), position) }
        }
    }

    /** Fingerprint a partir de um canal (ficheiro na NAS): lê só 64 KB do início e do fim. */
    fun fingerprint(channel: SeekableByteChannel): String =
        Fingerprint.compute(channel.size()) { position, buffer ->
            channel.position(position)
            channel.read(ByteBuffer.wrap(buffer))
        }

    fun detect(channel: SeekableByteChannel): ArchiveFormat {
        val buf = ByteBuffer.allocate(ArchiveFormat.HEADER_SIZE)
        channel.position(0)
        while (buf.hasRemaining()) {
            if (channel.read(buf) <= 0) break
        }
        channel.position(0)
        return ArchiveFormat.detect(buf.array().copyOf(buf.position()))
    }

    fun detect(pfd: ParcelFileDescriptor): ArchiveFormat {
        val channel = FileInputStream(pfd.fileDescriptor).channel
        val buf = ByteBuffer.allocate(ArchiveFormat.HEADER_SIZE)
        try {
            var pos = 0L
            while (buf.hasRemaining()) {
                val n = channel.read(buf, pos)
                if (n <= 0) break
                pos += n
            }
        } catch (e: IOException) {
            throw ComicArchiveException(ComicArchiveException.Kind.IO, "Erro a ler o cabeçalho", e)
        }
        return ArchiveFormat.detect(buf.array().copyOf(buf.position()))
    }

    /** CBR/CB7/CBT: as páginas são extraídas para a [PageCache], cujo limite se volta a aplicar no fim e ao fechar. */
    private fun openExtracted(context: Context, uri: Uri, pfd: ParcelFileDescriptor, format: ArchiveFormat): ComicArchive {
        val app = context.applicationContext
        val key = MessageDigest.getInstance("SHA-256")
            .digest("$uri|${pfd.statSize}".toByteArray())
            .joinToString("") { "%02x".format(it) }
            .take(24)
        val dir = PageCache.acquire(app, key)
        return try {
            LibArchiveComic.open(
                pfd, format, dir,
                onExtracted = { PageCache.trim(app) },
                onClosed = { PageCache.release(app, key) },
            )
        } catch (e: Throwable) {
            PageCache.release(app, key)
            throw e
        }
    }
}
