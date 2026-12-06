package dev.aurora.player.playback

import android.media.AudioDeviceInfo
import dev.aurora.player.domain.audio.ConnectionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputMonitorTest {

    @Test
    fun keepsMediaPlaybackEndpoints() {
        assertTrue(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertTrue(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertTrue(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertTrue(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_BLE_SPEAKER))
        assertTrue(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertTrue(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertTrue(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_USB_DEVICE))
        assertTrue(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_USB_HEADSET))
    }

    @Test
    fun excludesVoiceTelephonyAndUnknownEndpoints() {
        assertFalse(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertFalse(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE))
        assertFalse(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_TELEPHONY))
        assertFalse(OutputMonitor.isMediaPlaybackDeviceType(AudioDeviceInfo.TYPE_UNKNOWN))
    }

    @Test
    fun mapsConnectionTypesTruthfully() {
        assertEquals(ConnectionType.SPEAKER, OutputMonitor.connectionTypeFor(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertEquals(ConnectionType.BLUETOOTH, OutputMonitor.connectionTypeFor(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertEquals(ConnectionType.USB, OutputMonitor.connectionTypeFor(AudioDeviceInfo.TYPE_USB_DEVICE))
        assertEquals(ConnectionType.WIRED, OutputMonitor.connectionTypeFor(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
    }
}
