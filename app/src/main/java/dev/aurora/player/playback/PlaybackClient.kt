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
private class QueueSelectionUnavailable : IllegalStateException("Queue changed or selection is unavailable")

data class PlaybackSnapshot(
    val mediaStoreId: Long? = null, val isPlaying: Boolean = false, val positionMs: Long = 0,
    val durationMs: Long = 0, val hasCurrentItem: Boolean = false, val currentTitle: String? = null, val currentArtist: String? = null, val currentArtworkUri: String? = null, val canPlayPause: Boolean = false, val queueSize: Int = 0, val queueIndex: Int = C.INDEX_UNSET,
    val queueEntries: List<QueueEntry> = emptyList(), val queueRevision: Long = 0,
    val shuffleEnabled: Boolean = false, val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val playerState: Int = Player.STATE_IDLE, val connection: ControllerConnection = ControllerConnection.CONNECTING,
    val lastCommand: String? = null, val lastCommandResult: String? = null, val error: String? = null,
    val canSkipNext: Boolean = false, val canSkipPrevious: Boolean = false, val canShuffle: Boolean = false, val canRepeat: Boolean = false
    , val controllerIdentity: String = "None", val connectionGeneration: Long = 0, val connectionAttempts: Int = 0,
    val lastConnectedAt: Long? = null, val lastDisconnection: String = "None"
)

interface PlaybackController {
    val snapshot: StateFlow<PlaybackSnapshot>
    fun play(track: TrackEntity, queue: List<TrackEntity>)
    fun playAt(queue: List<TrackEntity>, index: Int)
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun playQueueEntry(index: Int, revision: Long)
    fun queueTracks(tracks: List<TrackEntity>, next: Boolean, revision: Long)
    fun removeQueueEntry(index: Int, revision: Long)
    fun moveQueueEntry(index: Int, to: Int, revision: Long)
    fun clearUpcoming(revision: Long)
    fun skipNext()
    fun skipPrevious()
    fun toggleShuffle()
    fun cycleRepeatMode()
    fun clearError()
    fun release()
}

