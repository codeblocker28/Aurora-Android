package dev.aurora.player.playback

import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.FidelityStatus
import dev.aurora.player.domain.audio.OutputDevice
import dev.aurora.player.domain.audio.PlaybackEngine
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.domain.audio.SourceFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

class SignalPathRepository(private val monitor: OutputMonitor) {
    private val source = MutableStateFlow(SourceFormat())
    fun setSource(value: SourceFormat) { source.value = value }
    fun observe(): Flow<SignalPath> = combine(monitor.outputs(), source) { outputs, source ->
        val output = outputs.preferredOutput()
        val isBluetooth = output?.type == ConnectionType.BLUETOOTH
        SignalPath(
            source = source,
            output = output,
            availableOutputs = outputs,
            engine = PlaybackEngine.ANDROID_STANDARD,
            // GET_DEVICES_OUTPUTS tells us what is connected, not the media route actually in use.
            fidelity = FidelityStatus.STANDARD,
            bluetoothCodec = if (isBluetooth) "Unavailable" else null,
            limitation = when (output?.type) {
                ConnectionType.BLUETOOTH -> "Connected Bluetooth route. Active media route and negotiated codec are not verified by this query."
                ConnectionType.USB -> "Connected USB audio route. Direct USB transport is not implemented or hardware-validated."
                else -> null
            }
        )
    }
    fun forMedia(source: SourceFormat, requested: PlaybackEngine, output: OutputDevice?): SignalPath {
        val nativeRateListed = source.sampleRateHz != null && output?.sampleRates?.contains(source.sampleRateHz) == true
        val directUsb = requested == PlaybackEngine.DIRECT_USB
        return SignalPath(source = source, output = output, engine = if (directUsb) PlaybackEngine.ANDROID_STANDARD else requested,
            requestedSampleRateHz = if (requested == PlaybackEngine.ANDROID_HI_RES) source.sampleRateHz else null,
            fidelity = when { directUsb -> FidelityStatus.UNSUPPORTED; requested == PlaybackEngine.ANDROID_HI_RES && nativeRateListed -> FidelityStatus.HI_RES_REQUESTED; requested == PlaybackEngine.ANDROID_HI_RES -> FidelityStatus.BIT_PERFECT_UNVERIFIED; else -> FidelityStatus.STANDARD },
            limitation = if (directUsb) "Direct USB is unavailable: Android public USB Host APIs do not provide a validated portable isochronous UAC output path in Aurora." else null)
    }
    private fun List<OutputDevice>.preferredOutput(): OutputDevice? = firstOrNull { it.type == ConnectionType.USB }
        ?: firstOrNull { it.type == ConnectionType.BLUETOOTH }
        ?: firstOrNull { it.type == ConnectionType.WIRED }
        ?: firstOrNull { it.type == ConnectionType.SPEAKER }
        ?: firstOrNull()
}
