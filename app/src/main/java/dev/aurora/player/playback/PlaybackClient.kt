package dev.aurora.player.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.MainThread
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.aurora.player.data.library.TrackEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackSnapshot(
    val mediaStoreId: Long? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val error: String? = null
)

interface PlaybackController {
    val snapshot: StateFlow<PlaybackSnapshot>
    fun play(track: TrackEntity, queue: List<TrackEntity>)
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun skipNext()
    fun skipPrevious()
    fun clearError()
    fun release()
}

/** Activity-side controller. The service remains the owner of audio playback and audio focus. */
class PlaybackClient(private val context: Context) : PlaybackController {
    private companion object {
        const val TAG = "AURORA_AUDIO"
        const val RETRY_DELAY_MS = 1_500L
    }

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    override val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val commandQueue = ControllerCommandQueue<MediaController>()
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var released = false
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "MediaController received playback exception: ${error.errorCodeName}", error)
            _snapshot.value = _snapshot.value.copy(isPlaying = false, error = error.errorCodeName)
        }
    }
    private val ticker = object : Runnable {
        override fun run() {
            dispatch("publish playback position") { publish(it) }
            mainHandler.postDelayed(this, 500)
        }
    }
    private val retryConnection = Runnable { connectIfNeeded() }

    init {
        connectIfNeeded()
    }

    override fun play(track: TrackEntity, queue: List<TrackEntity>) {
        clearError()
        if (!isPlayableUri(track.uri)) {
            val message = "The selected track has an invalid media URI."
            Log.e(TAG, "Playback rejected for track id=${track.mediaStoreId}: invalid URI")
            _snapshot.value = _snapshot.value.copy(error = message)
            return
        }
        val playableQueue = queue.filter { isPlayableUri(it.uri) }.let { tracks ->
            if (tracks.any { it.mediaStoreId == track.mediaStoreId }) tracks else listOf(track) + tracks
        }
        Log.d(TAG, "Track selection received id=${track.mediaStoreId}; queueSize=${playableQueue.size}")
        dispatch("play selected track") { player ->
            val items = playableQueue.map(::mediaItem)
            val index = playableQueue.indexOfFirst { it.mediaStoreId == track.mediaStoreId }.coerceAtLeast(0)
            Log.d(TAG, "Sending playback command id=${track.mediaStoreId}; queueIndex=$index")
            player.setMediaItems(items, index, 0)
            player.prepare()
            player.play()
            publish(player)
        }
    }
    override fun togglePlayPause() = dispatch("toggle play/pause") { player -> if (player.isPlaying) player.pause() else player.play(); publish(player) }
    override fun seekTo(positionMs: Long) = dispatch("seek") { player -> player.seekTo(positionMs.coerceAtLeast(0)); publish(player) }
    override fun skipNext() = dispatch("skip next") { player -> player.seekToNextMediaItem(); publish(player) }
    override fun skipPrevious() = dispatch("skip previous") { player -> player.seekToPreviousMediaItem(); publish(player) }
    override fun clearError() { _snapshot.value = _snapshot.value.copy(error = null) }
    override fun release() {
        released = true
        mainHandler.removeCallbacks(ticker)
        mainHandler.removeCallbacks(retryConnection)
        commandQueue.clear()
        controllerFuture?.let { future ->
            future.addListener({ runCatching { future.get().removeListener(listener) } }, ContextCompat.getMainExecutor(context))
            MediaController.releaseFuture(future)
        }
        controllerFuture = null
    }

    @MainThread
    private fun dispatch(name: String, action: (MediaController) -> Unit) {
        if (released) {
            Log.w(TAG, "Ignoring $name because PlaybackClient is released")
            return
        }
        commandQueue.dispatch { controller ->
            runCatching { action(controller) }.onFailure { error ->
                Log.e(TAG, "Playback command failed: $name", error)
                _snapshot.value = _snapshot.value.copy(error = "Playback command failed. Please try again.")
            }
        }
        connectIfNeeded()
    }

    @MainThread
    private fun connectIfNeeded() {
        if (released || controllerFuture != null) return
        Log.d(TAG, "MediaController connection state=CONNECTING")
        val future = MediaController.Builder(
            context, SessionToken(context, ComponentName(context, AuroraPlaybackService::class.java))
        ).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching { future.get() }.onSuccess { controller ->
                if (released) {
                    // release() already handed this future to MediaController.releaseFuture().
                    return@onSuccess
                }
                Log.d(TAG, "MediaController connection state=CONNECTED")
                controller.addListener(listener)
                commandQueue.attach(controller)
                publish(controller)
                mainHandler.removeCallbacks(ticker)
                mainHandler.post(ticker)
            }.onFailure { error ->
                if (controllerFuture === future) controllerFuture = null
                commandQueue.detach()
                Log.e(TAG, "MediaController connection state=FAILED", error)
                _snapshot.value = _snapshot.value.copy(error = "Playback service unavailable. Retrying connection…")
                if (!released && commandQueue.hasPendingCommands) {
                    mainHandler.removeCallbacks(retryConnection)
                    mainHandler.postDelayed(retryConnection, RETRY_DELAY_MS)
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }
    private fun publish(player: Player) {
        val item = player.currentMediaItem
        _snapshot.value = PlaybackSnapshot(
            mediaStoreId = item?.mediaId?.toLongOrNull(), isPlaying = player.isPlaying,
            positionMs = player.currentPosition.coerceAtLeast(0), durationMs = player.duration.coerceAtLeast(0), error = _snapshot.value.error
        )
    }
    private fun mediaItem(track: TrackEntity): MediaItem {
        Log.d(TAG, "MediaItem created id=${track.mediaStoreId}")
        return MediaItem.Builder()
        .setMediaId(track.mediaStoreId.toString()).setUri(track.uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).build()).build()
    }

    private fun isPlayableUri(value: String): Boolean = runCatching {
        Uri.parse(value).scheme in setOf("content", "file")
    }.getOrDefault(false)
}
