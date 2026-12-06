package dev.aurora.player.playback

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors

/** Owns exactly one engine at a time. All methods and session updates run on the application Looper. */
@UnstableApi
internal class PlaybackCoordinator(
    private val create: (Engine) -> OwnedPlayer,
    private val publish: (Player) -> Unit,
    private val releasing: (ListenableFuture<*>) -> Unit = {},
    private val changed: () -> Unit = {},
    private val externalQueue: () -> Boolean = { false },
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val recovered: (ListenableFuture<*>, ListenableFuture<*>) -> Boolean = { _, _ -> true },
    private val watchRecovery: (ListenableFuture<*>, ListenableFuture<*>) -> Unit = { _, _ -> }
) {
    enum class Engine { STANDARD, NATIVE }
    internal class OwnedPlayer(val player: Player, val release: () -> ListenableFuture<*>, val recovery: (() -> ListenableFuture<*>)?) {
        constructor(player: Player, release: () -> ListenableFuture<*>) : this(player, release, null)
    }
    private data class Resume(val item: MediaItem?, val position: Long, val play: Boolean, val prepared: Boolean, val durationUs: Long)

    var activeEngine = Engine.STANDARD
        private set
    var active: OwnedPlayer = create(Engine.STANDARD)
        private set
    var transitionError: Throwable? = null
        private set
    var transitioning = false
        private set
    private var requested = Engine.STANDARD
    private var closed = false
    private var saved: Resume? = null
    private var transitionPlayer: TransitionPlayer? = null
    private var standardQueue = emptyList<MediaItem>()
    private val settled = mutableListOf<() -> Unit>()

    fun rememberStandardQueue(items: List<MediaItem>) { if (items.isNotEmpty()) standardQueue = items.toList() }
    fun forgetStandardQueue() { standardQueue = emptyList() }
    fun whenSettled(callback: () -> Unit) { if (transitioning) settled.add(callback) else callback() }
    private fun notifySettled() { changed(); val callbacks = settled.toList(); settled.clear(); callbacks.forEach { it() } }

    /** Keeps the existing session commandable while no engine is allowed to own output. */
    private inner class TransitionPlayer : SimpleBasePlayer(handler.looper) {
        private var error: PlaybackException? = null
        private val commands = Player.Commands.Builder().add(Player.COMMAND_PLAY_PAUSE).add(Player.COMMAND_PREPARE)
            .add(Player.COMMAND_STOP).add(Player.COMMAND_SET_MEDIA_ITEM).add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM)
            .add(Player.COMMAND_GET_TIMELINE).add(Player.COMMAND_GET_METADATA).add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM).build()
        override fun getState(): State {
            val state = saved
            val items = state?.item?.let { listOf(MediaItemData.Builder(it.mediaId.ifEmpty { "transition" }).setMediaItem(it).setDurationUs(state.durationUs).setIsSeekable(true).build()) } ?: emptyList()
            return State.Builder().setAvailableCommands(commands).setPlaylist(items)
                .setPlaybackState(if (state?.prepared == true && error == null) Player.STATE_BUFFERING else Player.STATE_IDLE)
                .setPlayWhenReady(state?.play == true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
                .setContentPositionMs(state?.position ?: 0).setPlayerError(error).build()
        }
        fun fail(cause: Throwable) { error = PlaybackException("Playback engine cleanup failed: ${cause.message ?: cause.javaClass.simpleName}", cause, PlaybackException.ERROR_CODE_UNSPECIFIED); invalidateState() }
        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> { saved = saved?.copy(play = playWhenReady); return Futures.immediateVoidFuture() }
        override fun handleStop(): ListenableFuture<*> { cancelPendingPlayback(); return Futures.immediateVoidFuture() }
        override fun handlePrepare(): ListenableFuture<*> { saved = saved?.copy(prepared = true); return Futures.immediateVoidFuture() }
        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> { saved = saved?.copy(position = if (positionMs == C.TIME_UNSET) 0 else positionMs.coerceAtLeast(0)); return Futures.immediateVoidFuture() }
        override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
            val selected = mediaItems.getOrNull(startIndex.coerceAtLeast(0))
            saved = Resume(selected, if (startPositionMs == C.TIME_UNSET) 0 else startPositionMs.coerceAtLeast(0), false, false, C.TIME_UNSET)
            return Futures.immediateVoidFuture()
        }
    }

    fun select(engine: Engine, selection: MediaItem? = null, positionMs: Long = C.TIME_UNSET, forcePrepare: Boolean = false) {
        check(Looper.myLooper() == handler.looper)
        if (closed || transitionError != null) return
        requested = engine
        if (transitioning && selection != null) saved = saved?.copy(item = selection, position = if (positionMs == C.TIME_UNSET) 0 else positionMs.coerceAtLeast(0), durationUs = C.TIME_UNSET)
        if (transitioning || engine == activeEngine) return
        val player = active.player
        if (activeEngine == Engine.STANDARD && !externalQueue() && standardQueue.isEmpty()) rememberStandardQueue((0 until player.mediaItemCount).map { player.getMediaItemAt(it) })
        saved = Resume(selection ?: player.currentMediaItem, if (selection != null) (if (positionMs == C.TIME_UNSET) 0 else positionMs.coerceAtLeast(0)) else player.currentPosition.coerceAtLeast(0), player.playWhenReady, forcePrepare || selection != null || player.playbackState != Player.STATE_IDLE, if (selection != null || player.duration == C.TIME_UNSET) C.TIME_UNSET else player.duration * 1000)
        transitioning = true
        transitionPlayer = TransitionPlayer().also(publish)
        changed()
        // A native release is asynchronous. No replacement is constructed until cleanup succeeds.
        val completion = try { active.release() } catch (e: Exception) { Futures.immediateFailedFuture<Any>(e) }
        releasing(completion)
        val recovery = try { active.recovery?.invoke() } catch (error: Exception) {
            Log.e("AURORA_AUDIO", "Unable to observe native cleanup recovery", error); null
        }
        if (recovery != null) watchRecovery(completion, recovery)
        completion.addListener({ handler.post {
            if (closed) return@post
            try { completion.get() } catch (e: Exception) {
                transitionError = e.cause ?: e
                transitioning = false
                transitionPlayer?.fail(transitionError!!)
                notifySettled()
                Log.e("AURORA_AUDIO", "Engine cleanup failed; audio ownership retained", transitionError)
                val late = recovery
                late?.addListener({ handler.post {
                    if (closed || transitionError == null || transitioning) return@post
                    val confirmed = runCatching { late.get(); true }.getOrDefault(false)
                    if (!confirmed || !recovered(completion, late)) return@post
                    // Do not resume on a delayed cleanup; require a new user playback action.
                    saved = saved?.copy(play = false, prepared = false)
                    transitionError = null
                    transitioning = true
                    finishReleased(selection)
                } }, MoreExecutors.directExecutor())
                return@post
            }
            finishReleased(selection)

        } }, MoreExecutors.directExecutor())
    }

    private fun finishReleased(selection: MediaItem?) {
            var replacement: OwnedPlayer? = null
            try {
                val target = requested
                val next = create(target).also { replacement = it }
                active = next; activeEngine = target
                saved?.let { state ->
                    state.item?.let { item ->
                        if (target == Engine.STANDARD && !externalQueue() && standardQueue.isNotEmpty()) {
                            val index = standardQueue.indexOfFirst { it.mediaId == item.mediaId && it.localConfiguration?.uri == item.localConfiguration?.uri }
                            val queue = if (index >= 0) standardQueue else standardQueue + item
                            next.player.setMediaItems(queue, if (index >= 0) index else queue.lastIndex, state.position)
                        } else next.player.setMediaItem(item, state.position)
                    }
                    if (selection == null) {
                        if (state.prepared && state.item != null) next.player.prepare()
                        next.player.playWhenReady = state.play && state.item != null
                    }
                }
                saved = null
                publish(next.player)
                transitionPlayer?.release(); transitionPlayer = null
            } catch (e: Exception) {
                // The replacement may have been constructed before configuration failed.
                try { replacement?.release?.invoke() } catch (cleanup: Exception) { e.addSuppressed(cleanup) }
                transitionError = e
                releasing(Futures.immediateFailedFuture<Any>(e))
                transitionPlayer?.fail(e)
                Log.e("AURORA_AUDIO", "Engine transition failed", e)
            } finally { transitioning = false; notifySettled() }
    }

    fun cancelPendingPlayback() {
        saved = saved?.copy(play = false, prepared = false, position = 0)
    }

    fun close() {
        check(Looper.myLooper() == handler.looper)
        if (closed) return
        closed = true
        if (!transitioning && transitionError == null) {
            val completion = try { active.release() } catch (e: Exception) { Futures.immediateFailedFuture<Any>(e) }
            releasing(completion)
            val recovery = try { active.recovery?.invoke() } catch (error: Exception) {
                Log.e("AURORA_AUDIO", "Unable to observe native cleanup recovery", error); null
            }
            if (recovery != null) watchRecovery(completion, recovery)
        }
    }
}
