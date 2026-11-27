package dev.aurora.player.domain.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioProfilePolicyTest {
    private val source = SourceFormat(sampleRateHz = 96_000, bitDepth = 24, channels = 2)

    @Test fun `hi-res only requests source rate advertised by output`() {
        val output = OutputDevice(1, "DAC", ConnectionType.USB, listOf(48_000, 96_000), listOf("PCM 24-bit packed"))
        assertEquals(96_000, AudioProfilePolicy.requestedFormat(PlaybackProfile.EXPERIMENTAL_HI_RES, source, output).sampleRateHz)
    }

    @Test fun `hi-res does not fabricate unsupported source rate`() {
        val output = OutputDevice(1, "DAC", ConnectionType.USB, listOf(48_000), listOf("PCM 16-bit"))
        val request = AudioProfilePolicy.requestedFormat(PlaybackProfile.EXPERIMENTAL_HI_RES, source, output)
        assertNull(request.sampleRateHz)
        assertNull(request.bitDepth)
    }
}
