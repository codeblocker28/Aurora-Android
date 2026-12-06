package dev.aurora.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceFormatReaderTest {
    @Test fun averageBitrateRequiresKnownPositiveSizeAndDuration() {
        assertEquals(800000L, averageFileBitrate(1000000, 10000))
        assertNull(averageFileBitrate(-1, 10000))
        assertNull(averageFileBitrate(100, 0))
        assertNull(averageFileBitrate(Long.MAX_VALUE, 1))
    }
}
