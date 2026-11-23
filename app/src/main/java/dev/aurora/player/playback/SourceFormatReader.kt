package dev.aurora.player.playback

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.SourceFormat
import java.io.InputStream

data class FlacStreamInfo(val sampleRateHz: Int, val channels: Int, val bitDepth: Int)

/** Reads only the mandatory FLAC STREAMINFO metadata block; it never decodes audio frames. */
object FlacStreamInfoParser {
    fun parse(input: InputStream): FlacStreamInfo? {
        val marker = ByteArray(4)
        if (!input.readFully(marker) || !marker.contentEquals(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))) return null
        val blockHeader = ByteArray(4)
        if (!input.readFully(blockHeader) || (blockHeader[0].toInt() and 0x7F) != 0) return null
        val length = ((blockHeader[1].toInt() and 0xFF) shl 16) or ((blockHeader[2].toInt() and 0xFF) shl 8) or (blockHeader[3].toInt() and 0xFF)
        if (length < 18 || length > 16_777_215) return null
        val streamInfo = ByteArray(length)
        if (!input.readFully(streamInfo)) return null
        var packed = 0L
        for (index in 10..17) packed = (packed shl 8) or (streamInfo[index].toLong() and 0xFF)
        val sampleRate = ((packed shr 44) and 0xFFFFF).toInt()
        val channels = ((packed shr 41) and 0x7).toInt() + 1
        val bitDepth = ((packed shr 36) and 0x1F).toInt() + 1
        return FlacStreamInfo(sampleRate, channels, bitDepth).takeIf { it.sampleRateHz > 0 && it.bitDepth in 4..32 }
    }

    private fun InputStream.readFully(buffer: ByteArray): Boolean {
        var offset = 0
        while (offset < buffer.size) {
            val read = read(buffer, offset, buffer.size - offset)
            if (read < 0) return false
            offset += read
        }
        return true
    }
}

/** Extracts only file metadata exposed by Android. Missing values deliberately remain null. */
class SourceFormatReader(private val context: Context) {
    fun read(track: TrackEntity): SourceFormat = runCatching {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, Uri.parse(track.uri), emptyMap())
        try {
            val format = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString("mime")?.startsWith("audio/") == true }
            val mime = format?.getString("mime")
            val flac = context.contentResolver.openInputStream(Uri.parse(track.uri))?.use(FlacStreamInfoParser::parse)
            SourceFormat(
                container = if (flac != null) "FLAC" else mime?.substringAfter('/')?.uppercase() ?: "Unknown",
                codec = mime ?: "Unknown",
                sampleRateHz = flac?.sampleRateHz ?: format?.takeIf { it.containsKey(MediaFormat.KEY_SAMPLE_RATE) }?.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                bitDepth = flac?.bitDepth,
                channels = flac?.channels ?: format?.takeIf { it.containsKey(MediaFormat.KEY_CHANNEL_COUNT) }?.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                bitrate = format?.takeIf { it.containsKey(MediaFormat.KEY_BIT_RATE) }?.getInteger(MediaFormat.KEY_BIT_RATE)
            )
        } finally { extractor.release() }
    }.getOrElse { SourceFormat(container = track.mimeType?.substringAfter('/')?.uppercase() ?: "Unknown", codec = track.mimeType ?: "Unknown") }
}
