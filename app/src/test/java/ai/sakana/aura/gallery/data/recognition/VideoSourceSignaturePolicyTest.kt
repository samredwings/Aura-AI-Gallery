package ai.sakana.aura.gallery.data.recognition

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoSourceSignaturePolicyTest {
    @Test
    fun recognizes188ByteTransportStreamPackets() {
        assertTrue(VideoSourceSignaturePolicy.hasMpegTransportStreamSync(transportStream(188, 0)))
    }

    @Test
    fun recognizes192ByteM2tsPacketsWithFourBytePrefix() {
        assertTrue(VideoSourceSignaturePolicy.hasMpegTransportStreamSync(transportStream(192, 4)))
    }

    @Test
    fun recognizes204ByteTransportStreamPackets() {
        assertTrue(VideoSourceSignaturePolicy.hasMpegTransportStreamSync(transportStream(204, 0)))
    }

    @Test
    fun rejectsTypeScriptOrArbitraryDataWithoutPacketSync() {
        val sourceText = "export const video = 'not a transport stream';".toByteArray()
        assertFalse(VideoSourceSignaturePolicy.hasMpegTransportStreamSync(sourceText))
        assertFalse(VideoSourceSignaturePolicy.hasMpegTransportStreamSync(ByteArray(512)))
    }

    @Test
    fun validatesTransportStreamMimeAndExtensions() {
        assertTrue(VideoSourceSignaturePolicy.requiresMpegTransportStreamValidation("video/mp2t", "clip.ts"))
        assertTrue(VideoSourceSignaturePolicy.requiresMpegTransportStreamValidation("application/octet-stream", "clip.M2TS"))
        assertTrue(VideoSourceSignaturePolicy.requiresMpegTransportStreamValidation("text/plain", "source.d.ts"))
        assertFalse(VideoSourceSignaturePolicy.requiresMpegTransportStreamValidation("video/mp4", "clip.mp4"))
    }

    private fun transportStream(packetSize: Int, syncOffset: Int): ByteArray =
        ByteArray(packetSize * 3).also { bytes ->
            repeat(3) { packet ->
                bytes[syncOffset + packet * packetSize] = 0x47
            }
        }
}
