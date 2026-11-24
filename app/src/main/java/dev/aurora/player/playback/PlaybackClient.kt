package dev.aurora.player.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.C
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

enum class ControllerConnection { CONNECTING, CONNECTED, DISCONNECTED, FAILED }

data class PlaybackSnapshot(
    val mediaStoreId: Long? = null, val isPlaying: Boolean = false, val positionMs: Long = 0,
    val durationMs: Long = 0, val queueSize: Int = 0, val queueIndex: Int = C.INDEX_UNSET,
    val shuffleEnabled: Boolean = false, val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val playerState: Int = Player.STATE_IDLE, val connection: ControllerConnection = ControllerConnection.CONNECTING,
    val lastCommand: String? = null, val lastCommandResult: String? = null, val error: String? = null
)

interface PlaybackController {
    val snapshot: StateFlow<PlaybackSnapshot>
    fun play(track: TrackEntity, queue: List<TrackEntity>)
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun skipNext()
    fun skipPrevious()
    fun toggleShuffle()
    fun cycleRepeatMode()
    fun clearError()
    fun release()
}

/** One activity-side MediaController for the process-owned MediaSessionService player. */
class PlaybackClient(private val context: Context) : PlaybackController {
    private companion object { const val TAG = "AURORA_AUDIO"; const val RETRY_DELAY_MS = 1_500L }
    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    override val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val commandQueue = ControllerCommandQueue<MediaController>()
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var released = false
    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(disconnected: MediaController) {
            if (controller !== disconnected) return
            Log.w(TAG, "MediaController connection state=DISCONNECTED")
            controller = null; controllerFuture = null; commandQueue.detach(); mainHandler.removeCallbacks(ticker)
            update { it.copy(connection = ControllerConnection.DISCONNECTED, error = "Playback connection lost. Reconnecting…") }
            connectIfNeeded()
        }
    }
    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "MediaController received playback exception: ${error.errorCodeName}", error)
            update { it.copy(isPlaying = false, error = error.errorCodeName, lastCommandResult = "failed") }
        }
    }
    private val ticker = object : Runnable { override fun run() { controller?.let(::publish); if (!released && controller != null) mainHandler.postDelayed(this, 500) } }
    private val retryConnection = Runnable { connectIfNeeded() }

    init { connectIfNeeded() }

    override fun play(track: TrackEntity, queue: List<TrackEntity>) {
        clearError()
        if (!isPlayableUri(track.uri)) return reject("play selection", "The selected track has an invalid media URI.")
        val playableQueue = queue.filter { isPlayableUri(it.uri) }.let { if (it.any { queued -> queued.mediaStoreId == track.mediaStoreId }) it else listOf(track) + it }
        dispatch("select track ${track.mediaStoreId}", true) { player ->
            val index = playableQueue.indexOfFirst { it.mediaStoreId == track.mediaStoreId }
            player.setMediaItems(playableQueue.map(::mediaItem), index, 0); player.prepare(); player.play(); publish(player)
        }
    }
    override fun togglePlayPause() = dispatch("toggle play/pause") { player ->
        if (player.currentMediaItem == null) return@dispatch reject("toggle play/pause", "Select a track before starting playback.")
        if (player.isPlaying) player.pause() else player.play(); publish(player)
    }
    override fun seekTo(positionMs: Long) = dispatch("seek") { player ->
        if (player.currentMediaItem == null) return@dispatch reject("seek", "Select a track before seeking.")
        player.seekTo(positionMs.coerceAtLeast(0)); publish(player)
    }
    override fun skipNext() = dispatch("skip next") { player ->
        if (!player.hasNextMediaItem()) return@dispatch reject("skip next", "There is no next track in the queue.")
        player.seekToNextMediaItem(); player.play(); publish(player)
    }
    override fun skipPrevious() = dispatch("skip previous") { player ->
        if (player.currentMediaItem == null) return@dispatch reject("skip previous", "Select a track before going back.")
        if (player.currentPosition > 3_000 || !player.hasPreviousMediaItem()) player.seekTo(0) else player.seekToPreviousMediaItem()
        player.play(); publish(player)
    }
    override fun toggleShuffle() = dispatch("toggle shuffle") { player -> player.shuffleModeEnabled = !player.shuffleModeEnabled; publish(player) }
    override fun cycleRepeatMode() = dispatch("cycle repeat") { player ->
        player.repeatMode = when (player.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }; publish(player)
    }
    override fun clearError() = update { it.copy(error = null) }
    override fun release() {
        released = true; mainHandler.removeCallbacksAndMessages(null); commandQueue.clear()
        controller?.removeListener(playerListener); controller = null
        controllerFuture?.let(MediaController::releaseFuture); controllerFuture = null
    }

    private fun dispatch(name: String, replacesSelection: Boolean = false, action: (MediaController) -> Unit) {
        if (released) return reject(name, "Playback controller is no longer available.")
        Log.d(TAG, "Playback command received: $name"); AudioDiagnostics.record("Command queued: $name"); update { it.copy(lastCommand = name, lastCommandResult = "queued") }
        commandQueue.dispatch({ active ->
            runCatching { action(active) }.onSuccess { Log.d(TAG, "Playback command executed: $name"); AudioDiagnostics.record("Command executed: $name"); update { it.copy(lastCommand = name, lastCommandResult = "executed") } }
                .onFailure { error -> Log.e(TAG, "Playback command failed: $name", error); update { it.copy(lastCommand = name, lastCommandResult = "failed", error = "Playback command failed. Please try again.") } }
        }, replacesSelection)
        connectIfNeeded()
    }
    private fun reject(command: String, message: String) { Log.w(TAG, "Playback command rejected: $command"); AudioDiagnostics.record("Command rejected: $command"); update { it.copy(lastCommand = command, lastCommandResult = "rejected", error = message) } }
    private fun connectIfNeeded() {
        if (released || controller != null || controllerFuture != null) return
        Log.d(TAG, "MediaController connection state=CONNECTING"); AudioDiagnostics.record("Controller connecting"); update { it.copy(connection = ControllerConnection.CONNECTING) }
        val future = MediaController.Builder(context, SessionToken(context, ComponentName(context, AuroraPlaybackService::class.java))).setListener(controllerListener).buildAsync(); controllerFuture = future
        future.addListener({ runCatching { future.get() }.onSuccess { connected ->
            if (released) return@onSuccess
            controller = connected; controllerFuture = future; connected.addListener(playerListener)
            Log.d(TAG, "MediaController connection state=CONNECTED"); AudioDiagnostics.record("Controller connected"); update { it.copy(connection = ControllerConnection.CONNECTED, error = null) }
            commandQueue.attach(connected); publish(connected); mainHandler.removeCallbacks(ticker); mainHandler.post(ticker)
        }.onFailure { error ->
            if (controllerFuture === future) controllerFuture = null; commandQueue.detach(); Log.e(TAG, "MediaController connection state=FAILED", error)
            update { it.copy(connection = ControllerConnection.FAILED, error = "Playback service unavailable. Retrying connection…") }
            if (!released && commandQueue.hasPendingCommands) { mainHandler.removeCallbacks(retryConnection); mainHandler.postDelayed(retryConnection, RETRY_DELAY_MS) }
        } }, ContextCompat.getMainExecutor(context))
    }
    private fun publish(player: Player) {
        val item = player.currentMediaItem
        update { old -> old.copy(mediaStoreId = item?.mediaId?.toLongOrNull(), isPlaying = player.isPlaying, positionMs = player.currentPosition.coerceAtLeast(0), durationMs = player.duration.coerceAtLeast(0), queueSize = player.mediaItemCount, queueIndex = player.currentMediaItemIndex, shuffleEnabled = player.shuffleModeEnabled, repeatMode = player.repeatMode, playerState = player.playbackState, connection = ControllerConnection.CONNECTED) }
    }
    private fun mediaItem(track: TrackEntity): MediaItem { Log.d(TAG, "MediaItem created id=${track.mediaStoreId}"); return MediaItem.Builder().setMediaId(track.mediaStoreId.toString()).setUri(track.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).build()).build() }
    private fun update(transform: (PlaybackSnapshot) -> PlaybackSnapshot) { _snapshot.value = transform(_snapshot.value) }
    private fun isPlayableUri(value: String) = runCatching { Uri.parse(value).scheme in setOf("content", "file") }.getOrDefault(false)
}
