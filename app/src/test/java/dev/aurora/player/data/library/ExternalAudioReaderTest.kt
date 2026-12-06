package dev.aurora.player.data.library

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalAudioReaderTest {
    @Test fun identityIsStableAndOutsideMediaStoreIdRange() {
        assertEquals(externalTrackId("content://source/a"), externalTrackId("content://source/a"))
        assertNotEquals(externalTrackId("content://source/a"), externalTrackId("content://source/b"))
        assertTrue(externalTrackId("content://source/a") < 0)
    }
    @Test fun rejectsNonContentUrisBeforeDecoding() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertThrows(IllegalArgumentException::class.java) { ExternalAudioReader(context).read(Uri.parse("https://example.org/a.flac")) }
        assertThrows(Exception::class.java) { ExternalAudioReader(context).read(Uri.parse("content://missing-provider/not-audio")) }
    }
    @Test fun manifestAcceptsAudioContentViewIntent() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse("content://example/music.flac"), "audio/flac").addCategory(Intent.CATEGORY_DEFAULT).setPackage(context.packageName)
        assertTrue(context.packageManager.queryIntentActivities(intent, 0).any { it.activityInfo.name == "dev.aurora.player.MainActivity" })
        intent.setDataAndType(Uri.parse("content://example/unknown.bin"), "application/octet-stream")
        assertTrue(context.packageManager.queryIntentActivities(intent, 0).any { it.activityInfo.name == "dev.aurora.player.MainActivity" })
    }
    @Test fun embeddedArtworkCacheUsesAppContentProvider() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = Uri.parse("content://example/art-test")
        val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)
        if (File.separatorChar == '/') {
            val stored = cacheArtwork(context, source, bytes)
            assertNotNull(stored)
            assertEquals("content", Uri.parse(stored).scheme)
            assertArrayEquals(bytes, context.contentResolver.openInputStream(Uri.parse(stored))!!.use { it.readBytes() })
        } else {
            // AndroidX FileProvider.SimplePathStrategy hardcodes '/' when matching roots,
            // which always fails on Windows JVM backslash paths under Robolectric.
            val error = assertThrows(IllegalArgumentException::class.java) {
                cacheArtwork(context, source, bytes)
            }
            assertTrue(error.message.orEmpty().contains("Failed to find configured root"))
            val expectedName = java.lang.Long.toUnsignedString(externalTrackId(source.toString()), 16) + ".png"
            val cached = File(File(context.cacheDir, "artwork"), expectedName)
            assertTrue(cached.isFile)
            assertArrayEquals(bytes, cached.readBytes())
        }
        assertNull(cacheArtwork(context, source, byteArrayOf()))
        assertNull(cacheArtwork(context, source, byteArrayOf(1, 2, 3)))
    }

}
