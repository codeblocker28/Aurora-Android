package dev.aurora.player.playback

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.test.core.app.ApplicationProvider
import com.google.common.util.concurrent.Futures
import dev.aurora.player.nativeaudio.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ExperimentalPlaybackTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun setup() {
        AuroraPlaybackService.clearOwnershipForTesting()
        ExperimentalPlaybackPreference(context).enabled = false
        AuroraPlaybackService.eligibilityOutputForTesting = { _, _, _ -> true }
    }
    private fun await(condition: () -> Boolean) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (!condition()) { shadowOf(Looper.getMainLooper()).idleFor(210, TimeUnit.MILLISECONDS); if (System.nanoTime() > until) fail("Timed out"); Thread.sleep(5) }
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun flac(bits: Int = 16, channels: Int = 2): File {
        val f = File.createTempFile("aurora-native", ".flac", context.cacheDir)
        val data = ByteArray(42); byteArrayOf(102,76,97,67,0,0,0,34).copyInto(data)
        val packed = (48000L shl 44) or ((channels - 1L) shl 41) or ((bits - 1L) shl 36) or 96000L
        for (i in 0..7) data[18+i] = (packed ushr ((7-i)*8)).toByte()
        f.writeBytes(data); return f
    }
    @Test fun preferenceDefaultsOnAndPersists() {
        context.getSharedPreferences("playback_settings", Context.MODE_PRIVATE).edit().clear().commit()
        assertTrue(ExperimentalPlaybackPreference(context).enabled)
        ExperimentalPlaybackPreference(context).enabled = false
        assertFalse(ExperimentalPlaybackPreference(context).enabled)
        ExperimentalPlaybackPreference(context).enabled = true
        assertTrue(ExperimentalPlaybackPreference(context).enabled)
    }
    @Test fun standardSelectionIsUnchangedWhenPreferenceIsOff() {
        val file = flac()
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }
            val items = listOf("one", "two").map { MediaItem.Builder().setMediaId(it).setUri(Uri.fromFile(file)).build() }
            future.get().setMediaItems(items, 1, 0)
            await { service.get().sessionForTesting!!.player.mediaItemCount == 2 }
            assertEquals(PlaybackCoordinator.Engine.STANDARD, service.get().engineForTesting)
            assertEquals("two", service.get().sessionForTesting!!.player.currentMediaItem?.mediaId)
            val controller = future.get()
            await { QueueProjection.entries(controller).size == 2 }
            assertEquals(1, QueueProjection.entries(controller).single { it.isCurrent }.index)
            assertTrue(QueueProjection.select(controller, 0, QueueProjection.signature(controller)))
            await { service.get().sessionForTesting!!.player.currentMediaItem?.mediaId == "one" }
        } finally { MediaController.releaseFuture(future); service.destroy(); file.delete() }
    }
    @Test fun eligibilityChecksActualFlacAndPcmFormat() {
        val check = NativeSourceEligibility(context) { _, _, _ -> true }
        val supported = flac(); val unsupported = flac(bits = 20); val channels = flac(channels = 3)
        val nonFlac = File.createTempFile("aurora-raw", ".flac", context.cacheDir).apply { writeText("not flac") }
        try {
            assertTrue(check.eligible(Uri.fromFile(supported)))
            assertFalse(check.eligible(Uri.fromFile(unsupported)))
            assertFalse(check.eligible(Uri.fromFile(channels)))
            assertFalse(check.eligible(Uri.fromFile(nonFlac)))
            assertFalse(check.eligible(Uri.parse("https://example.com/a.flac")))
        } finally { listOf(supported, unsupported, channels, nonFlac).forEach { it.delete() } }
    }
    @Test fun unsupportedSelectionStaysOnStandardEngine() {
        val file = flac(bits = 20)
        ExperimentalPlaybackPreference(context).enabled = true
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }
            future.get().setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            await { PlaybackEngineStatus.state.value.transition == "Native playback unavailable" }
            assertEquals(PlaybackCoordinator.Engine.STANDARD, service.get().engineForTesting)
            assertEquals("Native libFLAC + AudioTrack", PlaybackEngineStatus.state.value.requested)
            assertEquals("Media3 ExoPlayer", PlaybackEngineStatus.state.value.actual)
            assertTrue(PlaybackEngineStatus.state.value.error?.contains("source or output") == true)
        } finally { MediaController.releaseFuture(future); service.destroy(); ExperimentalPlaybackPreference(context).enabled = false; file.delete() }
    }
    @Test fun nativeInitializationFailureAppearsInServiceStatus() {
        val file = flac(); ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                val p = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(p) { p.release(); Futures.immediateVoidFuture() }
            } else {
                val engine = NativeAudioTrackEngine({ throw java.io.IOException("decoder initialization failed") }, { throw AssertionError("output must not be opened") })
                val p = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
                PlaybackCoordinator.OwnedPlayer(p) { p.release(); p.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); controller.prepare(); controller.play()
            await { PlaybackEngineStatus.state.value.error?.contains("decoder initialization failed") == true }
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD && PlaybackEngineStatus.state.value.actual == "Media3 ExoPlayer" }
            assertEquals("Native playback unavailable", PlaybackEngineStatus.state.value.transition)
            assertEquals(Uri.fromFile(file), service.get().sessionForTesting!!.player.currentMediaItem?.localConfiguration?.uri)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; file.delete()
        }
    }
    @Test fun initializationFallbackPreservesPausedIntentAndDoesNotRetryNative() {
        val file = flac(); val created = mutableListOf<PlaybackCoordinator.Engine>()
        ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            created.add(kind)
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                val player = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); Futures.immediateVoidFuture() }
            } else {
                val engine = NativeAudioTrackEngine({ throw java.io.IOException("init failed") }, { throw AssertionError("unexpected output") })
                val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); controller.prepare()
            await { created.count { it == PlaybackCoordinator.Engine.NATIVE } == 1 && created.count { it == PlaybackCoordinator.Engine.STANDARD } == 2 }
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD }
            assertFalse(service.get().sessionForTesting!!.player.playWhenReady)
            assertEquals(Uri.fromFile(file), service.get().sessionForTesting!!.player.currentMediaItem?.localConfiguration?.uri)
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            assertEquals(1, created.count { it == PlaybackCoordinator.Engine.NATIVE })
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; file.delete()
        }
    }
    @Test fun runtimeFailureWithCleanupFailureBlocksFallback() {
        val file = flac(); val created = mutableListOf<PlaybackCoordinator.Engine>()
        ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            created.add(kind)
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                val player = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); Futures.immediateVoidFuture() }
            } else {
                val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                    override val format = PcmFormat(48000, 16, 2)
                    override fun read(bytes: Int) = ByteArray(4096)
                    override fun seek(frame: Long) {}
                    override fun close() {}
                } }, { object : StreamingOutput {
                    override fun play() {}
                    override fun pause() {}
                    override fun flush() {}
                    override fun write(data: ByteArray, offset: Int, size: Int) = -1
                    override fun presentedFrames() = 0L
                    override fun close() { throw java.io.IOException("cleanup failed") }
                } })
                val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); controller.prepare(); controller.play()
            await { PlaybackEngineStatus.state.value.error?.contains("cleanup") == true }
            assertEquals(listOf(PlaybackCoordinator.Engine.STANDARD, PlaybackCoordinator.Engine.NATIVE), created)
            assertEquals("Native playback unavailable", PlaybackEngineStatus.state.value.actual)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; file.delete()
        }
    }
    @Test fun runtimeFallbackTimeoutDoesNotActivateStandardOutput() {
        val file = flac(); val created = mutableListOf<PlaybackCoordinator.Engine>()
        val closeGate = CountDownLatch(1); val closeEntered = CountDownLatch(1)
        ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            created.add(kind)
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                val player = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); Futures.immediateVoidFuture() }
            } else {
                val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                    override val format = PcmFormat(48000, 16, 2)
                    override fun read(bytes: Int) = ByteArray(4096)
                    override fun seek(frame: Long) {}
                    override fun close() {}
                } }, { object : StreamingOutput {
                    override fun play() {}
                    override fun pause() {}
                    override fun flush() {}
                    override fun write(data: ByteArray, offset: Int, size: Int) = -1
                    override fun presentedFrames() = 0L
                    override fun close() { closeEntered.countDown(); closeGate.await() }
                } })
                val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine, 100)
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); controller.prepare(); controller.play()
            await { closeEntered.count == 0L }
            await { PlaybackEngineStatus.state.value.actual == "Native playback unavailable" }
            assertEquals(listOf(PlaybackCoordinator.Engine.STANDARD, PlaybackCoordinator.Engine.NATIVE), created)
            closeGate.countDown()
            shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
            assertEquals(listOf(PlaybackCoordinator.Engine.STANDARD, PlaybackCoordinator.Engine.NATIVE), created)
        } finally {
            closeGate.countDown(); MediaController.releaseFuture(future); service.destroy()
            AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; file.delete()
        }
    }
    @Test fun replacingTrackDuringFailedNativeCleanupDoesNotRestoreObsoleteItem() {
        val first = flac(); val second = flac(); val created = mutableListOf<PlaybackCoordinator.Engine>()
        val allowFailure = CountDownLatch(1); val enteredCleanup = CountDownLatch(1); val allowCleanup = CountDownLatch(1)
        val nativeCreations = AtomicInteger(); val failOnce = AtomicBoolean(true)
        ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            created.add(kind)
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                val player = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); Futures.immediateVoidFuture() }
            } else {
                val firstNative = nativeCreations.incrementAndGet() == 1
                val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                    override val format = PcmFormat(48000, 16, 2)
                    override fun read(bytes: Int) = ByteArray(4096)
                    override fun seek(frame: Long) {}
                    override fun close() {}
                } }, { object : StreamingOutput {
                    override fun play() {}
                    override fun pause() {}
                    override fun flush() {}
                    override fun write(data: ByteArray, offset: Int, size: Int): Int {
                        if (firstNative && failOnce.compareAndSet(true, false)) { allowFailure.await(); return -1 }
                        return size
                    }
                    override fun presentedFrames() = 0L
                    override fun close() { if (firstNative) { enteredCleanup.countDown(); allowCleanup.await() } }
                } })
                val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val a = MediaItem.Builder().setMediaId("obsolete").setUri(Uri.fromFile(first)).build()
            val b = MediaItem.Builder().setMediaId("replacement").setUri(Uri.fromFile(second)).build()
            controller.setMediaItem(a); controller.prepare(); controller.play()
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && controller.isPlaying }
            allowFailure.countDown(); await { enteredCleanup.count == 0L }
            controller.setMediaItem(b); controller.prepare(); controller.play()
            await { controller.currentMediaItem?.mediaId == "replacement" }
            allowCleanup.countDown()
            await { controller.currentMediaItem?.mediaId == "replacement" && controller.isPlaying }
            assertEquals("replacement", service.get().sessionForTesting!!.player.currentMediaItem?.mediaId)
        } finally {
            allowFailure.countDown(); allowCleanup.countDown(); MediaController.releaseFuture(future); service.destroy()
            AuroraPlaybackService.engineFactoryForTesting = null; AuroraPlaybackService.eligibilityOutputForTesting = null
            ExperimentalPlaybackPreference(context).enabled = false; first.delete(); second.delete()
        }
    }
    @Test fun standardEngineConstructionFailureAfterNativeErrorIsReportedAndDoesNotRetry() {
        val file = flac(); val created = mutableListOf<PlaybackCoordinator.Engine>()
        ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            created.add(kind)
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                if (created.count { it == PlaybackCoordinator.Engine.STANDARD } > 1) throw IllegalStateException("standard unavailable")
                val player = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); Futures.immediateVoidFuture() }
            } else {
                val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                    override val format = PcmFormat(48000, 16, 2)
                    override fun read(bytes: Int) = ByteArray(4096)
                    override fun seek(frame: Long) {}
                    override fun close() {}
                } }, { object : StreamingOutput {
                    override fun play() {}
                    override fun pause() {}
                    override fun flush() {}
                    override fun write(data: ByteArray, offset: Int, size: Int) = -1
                    override fun presentedFrames() = 0L
                    override fun close() {}
                } })
                val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); controller.prepare(); controller.play()
            await { service.get().sessionForTesting!!.player.playerError != null && created.count { it == PlaybackCoordinator.Engine.STANDARD } == 2 }
            assertEquals(1, created.count { it == PlaybackCoordinator.Engine.NATIVE })
            assertFalse(service.get().sessionForTesting!!.player.isPlaying)
            assertNotNull(PlaybackEngineStatus.state.value.error)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; file.delete()
        }
    }
    @Test fun nativeWriteFailureFallsBackWithSameItemAndPresentedPosition() {
        val file = flac(); val created = mutableListOf<PlaybackCoordinator.Engine>()
        ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            created.add(kind)
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                val player = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); Futures.immediateVoidFuture() }
            } else {
                val writes = AtomicInteger()
                val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                    override val format = PcmFormat(48000, 16, 2)
                    override fun read(bytes: Int) = ByteArray(4096)
                    override fun seek(frame: Long) {}
                    override fun close() {}
                } }, { object : StreamingOutput {
                    override fun play() {}
                    override fun pause() {}
                    override fun flush() {}
                    override fun write(data: ByteArray, offset: Int, size: Int) = if (writes.getAndIncrement() == 0) size else -1
                    override fun presentedFrames() = 480L
                    override fun close() {}
                } })
                val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val item = MediaItem.Builder().setMediaId("track").setUri(Uri.fromFile(file)).build()
            controller.setMediaItem(item); controller.prepare(); controller.play()
            await { created.count { it == PlaybackCoordinator.Engine.STANDARD } == 2 }
            await { service.get().sessionForTesting!!.player.currentMediaItem?.mediaId == "track" }
            val player = service.get().sessionForTesting!!.player
            assertTrue(player.currentPosition >= 10L)
            assertTrue(player.playWhenReady)
            assertTrue(PlaybackEngineStatus.state.value.error?.contains("AudioTrack write failed") == true)
            assertEquals(1, created.count { it == PlaybackCoordinator.Engine.NATIVE })
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; file.delete()
        }
    }
    @Test fun disablingAfterNativeCleanupFailureBlocksStandardAndReportsError() {
        val file = flac(); val created = mutableListOf<PlaybackCoordinator.Engine>(); val starts = AtomicInteger()
        ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            created.add(kind)
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                val p = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(p) { p.release(); Futures.immediateVoidFuture() }
            } else {
                val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                    override val format = PcmFormat(48000, 16, 2)
                    override fun read(bytes: Int) = ByteArray(4096)
                    override fun seek(frame: Long) {}
                    override fun close() {}
                } }, { object : StreamingOutput {
                    override fun play() { starts.incrementAndGet() }
                    override fun pause() {}
                    override fun flush() {}
                    override fun write(data: ByteArray, offset: Int, size: Int) = 0
                    override fun presentedFrames() = 0L
                    override fun close() { throw java.io.IOException("cleanup failed") }
                } })
                val p = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
                PlaybackCoordinator.OwnedPlayer(p) { p.release(); p.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); controller.prepare(); controller.play()
            try { await { starts.get() > 0 } } catch (e: AssertionError) { val p = service.get().sessionForTesting!!.player; throw AssertionError("engine=${service.get().engineForTesting} state=${p.playbackState} item=${p.currentMediaItem?.mediaId} intent=${p.playWhenReady} pending=${service.get().pendingPlayForTesting} error=${p.playerError} status=${PlaybackEngineStatus.state.value}", e) }
            ExperimentalPlaybackPreference(context).enabled = false
            await { PlaybackEngineStatus.state.value.error != null }
            assertEquals(listOf(PlaybackCoordinator.Engine.STANDARD, PlaybackCoordinator.Engine.NATIVE), created)
            assertEquals("Native playback unavailable", PlaybackEngineStatus.state.value.actual)
            assertNotNull(service.get().sessionForTesting!!.player.playerError)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; file.delete()
        }
    }
    @Test fun libraryControllerSelectionActivatesNativeAndDisablingRestoresStandard() {
        val file = flac(); val starts = AtomicInteger(); val created = mutableListOf<PlaybackCoordinator.Engine>()
        val entered = CountDownLatch(1); val allow = CountDownLatch(1)
        AuroraPlaybackService.eligibilityOutputForTesting = { _, _, _ -> entered.countDown(); allow.await(); true }
        val engines = mutableListOf<NativeAudioTrackEngine>()
        ExperimentalPlaybackPreference(context).enabled = true
        AuroraPlaybackService.engineFactoryForTesting = { kind ->
            created.add(kind)
            if (kind == PlaybackCoordinator.Engine.STANDARD) {
                val player = ExoPlayer.Builder(context).build()
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); Futures.immediateVoidFuture() }
            } else {
                val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                    override val format = PcmFormat(48000, 16, 2)
                    override fun read(bytes: Int) = ByteArray(4096)
                    override fun seek(frame: Long) {}
                    override fun close() {}
                } }, { object : StreamingOutput {
                    override fun play() { starts.incrementAndGet() }
                    override fun pause() {}
                    override fun flush() {}
                    override fun write(data: ByteArray, offset: Int, size: Int) = 0
                    override fun presentedFrames() = 0L
                    override fun close() {}
                } })
                engines.add(engine)
                val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
                PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
            }
        }
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val item = MediaItem.Builder().setMediaId("42").setUri(Uri.fromFile(file)).build()
            val other = MediaItem.Builder().setMediaId("41").setUri(Uri.fromFile(file)).build()
            controller.setMediaItems(listOf(other, item), 1, 0); controller.prepare(); controller.play()
            await { entered.count == 0L }
            await { service.get().pendingPlayForTesting }
            controller.pause()
            await { !service.get().pendingPlayForTesting }
            allow.countDown()
            try { await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && service.get().sessionForTesting!!.player.playbackState == Player.STATE_READY } }
            catch (e: AssertionError) { val p = service.get().sessionForTesting!!.player; throw AssertionError("engine=${service.get().engineForTesting} state=${p.playbackState} item=${p.currentMediaItem?.mediaId} intent=${p.playWhenReady} error=${p.playerError} starts=${starts.get()}", e) }
            assertEquals(0, starts.get())
            controller.play()
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && starts.get() > 0 }
            assertEquals("42", service.get().sessionForTesting!!.player.currentMediaItem?.mediaId)
            assertEquals("Native libFLAC + AudioTrack", PlaybackEngineStatus.state.value.actual)
            controller.seekTo(1000)
            await { service.get().sessionForTesting!!.player.currentPosition == 1000L }
            controller.shuffleModeEnabled = true; controller.repeatMode = Player.REPEAT_MODE_ONE
            await { controller.shuffleModeEnabled && controller.repeatMode == Player.REPEAT_MODE_ONE }
            fun order(player: Player): List<Int> {
                val timeline = player.currentTimeline; val result = mutableListOf<Int>(); var at = timeline.getFirstWindowIndex(true)
                while (at != androidx.media3.common.C.INDEX_UNSET && at !in result) { result.add(at); at = timeline.getNextWindowIndex(at, Player.REPEAT_MODE_OFF, true) }
                return result
            }
            val shuffledOrder = order(controller)
            ExperimentalPlaybackPreference(context).enabled = false
            ExperimentalPlaybackPreference(context).enabled = true
            await { PlaybackEngineStatus.state.value.actual == "Native libFLAC + AudioTrack" }
            ExperimentalPlaybackPreference(context).enabled = false
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD }
            assertEquals("42", service.get().sessionForTesting!!.player.currentMediaItem?.mediaId)
            assertEquals(2, service.get().sessionForTesting!!.player.mediaItemCount)
            assertTrue(service.get().sessionForTesting!!.player.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE))
            assertTrue(service.get().sessionForTesting!!.player.currentPosition in 1000L..1500L)
            assertTrue(service.get().sessionForTesting!!.player.playWhenReady)
            assertTrue(service.get().sessionForTesting!!.player.shuffleModeEnabled)
            assertEquals(Player.REPEAT_MODE_ONE, service.get().sessionForTesting!!.player.repeatMode)
            await { order(service.get().sessionForTesting!!.player) == shuffledOrder }
            assertEquals("Media3 ExoPlayer", PlaybackEngineStatus.state.value.actual)
            ExperimentalPlaybackPreference(context).enabled = true
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && controller.shuffleModeEnabled && controller.repeatMode == Player.REPEAT_MODE_ONE }
            assertEquals("42", controller.currentMediaItem?.mediaId)
            assertEquals(shuffledOrder, order(controller))
        } finally {
            allow.countDown(); MediaController.releaseFuture(future); service.destroy()
            AuroraPlaybackService.engineFactoryForTesting = null; AuroraPlaybackService.eligibilityOutputForTesting = null
            ExperimentalPlaybackPreference(context).enabled = false
            file.delete()
        }
    }
}
