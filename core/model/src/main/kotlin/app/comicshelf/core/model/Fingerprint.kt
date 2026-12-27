package app.comicshelf.core.model

import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Identifica um comic pelo conteúdo, não pelo caminho: SHA-256 de (tamanho + primeiros 64 KB + últimos 64 KB).
 * O mesmo ficheiro no tablet e na NAS dá o mesmo valor, e o progresso segue-o.
 */
object Fingerprint {
    const val CHUNK = 64 * 1024

    /** [readAt] lê a partir de uma posição para o buffer e devolve quantos bytes leu (<= 0 no fim). */
    fun compute(size: Long, readAt: (position: Long, buffer: ByteArray) -> Int): String {
        val head = readFully(0, minOf(CHUNK.toLong(), size).toInt(), readAt)
        val tailStart = maxOf(0L, size - CHUNK)
        val tail = readFully(tailStart, (size - tailStart).toInt(), readAt)
        return compute(size, head, tail)
    }

    fun compute(size: Long, head: ByteArray, tail: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(ByteBuffer.allocate(8).putLong(size).array())
        digest.update(head)
        digest.update(tail)
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readFully(position: Long, length: Int, readAt: (Long, ByteArray) -> Int): ByteArray {
        val out = ByteArray(length)
        var done = 0
        while (done < length) {
            val chunk = ByteArray(length - done)
            val n = readAt(position + done, chunk)
            if (n <= 0) break
            chunk.copyInto(out, done, 0, n)
            done += n
        }
        return if (done == length) out else out.copyOf(done)
    }
}
