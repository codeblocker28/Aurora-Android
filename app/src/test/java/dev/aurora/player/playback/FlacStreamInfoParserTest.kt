package dev.aurora.player.playback

import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlacStreamInfoParserTest {
    @Test fun `parses 24-bit 96kHz stereo streaminfo`() {
        val streamInfo = ByteArray(34)
        val packed = (96_000L shl 44) or (1L shl 41) or (23L shl 36)
        for (index in 0 until 8) streamInfo[17 - index] = (packed shr (index * 8)).toByte()
        val bytes = byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(), 0, 0, 0, 34) + streamInfo
        val result = FlacStreamInfoParser.parse(ByteArrayInputStream(bytes))
        assertEquals(96_000, result?.sampleRateHz)
        assertEquals(2, result?.channels)
        assertEquals(24, result?.bitDepth)
    }
    @Test fun `rejects a non-FLAC header`() {
        assertNull(FlacStreamInfoParser.parse(ByteArrayInputStream(byteArrayOf(0, 1, 2, 3))))
    }
}
