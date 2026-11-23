package dev.aurora.player.domain.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SignalPathContractTest {
    @Test fun `bit-perfect is never the default status`() {
        assertEquals(FidelityStatus.STANDARD, SignalPath().fidelity)
        assertFalse(SignalPath().fidelity == FidelityStatus.BIT_PERFECT_VERIFIED)
    }
    @Test fun `source fields are absent rather than invented`() {
        val source = SourceFormat(container = "FLAC", codec = "FLAC")
        assertEquals(null, source.sampleRateHz)
        assertEquals(null, source.bitDepth)
    }
}
