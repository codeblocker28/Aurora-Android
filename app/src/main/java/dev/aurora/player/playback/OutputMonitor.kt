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
        fun publish() { trySend(audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map(::toOutput)) }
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
        type = when (device.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> ConnectionType.BLUETOOTH
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> ConnectionType.USB
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG -> ConnectionType.WIRED
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> ConnectionType.SPEAKER
            else -> ConnectionType.UNKNOWN
        },
        sampleRates = device.sampleRates.toList(), encodings = device.encodings.map { it.encodingName() }
    )
    private fun AudioDeviceInfo.typeName() = "Unknown audio device (type $type)"
    private fun Int.encodingName() = when (this) { 2 -> "PCM 16-bit"; 4 -> "PCM Float (32-bit)"; 21 -> "PCM 24-bit packed"; 22 -> "PCM 32-bit"; else -> "Encoding $this" }
}
