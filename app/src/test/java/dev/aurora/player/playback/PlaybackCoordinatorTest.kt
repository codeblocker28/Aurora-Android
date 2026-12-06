package dev.aurora.player.playback

import android.content.Context
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.test.core.app.ApplicationProvider
import dev.aurora.player.nativeaudio.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class PlaybackCoordinatorTest {
    @Before fun resetOwnership() {
        AuroraPlaybackService.clearOwnershipForTesting()
        ExperimentalPlaybackPreference(ApplicationProvider.getApplicationContext<Context>()).enabled = false
    }
    private fun await(test: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!test()) {
            shadowOf(Looper.getMainLooper()).idleFor(210, TimeUnit.MILLISECONDS)
            if (System.nanoTime() > deadline) fail("Timed out waiting for playback state")
            Thread.sleep(5)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }
    private class Fixture(val closeGate: CountDownLatch? = null, val failClose: Boolean = false, val timeout: Long = 10000) {
        val created = mutableListOf<PlaybackCoordinator.Engine>()
        val players = mutableListOf<NativeFlacPlayer>()
        val engines = mutableListOf<NativeAudioTrackEngine>()
        val starts = AtomicInteger()
        val closes = AtomicInteger()
        val seeking = AtomicInteger()
        fun create(kind: PlaybackCoordinator.Engine): PlaybackCoordinator.OwnedPlayer {
            created.add(kind)
            val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                override val format = PcmFormat(48000, 16, 2)
                override fun read(bytes: Int) = ByteArray(4096)
                override fun seek(frame: Long) { seeking.incrementAndGet() }
                override fun close() {}
            } }, { object : StreamingOutput {
                override fun play() { starts.incrementAndGet() }
                override fun pause() {}
                override fun flush() {}
                override fun write(data: ByteArray, offset: Int, size: Int) = 0
                override fun presentedFrames() = 0L
                override fun close() {
                    closes.incrementAndGet()
                    closeGate?.await(5, TimeUnit.SECONDS)
                    if (failClose) throw IOException("test cleanup failure")
                }
            } })
            val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine, timeout)
            players.add(player); engines.add(engine)
            return PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
        }
    }
    @Test fun sessionRejectsUntrustedControllersButAcceptsOwnAndTrustedClients() {
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        fun controller(uid: Int, trusted: Boolean) = androidx.media3.session.MediaSession.ControllerInfo.createTestOnlyControllerInfo(
            "test.controller", 1234, uid, 1, 1, trusted, android.os.Bundle())
        try {
            assertTrue(service.get().connectForTesting(controller(android.os.Process.myUid(), false)).isAccepted)
            assertTrue(service.get().connectForTesting(controller(android.os.Process.myUid() + 123, true)).isAccepted)
            assertFalse(service.get().connectForTesting(controller(android.os.Process.myUid() + 123, false)).isAccepted)
        } finally { service.destroy() }
    }
    @Test fun productionServiceStartsWithStandardEngineAndCanSelectNative() {
        AuroraPlaybackService.engineFactoryForTesting = null
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        try {
            assertEquals(PlaybackCoordinator.Engine.STANDARD, service.get().engineForTesting)
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE)
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            assertNotNull(service.get().sessionForTesting)
        } finally { service.destroy() }
    }
    @Test fun sessionUsesDefaultThenNativeAndCommandsReachRealAdapter() {
        val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        try {
            val session = service.get().sessionForTesting!!
            assertEquals(listOf(PlaybackCoordinator.Engine.STANDARD), fixture.created)
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE)
            await { fixture.created.size == 2 && session.player === fixture.players.last() }
            val player = session.player
            player.setMediaItem(MediaItem.fromUri("content://test/native.flac")); player.prepare(); player.play()
            await { player.isPlaying }
            player.seekTo(1000); await { fixture.seeking.get() > 0 }
            player.pause(); await { !player.playWhenReady }
            player.play(); await { player.isPlaying }
            player.stop(); await { player.playbackState == Player.STATE_IDLE }
        } finally {
            service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            await { fixture.engines.all { it.awaitRelease(5) } }
        }
    }
    @Test fun connectedControllerReachesNativeAfterSessionPlayerReplacement() {
        val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }
            val controller = future.get(5, TimeUnit.SECONDS)
            assertTrue(controller.isConnected)
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE)
            await { fixture.created.size == 2 && service.get().sessionForTesting!!.player === fixture.players.last() }
            controller.setMediaItem(MediaItem.fromUri("content://test/controller.flac")); controller.prepare(); controller.play()
            await { fixture.players.last().isPlaying }
            assertTrue(controller.isConnected)
            controller.pause(); await { !fixture.players.last().playWhenReady }
        } finally {
            MediaController.releaseFuture(future)
            service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            await { fixture.engines.all { it.awaitRelease(5) } }
        }
    }
    @Test fun connectedControllerStopDuringNativeReleaseDoesNotRestartPlayback() {
        val gate = CountDownLatch(1); val fixture = Fixture(gate)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get(5, TimeUnit.SECONDS)
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE); await { fixture.created.size == 2 }
            controller.setMediaItem(MediaItem.fromUri("content://test/stop.flac")); controller.prepare(); controller.play()
            await { fixture.players.last().isPlaying }
            service.get().selectEngine(PlaybackCoordinator.Engine.STANDARD); await { fixture.closes.get() > 0 }
            controller.stop(); shadowOf(Looper.getMainLooper()).idle()
            gate.countDown(); await { fixture.created.size == 3 }
            assertFalse(fixture.players.last().playWhenReady)
        } finally { gate.countDown(); MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null; await { fixture.engines.all { it.awaitRelease(5) } } }
    }
    @Test fun transitionWaitsForNativeCleanupAndRapidRequestCannotActivateObsoleteEngine() {
        val gate = CountDownLatch(1); val fixture = Fixture(gate)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        try {
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE)
            await { fixture.created.size == 2 }
            val session = service.get().sessionForTesting!!
            session.player.setMediaItem(MediaItem.fromUri("content://test/a.flac")); session.player.prepare(); session.player.play()
            await { session.player.isPlaying }
            service.get().selectEngine(PlaybackCoordinator.Engine.STANDARD)
            await { fixture.closes.get() > 0 }
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(2, fixture.created.size)
            gate.countDown()
            await { fixture.created.size == 3 }
            assertEquals(PlaybackCoordinator.Engine.NATIVE, fixture.created.last())
        } finally { gate.countDown(); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null; await { fixture.engines.all { it.awaitRelease(5) } } }
    }
    @Test fun cleanupFailurePreventsReplacement() = cleanupPreventsReplacement(fail = true)
    @Test fun cleanupTimeoutPreventsReplacement() = cleanupPreventsReplacement(fail = false)
    @Test fun earlierStopCleanupFailureStillBlocksOwnershipTransfer() {
        val fixture = Fixture(failClose = true)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        try {
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE); await { fixture.created.size == 2 }
            val session = service.get().sessionForTesting!!
            session.player.setMediaItem(MediaItem.fromUri("content://test/a.flac")); session.player.prepare(); session.player.play()
            await { session.player.isPlaying }
            session.player.stop(); await { fixture.closes.get() == 1 }
            service.get().selectEngine(PlaybackCoordinator.Engine.STANDARD)
            await { fixture.players.last().releaseCompletion.isDone }
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(2, fixture.created.size)
            assertTrue(runCatching { fixture.players.last().releaseCompletion.get(); false }.getOrDefault(true))
        } finally { service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null }
    }
    @Test fun failedReleaseCannotBeClearedByRecreatingTheService() {
        val fixture = Fixture(failClose = true)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        var service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        try {
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE); await { fixture.created.size == 2 }
            val player = service.get().sessionForTesting!!.player
            player.setMediaItem(MediaItem.fromUri("content://test/a.flac")); player.prepare(); player.play()
            await { player.isPlaying }
            service.get().selectEngine(PlaybackCoordinator.Engine.STANDARD)
            await { fixture.players[1].releaseCompletion.isDone }
            shadowOf(Looper.getMainLooper()).idle()
            service.destroy()
            service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
            assertEquals(3, fixture.created.size)
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(3, fixture.created.size)
            service.destroy()
            service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(4, fixture.created.size)
        } finally { service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null }
    }
    @Test fun nativeToStandardWaitsUntilOutputIsClosed() {
        val gate = CountDownLatch(1); val fixture = Fixture(gate)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        try {
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE); await { fixture.created.size == 2 }
            val session = service.get().sessionForTesting!!
            session.player.setMediaItem(MediaItem.fromUri("content://test/a.flac")); session.player.prepare(); session.player.play()
            await { session.player.isPlaying }
            service.get().selectEngine(PlaybackCoordinator.Engine.STANDARD); await { fixture.closes.get() == 1 }
            assertEquals(2, fixture.created.size)
            gate.countDown(); await { fixture.created.size == 3 && session.player === fixture.players.last() }
            assertEquals(PlaybackCoordinator.Engine.STANDARD, fixture.created.last())
        } finally { gate.countDown(); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null; await { fixture.engines.all { it.awaitRelease(5) } } }
    }
    @Test fun shutdownDuringTransitionDoesNotActivateReplacement() {
        val gate = CountDownLatch(1); val fixture = Fixture(gate)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        try {
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE); await { fixture.created.size == 2 }
            val session = service.get().sessionForTesting!!
            session.player.setMediaItem(MediaItem.fromUri("content://test/a.flac")); session.player.prepare(); session.player.play()
            await { session.player.isPlaying }
            service.get().selectEngine(PlaybackCoordinator.Engine.STANDARD); await { fixture.closes.get() == 1 }
            service.destroy(); gate.countDown()
            await { fixture.engines.all { it.awaitRelease(5) } }
            assertEquals(2, fixture.created.size)
        } finally { gate.countDown(); AuroraPlaybackService.engineFactoryForTesting = null }
    }
    @Test fun stopDuringTransitionDoesNotRestorePlayIntent() {
        val gate = CountDownLatch(1); val fixture = Fixture(gate)
        lateinit var coordinator: PlaybackCoordinator
        coordinator = PlaybackCoordinator(fixture::create, {})
        try {
            coordinator.select(PlaybackCoordinator.Engine.NATIVE); await { fixture.created.size == 2 }
            val player = coordinator.active.player
            player.setMediaItem(MediaItem.fromUri("content://test/a.flac")); player.prepare(); player.play()
            await { player.isPlaying }
            coordinator.select(PlaybackCoordinator.Engine.STANDARD); await { fixture.closes.get() == 1 }
            coordinator.cancelPendingPlayback(); gate.countDown()
            await { fixture.created.size == 3 }
            assertFalse(coordinator.active.player.playWhenReady)
            assertEquals(Player.STATE_IDLE, coordinator.active.player.playbackState)
        } finally { gate.countDown(); coordinator.close(); await { fixture.engines.all { it.awaitRelease(5) } } }
    }
    @Test fun confirmedLateMixerCleanupRecoversCoordinatorWithoutResumingPlayback() {
        val confirmed = com.google.common.util.concurrent.SettableFuture.create<Void>()
        val creates = mutableListOf<PlaybackCoordinator.Engine>()
        val closed = AtomicInteger()
        val engines = mutableListOf<NativeAudioTrackEngine>()
        var published: Player? = null
        val coordinator = PlaybackCoordinator({ kind ->
            creates.add(kind)
            val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
                override val format = PcmFormat(96000, 24, 2)
                override fun read(bytes: Int) = ByteArray(6)
                override fun seek(frame: Long) {}
                override fun close() {}
            } }, { object : StreamingOutput {
                override fun play() {}
                override fun pause() {}
                override fun flush() {}
                override fun write(data: ByteArray, offset: Int, size: Int) = 0
                override fun presentedFrames() = 0L
                override fun close() { closed.incrementAndGet(); if (!confirmed.isDone) throw UnsafeMixerCleanupException() }
                override fun cleanupRecovery() = confirmed
            } })
            engines.add(engine)
            val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
            PlaybackCoordinator.OwnedPlayer(player, { player.release(); player.releaseCompletion }, { player.ownershipRecovery })
        }, { published = it })
        try {
            coordinator.select(PlaybackCoordinator.Engine.NATIVE)
            await { coordinator.activeEngine == PlaybackCoordinator.Engine.NATIVE }
            val old = coordinator.active.player
            old.setMediaItem(MediaItem.fromUri("content://test/high.flac")); old.prepare(); old.play()
            await { old.isPlaying }
            coordinator.select(PlaybackCoordinator.Engine.STANDARD)
            await { coordinator.transitionError != null }
            assertEquals(2, creates.size)
            assertFalse(confirmed.isDone)
            coordinator.select(PlaybackCoordinator.Engine.STANDARD)
            assertEquals(2, creates.size)
            confirmed.set(null)
            await { coordinator.transitionError == null && coordinator.activeEngine == PlaybackCoordinator.Engine.STANDARD }
            assertEquals(3, creates.size)
            assertFalse(published!!.playWhenReady)
            assertFalse(published!!.isPlaying)
            assertTrue(closed.get() >= 2)
        } finally { confirmed.set(null); coordinator.close() }
    }

    private fun cleanupPreventsReplacement(fail: Boolean) {
        val gate = CountDownLatch(if (fail) 0 else 1); val fixture = Fixture(gate, fail, 100)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        try {
            service.get().selectEngine(PlaybackCoordinator.Engine.NATIVE); await { fixture.created.size == 2 }
            val session = service.get().sessionForTesting!!
            session.player.setMediaItem(MediaItem.fromUri("content://test/a.flac")); session.player.prepare(); session.player.play()
            await { session.player.isPlaying }
            service.get().selectEngine(PlaybackCoordinator.Engine.STANDARD)
            await { fixture.closes.get() > 0 && fixture.players.last().releaseCompletion.isDone }
            await { session.player.playerError != null }
            assertTrue(session.player.playerError!!.message!!.contains(if (fail) "AudioTrack release cleanup failed" else "timed out"))
            assertEquals(2, fixture.created.size)
            assertTrue(runCatching { fixture.players.last().releaseCompletion.get(); false }.getOrDefault(true))
            gate.countDown(); service.get().selectEngine(PlaybackCoordinator.Engine.STANDARD)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(2, fixture.created.size)
        } finally { gate.countDown(); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null }
    }
}
