package dev.aurora.player.data.library

import android.content.Context
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import dev.aurora.player.playback.FlacStreamInfoParser
import dev.aurora.player.playback.averageFileBitrate
import java.io.File
import java.security.MessageDigest

/** Validates actual audio tracks before accepting generic or externally supplied URIs. */
class ExternalAudioReader(private val context: Context) {
    fun read(uri: Uri): TrackEntity {
        require(uri.scheme == "content") { "Only content URIs are supported" }
        val extractor = MediaExtractor()
        val format: MediaFormat
        try {
            extractor.setDataSource(context, uri, emptyMap())
            format = (0 until extractor.trackCount).asSequence().map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                ?: throw IllegalArgumentException("The selected file does not contain supported audio")
        } finally { extractor.release() }
        val mime = format.getString(MediaFormat.KEY_MIME) ?: "audio/unknown"
        val flac = runCatching { context.contentResolver.openInputStream(uri)?.use(FlacStreamInfoParser::parse) }.getOrNull()
        fun number(key: String) = runCatching { if (format.containsKey(key)) format.getInteger(key) else null }.getOrNull()?.takeIf { it > 0 }
        val size = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length.takeIf { n -> n > 0 } } }.getOrNull()
            ?: runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0).takeIf { n -> n > 0 } else null } }.getOrNull()
        val filename = runCatching { context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } }.getOrNull()
        val metadata = MediaMetadataRetriever()
        return try {
            runCatching { metadata.setDataSource(context, uri) }
            fun value(key: Int) = runCatching { metadata.extractMetadata(key)?.takeIf { it.isNotBlank() } }.getOrNull()
            val duration = value(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.coerceAtLeast(0) ?: 0
            val artwork = runCatching { metadata.embeddedPicture?.let { cacheArtwork(context, uri, it) } }.getOrNull()
            val rawBits = if (mime == "audio/raw") when (number(MediaFormat.KEY_PCM_ENCODING)) {
                AudioFormat.ENCODING_PCM_16BIT -> 16
                AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                AudioFormat.ENCODING_PCM_32BIT -> 32
                else -> null
            } else null
            TrackEntity(
                mediaStoreId = externalTrackId(uri.toString()), uri = uri.toString(),
                title = value(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: filename ?: "Audio file",
                artist = value(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: "Unknown artist",
                album = value(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: "Unknown album",
                durationMs = duration, mimeType = if (flac != null) "audio/flac" else mime, modifiedSeconds = 0,
                fileSizeBytes = size, sampleRateHz = flac?.sampleRateHz ?: number(MediaFormat.KEY_SAMPLE_RATE),
                bitDepth = flac?.bitDepth ?: rawBits, channels = flac?.channels ?: number(MediaFormat.KEY_CHANNEL_COUNT),
                averageBitrate = size?.let { averageFileBitrate(it, duration) }, embeddedArtworkUri = artwork
            )
        } finally { metadata.release() }
    }
}

internal fun cacheArtwork(context: Context, source: Uri, bytes: ByteArray): String? {
    if (bytes.isEmpty() || bytes.size > 8 * 1024 * 1024) return null
    val extension = when {
        bytes.size >= 3 && bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte() -> "jpg"
        bytes.size >= 8 && bytes.copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)) -> "png"
        bytes.size >= 12 && String(bytes, 0, 4, Charsets.US_ASCII) == "RIFF" && String(bytes, 8, 4, Charsets.US_ASCII) == "WEBP" -> "webp"
        bytes.size >= 6 && String(bytes, 0, 3, Charsets.US_ASCII) == "GIF" -> "gif"
        else -> return null
    }
    val directory = File(context.cacheDir, "artwork")
    if (!directory.isDirectory && !directory.mkdirs()) return null
    val name = java.lang.Long.toUnsignedString(externalTrackId(source.toString()), 16)
    val destination = File(directory, "$name.$extension")
    val temporary = File.createTempFile("art-", ".tmp", directory)
    return try {
        temporary.writeBytes(bytes)
        if (!temporary.renameTo(destination)) return null
        FileProvider.getUriForFile(context, "${context.packageName}.artwork", destination).toString()
    } finally { temporary.delete() }
}

internal fun externalTrackId(uri: String): Long {
    val hash = MessageDigest.getInstance("SHA-256").digest(uri.toByteArray(Charsets.UTF_8))
    var value = 0L
    for (byte in hash.take(8)) value = (value shl 8) or (byte.toLong() and 0xff)
    return value or Long.MIN_VALUE
}
