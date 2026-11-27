package dev.aurora.player.nativeaudio

import android.os.ParcelFileDescriptor
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on an Android device/emulator because it verifies the real JNI/libFLAC bridge. */
@RunWith(AndroidJUnit4::class)
class NativeFlacDecoderInstrumentedTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun decodes_known_24_bit_pcm_and_seeks_by_sample() {
        val file = writeFixture("pcm24.flac", PCM24_FLAC)
        val decoder = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use(NativeFlacDecoder::open)
        decoder.use {
            assertEquals(96_000, it.format.sampleRateHz)
            assertEquals(24, it.format.bitDepth)
            assertEquals(2, it.format.channels)
            assertArrayEquals(EXPECTED_PCM, readAll(it, 5))

            assertTrue(it.seekToSample(1))
            assertArrayEquals(EXPECTED_PCM.copyOfRange(6, EXPECTED_PCM.size), readAll(it, 4))
        }
    }

    @Test fun corrupt_stream_surfaces_a_controlled_open_error() {
        val file = writeFixture("invalid.flac", byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte(), 0))
        try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use(NativeFlacDecoder::open)
            throw AssertionError("Expected libFLAC open to reject a corrupt stream")
        } catch (_: IOException) {
            // Expected: native open reports an explicit Kotlin error instead of silently returning null.
        }
    }

    private fun readAll(decoder: NativeFlacDecoder, chunkSize: Int): ByteArray {
        val output = ArrayList<Byte>()
        while (true) {
            val chunk = decoder.read(chunkSize)
            if (chunk.isEmpty()) return output.toByteArray()
            output.addAll(chunk.toList())
        }
    }

    private fun writeFixture(name: String, bytes: ByteArray): File = File(context.cacheDir, name).also { it.writeBytes(bytes) }

    private companion object {
        // Generated once from the literal EXPECTED_PCM using FFmpeg 7.1.5 / FLAC, then pinned by SHA-256.
        // Fixture SHA-256: 1541015964636b54dab9b6d34eacefc5116a2e3b8fccc07794b929b8b9656c3d
        val PCM24_FLAC: ByteArray = Base64.decode(
            "ZkxhQwAAACIJAAkAAAAeAAAeF3ADcAAAAANRz2f+zTLEgIBRJxleu4WAhAAALAwAAABMYXZmNjEuNy4xMDMBAAAAFAAAAGVuY29kZXI9TGF2ZjYxLjcuMTAz//hrnAACPQLAAADgAABEjRWAT////////bl1QEO4",
            Base64.DEFAULT
        )
        // Three interleaved signed 24-bit little-endian stereo frames: 0/max, min/-1, 0x123456/-0x123456.
        val EXPECTED_PCM = byteArrayOf(
            0x00, 0x00, 0x00, 0xFF.toByte(), 0xFF.toByte(), 0x7F,
            0x00, 0x00, 0x80.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
            0x56, 0x34, 0x12, 0xAA.toByte(), 0xCB.toByte(), 0xED.toByte()
        )
    }
}
