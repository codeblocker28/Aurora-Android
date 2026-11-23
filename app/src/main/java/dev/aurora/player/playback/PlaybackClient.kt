package dev.aurora.player.playback

import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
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

/** Activity-side controller. The service remains the owner of audio playback and audio focus. */
class PlaybackClient(private val context: Context) {
    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val future = MediaController.Builder(
        context, SessionToken(context, ComponentName(context, AuroraPlaybackService::class.java))
    ).buildAsync()
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
        override fun onPlayerError(error: PlaybackException) {
            _snapshot.value = _snapshot.value.copy(isPlaying = false, error = error.errorCodeName)
        }
    }
    private val ticker = object : Runnable {
        override fun run() {
            controller { publish(it) }
            mainHandler.postDelayed(this, 500)
        }
    }

    init {
        future.addListener({
            runCatching {
                future.get().also { it.addListener(listener); publish(it); mainHandler.post(ticker) }
            }.onFailure { _snapshot.value = _snapshot.value.copy(error = "Playback service unavailable") }
        }, ContextCompat.getMainExecutor(context))
    }

    fun play(track: TrackEntity, queue: List<TrackEntity>) = controller { player ->
        val items = queue.map(::mediaItem)
        val index = queue.indexOfFirst { it.mediaStoreId == track.mediaStoreId }.coerceAtLeast(0)
        player.setMediaItems(items, index, 0)
        player.prepare()
        player.play()
        publish(player)
    }
    fun togglePlayPause() = controller { player -> if (player.isPlaying) player.pause() else player.play(); publish(player) }
    fun seekTo(positionMs: Long) = controller { player -> player.seekTo(positionMs.coerceAtLeast(0)); publish(player) }
    fun skipNext() = controller { player -> player.seekToNextMediaItem(); publish(player) }
    fun skipPrevious() = controller { player -> player.seekToPreviousMediaItem(); publish(player) }
    fun clearError() { _snapshot.value = _snapshot.value.copy(error = null) }
    fun release() {
        mainHandler.removeCallbacks(ticker)
        future.addListener({ runCatching { future.get().removeListener(listener) }; MediaController.releaseFuture(future) }, ContextCompat.getMainExecutor(context))
    }

    private fun controller(action: (MediaController) -> Unit) {
        future.addListener({ runCatching { action(future.get()) }.onFailure { _snapshot.value = _snapshot.value.copy(error = "Playback controller unavailable") } }, ContextCompat.getMainExecutor(context))
    }
    private fun publish(player: Player) {
        val item = player.currentMediaItem
        _snapshot.value = PlaybackSnapshot(
            mediaStoreId = item?.mediaId?.toLongOrNull(), isPlaying = player.isPlaying,
            positionMs = player.currentPosition.coerceAtLeast(0), durationMs = player.duration.coerceAtLeast(0), error = _snapshot.value.error
        )
    }
    private fun mediaItem(track: TrackEntity) = MediaItem.Builder()
        .setMediaId(track.mediaStoreId.toString()).setUri(track.uri)
        .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).setAlbumTitle(track.album).build()).build()
}
