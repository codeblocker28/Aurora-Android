package dev.aurora.player.nativeaudio

import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import android.net.Uri
import androidx.media3.common.C
import java.io.File

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class NativeFlacPlayerTest {
    private class Decoder : StreamingDecoder {
        override val format = PcmFormat(48000, 16, 2)
        @Volatile var seeked = -1L
        @Volatile var closed = false
        override fun read(bytes: Int) = ByteArray(4096)
        override fun seek(frame: Long) { seeked = frame }
        override fun close() { closed = true }
    }
    private class Output : StreamingOutput {
        @Volatile var closed = false
        override fun play() {}
        override fun pause() {}
        override fun flush() {}
        override fun write(data: ByteArray, offset: Int, size: Int) = 0
        override fun presentedFrames() = 0L
        override fun close() { closed = true }
    }
    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
        while (!condition()) {
            shadowOf(Looper.getMainLooper()).idleFor(210, TimeUnit.MILLISECONDS)
            if (System.nanoTime() > deadline) fail("Timed out waiting for adapter state")
            Thread.sleep(5)
        }
    }
    @Test fun actualAdapterPreparesPlaysPausesSeeksAndReleases() {
        val decoder = Decoder(); val output = Output()
        val engine = NativeAudioTrackEngine({ decoder }, { output })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        val item = MediaItem.Builder().setMediaId("fixture").setUri("content://test/audio.flac").build()
        player.setMediaItem(item)
        assertEquals("fixture", player.currentMediaItem?.mediaId)
        player.prepare()
        await { player.playbackState == Player.STATE_READY }
        assertFalse(player.isPlaying)
        player.play()
        await { player.isPlaying }
        player.seekTo(1000)
        await { decoder.seeked == 48000L }
        player.pause()
        await { !player.playWhenReady && engine.snapshot.state == NativePlaybackState.PAUSED }
        player.play()
        await { player.isPlaying }
        player.stop()
        await { engine.snapshot.state == NativePlaybackState.STOPPED }
        player.release()
        await { engine.snapshot.state == NativePlaybackState.RELEASED }
        assertTrue(decoder.closed); assertTrue(output.closed)
    }
    @Test fun nativeDecoderFailurePropagatesToPlayer() {
        val engine = NativeAudioTrackEngine({ throw java.io.IOException("bad FLAC") }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        player.setMediaItem(MediaItem.fromUri("content://test/bad.flac"))
        player.prepare()
        await { player.playerError != null }
        assertEquals(Player.STATE_IDLE, player.playbackState)
        assertTrue(player.playerError!!.message!!.contains("bad FLAC"))
        player.release()
        await { engine.snapshot.state == NativePlaybackState.RELEASED }
    }

    @Test fun endOfStreamIsReportedAndStopReleasesDecoder() {
        val output = Output()
        val engine = NativeAudioTrackEngine({ object : StreamingDecoder {
            override val format = PcmFormat(44100, 16, 2)
            override fun read(bytes: Int) = byteArrayOf()
            override fun seek(frame: Long) {}
            override fun close() {}
        } }, { output })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        player.setMediaItem(MediaItem.fromUri("content://test/empty.flac"))
        player.prepare(); player.play()
        await { player.playbackState == Player.STATE_ENDED }
        assertFalse(player.isPlaying)
        assertTrue(output.closed)
        player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED }
    }

    @Test fun playThenPauseDuringBlockedInitializationDoesNotStartOutput() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1)
        val decoder = Decoder(); val starts = AtomicInteger()
        val output = object : StreamingOutput {
            override fun play() { starts.incrementAndGet() }
            override fun pause() {}
            override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = 0
            override fun presentedFrames() = 0L
            override fun close() {}
        }
        val engine = NativeAudioTrackEngine({ entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)); decoder }, { output })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/slow.flac")); player.prepare()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            await { player.playbackState == Player.STATE_BUFFERING }
            player.play(); player.pause(); proceed.countDown()
            await { engine.snapshot.state == NativePlaybackState.PAUSED }
            assertEquals(0, starts.get()); assertFalse(player.isPlaying)
        } finally { proceed.countDown(); player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun durationFromStreamInfoAndUnknownDuration() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File.createTempFile("aurora-streaminfo", ".flac", context.cacheDir)
        val data = ByteArray(42)
        byteArrayOf(102, 76, 97, 67, 0, 0, 0, 34).copyInto(data)
        val packed = (48000L shl 44) or (1L shl 41) or (15L shl 36) or 96000L
        for (i in 0..7) data[18 + i] = (packed ushr ((7 - i) * 8)).toByte()
        file.writeBytes(data)
        val engine = NativeAudioTrackEngine({ Decoder() }, { Output() })
        val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine)
        try {
            player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file))); player.prepare()
            await { player.duration == 2000L }
            player.stop()
            player.setMediaItem(MediaItem.fromUri("content://test/unknown.flac")); player.prepare()
            await { player.currentMediaItem?.localConfiguration?.uri?.toString()?.contains("unknown") == true }
            assertEquals(C.TIME_UNSET, player.duration)
        } finally { player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED }; file.delete() }
    }

    @Test fun streamInfoDurationRejectsMalformedAndUnavailableMetadata() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        fun streamInfo(rate: Long = 48000, samples: Long = 96000): ByteArray {
            val data = ByteArray(42)
            byteArrayOf(102, 76, 97, 67, 0, 0, 0, 34).copyInto(data)
            val packed = (rate shl 44) or (1L shl 41) or (15L shl 36) or samples
            for (i in 0..7) data[18 + i] = (packed ushr ((7 - i) * 8)).toByte()
            return data
        }
        val cases = listOf(
            Triple("valid", streamInfo(), 2000L),
            Triple("unknown samples", streamInfo(samples = 0), C.TIME_UNSET),
            Triple("invalid marker", streamInfo().apply { this[0] = 0 }, C.TIME_UNSET),
            Triple("wrong block type", streamInfo().apply { this[4] = 1 }, C.TIME_UNSET),
            Triple("wrong block length", streamInfo().apply { this[7] = 33 }, C.TIME_UNSET),
            Triple("truncated block", streamInfo().copyOf(26), C.TIME_UNSET),
            Triple("zero rate", streamInfo(rate = 0), C.TIME_UNSET),
            Triple("invalid rate", streamInfo(rate = 655351), C.TIME_UNSET),
            Triple("unavailable input", null, C.TIME_UNSET)
        )
        val executor = Executors.newSingleThreadExecutor()
        val engine = NativeAudioTrackEngine({ Decoder() }, { Output() })
        val player = NativeFlacPlayer(context, Looper.getMainLooper(), engine, executor = executor)
        val files = mutableListOf<File>()
        try {
            for ((name, data, expected) in cases) {
                val uri = if (data == null) Uri.parse("content://test/unavailable.flac") else {
                    val file = File.createTempFile("aurora-streaminfo", ".flac", context.cacheDir)
                    files.add(file); file.writeBytes(data); Uri.fromFile(file)
                }
                player.setMediaItem(MediaItem.fromUri(uri)); player.prepare()
                // The sentinel runs after the metadata task has posted its result to the application Looper.
                executor.submit {}.get(5, TimeUnit.SECONDS)
                shadowOf(Looper.getMainLooper()).idle()
                assertEquals(name, uri, player.currentMediaItem?.localConfiguration?.uri)
                assertEquals(name, expected, player.duration)
                assertNull(name, player.playerError)
            }
        } finally {
            player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED }
            files.forEach { it.delete() }
        }
    }

    @Test fun releaseDuringInitializationReturnsWithoutBlockingLooperAndClosesDecoder() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1); val decoder = Decoder()
        val engine = NativeAudioTrackEngine({ entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)); decoder }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        player.setMediaItem(MediaItem.fromUri("content://test/slow.flac")); player.prepare()
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        player.release()
        assertFalse(decoder.closed)
        proceed.countDown()
        await { engine.snapshot.state == NativePlaybackState.RELEASED }
        assertTrue(decoder.closed)
    }

    @Test fun listenerObservesStateAndPositionUsesPresentedFrames() {
        val decoder = Decoder()
        val output = object : StreamingOutput {
            override fun play() {}
            override fun pause() {}
            override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = size
            override fun presentedFrames() = 4800L
            override fun close() {}
        }
        val engine = NativeAudioTrackEngine({ decoder }, { output })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        val states = mutableListOf<Int>(); val playing = mutableListOf<Boolean>()
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) { states.add(playbackState) }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing.add(isPlaying) }
        }
        player.addListener(listener)
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/position.flac")); player.prepare(); player.play()
            await { player.isPlaying && engine.snapshot.writtenFrames > 4800 && player.currentPosition == 100L }
            assertTrue(engine.snapshot.writtenFrames > engine.snapshot.presentedFrames)
            assertEquals(100L, player.currentPosition)
            player.pause(); await { !player.isPlaying }
            assertTrue(states.contains(Player.STATE_READY)); assertTrue(playing.contains(true)); assertTrue(playing.contains(false))
        } finally { player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun latestSeekDuringInitializationUsesNewDecoderRate() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1); val decoder = Decoder()
        val engine = NativeAudioTrackEngine({ entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)); decoder }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/wait.flac")); player.prepare()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            player.seekTo(500); player.seekTo(1500)
            proceed.countDown()
            await { decoder.seeked == 72000L }
            assertEquals(NativePlaybackState.PAUSED, engine.snapshot.state)
        } finally { proceed.countDown(); player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun obsoleteInitializationFailureDoesNotOverrideNewItem() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1)
        val engine = NativeAudioTrackEngine({ uri ->
            if (uri.endsWith("old.flac")) { entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)); throw java.io.IOException("obsolete failure") }
            Decoder()
        }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/old.flac")); player.prepare()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            player.setMediaItem(MediaItem.fromUri("content://test/new.flac")); player.prepare()
            proceed.countDown()
            await { player.currentMediaItem?.localConfiguration?.uri.toString().endsWith("new.flac") && player.playbackState == Player.STATE_READY }
            assertNull(player.playerError)
        } finally { proceed.countDown(); player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun transientMixerCleanupIsConfirmedBeforeAdapterReleaseSucceeds() {
        val attempts = AtomicInteger()
        val decoder = Decoder()
        val output = object : StreamingOutput {
            override fun play() {}
            override fun pause() {}
            override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = 0
            override fun presentedFrames() = 0L
            override fun close() { if (attempts.incrementAndGet() == 1) throw UnsafeMixerCleanupException() }
        }
        val engine = NativeAudioTrackEngine({ decoder }, { output })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        player.setMediaItem(MediaItem.fromUri("content://test/cleanup-retry.flac")); player.prepare()
        await { engine.snapshot.state == NativePlaybackState.PAUSED }
        player.release()
        player.releaseCompletion.get(5, TimeUnit.SECONDS)
        assertEquals(2, attempts.get())
        assertTrue(decoder.closed)
        assertTrue(engine.awaitRelease(1000))
    }

    @Test fun cleanupFailureIsExposedToOwnershipCoordinator() {
        val decoder = Decoder(); val closeAttempted = CountDownLatch(1)
        val output = object : StreamingOutput {
            override fun play() {}
            override fun pause() {}
            override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = 0
            override fun presentedFrames() = 0L
            override fun close() { closeAttempted.countDown(); throw java.io.IOException("cleanup failure") }
        }
        val engine = NativeAudioTrackEngine({ decoder }, { output })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        player.setMediaItem(MediaItem.fromUri("content://test/cleanup.flac")); player.prepare()
        await { engine.snapshot.state == NativePlaybackState.PAUSED }
        player.release()
        assertTrue(closeAttempted.await(5, TimeUnit.SECONDS))
        try { player.releaseCompletion.get(5, TimeUnit.SECONDS); fail("Cleanup failure must not permit handoff") }
        catch (_: java.util.concurrent.ExecutionException) {}
        assertTrue(decoder.closed)
        assertFalse(engine.awaitRelease(1000))
    }

    @Test fun releaseTimeoutRemainsFailureAfterLateCleanup() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1)
        val engine = NativeAudioTrackEngine({ entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)); Decoder() }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine, 50)
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/blocked.flac")); player.prepare()
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            player.release(); player.release()
            try { player.releaseCompletion.get(5, TimeUnit.SECONDS); fail("Timeout must not permit handoff") }
            catch (_: java.util.concurrent.ExecutionException) {}
            proceed.countDown(); assertTrue(engine.awaitRelease(5000))
            assertTrue(player.releaseCompletion.isDone)
            try { player.releaseCompletion.get(); fail("Late cleanup must not overwrite timeout") }
            catch (_: java.util.concurrent.ExecutionException) {}
        } finally { proceed.countDown() }
    }

    @Test fun pausedAndPlayingSeeksNotifyListenerOncePerRequest() {
        val decoder = Decoder(); val engine = NativeAudioTrackEngine({ decoder }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        val reasons = mutableListOf<Int>()
        val positions = mutableListOf<Pair<Long, Long>>()
        player.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { reasons.add(reason); positions.add(oldPosition.positionMs to newPosition.positionMs) }
        })
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/seek.flac")); player.prepare()
            await { player.playbackState == Player.STATE_READY }
            reasons.clear(); positions.clear(); player.seekTo(1000)
            await { decoder.seeked == 48000L }
            assertEquals(listOf(Player.DISCONTINUITY_REASON_SEEK), reasons)
            assertEquals(listOf(0L to 1000L), positions)
            player.play(); await { player.isPlaying && player.currentPosition == 1000L }; reasons.clear(); positions.clear()
            player.seekTo(2000); await { decoder.seeked == 96000L }
            assertEquals(listOf(Player.DISCONTINUITY_REASON_SEEK), reasons)
            assertEquals(listOf(1000L to 2000L), positions)
        } finally { player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun stopDuringInitializationDiscardsPendingSeek() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1); val decoder = Decoder()
        val engine = NativeAudioTrackEngine({ entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)); decoder }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/old.flac")); player.prepare()
            assertTrue(entered.await(5, TimeUnit.SECONDS)); player.seekTo(1500); player.stop(); proceed.countDown()
            await { engine.snapshot.state == NativePlaybackState.STOPPED }
            assertEquals(-1L, decoder.seeked); assertEquals(Player.STATE_IDLE, player.playbackState); assertFalse(player.isPlaying)
        } finally { proceed.countDown(); player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun deferredSeekNotifiesOnceAndReplacementDiscardsIt() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1); val old = Decoder(); val next = Decoder()
        val engine = NativeAudioTrackEngine({ uri -> if (uri.endsWith("old.flac")) { entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)); old } else next }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        val reasons = mutableListOf<Int>()
        val positions = mutableListOf<Pair<Long, Long>>()
        player.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) { reasons.add(reason); positions.add(oldPosition.positionMs to newPosition.positionMs) }
        })
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/old.flac")); player.prepare()
            assertTrue(entered.await(5, TimeUnit.SECONDS)); reasons.clear(); positions.clear()
            player.seekTo(1500)
            assertEquals(listOf(Player.DISCONTINUITY_REASON_SEEK), reasons)
            assertEquals(listOf(0L to 1500L), positions)
            player.setMediaItem(MediaItem.fromUri("content://test/new.flac")); player.prepare()
            reasons.clear(); proceed.countDown()
            await { player.currentMediaItem?.localConfiguration?.uri.toString().endsWith("new.flac") && player.playbackState == Player.STATE_READY }
            assertEquals(-1L, old.seeked); assertEquals(-1L, next.seeked)
            assertFalse(reasons.contains(Player.DISCONTINUITY_REASON_SEEK)); assertNull(player.playerError)
        } finally { proceed.countDown(); player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun stopAndReprepareDuringInitializationCannotStartObsoleteAudio() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1); val opens = AtomicInteger(); val starts = AtomicInteger()
        val engine = NativeAudioTrackEngine({
            if (opens.incrementAndGet() == 1) { entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)) }
            Decoder()
        }, { object : StreamingOutput {
            override fun play() { starts.incrementAndGet() }
            override fun pause() {}
            override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = 0
            override fun presentedFrames() = 0L
            override fun close() {}
        } })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/old.flac")); player.play(); player.prepare()
            assertTrue(entered.await(5, TimeUnit.SECONDS)); player.stop(); player.prepare(); proceed.countDown()
            await { opens.get() == 2 && player.playbackState == Player.STATE_READY }
            assertFalse(player.isPlaying); assertFalse(player.playWhenReady); assertEquals(0, starts.get())
        } finally { proceed.countDown(); player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun releaseDuringInitializationDoesNotStartObsoleteAudio() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1); val starts = AtomicInteger()
        val engine = NativeAudioTrackEngine({ entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)); Decoder() }, { object : StreamingOutput {
            override fun play() { starts.incrementAndGet() }
            override fun pause() {}
            override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = 0
            override fun presentedFrames() = 0L
            override fun close() {}
        } })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        val notifications = AtomicInteger()
        player.addListener(object : Player.Listener { override fun onPlaybackStateChanged(playbackState: Int) { notifications.incrementAndGet() } })
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/old.flac")); player.play(); player.prepare()
            assertTrue(entered.await(5, TimeUnit.SECONDS)); player.release(); val afterRelease = notifications.get(); proceed.countDown()
            await { engine.snapshot.state == NativePlaybackState.RELEASED }
            assertEquals(0, starts.get())
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            assertEquals(afterRelease, notifications.get())
        } finally { proceed.countDown() }
    }

    @Test fun pausedSeekRetainsRequestedPositionUntilNativeAcknowledges() = verifySeekAcknowledgment(false)
    @Test fun playingSeekRetainsRequestedPositionUntilNativeAcknowledges() = verifySeekAcknowledgment(true)

    private fun verifySeekAcknowledgment(playing: Boolean) {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1)
        val decoder = object : StreamingDecoder {
            override val format = PcmFormat(48000, 16, 2)
            override fun read(bytes: Int) = ByteArray(4096)
            override fun seek(frame: Long) { assertEquals(48000L, frame); entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)) }
            override fun close() {}
        }
        val engine = NativeAudioTrackEngine({ decoder }, { Output() })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        val events = mutableListOf<Triple<Long, Long, Int>>()
        player.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                events.add(Triple(oldPosition.positionMs, newPosition.positionMs, reason))
            }
        })
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/seek.flac")); player.prepare()
            await { player.playbackState == Player.STATE_READY }
            if (playing) { player.play(); await { player.isPlaying } }
            events.clear(); val oldPosition = player.currentPosition; player.seekTo(1000)
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            shadowOf(Looper.getMainLooper()).idleFor(400, TimeUnit.MILLISECONDS)
            assertEquals(1000L, player.currentPosition)
            assertEquals(1, events.size)
            assertTrue(events.single().first in oldPosition..(oldPosition + 50))
            assertEquals(1000L, events.single().second)
            assertEquals(Player.DISCONTINUITY_REASON_SEEK, events.single().third)
            proceed.countDown()
            await { engine.snapshot.completedSeekId != 0L && player.currentPosition == 1000L }
            assertEquals(48000L, engine.snapshot.presentedFrames)
            assertEquals(1, events.size)
        } finally { proceed.countDown(); player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }

    @Test fun stopWhileSeekIsBlockedDoesNotResumeObsoleteAudio() {
        val entered = CountDownLatch(1); val proceed = CountDownLatch(1); val starts = AtomicInteger()
        val decoder = object : StreamingDecoder {
            override val format = PcmFormat(48000, 16, 2)
            override fun read(bytes: Int) = ByteArray(4096)
            override fun seek(frame: Long) { entered.countDown(); check(proceed.await(5, TimeUnit.SECONDS)) }
            override fun close() {}
        }
        val engine = NativeAudioTrackEngine({ decoder }, { object : StreamingOutput {
            override fun play() { starts.incrementAndGet() }
            override fun pause() {}
            override fun flush() {}
            override fun write(data: ByteArray, offset: Int, size: Int) = 0
            override fun presentedFrames() = 0L
            override fun close() {}
        } })
        val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine)
        try {
            player.setMediaItem(MediaItem.fromUri("content://test/seek.flac")); player.prepare(); player.play()
            await { player.isPlaying }; player.seekTo(1000); assertTrue(entered.await(5, TimeUnit.SECONDS))
            player.stop(); proceed.countDown(); await { engine.snapshot.state == NativePlaybackState.STOPPED }
            assertEquals(1, starts.get()); assertFalse(player.isPlaying)
        } finally { proceed.countDown(); player.release(); await { engine.snapshot.state == NativePlaybackState.RELEASED } }
    }
}
