package ai.sakana.aura.gallery.data.deduplication

import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertThrows
import org.junit.Test

class Sha256HasherTest {
    @Test
    fun zeroProgressStreamFailsInsteadOfReturningPartialHash() {
        val stream = object : InputStream() {
            override fun read(): Int = 0
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int = 0
        }

        assertThrows(IOException::class.java) { Sha256Hasher.hash(stream) }
    }
}
