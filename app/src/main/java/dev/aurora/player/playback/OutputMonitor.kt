package dev.aurora.player.playback

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.OutputDevice
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/** Uses public route metadata only; it does not infer actual DAC clocks or Bluetooth codecs. */
class OutputMonitor(context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)

    fun outputs(): Flow<List<OutputDevice>> = callbackFlow {
        fun publish() {
            val mediaOutputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .filter { isMediaPlaybackDeviceType(it.type) }
                .map(::toOutput)
            trySend(mediaOutputs)
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) = publish()
            override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) = publish()
        }
        audioManager.registerAudioDeviceCallback(callback, null)
        publish()
        awaitClose { audioManager.unregisterAudioDeviceCallback(callback) }
    }.distinctUntilChanged()

    private fun toOutput(device: AudioDeviceInfo): OutputDevice = OutputDevice(
        id = device.id,
        name = device.productName?.toString()?.ifBlank { null } ?: device.typeName(),
        type = connectionTypeFor(device.type),
        sampleRates = device.sampleRates.toList(),
        encodings = device.encodings.map { it.encodingName() }
    )

    private fun AudioDeviceInfo.typeName() = "Unknown audio device (type $type)"
    private fun Int.encodingName() = when (this) {
        2 -> "PCM 16-bit"
        4 -> "PCM Float (32-bit)"
        21 -> "PCM 24-bit packed"
        22 -> "PCM 32-bit"
        else -> "Encoding $this"
    }

    internal companion object {
        private val MEDIA_PLAYBACK_TYPES = setOf(
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET
        )

        fun isMediaPlaybackDeviceType(type: Int): Boolean = type in MEDIA_PLAYBACK_TYPES

        fun connectionTypeFor(type: Int): ConnectionType = when (type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER -> ConnectionType.BLUETOOTH
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET -> ConnectionType.USB
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> ConnectionType.WIRED
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> ConnectionType.SPEAKER
            else -> ConnectionType.UNKNOWN
        }
    }
}
