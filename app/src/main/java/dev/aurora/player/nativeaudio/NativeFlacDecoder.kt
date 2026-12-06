package dev.aurora.player.nativeaudio

import android.os.ParcelFileDescriptor
import dev.aurora.player.domain.audio.AudioDecoder
import dev.aurora.player.domain.audio.AudioFormat
import java.io.Closeable
import java.io.IOException

/** Experimental libFLAC streaming decoder; not wired into the released Media3 playback path. */
class NativeFlacDecoder private constructor(private var handle: Long, private val seekable: Boolean) : Closeable, AudioDecoder {
    override val name = VERSION
    override val supportsStreaming = true
    override val supportsSeeking get() = seekable
    private var cachedFormat: AudioFormat? = null
    val format: AudioFormat
        @Synchronized get() {
            check(handle != 0L) { "Native FLAC decoder is closed" }
            return cachedFormat ?: nativeFormat(handle).let { values ->
                AudioFormat(values[0], values[2], values[1], "Signed PCM, little-endian packed")
                    .also { cachedFormat = it }
            }
        }
    @Synchronized fun read(maxBytes: Int): ByteArray = check(handle != 0L).let { nativeRead(handle, maxBytes.coerceAtLeast(1)) }
    @Synchronized @Throws(IOException::class)
    fun seekToSample(sample: Long): Boolean {
        check(handle != 0L) { "Native FLAC decoder is closed" }
        if (nativeSeek(handle, sample)) return true
        throw IOException(nativeLastError(handle))
    }
    @Synchronized override fun close() { if (handle != 0L) { nativeClose(handle); handle = 0 } }
    private external fun nativeFormat(handle: Long): IntArray
    private external fun nativeRead(handle: Long, maxBytes: Int): ByteArray
    private external fun nativeSeek(handle: Long, sample: Long): Boolean
    private external fun nativeIsSeekable(handle: Long): Boolean
    private external fun nativeLastError(handle: Long): String
    private external fun nativeClose(handle: Long)
    companion object {
        const val VERSION = "libFLAC 1.4.3 (experimental)"
        init { System.loadLibrary("aurora_audio") }
        /**
         * Transfers ownership of [descriptor]'s detached OS descriptor to native code.
         * Callers receive a specific error rather than an ignored decoder-open failure.
         */
        @Throws(IOException::class)
        fun open(descriptor: ParcelFileDescriptor): NativeFlacDecoder {
            val fd = descriptor.detachFd()
            val decoder = NativeFlacDecoder(0, false)
            decoder.handle = decoder.nativeOpenFd(fd)
            if (decoder.handle == 0L) throw IOException("libFLAC could not open this FLAC stream")
            try {
                val nativeHandle = decoder.handle
                val seekable = decoder.nativeIsSeekable(nativeHandle)
                decoder.handle = 0L
                return NativeFlacDecoder(nativeHandle, seekable)
            } catch (error: Throwable) {
                decoder.close()
                throw error
            }
        }
    }
    private external fun nativeOpenFd(fd: Int): Long
}
