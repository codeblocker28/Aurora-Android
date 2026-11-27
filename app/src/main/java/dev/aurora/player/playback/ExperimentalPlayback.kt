package dev.aurora.player.playback

import android.content.Context
import android.media.AudioFormat
import android.media.AudioTrack
import android.net.Uri
import android.os.Build
import dev.aurora.player.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One process-wide preference, observed by the service as well as Settings. */
class ExperimentalPlaybackPreference(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("playback_settings", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = BuildConfig.DEBUG && prefs.getBoolean(KEY, false)
        set(value) { prefs.edit().putBoolean(KEY, BuildConfig.DEBUG && value).apply() }
    fun listen(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(listener)
    fun unlisten(listener: android.content.SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(listener)
    companion object { const val KEY = "experimental_native_playback" }
}

data class EngineStatus(val requested: String = "Media3 ExoPlayer", val actual: String = "Not active", val transition: String = "Playback service disconnected", val error: String? = null, val nativeFormat: dev.aurora.player.nativeaudio.PcmFormat? = null,
    val nativeOutput: dev.aurora.player.nativeaudio.NativeOutputDiagnostics? = null)
object PlaybackEngineStatus {
    internal val mutable = MutableStateFlow(EngineStatus())
    val state = mutable.asStateFlow()
}

/** Checks file contents, decoder format and the platform AudioTrack configuration off the main thread. */
class NativeSourceEligibility(private val context: Context, private val outputSupported: (Int, Int, Int) -> Boolean = ::androidOutputSupported) {
    fun eligible(uri: Uri?): Boolean = runCatching {
        if (uri == null || uri.scheme !in setOf("file", "content")) return false
        val format = context.contentResolver.openInputStream(uri)?.use(FlacStreamInfoParser::parse) ?: return false
        if (format.sampleRateHz !in 1..655350 || format.channels !in 1..2 || format.bitDepth !in setOf(16, 24)) return false
        if (format.bitDepth == 24 && Build.VERSION.SDK_INT < 31) return false
        // libFLAC seeks on the descriptor; reject pipes and unavailable descriptors.
        context.contentResolver.openFileDescriptor(uri, "r")?.use { android.system.Os.lseek(it.fileDescriptor, 0, android.system.OsConstants.SEEK_CUR) } ?: return false
        outputSupported(format.sampleRateHz, format.bitDepth, format.channels)
    }.getOrDefault(false)
    companion object {
        private fun androidOutputSupported(rate: Int, bits: Int, channels: Int): Boolean {
            val encoding = if (bits == 16) AudioFormat.ENCODING_PCM_16BIT else if (Build.VERSION.SDK_INT >= 31) AudioFormat.ENCODING_PCM_24BIT_PACKED else return false
            val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
            return AudioTrack.getMinBufferSize(rate, mask, encoding) > 0
        }
    }
}
