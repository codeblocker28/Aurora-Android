package dev.aurora.player.playback

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.test.core.app.ApplicationProvider
import dev.aurora.player.nativeaudio.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicInteger

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class QueuePlayerTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    @Before fun setup() { AuroraPlaybackService.clearOwnershipForTesting(); ExperimentalPlaybackPreference(context).enabled = true; AuroraPlaybackService.eligibilityOutputForTesting = { _, _, _ -> true }; AuroraPlaybackService.shuffleRandomForTesting = { kotlin.random.Random(721) } }
    @After fun cleanup() { AuroraPlaybackService.shuffleRandomForTesting = null }
    private fun await(test: () -> Boolean) {
        val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        while (!test()) { shadowOf(Looper.getMainLooper()).idleFor(210, TimeUnit.MILLISECONDS); if (System.nanoTime() > until) fail("Timed out"); Thread.sleep(5) }
        shadowOf(Looper.getMainLooper()).idle()
    }
    private fun file(flac: Boolean): File {
        val file = File.createTempFile("aurora-queue", if (flac) ".flac" else ".mp3", context.cacheDir)
        if (!flac) file.writeText("not flac") else {
            val b = ByteArray(42); byteArrayOf(102,76,97,67,0,0,0,34).copyInto(b)
            val packed = (48000L shl 44) or (1L shl 41) or (15L shl 36) or 96000L
            for (i in 0..7) b[18+i] = (packed ushr ((7-i)*8)).toByte()
            file.writeBytes(b)
        }
        return file
    }
    private class Fixture(val end: AtomicBoolean = AtomicBoolean(false), val closeGate: CountDownLatch? = null, val failClose: Boolean = false, val timeoutMs: Long = 10000, val readEntered: CountDownLatch? = null, val readGate: CountDownLatch? = null, val closeEntered: CountDownLatch? = null) {
        val created = mutableListOf<PlaybackCoordinator.Engine>()
        val engines = mutableListOf<NativeAudioTrackEngine>()
        val seeked = AtomicLong(-1)
        val openings = AtomicInteger()
        fun create(kind: PlaybackCoordinator.Engine): PlaybackCoordinator.OwnedPlayer {
            created.add(kind)
            val firstRead = AtomicBoolean(readEntered != null)
            val engine = NativeAudioTrackEngine({ openings.incrementAndGet(); object : StreamingDecoder {
                override val format = PcmFormat(48000, 16, 2)
                override fun read(bytes: Int): ByteArray {
                    if (firstRead.getAndSet(false)) { readEntered?.countDown(); readGate?.await(); return byteArrayOf() }
                    return if (end.getAndSet(false)) byteArrayOf() else ByteArray(4096)
                }
                override fun seek(frame: Long) { seeked.set(frame) }
                override fun close() { closeEntered?.countDown(); closeGate?.await(); if (failClose) throw java.io.IOException("cleanup failed") }
            } }, { object : StreamingOutput {
                private val frames = AtomicLong()
                override fun play() {}
                override fun pause() {}
                override fun flush() { frames.set(0) }
                override fun write(data: ByteArray, offset: Int, size: Int): Int { frames.addAndGet(size / 4L); return size }
                override fun presentedFrames() = frames.get()
                override fun close() {}
            } })
            engines.add(engine)
            val player = NativeFlacPlayer(ApplicationProvider.getApplicationContext(), Looper.getMainLooper(), engine, timeoutMs)
            return PlaybackCoordinator.OwnedPlayer(player) { player.release(); player.releaseCompletion }
        }
    }
    @Test fun repeatOneAndRepeatAllWorkOnBothEngineTypes() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val native = MediaItem.Builder().setMediaId("native").setUri(Uri.fromFile(f)).build()
            val standard = MediaItem.Builder().setMediaId("standard").setUri(Uri.fromFile(m)).build()
            controller.setMediaItems(listOf(native, standard), 0, 0); controller.prepare(); controller.play()
            await { controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            controller.repeatMode = Player.REPEAT_MODE_ONE; await { controller.repeatMode == Player.REPEAT_MODE_ONE }
            var previous = fixture.openings.get(); fixture.end.set(true)
            await { fixture.openings.get() > previous && controller.isPlaying }
            assertEquals(0, controller.currentMediaItemIndex); assertEquals(Player.REPEAT_MODE_ONE, controller.repeatMode)
            assertTrue(controller.hasNextMediaItem())
            controller.seekToNextMediaItem(); await { controller.currentMediaItemIndex == 1 && controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD }
            previous = fixture.openings.get(); fixture.end.set(true)
            await { fixture.openings.get() > previous && controller.isPlaying }
            assertEquals(1, controller.currentMediaItemIndex); assertFalse(controller.hasNextMediaItem())
            controller.repeatMode = Player.REPEAT_MODE_ALL; await { controller.repeatMode == Player.REPEAT_MODE_ALL }
            fixture.end.set(true)
            await { controller.currentMediaItemIndex == 0 && controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            assertEquals(Player.REPEAT_MODE_ALL, controller.repeatMode)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun singleItemRepeatAllReplaysAndModeChangesDoNotDuplicateCompletion() {
        val f = file(true); val fixture = Fixture(); AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(f))); controller.prepare(); controller.play()
            await { controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            controller.repeatMode = Player.REPEAT_MODE_ALL; controller.shuffleModeEnabled = true
            await { controller.repeatMode == Player.REPEAT_MODE_ALL && controller.shuffleModeEnabled }
            val previous = fixture.openings.get(); fixture.end.set(true)
            await { fixture.openings.get() > previous && controller.isPlaying }
            assertEquals(0, controller.currentMediaItemIndex); assertEquals(1, controller.mediaItemCount)
            controller.repeatMode = Player.REPEAT_MODE_OFF; controller.shuffleModeEnabled = false
            await { controller.repeatMode == Player.REPEAT_MODE_OFF && !controller.shuffleModeEnabled }
            fixture.end.set(true); await { controller.playbackState == Player.STATE_ENDED }
            val finalCount = fixture.openings.get(); shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            assertEquals(finalCount, fixture.openings.get())
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete()
        }
    }
    @Test fun shuffledRepeatAllAdvancesEachEntryOnceBeforeWrapping() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val same = MediaItem.Builder().setMediaId("duplicate").setUri(Uri.fromFile(f)).build()
            val other = MediaItem.Builder().setMediaId("other").setUri(Uri.fromFile(m)).build()
            controller.setMediaItems(listOf(same, other, same), 0, 0); controller.prepare(); controller.play()
            await { controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            controller.shuffleModeEnabled = true; controller.repeatMode = Player.REPEAT_MODE_ALL
            await { controller.shuffleModeEnabled && controller.repeatMode == Player.REPEAT_MODE_ALL }
            val initial = controller.currentMediaItemIndex; val visited = mutableListOf(initial)
            repeat(3) { step ->
                val expected = controller.nextMediaItemIndex
                fixture.end.set(true)
                await { controller.currentMediaItemIndex == expected && controller.isPlaying }
                if (step < 2) visited.add(expected) else assertEquals(initial, expected)
                assertTrue(controller.shuffleModeEnabled); assertEquals(Player.REPEAT_MODE_ALL, controller.repeatMode)
            }
            assertEquals(setOf(0, 1, 2), visited.toSet())
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun shuffleTimelineAndControllerTraversalStayConsistentAcrossEngines() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val a = MediaItem.Builder().setMediaId("duplicate").setUri(Uri.fromFile(f)).build()
            val b = MediaItem.Builder().setMediaId("other").setUri(Uri.fromFile(m)).build()
            val modeEvents = mutableListOf<String>()
            controller.addListener(object : Player.Listener {
                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) { modeEvents.add("shuffle=$shuffleModeEnabled") }
                override fun onRepeatModeChanged(repeatMode: Int) { modeEvents.add("repeat=$repeatMode") }
            })
            controller.setMediaItems(listOf(a, b, a, b), 2, 0); controller.prepare()
            await { controller.currentMediaItemIndex == 2 && controller.playbackState == Player.STATE_READY }
            controller.seekTo(1000); await { fixture.seeked.get() == 48000L && controller.currentPosition == 1000L }
            controller.shuffleModeEnabled = true
            await { controller.shuffleModeEnabled && "shuffle=true" in modeEvents }
            assertEquals(2, controller.currentMediaItemIndex); assertEquals(1000L, controller.currentPosition)
            controller.addMediaItem(0, b); await { controller.mediaItemCount == 5 && controller.currentMediaItemIndex == 3 }
            assertEquals(1000L, controller.currentPosition)
            controller.removeMediaItem(0); await { controller.mediaItemCount == 4 && controller.currentMediaItemIndex == 2 }
            val timeline = controller.currentTimeline
            val order = mutableListOf<Int>(); var next = timeline.getFirstWindowIndex(true)
            while (next != androidx.media3.common.C.INDEX_UNSET) { order.add(next); next = timeline.getNextWindowIndex(next, Player.REPEAT_MODE_OFF, true) }
            assertEquals(4, order.size); assertEquals(setOf(0, 1, 2, 3), order.toSet())
            assertNotEquals(timeline.getWindow(0, androidx.media3.common.Timeline.Window()).uid, timeline.getWindow(2, androidx.media3.common.Timeline.Window()).uid)
            controller.repeatMode = Player.REPEAT_MODE_ALL
            await { controller.repeatMode == Player.REPEAT_MODE_ALL && "repeat=${Player.REPEAT_MODE_ALL}" in modeEvents }
            controller.seekTo(order.first(), 0)
            await { controller.currentMediaItemIndex == order.first() && controller.playbackState == Player.STATE_READY }
            for (expected in order.drop(1) + order.first()) {
                assertEquals(expected, controller.nextMediaItemIndex)
                controller.seekToNextMediaItem()
                await { controller.currentMediaItemIndex == expected && controller.playbackState == Player.STATE_READY }
                assertEquals(if (expected % 2 == 0) PlaybackCoordinator.Engine.NATIVE else PlaybackCoordinator.Engine.STANDARD, service.get().engineForTesting)
                assertTrue(controller.shuffleModeEnabled); assertEquals(Player.REPEAT_MODE_ALL, controller.repeatMode)
            }
            assertEquals(order.last(), controller.previousMediaItemIndex)
            controller.seekToPreviousMediaItem(); await { controller.currentMediaItemIndex == order.last() }
            controller.shuffleModeEnabled = false; await { !controller.shuffleModeEnabled }
            assertEquals((controller.currentMediaItemIndex + 1) % 4, controller.nextMediaItemIndex)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun cleanupFailureBlocksNavigationToOtherEngine() = blockedCleanup(true)
    @Test fun cleanupTimeoutBlocksNavigationToOtherEngine() = blockedCleanup(false)
    @Test fun queueDoesNotReportPlayingWhenEngineHasNotStarted() {
        val fixture = Fixture(); val owned = fixture.create(PlaybackCoordinator.Engine.NATIVE)
        val player = owned.player
        val item = MediaItem.fromUri("content://test/paused.flac")
        val queue = QueuePlayer(Looper.getMainLooper(), { _, _, _ -> }, {})
        try {
            player.setMediaItem(item); player.prepare()
            await { player.playbackState == Player.STATE_READY }
            queue.attach(player); queue.seed(listOf(item), 0, 0, true, true)
            assertTrue(queue.playWhenReady)
            assertFalse(queue.isPlaying)
        } finally {
            queue.close(); owned.release(); await { fixture.engines.all { it.awaitRelease(5) } }
        }
    }
    @Test fun equalSeedsProduceEqualStableShuffleOrders() {
        fun shuffled(): List<Int> {
            val queue = QueuePlayer(Looper.getMainLooper(), { _, _, _ -> }, {}, kotlin.random.Random(1234))
            try {
                val item = MediaItem.fromUri("content://test/a.flac")
                queue.seed(listOf(item, item, item, item, item), 2, 0, false, false)
                queue.shuffleModeEnabled = true
                val timeline = queue.currentTimeline; val order = mutableListOf<Int>(); var at = timeline.getFirstWindowIndex(true)
                while (at != androidx.media3.common.C.INDEX_UNSET) { order.add(at); at = timeline.getNextWindowIndex(at, Player.REPEAT_MODE_OFF, true) }
                queue.shuffleModeEnabled = true
                val after = queue.currentTimeline; val again = mutableListOf<Int>(); at = after.getFirstWindowIndex(true)
                while (at != androidx.media3.common.C.INDEX_UNSET) { again.add(at); at = after.getNextWindowIndex(at, Player.REPEAT_MODE_OFF, true) }
                assertEquals(order, again); assertEquals(2, queue.currentMediaItemIndex)
                return order
            } finally { queue.close() }
        }
        val first = shuffled(); assertEquals(5, first.toSet().size); assertEquals(first, shuffled())
    }
    @Test fun queueMutationsPreserveSurvivingShuffleTraversalAndCurrentItem() {
        val item = MediaItem.fromUri("content://test/duplicate.flac")
        val other = MediaItem.fromUri("content://test/other.mp3")
        val queue = QueuePlayer(Looper.getMainLooper(), { _, _, _ -> }, {}, kotlin.random.Random(1234))
        fun order(): List<Any> {
            val timeline = queue.currentTimeline; val window = androidx.media3.common.Timeline.Window()
            val result = mutableListOf<Any>(); var i = timeline.getFirstWindowIndex(true)
            while (i != androidx.media3.common.C.INDEX_UNSET) { result.add(timeline.getWindow(i, window).uid); i = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true) }
            return result
        }
        try {
            queue.seed(listOf(item, item, other, item), 1, 4500, false, false)
            queue.shuffleModeEnabled = true
            val original = order(); val currentUid = queue.currentTimeline.getWindow(queue.currentMediaItemIndex, androidx.media3.common.Timeline.Window()).uid
            val removedUid = queue.currentTimeline.getWindow(0, androidx.media3.common.Timeline.Window()).uid
            queue.removeMediaItem(0)
            assertEquals(original.filterNot { it == removedUid }, order())
            queue.addMediaItem(other)
            assertEquals(original.filterNot { it == removedUid }, order().dropLast(1))
            val beforeMove = order(); queue.moveMediaItem(0, 2)
            assertEquals(beforeMove, order())
            assertEquals(currentUid, queue.currentTimeline.getWindow(queue.currentMediaItemIndex, androidx.media3.common.Timeline.Window()).uid)
            assertEquals(4500L, queue.currentPosition)
        } finally { queue.close() }
    }
    @Test fun controllerReconnectKeepsModesAndServiceCanBeRecreated() {
        val f = file(true); val fixture = Fixture(); AuroraPlaybackService.engineFactoryForTesting = fixture::create
        var service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        var future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val item = MediaItem.fromUri(Uri.fromFile(f))
            controller.setMediaItems(listOf(item, item), 1, 0); controller.prepare(); controller.play()
            await { controller.currentMediaItemIndex == 1 && controller.isPlaying }
            controller.shuffleModeEnabled = true; controller.repeatMode = Player.REPEAT_MODE_ONE
            await { controller.shuffleModeEnabled && controller.repeatMode == Player.REPEAT_MODE_ONE }
            MediaController.releaseFuture(future)
            future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
            await { future.isDone }; val reconnected = future.get()
            await { reconnected.mediaItemCount == 2 && reconnected.shuffleModeEnabled && reconnected.repeatMode == Player.REPEAT_MODE_ONE }
            assertEquals(1, reconnected.currentMediaItemIndex)
            MediaController.releaseFuture(future); service.destroy()
            await { fixture.engines.all { it.awaitRelease(5) } }
            service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
            future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
            await { future.isDone }; val recreated = future.get()
            assertTrue(recreated.isConnected); assertEquals(0, recreated.mediaItemCount)
            assertFalse(recreated.shuffleModeEnabled); assertEquals(Player.REPEAT_MODE_OFF, recreated.repeatMode)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete()
        }
    }
    @Test fun queueProjectionTracksDuplicatesShuffleAdvanceSwitchAndReconnect() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        var future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; var controller = future.get()
            assertTrue(QueueProjection.entries(controller).isEmpty())
            val metadata = androidx.media3.common.MediaMetadata.Builder().setTitle("Same song").setArtist("Artist").setArtworkUri(Uri.parse("content://test/art")).setDurationMs(124000L).build()
            val duplicate = MediaItem.Builder().setMediaId("same").setUri(Uri.fromFile(f)).setMediaMetadata(metadata).build()
            val other = MediaItem.Builder().setMediaId("other").setUri(Uri.fromFile(m)).setMediaMetadata(androidx.media3.common.MediaMetadata.Builder().setTitle("Other").build()).build()
            controller.setMediaItems(listOf(duplicate, other, duplicate), 0, 0); controller.prepare(); controller.play()
            await { controller.isPlaying && controller.mediaItemCount == 3 && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            var rows = QueueProjection.entries(controller)
            assertEquals(listOf(0, 1, 2), rows.map { it.index }); assertEquals(listOf(true, false, false), rows.map { it.isCurrent })
            assertEquals("Same song", rows[0].title); assertEquals("Artist", rows[0].artist); assertEquals("content://test/art", rows[0].artworkUri)
            assertEquals(124000L, rows[2].durationMs)
            val signature = QueueProjection.signature(controller)
            assertTrue(QueueProjection.select(controller, 2, signature))
            await { controller.currentMediaItemIndex == 2 && controller.isPlaying }
            rows = QueueProjection.entries(controller)
            assertEquals(2, rows.single { it.isCurrent }.index); assertEquals("same", rows[0].mediaId); assertEquals("same", rows[2].mediaId)
            controller.shuffleModeEnabled = true; await { controller.shuffleModeEnabled }
            val timeline = controller.currentTimeline; val shuffled = mutableListOf<Int>(); var at = timeline.getFirstWindowIndex(true)
            while (at != androidx.media3.common.C.INDEX_UNSET) { shuffled.add(at); at = timeline.getNextWindowIndex(at, Player.REPEAT_MODE_OFF, true) }
            assertEquals(shuffled, QueueProjection.entries(controller).map { it.index })
            assertTrue(QueueProjection.select(controller, 1, QueueProjection.signature(controller)))
            await { controller.currentMediaItemIndex == 1 && controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD }
            assertEquals(1, QueueProjection.entries(controller).single { it.isCurrent }.index)
            controller.shuffleModeEnabled = false; await { !controller.shuffleModeEnabled }
            fixture.end.set(true); await { controller.currentMediaItemIndex == 2 && controller.isPlaying }
            assertEquals(2, QueueProjection.entries(controller).single { it.isCurrent }.index)
            MediaController.releaseFuture(future)
            future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
            await { future.isDone }; controller = future.get()
            await { QueueProjection.entries(controller).size == 3 }
            assertEquals(2, QueueProjection.entries(controller).single { it.isCurrent }.index)
            val old = QueueProjection.signature(controller)
            controller.addMediaItem(other); await { controller.mediaItemCount == 4 }
            assertFalse(QueueProjection.select(controller, 0, old))
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun queueEditsPreserveCurrentPlaybackAndTargetDuplicates() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val client = PlaybackClient(context) { listener -> MediaController.Builder(context, service.get().sessionForTesting!!.token).setListener(listener).buildAsync() }
        try {
            await { client.snapshot.value.connection == ControllerConnection.CONNECTED }
            val a = dev.aurora.player.data.library.TrackEntity(42, Uri.fromFile(f).toString(), "Same", "Artist", "Album", durationMs = 123000, mimeType = "audio/flac", modifiedSeconds = 0)
            val b = dev.aurora.player.data.library.TrackEntity(43, Uri.fromFile(m).toString(), "Other", "Artist", "Album", durationMs = 90000, mimeType = "audio/mpeg", modifiedSeconds = 0)
            client.play(a, listOf(a, a, b)); await { client.snapshot.value.queueSize == 3 && client.snapshot.value.isPlaying }
            client.queueTracks(listOf(b), true, client.snapshot.value.queueRevision)
            await { client.snapshot.value.queueSize == 4 }
            assertEquals(listOf("Same", "Other", "Same", "Other"), client.snapshot.value.queueEntries.map { it.title })
            client.removeQueueEntry(2, client.snapshot.value.queueRevision)
            await { client.snapshot.value.queueSize == 3 }
            assertEquals(listOf("Same", "Other", "Other"), client.snapshot.value.queueEntries.map { it.title })
            client.queueTracks(listOf(a), false, client.snapshot.value.queueRevision); await { client.snapshot.value.queueSize == 4 }
            client.moveQueueEntry(3, 1, client.snapshot.value.queueRevision)
            await { client.snapshot.value.queueEntries.map { it.title } == listOf("Same", "Same", "Other", "Other") }
            assertEquals(0, client.snapshot.value.queueIndex); assertTrue(client.snapshot.value.isPlaying)
            client.toggleShuffle(); await { client.snapshot.value.shuffleEnabled }
            client.clearUpcoming(client.snapshot.value.queueRevision)
            assertTrue(client.snapshot.value.error?.contains("shuffle", ignoreCase = true) == true)
            assertEquals(4, client.snapshot.value.queueSize)
            client.toggleShuffle(); await { !client.snapshot.value.shuffleEnabled }
            client.clearUpcoming(client.snapshot.value.queueRevision); await { client.snapshot.value.queueSize == 1 }
            assertTrue(client.snapshot.value.isPlaying)
        } finally {
            client.release(); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun playbackClientPublishesAndSelectsAuthoritativeQueueEntries() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val client = PlaybackClient(context) { listener -> MediaController.Builder(context, service.get().sessionForTesting!!.token).setListener(listener).buildAsync() }
        try {
            await { client.snapshot.value.connection == ControllerConnection.CONNECTED }
            val a = dev.aurora.player.data.library.TrackEntity(42, Uri.fromFile(f).toString(), "Same", "Artist", "Album", durationMs = 123000, mimeType = "audio/flac", modifiedSeconds = 0)
            val b = dev.aurora.player.data.library.TrackEntity(43, Uri.fromFile(m).toString(), "Other", "Artist", "Album", durationMs = 90000, mimeType = "audio/mpeg", modifiedSeconds = 0)
            client.play(a, listOf(a, b, a))
            await { client.snapshot.value.queueEntries.size == 3 && client.snapshot.value.isPlaying }
            var state = client.snapshot.value
            assertTrue(state.hasCurrentItem)
            assertEquals("Same", state.currentTitle)
            assertEquals("Artist", state.currentArtist)
            assertTrue(state.canPlayPause)
            assertTrue(state.canSkipNext)
            assertEquals(listOf(0, 1, 2), state.queueEntries.map { it.index })
            assertEquals(0, state.queueEntries.single { it.isCurrent }.index)
            assertEquals(123000L, state.queueEntries[2].durationMs)
            client.playQueueEntry(2, state.queueRevision)
            await { client.snapshot.value.queueEntries.singleOrNull { it.isCurrent }?.index == 2 && client.snapshot.value.isPlaying }
            state = client.snapshot.value; assertEquals("Same", state.queueEntries.single { it.isCurrent }.title)
            client.toggleShuffle(); await { client.snapshot.value.shuffleEnabled }
            val timeline = service.get().sessionForTesting!!.player.currentTimeline
            val order = mutableListOf<Int>(); var at = timeline.getFirstWindowIndex(true)
            while (at != androidx.media3.common.C.INDEX_UNSET) { order.add(at); at = timeline.getNextWindowIndex(at, Player.REPEAT_MODE_OFF, true) }
            assertEquals(order, client.snapshot.value.queueEntries.map { it.index })
            client.toggleShuffle(); await { !client.snapshot.value.shuffleEnabled }
            client.playQueueEntry(1, client.snapshot.value.queueRevision)
            await { client.snapshot.value.queueEntries.singleOrNull { it.isCurrent }?.index == 1 && service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD && client.snapshot.value.isPlaying }
            assertEquals("Other", client.snapshot.value.currentTitle)
            fixture.end.set(true)
            await { client.snapshot.value.queueEntries.singleOrNull { it.isCurrent }?.index == 2 && client.snapshot.value.isPlaying }
            val oldRevision = client.snapshot.value.queueRevision
            client.play(b, listOf(b))
            await { client.snapshot.value.queueEntries.size == 1 && client.snapshot.value.queueRevision != oldRevision }
            client.playQueueEntry(0, oldRevision)
            assertTrue(client.snapshot.value.error?.contains("queue changed", ignoreCase = true) == true)
            client.playAt(listOf(a, b, a), 2)
            await { client.snapshot.value.queueSize == 3 && client.snapshot.value.queueIndex == 2 && client.snapshot.value.isPlaying }
            assertEquals("Same", client.snapshot.value.currentTitle)
        } finally {
            client.release(); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun playbackClientRebuildsQueueProjectionAfterControllerReconnects() {
        val f = file(true); val fixture = Fixture(); AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val listeners = mutableListOf<MediaController.Listener>()
        val controllers = mutableListOf<com.google.common.util.concurrent.ListenableFuture<MediaController>>()
        val client = PlaybackClient(context) { listener ->
            listeners.add(listener)
            MediaController.Builder(context, service.get().sessionForTesting!!.token).setListener(listener).buildAsync().also { controllers.add(it) }
        }
        try {
            await { client.snapshot.value.connection == ControllerConnection.CONNECTED }
            val track = dev.aurora.player.data.library.TrackEntity(42, Uri.fromFile(f).toString(), "Same", "Artist", "Album", durationMs = 123000, mimeType = "audio/flac", modifiedSeconds = 0)
            client.play(track, listOf(track, track))
            await { client.snapshot.value.queueEntries.size == 2 && client.snapshot.value.isPlaying }
            client.playQueueEntry(1, client.snapshot.value.queueRevision)
            await { client.snapshot.value.queueEntries.singleOrNull { it.isCurrent }?.index == 1 }
            val oldRevision = client.snapshot.value.queueRevision
            listeners.first().onDisconnected(controllers.first().get())
            await { client.snapshot.value.connection == ControllerConnection.CONNECTED && client.snapshot.value.connectionGeneration >= 2 && client.snapshot.value.queueEntries.size == 2 }
            assertEquals(1, client.snapshot.value.queueEntries.single { it.isCurrent }.index)
            assertTrue(client.snapshot.value.hasCurrentItem)
            assertEquals("Same", client.snapshot.value.currentTitle)
            assertTrue(client.snapshot.value.canPlayPause)
            assertTrue(client.snapshot.value.queueRevision > oldRevision)
            client.playQueueEntry(0, oldRevision)
            assertTrue(client.snapshot.value.error?.contains("queue changed", ignoreCase = true) == true)
            client.playQueueEntry(0, client.snapshot.value.queueRevision)
            await { client.snapshot.value.queueEntries.singleOrNull { it.isCurrent }?.index == 0 }
        } finally {
            client.release(); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete()
        }
    }
    private fun blockedCleanup(fail: Boolean) {
        val f = file(true); val m = file(false); val gate = CountDownLatch(1); val entered = CountDownLatch(1)
        val fixture = Fixture(closeGate = gate, failClose = fail, timeoutMs = 500, closeEntered = entered)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItems(listOf(MediaItem.fromUri(Uri.fromFile(f)), MediaItem.fromUri(Uri.fromFile(m))), 0, 0); controller.prepare(); controller.play()
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && controller.isPlaying }
            controller.seekToNextMediaItem()
            await { entered.count == 0L }
            ExperimentalPlaybackPreference(context).enabled = false
            if (fail) gate.countDown()
            await { PlaybackEngineStatus.state.value.error?.contains("cleanup") == true }
            assertEquals(listOf(PlaybackCoordinator.Engine.STANDARD, PlaybackCoordinator.Engine.NATIVE), fixture.created)
            assertEquals("Native playback unavailable", PlaybackEngineStatus.state.value.actual)
            assertNotNull(service.get().sessionForTesting!!.player.playerError)
            gate.countDown(); shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
            assertEquals(2, fixture.created.size)
        } finally {
            gate.countDown(); MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun controllerTimelineNavigationAndMixedEngineTransitions() {
        val f = file(true); val m = file(false); val fixture = Fixture(); AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val a = MediaItem.Builder().setMediaId("duplicate").setUri(Uri.fromFile(f)).build()
            val b = MediaItem.Builder().setMediaId("other").setUri(Uri.fromFile(m)).build()
            controller.setMediaItems(listOf(a,a,b,b), 0, 0); controller.prepare(); controller.play()
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && controller.mediaItemCount == 4 && controller.isPlaying }
            val firstUid = controller.currentTimeline.getWindow(0, androidx.media3.common.Timeline.Window()).uid
            val secondUid = controller.currentTimeline.getWindow(1, androidx.media3.common.Timeline.Window()).uid
            assertNotEquals(firstUid, secondUid)
            assertEquals(0, controller.currentMediaItemIndex); assertFalse(controller.hasPreviousMediaItem()); assertTrue(controller.hasNextMediaItem())
            controller.addMediaItem(0, b); await { controller.mediaItemCount == 5 && controller.currentMediaItemIndex == 1 }
            controller.removeMediaItem(0); await { controller.mediaItemCount == 4 && controller.currentMediaItemIndex == 0 }
            controller.seekTo(3500); await { fixture.seeked.get() == 168000L }
            await { controller.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS) }
            controller.seekToPrevious(); await { fixture.seeked.get() == 0L }
            controller.seekToNextMediaItem(); await { controller.currentMediaItemIndex == 1 && controller.isPlaying }
            assertEquals("duplicate", controller.currentMediaItem?.mediaId)
            controller.seekToNextMediaItem(); await { controller.currentMediaItemIndex == 2 && service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD && controller.isPlaying }
            controller.seekToNextMediaItem(); await { controller.currentMediaItemIndex == 3 && controller.isPlaying }
            assertFalse(controller.hasNextMediaItem())
            controller.seekToPreviousMediaItem(); await { controller.currentMediaItemIndex == 2 && controller.isPlaying }
            controller.seekToPreviousMediaItem(); await { controller.currentMediaItemIndex == 1 && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && controller.isPlaying }
            assertEquals(4, controller.mediaItemCount)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false
            f.delete(); m.delete()
        }
    }
    @Test fun naturalEndAdvancesOnceAndStopsAtFinalItem() {
        val f = file(true); val fixture = Fixture(); AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val item = MediaItem.fromUri(Uri.fromFile(f))
            controller.setMediaItems(listOf(item,item), 0, 0); controller.prepare(); controller.play()
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && controller.isPlaying && controller.mediaItemCount == 2 }
            fixture.end.set(true); await { controller.currentMediaItemIndex == 1 && controller.isPlaying }
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            assertEquals(1, controller.currentMediaItemIndex)
            fixture.end.set(true); await { controller.playbackState == Player.STATE_ENDED }
            assertEquals(1, controller.currentMediaItemIndex)
            controller.seekTo(0); await { controller.currentMediaItemIndex == 1 && controller.isPlaying }
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete()
        }
    }
    @Test fun naturalEndAdvancesAcrossMixedEngines() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val flac = MediaItem.fromUri(Uri.fromFile(f)); val other = MediaItem.fromUri(Uri.fromFile(m))
            controller.setMediaItems(listOf(flac, other, other, flac), 0, 0); controller.prepare(); controller.play()
            await { controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            fixture.end.set(true); await { controller.currentMediaItemIndex == 1 && controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD }
            fixture.end.set(true); await { controller.currentMediaItemIndex == 2 && controller.isPlaying }
            fixture.end.set(true); await { controller.currentMediaItemIndex == 3 && controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun routeDisconnectPausesAndExplicitResumeRestartsCurrentTrack() {
        val f = file(true); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.Builder().setMediaId("route-test").setUri(Uri.fromFile(f)).build())
            controller.prepare(); controller.play()
            await { controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            context.sendBroadcast(Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY).setPackage(context.packageName))
            await { !controller.playWhenReady }
            assertEquals("route-test", controller.currentMediaItem?.mediaId)
            controller.play(); await { controller.isPlaying }
            assertEquals("route-test", controller.currentMediaItem?.mediaId)
        } finally {
            MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete()
        }
    }
    @Test fun rapidNavigationIgnoresObsoleteEligibility() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        val gate = CountDownLatch(1); val entered = CountDownLatch(1); val block = AtomicBoolean(false)
        AuroraPlaybackService.eligibilityOutputForTesting = { _, _, _ -> if (block.getAndSet(false)) { entered.countDown(); gate.await() }; true }
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val one = MediaItem.Builder().setMediaId("one").setUri(Uri.fromFile(f)).build()
            val two = MediaItem.Builder().setMediaId("two").setUri(Uri.fromFile(f)).build()
            val three = MediaItem.Builder().setMediaId("three").setUri(Uri.fromFile(m)).build()
            controller.setMediaItems(listOf(one, two, three), 0, 0); controller.prepare(); controller.play()
            await { controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE }
            block.set(true); controller.seekToNextMediaItem(); await { entered.count == 0L && controller.currentMediaItemIndex == 1 }
            controller.seekToNextMediaItem(); await { controller.currentMediaItemIndex == 2 }
            gate.countDown()
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD && controller.currentMediaItem?.mediaId == "three" && controller.isPlaying }
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            assertEquals(2, controller.currentMediaItemIndex)
        } finally {
            gate.countDown(); MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
    @Test fun obsoleteEndAfterManualSkipCannotAdvanceAgain() {
        val f = file(true); val entered = CountDownLatch(1); val gate = CountDownLatch(1)
        val fixture = Fixture(readEntered = entered, readGate = gate)
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val one = MediaItem.Builder().setMediaId("one").setUri(Uri.fromFile(f)).build()
            val two = MediaItem.Builder().setMediaId("two").setUri(Uri.fromFile(f)).build()
            val three = MediaItem.Builder().setMediaId("three").setUri(Uri.fromFile(f)).build()
            controller.setMediaItems(listOf(one, two, three), 0, 0); controller.prepare(); controller.play()
            await { entered.count == 0L && controller.isPlaying }
            controller.repeatMode = Player.REPEAT_MODE_ONE; await { controller.repeatMode == Player.REPEAT_MODE_ONE }
            controller.seekToNextMediaItem(); await { controller.currentMediaItemIndex == 1 }
            controller.repeatMode = Player.REPEAT_MODE_ALL; controller.shuffleModeEnabled = true
            await { controller.repeatMode == Player.REPEAT_MODE_ALL && controller.shuffleModeEnabled }
            gate.countDown()
            await { controller.currentMediaItemIndex == 1 && controller.isPlaying }
            shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
            assertEquals("two", controller.currentMediaItem?.mediaId)
        } finally {
            gate.countDown(); MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete()
        }
    }
    @Test fun seekAndPauseDuringEligibilityAreRetained() {
        val f = file(true); val gate = CountDownLatch(1); val entered = CountDownLatch(1); val fixture = Fixture()
        AuroraPlaybackService.eligibilityOutputForTesting = { _, _, _ -> entered.countDown(); gate.await(); true }
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            controller.setMediaItem(MediaItem.fromUri(Uri.fromFile(f))); controller.prepare(); controller.play()
            await { entered.count == 0L && controller.currentMediaItem != null }
            controller.seekTo(1500); controller.pause()
            await { controller.currentPosition == 1500L && !controller.playWhenReady }
            gate.countDown()
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && fixture.seeked.get() == 72000L }
            assertFalse(controller.playWhenReady)
        } finally {
            gate.countDown(); MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete()
        }
    }
    @Test fun diagnosticGateDoesNotStartWrongTrackOrResumePlayback() {
        val f = file(true); val m = file(false); val fixture = Fixture()
        AuroraPlaybackService.engineFactoryForTesting = fixture::create
        val service = Robolectric.buildService(AuroraPlaybackService::class.java).create()
        val future = MediaController.Builder(context, service.get().sessionForTesting!!.token).buildAsync()
        try {
            await { future.isDone }; val controller = future.get()
            val first = MediaItem.Builder().setMediaId("standard").setUri(Uri.fromFile(m)).build()
            val next = MediaItem.Builder().setMediaId("native").setUri(Uri.fromFile(f)).build()
            controller.setMediaItems(listOf(first, next), 0, 0); controller.prepare(); controller.play()
            await { controller.isPlaying && service.get().engineForTesting == PlaybackCoordinator.Engine.STANDARD }
            assertTrue(AuroraPlaybackService.acquire())
            controller.seekToNextMediaItem(); await { controller.currentMediaItemIndex == 1 }
            shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
            assertEquals(PlaybackCoordinator.Engine.STANDARD, service.get().engineForTesting)
            AuroraPlaybackService.release()
            await { service.get().engineForTesting == PlaybackCoordinator.Engine.NATIVE && controller.currentMediaItem?.mediaId == "native" }
            assertFalse(controller.playWhenReady)
        } finally {
            AuroraPlaybackService.release(); MediaController.releaseFuture(future); service.destroy(); AuroraPlaybackService.engineFactoryForTesting = null
            AuroraPlaybackService.eligibilityOutputForTesting = null; ExperimentalPlaybackPreference(context).enabled = false; f.delete(); m.delete()
        }
    }
}
