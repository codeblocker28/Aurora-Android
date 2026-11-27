package dev.aurora.player.nativeaudio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.util.Log
import androidx.annotation.RequiresApi
import dev.aurora.player.BuildConfig
import java.io.IOException

// Disabled in all builds until device cleanup behavior is reliable.
internal const val USB_MIXER_PLAYBACK_AVAILABLE = false

internal class UsbMixerPreference(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("playback_settings", Context.MODE_PRIVATE)
    init { if (!USB_MIXER_PLAYBACK_AVAILABLE && prefs.getBoolean(KEY, false)) prefs.edit().remove(KEY).apply() }
    var enabled: Boolean
        get() = USB_MIXER_PLAYBACK_AVAILABLE && BuildConfig.DEBUG && prefs.getBoolean(KEY, false)
        set(value) { prefs.edit().putBoolean(KEY, USB_MIXER_PLAYBACK_AVAILABLE && BuildConfig.DEBUG && value).apply() }
    companion object { const val KEY = "experimental_usb_mixer" }
}

enum class UsbMixerPhase {
    DISABLED, TEMPORARILY_UNAVAILABLE, ANDROID_UNSUPPORTED, NO_USB_ROUTE, AMBIGUOUS_ROUTE, NO_SUPPORTED_ATTRIBUTES,
    NO_EXACT_MATCH, ALTERNATE_CONTAINER_AVAILABLE, ROUTE_CHANGED_REOPEN_REQUIRED, EXISTING_PREFERENCE, REQUEST_ATTEMPTED,
    REQUEST_REJECTED, REQUEST_ACCEPTED, PREFERENCE_CONFIRMED, CLEARED_ROUTE_CHANGE,
    CLEARED_OUTPUT_RELEASE, DISCONNECTED_CLEANUP_UNCONFIRMED, CLEANUP_FAILED, API_ERROR
}
val UsbMixerPhase.label: String get() = when (this) {
    UsbMixerPhase.DISABLED -> "Disabled by user"
    UsbMixerPhase.TEMPORARILY_UNAVAILABLE -> "Temporarily unavailable due to device compatibility"
    UsbMixerPhase.ANDROID_UNSUPPORTED -> "Android version unsupported"
    UsbMixerPhase.NO_USB_ROUTE -> "No eligible USB route"
    UsbMixerPhase.AMBIGUOUS_ROUTE -> "Ambiguous anticipated route"
    UsbMixerPhase.NO_SUPPORTED_ATTRIBUTES -> "No supported mixer attributes"
    UsbMixerPhase.NO_EXACT_MATCH -> "No exact source-format match"
    UsbMixerPhase.ALTERNATE_CONTAINER_AVAILABLE -> "Compatible alternate PCM container available"
    UsbMixerPhase.ROUTE_CHANGED_REOPEN_REQUIRED -> "Route changed; preference applies on next track"
    UsbMixerPhase.EXISTING_PREFERENCE -> "Existing preference preserved"
    UsbMixerPhase.REQUEST_ATTEMPTED -> "Request attempted"
    UsbMixerPhase.REQUEST_REJECTED -> "Request rejected"
    UsbMixerPhase.REQUEST_ACCEPTED -> "Request accepted"
    UsbMixerPhase.PREFERENCE_CONFIRMED -> "Accepted preference confirmed"
    UsbMixerPhase.CLEARED_ROUTE_CHANGE -> "Preference cleared after route change"
    UsbMixerPhase.CLEARED_OUTPUT_RELEASE -> "Preference cleared after output release"
    UsbMixerPhase.DISCONNECTED_CLEANUP_UNCONFIRMED -> "USB disconnected; cleanup unconfirmed"
    UsbMixerPhase.CLEANUP_FAILED -> "Cleanup failed"
    UsbMixerPhase.API_ERROR -> "Unexpected API error"
}
data class UsbMixerConfiguration(val sampleRate: Int, val encoding: Int, val channelMask: Int, val channels: Int, val behavior: Int, val channelIndexMask: Int = 0) {
    val bitPerfect: Boolean get() = behavior == 1
    fun encodingLabel(): String = when (encoding) { AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"; AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit packed"; AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit integer"; AudioFormat.ENCODING_PCM_FLOAT -> "PCM float"; else -> "Encoding $encoding" }
    fun describe(): String {
        val encodingLabel = encodingLabel()
        val behaviorLabel = when (behavior) { 1 -> "Bit-perfect advertised"; 0 -> "Default mixer"; else -> "Behavior $behavior" }
        return "${formatSampleRate(sampleRate)} ($sampleRate Hz) · $encodingLabel · $channels ch · mask 0x${channelMask.toString(16)} · index mask 0x${channelIndexMask.toString(16)} · $behaviorLabel (encoding $encoding, behavior $behavior)"
    }
}
fun formatSampleRate(rate: Int): String {
    if (rate <= 0) return "Unknown"
    val whole = rate / 1000
    val fraction = (rate % 1000).toString().padStart(3, '0').trimEnd('0')
    return if (fraction.isEmpty()) "$whole kHz" else "$whole.$fraction kHz"
}

data class UsbMixerReport(val phase: UsbMixerPhase, val configurations: List<UsbMixerConfiguration> = emptyList(), val selected: UsbMixerConfiguration? = null, val detail: String? = null, val requestAttempted: Boolean = false, val requestAccepted: Boolean = false, val unresolvedCleanupError: String? = null)
internal data class MixerRoute<T>(val device: T?, val unavailable: UsbMixerPhase = UsbMixerPhase.NO_USB_ROUTE)

internal enum class MixerReadback { MATCH, DIFFERENT, NULL_OR_ERROR, UNAVAILABLE }

internal interface MixerBackend<T> {
    fun selectedUsb(): T?
    fun route(): MixerRoute<T> = MixerRoute(selectedUsb())
    /** Null means the backend cannot report capabilities; an empty list means none advertised. */
    fun configurations(device: T): List<UsbMixerConfiguration>? = null
    fun supports(device: T, format: PcmFormat): Boolean
    fun hasExistingPreference(device: T): Boolean
    fun apply(device: T, format: PcmFormat): Boolean
    fun clear(device: T): Boolean
    fun readback(device: T, owned: UsbMixerConfiguration?): MixerReadback = MixerReadback.UNAVAILABLE
    /** Null means that endpoint availability could not be established. */
    fun isConnected(device: T): Boolean? = null
}
internal class MixerLease<T>(private val backend: MixerBackend<T>, val device: T, private val report: (UsbMixerReport) -> Unit = {}, private val details: UsbMixerReport = UsbMixerReport(UsbMixerPhase.REQUEST_ACCEPTED)) : AutoCloseable {
    val generation: Long = nextGeneration.incrementAndGet()
    companion object { private val nextGeneration = java.util.concurrent.atomic.AtomicLong() }
    private var closed = false
    private var unresolved = false
    private var exceptionFailure = false
    private var previousCleanupError: String? = null
    @Synchronized fun isActive() = !closed
    @Synchronized fun needsReconciliation() = !closed && unresolved
    @Synchronized fun clearForRouteChange() = clear(UsbMixerPhase.CLEARED_ROUTE_CHANGE, true)
    @Synchronized override fun close() = clear(UsbMixerPhase.CLEARED_OUTPUT_RELEASE, unresolved)
    private fun clear(success: UsbMixerPhase, hidePreviousRoute: Boolean) {
        if (closed) return
        val before = runCatching { backend.readback(device, details.selected) }
        // A different visible preference is not ours to mutate, even if the endpoint matches.
        val clearResult = if (before.getOrNull() == MixerReadback.DIFFERENT)
            Result.failure(IllegalStateException("Different mixer preference is present"))
        else runCatching { backend.clear(device) }
        val clearError = clearResult.exceptionOrNull()
        val after = runCatching { backend.readback(device, details.selected) }
        val endpoint = (device as? AudioDeviceInfo)?.id ?: device
        val diagnostic = "lease=$generation endpoint=$endpoint clear=${clearResult.fold({ it.toString() }, { "exception:${it.javaClass.simpleName}" })} readbackBefore=${before.fold({ it.name }, { "exception:${it.javaClass.simpleName}" })} readbackAfter=${after.fold({ it.name }, { "exception:${it.javaClass.simpleName}" })}"
        runCatching { Log.i("AURORA_AUDIO", "USB mixer cleanup $diagnostic") }
        if (clearError != null) {
            exceptionFailure = true
            previousCleanupError = "Preference cleanup raised ${clearError.javaClass.simpleName}."
            Log.w("AURORA_AUDIO", "USB mixer preference cleanup failed", clearError)
        }
        closed = clearResult.getOrDefault(false) && after.getOrNull() != MixerReadback.MATCH
        unresolved = !closed
        val connected = if (closed) null else runCatching { backend.isConnected(device) }.getOrNull()
        if (!closed && clearError == null && connected != false) previousCleanupError =
            if (connected == true) "A previous cleanup attempt failed while the endpoint appeared connected." else "A previous cleanup attempt failed while endpoint availability was unknown."
        val phase = when {
            closed -> success
            connected == false && !exceptionFailure -> UsbMixerPhase.DISCONNECTED_CLEANUP_UNCONFIRMED
            else -> UsbMixerPhase.CLEANUP_FAILED
        }
        val reason = when (phase) {
            UsbMixerPhase.DISCONNECTED_CLEANUP_UNCONFIRMED -> "The original USB endpoint is absent; preference removal is not confirmed. Playback ownership remains blocked until cleanup is confirmed."
            UsbMixerPhase.CLEANUP_FAILED -> when {
                clearError != null -> "Preference cleanup raised ${clearError.javaClass.simpleName}; removal is not confirmed."
                connected == false -> "An earlier cleanup failure remains unresolved; the original USB endpoint is now absent."
                else -> "Android did not confirm clearing the preference."
            }
            else -> null
        }
        val current = if (hidePreviousRoute) details.copy(configurations = emptyList(), selected = null, requestAttempted = false, requestAccepted = false) else details
        report(current.copy(phase = phase, detail = listOfNotNull(reason, diagnostic).joinToString("; "), unresolvedCleanupError = if (closed) null else listOfNotNull(previousCleanupError ?: reason, diagnostic).joinToString("; ")))
        if (!closed) Log.w("AURORA_AUDIO", "USB mixer preference remains unconfirmed; endpoint availability=${if (connected == null) "unknown" else if (connected) "present" else "absent"}")
    }
}
internal fun shouldReconcileMixer(lastRouteId: Int?, selectedId: Int?, routedId: Int?, unresolved: Boolean, deviceEvent: Boolean): Boolean =
    lastRouteId != selectedId || (routedId != null && routedId != lastRouteId) || (unresolved && deviceEvent)
internal class UnsafeMixerCleanupException(cause: Exception? = null, endpointId: Int? = null, detail: String? = null) : IOException("USB preferred mixer state could not be confirmed${endpointId?.let { " (endpoint $it)" } ?: ""}${detail?.let { ": $it" } ?: ""}", cause)

internal fun chooseExactMixer(configurations: List<UsbMixerConfiguration>, format: PcmFormat): UsbMixerConfiguration? {
    val encoding = if (format.bits == 16) AudioFormat.ENCODING_PCM_16BIT else AudioFormat.ENCODING_PCM_24BIT_PACKED
    val mask = if (format.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
    val compatible = configurations.filter { it.sampleRate == format.rate && it.encoding == encoding && it.channelMask == mask && it.channelIndexMask == 0 && it.channels == format.channels && it.behavior in 0..1 }
    return compatible.firstOrNull { it.bitPerfect } ?: compatible.firstOrNull()
}
internal fun has32BitAlternative(configurations: List<UsbMixerConfiguration>, format: PcmFormat): Boolean {
    if (format.bits != 24) return false
    val mask = if (format.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
    return configurations.any { it.sampleRate == format.rate && it.encoding == AudioFormat.ENCODING_PCM_32BIT && it.channelMask == mask && it.channelIndexMask == 0 && it.channels == format.channels && it.behavior in 0..1 }
}
internal fun <T> acquirePlaybackUsbMixer(enabled: Boolean, format: PcmFormat, backend: MixerBackend<T>, report: (UsbMixerReport) -> Unit = {}): MixerLease<T>? {
    if (!USB_MIXER_PLAYBACK_AVAILABLE) { report(UsbMixerReport(UsbMixerPhase.TEMPORARILY_UNAVAILABLE)); return null }
    return acquireUsbMixer(enabled, format, backend, report)
}

internal fun <T> acquireUsbMixer(enabled: Boolean, format: PcmFormat, backend: MixerBackend<T>, report: (UsbMixerReport) -> Unit = {}): MixerLease<T>? {
    if (!enabled) { report(UsbMixerReport(UsbMixerPhase.DISABLED)); return null }
    var details = UsbMixerReport(UsbMixerPhase.NO_USB_ROUTE)
    val device = try {
        val route = backend.route()
        val selected = route.device ?: run { report(details.copy(phase = route.unavailable)); return null }
        val configs = backend.configurations(selected)
        details = details.copy(configurations = configs.orEmpty())
        if (backend.hasExistingPreference(selected)) { report(details.copy(phase = UsbMixerPhase.EXISTING_PREFERENCE)); return null }
        if (configs != null) {
            if (configs.isEmpty()) { report(details.copy(phase = UsbMixerPhase.NO_SUPPORTED_ATTRIBUTES)); return null }
            val exact = chooseExactMixer(configs, format)
            if (exact == null) {
                val alt = has32BitAlternative(configs, format)
                report(details.copy(phase = if (alt) UsbMixerPhase.ALTERNATE_CONTAINER_AVAILABLE else UsbMixerPhase.NO_EXACT_MATCH,
                    detail = if (alt) "A 32-bit container is advertised; conversion is not enabled" else "No advertised rate, encoding and channel-mask combination matches the source"))
                return null
            }
            details = details.copy(selected = exact)
        }
        if (!backend.supports(selected, format)) { report(details.copy(phase = UsbMixerPhase.NO_EXACT_MATCH)); return null }
        selected
    } catch (e: Exception) {
        Log.w("AURORA_AUDIO", "USB preferred mixer unavailable", e)
        report(details.copy(phase = UsbMixerPhase.API_ERROR, detail = e.javaClass.simpleName))
        return null
    }
    details = details.copy(requestAttempted = true)
    report(details.copy(phase = UsbMixerPhase.REQUEST_ATTEMPTED))
    val accepted = try { backend.apply(device, format) } catch (e: Exception) {
        report(details.copy(phase = UsbMixerPhase.API_ERROR, detail = "Request outcome unknown: ${e.javaClass.simpleName}"))
        throw UnsafeMixerCleanupException(e)
    }
    if (!accepted) { report(details.copy(phase = UsbMixerPhase.REQUEST_REJECTED)); return null }
    val acceptedDetails = details.copy(phase = UsbMixerPhase.REQUEST_ACCEPTED, requestAccepted = true)
    report(acceptedDetails)
    return MixerLease(backend, device, report, acceptedDetails)
}

@RequiresApi(34)
internal class AndroidUsbMixer(private val context: Context, private val attributes: AudioAttributes) : MixerBackend<AudioDeviceInfo> {
    private val manager = context.getSystemService(AudioManager::class.java)
    override fun route(): MixerRoute<AudioDeviceInfo> {
        val routes = manager.getAudioDevicesForAttributes(attributes)
        if (routes.size > 1 && routes.any { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }) return MixerRoute(null, UsbMixerPhase.AMBIGUOUS_ROUTE)
        return MixerRoute(routes.singleOrNull()?.takeIf { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET })
    }
    override fun selectedUsb(): AudioDeviceInfo? = route().device
    private var cachedDeviceId: Int? = null
    private var cachedAttributes: List<AudioMixerAttributes> = emptyList()
    @Synchronized override fun configurations(device: AudioDeviceInfo): List<UsbMixerConfiguration> {
        val advertised = manager.getSupportedMixerAttributes(device)
        cachedDeviceId = device.id
        cachedAttributes = advertised.toList()
        return advertised.map { UsbMixerConfiguration(it.format.sampleRate, it.format.encoding, it.format.channelMask, it.format.channelCount, it.mixerBehavior, it.format.channelIndexMask) }
    }
    @Synchronized private fun matching(device: AudioDeviceInfo, pcm: PcmFormat): AudioMixerAttributes? {
        val advertised = if (cachedDeviceId == device.id) cachedAttributes else manager.getSupportedMixerAttributes(device).also { cachedDeviceId = device.id; cachedAttributes = it.toList() }
        val selected = chooseExactMixer(advertised.map { UsbMixerConfiguration(it.format.sampleRate, it.format.encoding, it.format.channelMask, it.format.channelCount, it.mixerBehavior, it.format.channelIndexMask) }, pcm) ?: return null
        return advertised.firstOrNull { it.format.sampleRate == selected.sampleRate && it.format.encoding == selected.encoding && it.format.channelMask == selected.channelMask && it.format.channelIndexMask == selected.channelIndexMask && it.format.channelCount == selected.channels && it.mixerBehavior == selected.behavior }
    }
    override fun supports(device: AudioDeviceInfo, format: PcmFormat) = matching(device, format) != null
    override fun hasExistingPreference(device: AudioDeviceInfo) = manager.getPreferredMixerAttributes(attributes, device) != null
    override fun apply(device: AudioDeviceInfo, format: PcmFormat): Boolean = matching(device, format)?.let { manager.setPreferredMixerAttributes(attributes, device, it) } ?: false
    fun preferenceObserved(device: AudioDeviceInfo, pcm: PcmFormat): Boolean {
        val current = manager.getPreferredMixerAttributes(attributes, device) ?: return false
        return current == matching(device, pcm)
    }
    override fun readback(device: AudioDeviceInfo, owned: UsbMixerConfiguration?): MixerReadback {
        val current = manager.getPreferredMixerAttributes(attributes, device) ?: return MixerReadback.NULL_OR_ERROR
        if (owned == null) return MixerReadback.UNAVAILABLE
        val format = current.format
        val value = UsbMixerConfiguration(format.sampleRate, format.encoding, format.channelMask, format.channelCount, current.mixerBehavior, format.channelIndexMask)
        return if (value == owned) MixerReadback.MATCH else MixerReadback.DIFFERENT
    }
    override fun clear(device: AudioDeviceInfo) = manager.clearPreferredMixerAttributes(attributes, device)
    override fun isConnected(device: AudioDeviceInfo): Boolean = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.id == device.id && it.type == device.type && it.address == device.address }
}