/** One activity-side MediaController for the process-owned MediaSessionService player. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackClient(private val context: Context, private val controllerFactory: ((MediaController.Listener) -> ListenableFuture<MediaController>)? = null) : PlaybackController {
    private companion object { const val TAG = "AURORA_AUDIO"; const val RETRY_DELAY_MS = 1_500L }
    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    override val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val commandQueue = ControllerCommandQueue<MediaController>()
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var released = false
    private var generation = 0L
    private var attempts = 0
    private var queueRevision = 0L
    private var queueSignature: List<Pair<Any, MediaItem>> = emptyList()
    private val controllerListener = object : MediaController.Listener {
        override fun onDisconnected(disconnected: MediaController) {
            if (controller !== disconnected) return
            LifecycleDiagnostics.record("Controller disconnected identity=${System.identityHashCode(disconnected)} generation=$generation")
            Log.w(TAG, "MediaController connection state=DISCONNECTED")
            disconnected.removeListener(playerListener)
            val oldFuture = controllerFuture
            controller = null; controllerFuture = null; commandQueue.detach(); mainHandler.removeCallbacks(ticker)
            queueRevision++; queueSignature = emptyList()
            oldFuture?.let(MediaController::releaseFuture)
            update { it.copy(connection = ControllerConnection.DISCONNECTED, controllerIdentity = "None", lastDisconnection = "MediaController onDisconnected", error = "Playback connection lost. Reconnecting…", queueEntries = emptyList(), queueSize = 0, queueIndex = C.INDEX_UNSET, queueRevision = queueRevision, hasCurrentItem = false, isPlaying = false, canPlayPause = false, canSkipNext = false) }
            connectIfNeeded()
        }
    }
    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "MediaController received playback exception: ${error.errorCodeName}", error)
            update { it.copy(isPlaying = false, error = error.message ?: error.errorCodeName, lastCommandResult = "failed") }
        }
    }
    private val ticker = object : Runnable { override fun run() { controller?.let { publish(it, refreshQueue = false) }; if (!released && controller != null) mainHandler.postDelayed(this, 500) } }
    private val retryConnection = Runnable { connectIfNeeded() }

    init { LifecycleDiagnostics.record("PlaybackClient created identity=${System.identityHashCode(this)}"); connectIfNeeded() }

    override fun play(track: TrackEntity, queue: List<TrackEntity>) {
        clearError()
        if (!isPlayableUri(track.uri)) return reject("play selection", "The selected track has an invalid media URI.")
        val playableQueue = queue.filter { isPlayableUri(it.uri) }.let { if (it.any { queued -> queued.mediaStoreId == track.mediaStoreId }) it else listOf(track) + it }
        dispatch("select track ${track.mediaStoreId}", true) { player ->
            val index = playableQueue.indexOfFirst { it.mediaStoreId == track.mediaStoreId }
            player.setMediaItems(playableQueue.map(::mediaItem), index, 0); player.prepare(); player.play(); publish(player)
        }
    }
    override fun playAt(queue: List<TrackEntity>, index: Int) {
        clearError()
        if (index !in queue.indices || queue.any { !isPlayableUri(it.uri) }) return reject("play playlist", "The selected playlist contains an invalid media URI.")
        dispatch("play playlist", true) { player ->
            player.setMediaItems(queue.map(::mediaItem), index, 0); player.prepare(); player.play(); publish(player)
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
    override fun playQueueEntry(index: Int, revision: Long) {
        val expected = queueSignature.toList()
        if (revision != queueRevision || index !in expected.indices) return reject("select queue item", "The queue changed. Select the track again.")
        dispatch("select queue item", true) { player ->
            if (revision != queueRevision || !QueueProjection.select(player, index, expected)) throw QueueSelectionUnavailable()
            publish(player)
        }
    }
    private fun editQueue(revision: Long, action: (MediaController) -> Unit) {
        val expected = queueSignature.toList()
        if (revision != queueRevision) return reject("edit queue", "The queue changed. Please try again.")
        dispatch("edit queue") { player ->
            if (revision != queueRevision || QueueProjection.signature(player) != expected || !player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) throw QueueSelectionUnavailable()
            if (player.shuffleModeEnabled) throw IllegalStateException("Turn off shuffle before editing the queue.")
            action(player); publish(player)
        }
    }
    override fun queueTracks(tracks: List<TrackEntity>, next: Boolean, revision: Long) {
        val valid = tracks.filter { isPlayableUri(it.uri) }
        if (valid.size != tracks.size || valid.isEmpty()) return reject("edit queue", "Select valid local audio tracks.")
        editQueue(revision) { player ->
            val at = if (next && player.currentMediaItemIndex != C.INDEX_UNSET) player.currentMediaItemIndex + 1 else player.mediaItemCount
            player.addMediaItems(at, valid.map(::mediaItem))
        }
    }
    override fun removeQueueEntry(index: Int, revision: Long) = editQueue(revision) { player ->
        require(index > player.currentMediaItemIndex && index < player.mediaItemCount) { "Only upcoming tracks can be removed." }
        player.removeMediaItem(index)
    }
    override fun moveQueueEntry(index: Int, to: Int, revision: Long) = editQueue(revision) { player ->
        require(index > player.currentMediaItemIndex && to > player.currentMediaItemIndex && index < player.mediaItemCount && to < player.mediaItemCount) { "Only upcoming tracks can be moved." }
        player.moveMediaItem(index, to)
    }
    override fun clearUpcoming(revision: Long) = editQueue(revision) { player ->
        val start = (player.currentMediaItemIndex + 1).coerceAtLeast(0)
        if (start < player.mediaItemCount) player.removeMediaItems(start, player.mediaItemCount)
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
        LifecycleDiagnostics.record("PlaybackClient released identity=${System.identityHashCode(this)} generation=$generation", Throwable("release caller"))
        released = true; mainHandler.removeCallbacksAndMessages(null); commandQueue.clear()
        controller?.removeListener(playerListener); controller = null
        controllerFuture?.let(MediaController::releaseFuture); controllerFuture = null
    }

    private fun dispatch(name: String, replacesSelection: Boolean = false, action: (MediaController) -> Unit) {
        if (released) { LifecycleDiagnostics.record("Controller unavailable origin=dispatch client=${System.identityHashCode(this)} command=$name generation=$generation", Throwable("released client dispatch")); return reject(name, "Playback controller is no longer available.") }
        LifecycleDiagnostics.record("Playback command queued client=${System.identityHashCode(this)} generation=$generation command=$name pending=${commandQueue.hasPendingCommands}")
        Log.d(TAG, "Playback command received: $name"); AudioDiagnostics.record("Command queued: $name"); update { it.copy(lastCommand = name, lastCommandResult = "queued") }
        commandQueue.dispatch({ active ->
            runCatching { action(active) }.onSuccess { Log.d(TAG, "Playback command executed: $name"); AudioDiagnostics.record("Command executed: $name"); update { it.copy(lastCommand = name, lastCommandResult = "executed") } }
                .onFailure { error -> Log.e(TAG, "Playback command failed: $name", error); update { it.copy(lastCommand = name, lastCommandResult = "failed", error = if (error is QueueSelectionUnavailable) "The queue changed or playback controls are unavailable. Select the track again." else if (name == "edit queue") error.message ?: "Unable to edit queue." else "Playback command failed. Please try again.") } }
        }, replacesSelection)
        connectIfNeeded()
    }
    private fun reject(command: String, message: String) { Log.w(TAG, "Playback command rejected: $command"); AudioDiagnostics.record("Command rejected: $command"); update { it.copy(lastCommand = command, lastCommandResult = "rejected", error = message) } }
    private fun connectIfNeeded() {
        if (released || controller != null || controllerFuture != null) return
        generation++; attempts++
        val requestGeneration = generation
        LifecycleDiagnostics.record("Controller connecting client=${System.identityHashCode(this)} generation=$requestGeneration attempt=$attempts")
        update { it.copy(connectionGeneration = generation, connectionAttempts = attempts) }
        Log.d(TAG, "MediaController connection state=CONNECTING"); AudioDiagnostics.record("Controller connecting"); update { it.copy(connection = ControllerConnection.CONNECTING) }
        val future = controllerFactory?.invoke(controllerListener) ?: MediaController.Builder(context, SessionToken(context, ComponentName(context, AuroraPlaybackService::class.java))).setListener(controllerListener).buildAsync(); controllerFuture = future
        future.addListener({
            if (released || controllerFuture !== future) { LifecycleDiagnostics.record("Ignoring stale connection callback generation=$requestGeneration"); MediaController.releaseFuture(future); return@addListener }
            runCatching { future.get().also { check(it.isConnected) { "MediaController disconnected during connection" } } }.onSuccess { connected ->
            controller = connected; controllerFuture = future; connected.addListener(playerListener)
            LifecycleDiagnostics.record("Controller connected identity=${System.identityHashCode(connected)} generation=$requestGeneration")
            Log.d(TAG, "MediaController connection state=CONNECTED"); AudioDiagnostics.record("Controller connected"); update { it.copy(connection = ControllerConnection.CONNECTED, controllerIdentity = System.identityHashCode(connected).toString(), lastConnectedAt = System.currentTimeMillis(), error = null) }
            commandQueue.attach(connected); publish(connected); mainHandler.removeCallbacks(ticker); mainHandler.post(ticker)
        }.onFailure { error ->
            if (controllerFuture !== future || released) return@onFailure
            LifecycleDiagnostics.record("Controller connection failed generation=$requestGeneration", error)
            controllerFuture = null; MediaController.releaseFuture(future); commandQueue.detach(); Log.e(TAG, "MediaController connection state=FAILED", error)
            update { it.copy(connection = ControllerConnection.FAILED, error = "Playback service unavailable. Retrying connection…") }
            if (!released) { mainHandler.removeCallbacks(retryConnection); mainHandler.postDelayed(retryConnection, RETRY_DELAY_MS) }
        } }, ContextCompat.getMainExecutor(context))
    }
    private fun publish(player: Player, refreshQueue: Boolean = true) {
        val item = player.currentMediaItem
        val entries = if (refreshQueue) {
            val signature = QueueProjection.signature(player)
            if (signature != queueSignature) { queueSignature = signature; queueRevision++ }
            QueueProjection.entries(player)
        } else null
        update { old -> old.copy(mediaStoreId = item?.mediaId?.toLongOrNull(), hasCurrentItem = item != null, currentTitle = item?.mediaMetadata?.title?.toString(), currentArtist = item?.mediaMetadata?.artist?.toString(), currentArtworkUri = item?.mediaMetadata?.artworkUri?.toString(), canPlayPause = item != null && player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE), isPlaying = player.isPlaying, positionMs = player.currentPosition.coerceAtLeast(0), durationMs = player.duration.coerceAtLeast(0), queueSize = player.mediaItemCount, queueIndex = player.currentMediaItemIndex, queueEntries = entries ?: old.queueEntries, queueRevision = queueRevision, shuffleEnabled = player.shuffleModeEnabled, repeatMode = player.repeatMode, playerState = player.playbackState, connection = ControllerConnection.CONNECTED, canSkipNext = player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM), canSkipPrevious = player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) || (player.currentPosition > 3000 && player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)), canShuffle = player.isCommandAvailable(Player.COMMAND_SET_SHUFFLE_MODE), canRepeat = player.isCommandAvailable(Player.COMMAND_SET_REPEAT_MODE)) }
    }
    private fun mediaItem(track: TrackEntity): MediaItem { Log.d(TAG, "MediaItem created id=${track.mediaStoreId}"); return MediaItem.Builder().setMediaId(track.mediaStoreId.toString()).setUri(track.uri).setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).setArtworkUri(track.artworkUri?.let(Uri::parse)).setDurationMs(track.durationMs.takeIf { it > 0 }).build()).build() }
    private fun update(transform: (PlaybackSnapshot) -> PlaybackSnapshot) { _snapshot.value = transform(_snapshot.value) }
    private fun isPlayableUri(value: String) = runCatching { Uri.parse(value).scheme in setOf("content", "file") }.getOrDefault(false)
}
