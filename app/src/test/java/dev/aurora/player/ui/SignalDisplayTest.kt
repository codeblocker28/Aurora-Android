package dev.aurora.player.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Assert.assertNull
import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.OutputDevice
import dev.aurora.player.nativeaudio.UsbMixerConfiguration
import dev.aurora.player.nativeaudio.formatSampleRate

class SignalDisplayTest {
    @Test fun decoderLabelsFollowObservedEngineOnly() {
        assertEquals("Native libFLAC", signalDecoderLabel("Native libFLAC + AudioTrack"))
        assertEquals("Android decoder (implementation unverified)", signalDecoderLabel("Media3 ExoPlayer"))
        assertEquals("Unknown", signalDecoderLabel("Switching engine"))
    }
    @Test fun observedRouteRequiresCurrentNativeEndpoint() {
        val first = OutputDevice(1, "DAC", ConnectionType.USB)
        val second = OutputDevice(2, "DAC", ConnectionType.USB)
        val devices = listOf(first, second)
        assertEquals(second, observedNativeRoute(true, "Ready", 2, devices))
        assertNull(observedNativeRoute(true, "Ready", 3, devices))
        assertNull(observedNativeRoute(false, "Ready", 2, devices))
        assertNull(observedNativeRoute(true, "Switching engine", 2, devices))
        assertNull(observedNativeRoute(true, "Ready", null, devices))
        assertEquals("USB", outputBadgeLabel(second))
        assertEquals("Output", outputBadgeLabel(null))
    }
    @Test fun mixerGroupsPreserveEveryAdvertisedMaskAndFormatRatesClearly() {
        val input = listOf(
            UsbMixerConfiguration(96000, 21, 12, 2, 0),
            UsbMixerConfiguration(44100, 2, 12, 2, 0),
            UsbMixerConfiguration(96000, 21, 0, 2, 0, channelIndexMask = 3),
            UsbMixerConfiguration(44100, 21, 12, 2, 0)
        )
        val groups = groupMixerConfigurations(input)
        assertEquals(listOf(2 to 44100, 21 to 44100, 21 to 96000), groups.map { it.first })
        assertEquals(listOf(12, 0), groups.last().second.map { it.channelMask })
        assertEquals(listOf(0, 3), groups.last().second.map { it.channelIndexMask })
        assertEquals(true, groups.last().second.last().describe().contains("index mask 0x3"))
        assertEquals("44.1 kHz", formatSampleRate(44100))
        assertEquals("96 kHz", formatSampleRate(96000))
        assertEquals("11.025 kHz", formatSampleRate(11025))
        assertEquals("Unknown", formatSampleRate(0))
        assertEquals(true, groups.last().second.first().describe().contains("96000 Hz"))
    }

}
