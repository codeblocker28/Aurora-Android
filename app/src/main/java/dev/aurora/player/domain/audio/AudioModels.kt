package dev.aurora.player.domain.audio

enum class PlaybackEngine(val label: String) {
    ANDROID_STANDARD("Android Standard"), ANDROID_HI_RES("Hi-Res Requested"), DIRECT_USB("Direct USB")
}
enum class FidelityStatus(val label: String) {
    STANDARD("Standard"), HI_RES_REQUESTED("Hi-Res Requested"), HI_RES_ACTIVE("Hi-Res Active"),
    BIT_PERFECT_REQUESTED("Bit-Perfect Requested"), BIT_PERFECT_VERIFIED("Bit-Perfect Verified"),
    BIT_PERFECT_UNVERIFIED("Bit-Perfect Unverified"), UNSUPPORTED("Unsupported")
}
enum class ConnectionType { SPEAKER, WIRED, USB, BLUETOOTH, UNKNOWN }
data class OutputDevice(
    val id: Int, val name: String, val type: ConnectionType,
    val sampleRates: List<Int> = emptyList(), val encodings: List<String> = emptyList()
)
data class SourceFormat(
    val container: String = "Unknown", val codec: String = "Unknown", val sampleRateHz: Int? = null,
    val bitDepth: Int? = null, val channels: Int? = null, val bitrate: Int? = null, val durationMs: Long? = null, val averageFileBitrate: Long? = null
)
data class SignalPath(
    val source: SourceFormat = SourceFormat(), val decoder: String = "Android decoder (exact implementation unverified)",
    val decodedPcm: String = "Unknown", val output: OutputDevice? = null, val availableOutputs: List<OutputDevice> = emptyList(),
    val engine: PlaybackEngine = PlaybackEngine.ANDROID_STANDARD,
    val requestedSampleRateHz: Int? = null, val observedOutputSampleRateHz: Int? = null,
    val fidelity: FidelityStatus = FidelityStatus.STANDARD, val dspEnabled: Boolean = false,
    val bluetoothCodec: String? = null, val limitation: String? = null
)
