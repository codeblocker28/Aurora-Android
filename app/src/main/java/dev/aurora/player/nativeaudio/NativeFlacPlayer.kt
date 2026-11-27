package dev.aurora.player.nativeaudio

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ExecutorService

/** Single-item experimental player. Not connected to Aurora's production MediaSession. */
@UnstableApi
class NativeFlacPlayer(context: Context, looper: Looper = Looper.getMainLooper(), private val engine: NativeAudioTrackEngine = NativeAudioTrackEngine.create(context), private val releaseTimeoutMs: Long = 10_000, private val executor: ExecutorService = Executors.newSingleThreadExecutor()) : SimpleBasePlayer(looper) {
    private val app = context.applicationContext
    private val handler = Handler(looper)
    private var item: MediaItem? = null
    private var durationUs = C.TIME_UNSET
    private var desiredPlay = false
    private var prepared = false
    private var released = false
    private val releaseResult = SettableFuture.create<Void>()
    /** Succeeds only after confirmed native cleanup; failure forbids transferring ownership. */
    val releaseCompletion: ListenableFuture<Void> get() = releaseResult
    val ownershipRecovery: ListenableFuture<Void> get() = engine.ownershipRecovery
    /** Snapshot is valid only for the current prepared operation. */
    val diagnosticsSnapshot: NativePlaybackSnapshot? get() = engine.snapshot.takeIf { prepared && !released && it.operationId == operationId }
    private var generation = 0
    private var initialSeekMs = 0L
    private var initialSeekPending = false
    private var awaitingSeekId: Long? = null
    private var operationId = 0L
    private val poll = object : Runnable {
        override fun run() {
            if (released) return
            val native = engine.snapshot
            val rate = native.format?.rate
            if (native.operationId == operationId && awaitingSeekId != null && native.completedSeekId == awaitingSeekId) awaitingSeekId = null
            if (initialSeekPending && native.operationId == operationId && rate != null && native.state in setOf(NativePlaybackState.PLAYING, NativePlaybackState.PAUSED)) {
                initialSeekPending = false
                awaitingSeekId = engine.seekToFrame(initialSeekMs * rate / 1000)
            }
            invalidateState()
            if (prepared) handler.postDelayed(this, 200)
        }
    }
    private val commands = Player.Commands.Builder()
        .add(Player.COMMAND_PLAY_PAUSE).add(Player.COMMAND_PREPARE).add(Player.COMMAND_STOP)
        .add(Player.COMMAND_SET_MEDIA_ITEM).add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
        .add(Player.COMMAND_GET_TIMELINE).add(Player.COMMAND_GET_METADATA)
        .add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM).add(Player.COMMAND_RELEASE).build()

    override fun getState(): State {
        val native = engine.snapshot.takeIf { prepared && it.operationId == operationId } ?: NativePlaybackSnapshot()
        val rate = native.format?.rate
        val position = if (initialSeekPending || awaitingSeekId != null || rate == null) initialSeekMs else native.presentedFrames * 1000 / rate
        val playbackState = when {
            !prepared || native.state == NativePlaybackState.ERROR -> Player.STATE_IDLE
            native.state == NativePlaybackState.COMPLETED -> Player.STATE_ENDED
            native.state == NativePlaybackState.PLAYING || (native.state == NativePlaybackState.PAUSED && !desiredPlay) -> Player.STATE_READY
            else -> Player.STATE_BUFFERING
        }
        val error = native.error?.let { PlaybackException(it, null, PlaybackException.ERROR_CODE_UNSPECIFIED) }
        val list = item?.let { listOf(MediaItemData.Builder(it.mediaId.ifEmpty { "native" }).setMediaItem(it).setDurationUs(durationUs).setIsSeekable(true).build()) } ?: emptyList()
        return State.Builder().setAvailableCommands(commands).setPlaylist(list).setPlaybackState(playbackState)
            .setPlayWhenReady(desiredPlay, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setContentPositionMs(position).setPlayerError(error).build()
    }

    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        require(mediaItems.size <= 1) { "Native player supports a single item" }
        generation++; prepared = false; desiredPlay = false; engine.stop()
        initialSeekPending = false; awaitingSeekId = null; operationId = 0
        item = mediaItems.singleOrNull(); durationUs = C.TIME_UNSET
        initialSeekMs = if (startPositionMs == C.TIME_UNSET) 0 else startPositionMs.coerceAtLeast(0)
        return Futures.immediateVoidFuture()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        val selected = item ?: return Futures.immediateFailedFuture<Void>(IllegalStateException("No FLAC selected"))
        val uri = selected.localConfiguration?.uri ?: return Futures.immediateFailedFuture<Void>(IllegalArgumentException("Missing FLAC URI"))
        val request = ++generation
        prepared = true
        initialSeekPending = initialSeekMs > 0
        executor.execute {
            val duration = runCatching { app.contentResolver.openInputStream(uri)?.use { input ->
                // Marker + metadata header + the complete mandatory 34-byte STREAMINFO block.
                val bytes = ByteArray(42); var count = 0
                while (count < bytes.size) { val n = input.read(bytes, count, bytes.size - count); if (n <= 0) break; count += n }
                if (count != bytes.size || !bytes.copyOfRange(0, 4).contentEquals(byteArrayOf(102, 76, 97, 67)) ||
                    (bytes[4].toInt() and 0x7f) != 0 || bytes[5] != 0.toByte() || bytes[6] != 0.toByte() || bytes[7] != 34.toByte()) return@use C.TIME_UNSET
                var packed = 0L; for (i in 18..25) packed = (packed shl 8) or (bytes[i].toLong() and 255)
                val rate = packed ushr 44; val samples = packed and 0xfffffffffL
                if (rate !in 1L..655350L || samples == 0L) C.TIME_UNSET else samples * 1_000_000L / rate
            } ?: C.TIME_UNSET }.getOrDefault(C.TIME_UNSET)
            handler.post { if (!released && request == generation) { durationUs = duration; invalidateState() } }
        }
        operationId = engine.open(uri.toString(), desiredPlay)
        handler.removeCallbacks(poll); handler.post(poll)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        desiredPlay = playWhenReady
        if (prepared) { if (playWhenReady) engine.play() else engine.pause() }
        return Futures.immediateVoidFuture()
    }
    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val target = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0)
        initialSeekMs = target
        val native = engine.snapshot
        val rate = native.format?.rate
        if (native.operationId != operationId || rate == null || native.state !in setOf(NativePlaybackState.PLAYING, NativePlaybackState.PAUSED)) {
            initialSeekPending = true
        } else { awaitingSeekId = engine.seekToFrame(target * rate / 1000) }
        return Futures.immediateVoidFuture()
    }
    override fun handleStop(): ListenableFuture<*> { generation++; prepared = false; desiredPlay = false; initialSeekPending = false; awaitingSeekId = null; initialSeekMs = 0; operationId = 0; handler.removeCallbacks(poll); engine.stop(); return Futures.immediateVoidFuture() }
    override fun handleRelease(): ListenableFuture<*> {
        released = true; generation++; handler.removeCallbacksAndMessages(null); engine.close()
        executor.shutdownNow()
        Thread({
            try { if (engine.awaitRelease(releaseTimeoutMs)) releaseResult.set(null) else releaseResult.setException(IOException(engine.releaseFailure()?.let { "Native engine release failed: $it" } ?: "Native engine release timed out after ${releaseTimeoutMs}ms")) }
            catch (error: Exception) { releaseResult.setException(error) }
        }, "AuroraNativeRelease").start()
        return releaseResult
    }
}
