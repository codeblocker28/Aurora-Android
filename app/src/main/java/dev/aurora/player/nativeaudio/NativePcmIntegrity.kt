package dev.aurora.player.nativeaudio

/** Decoder/output-buffer integrity aid; a matching CRC never proves hardware bit-perfect output. */
object NativePcmIntegrity {
    private val available = runCatching { System.loadLibrary("aurora_audio") }.isSuccess
    fun crc32(pcm: ByteArray): Long? = if (available) nativeCrc32(pcm) else null
    private external fun nativeCrc32(pcm: ByteArray): Long
}
