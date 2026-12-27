package app.comicshelf.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import kotlin.random.Random

class FingerprintTest {
    private fun of(bytes: ByteArray, maxRead: Int = Int.MAX_VALUE) =
        Fingerprint.compute(bytes.size.toLong()) { pos, buf ->
            val n = minOf(buf.size, maxRead, (bytes.size - pos).toInt())
            if (n <= 0) -1 else { bytes.copyInto(buf, 0, pos.toInt(), pos.toInt() + n); n }
        }

    private val big = Random(42).nextBytes(300_000)

    @Test fun sameContentSameFingerprintRegardlessOfReadChunks() {
        assertEquals(of(big), of(big.copyOf(), maxRead = 1000))
        assertEquals(64, of(big).length)
    }

    @Test fun middleIsIgnoredButEndsAndSizeCount() {
        val middle = big.copyOf().also { it[150_000] = (it[150_000] + 1).toByte() }
        assertEquals(of(big), of(middle))
        val start = big.copyOf().also { it[10] = (it[10] + 1).toByte() }
        assertNotEquals(of(big), of(start))
        val end = big.copyOf().also { it[big.size - 5] = (it[big.size - 5] + 1).toByte() }
        assertNotEquals(of(big), of(end))
        assertNotEquals(of(big), of(big.copyOf(big.size - 1)))
    }

    @Test fun smallFiles() {
        assertEquals(of(byteArrayOf(1, 2, 3)), of(byteArrayOf(1, 2, 3)))
        assertNotEquals(of(byteArrayOf(1, 2, 3)), of(byteArrayOf(1, 2, 4)))
        of(ByteArray(0))
    }
}
