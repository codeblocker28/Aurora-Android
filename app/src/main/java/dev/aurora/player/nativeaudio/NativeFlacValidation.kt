package dev.aurora.player.nativeaudio

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import java.io.IOException
import java.util.zip.CRC32

data class NativeFlacValidationReport(
    val uriLabel: String,
    val initialized: Boolean,
    val sourceFormat: String? = null,
    val decodedPcmFormat: String? = null,
    val decodedSamples: Long = 0,
    val decodedBytes: Long = 0,
    val durationMs: Long = 0,
    val checksum: String? = null,
    val decoderVersion: String = NativeFlacDecoder.VERSION,
    val error: String? = null
) {
    val passed get() = initialized && error == null

    fun asText(): String = buildString {
        appendLine("Aurora native FLAC validation")
        appendLine("Decoder: $decoderVersion")
        appendLine("Initialization: ${if (initialized) "Success" else "Failed"}")
        appendLine("Source: ${sourceFormat ?: "Unavailable"}")
        appendLine("Decoded PCM: ${decodedPcmFormat ?: "Unavailable"}")
        appendLine("Decoded PCM frames: $decodedSamples")
        appendLine("Decoded bytes: $decodedBytes")
        appendLine("Decode duration: ${durationMs} ms")
        appendLine("PCM CRC-32: ${checksum ?: "Unavailable"}")
        appendLine("Result: ${if (passed) "PASS — decode completed" else "FAIL — ${error ?: "initialization failed"}"}")
        appendLine("PCM CRC validates only Aurora's decoded app buffer. It does not establish bit-perfect hardware playback.")
    }
}

/** Runs a decoder-only diagnostic on a user-selected FLAC; it does not alter Media3 playback. */
object NativeFlacValidator {
    fun validate(context: Context, uri: Uri): NativeFlacValidationReport {
        val started = SystemClock.elapsedRealtime()
        var initialized = false
        var source: String? = null
        var pcm: String? = null
        var samples = 0L
        var bytes = 0L
        val crc = CRC32()
        return try {
            val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                ?: throw IOException("Android could not open the selected file")
            val decoder = descriptor.use(NativeFlacDecoder::open)
            decoder.use {
                initialized = true
                val format = it.format
                val bytesPerSample = ((format.bitDepth ?: 0) + 7) / 8
                val bytesPerFrame = bytesPerSample * (format.channels ?: 0)
                source = "${format.sampleRateHz} Hz / ${format.bitDepth}-bit / ${format.channels} channel(s)"
                pcm = format.encoding
                while (true) {
                    val chunk = it.read(64 * 1024)
                    if (chunk.isEmpty()) break
                    crc.update(chunk)
                    bytes += chunk.size
                }
                samples = if (bytesPerFrame > 0) bytes / bytesPerFrame else 0
            }
            NativeFlacValidationReport(uri.lastPathSegment ?: "Selected FLAC", initialized, source, pcm, samples, bytes,
                SystemClock.elapsedRealtime() - started, "%08x".format(crc.value))
        } catch (error: Throwable) {
            NativeFlacValidationReport(uri.lastPathSegment ?: "Selected FLAC", initialized, source, pcm, samples, bytes,
                SystemClock.elapsedRealtime() - started, if (initialized) "%08x".format(crc.value) else null, error = error.message ?: error.javaClass.simpleName)
        }
    }
}
