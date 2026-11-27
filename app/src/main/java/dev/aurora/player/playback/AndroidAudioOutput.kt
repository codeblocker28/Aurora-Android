package dev.aurora.player.playback

import dev.aurora.player.domain.audio.AudioCapabilities
import dev.aurora.player.domain.audio.AudioOutput
import dev.aurora.player.domain.audio.OutputDevice

/** Public AudioDeviceInfo data describes a connected device, not the active mixer configuration. */
class AndroidAudioOutput(private val device: OutputDevice?) : AudioOutput {
    override val name: String = "Android routed output"
    override fun capabilities() = AudioCapabilities(
        supportedSampleRates = device?.sampleRates ?: emptyList(),
        supportedEncodings = device?.encodings ?: emptyList(),
        canRequestSourceRate = !device?.sampleRates.isNullOrEmpty(),
        limitations = listOf("Device capabilities do not confirm the active media route or final hardware format.")
    )
}
