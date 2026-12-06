package dev.aurora.player.playback

import android.os.Looper
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.MediaMetadata
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlin.random.Random

/** The session timeline owns queue entries; the attached engine plays one selected item. */
@UnstableApi
internal class QueuePlayer(
    looper: Looper,
    private val choose: (Long, MediaItem, Long) -> Unit,
    private val cancel: () -> Unit,
    private val random: Random = Random.Default
) : SimpleBasePlayer(looper) {
    private data class Entry(val id: Long, val item: MediaItem)
    private var entries = emptyList<Entry>()
    private var nextId = 0L
    private var index = C.INDEX_UNSET
    private var generation = 0L
    private var delegate: Player? = null
    private var listener: Player.Listener? = null
    private var loading = false
    private var desired = false
    private var prepared = false
    private var position = 0L
    private var endedGeneration = -1L
    private var shuffle = false
    private var repeat = Player.REPEAT_MODE_OFF
    private var shuffledIds = emptyList<Long>()
    private val handler = Handler(looper)
    private val progress = object : Runnable {
        override fun run() {
            invalidateState()
            if (prepared && desired && !loading && delegate?.playbackState != Player.STATE_ENDED) handler.postDelayed(this, 500)
        }
    }
    private fun updateProgress() { handler.removeCallbacks(progress); if (prepared && desired && !loading) handler.postDelayed(progress, 500) }

    val currentGeneration get() = generation
    val currentItems get() = entries.map { it.item }
    val currentIndex get() = index
    val wantsPlay get() = desired
    val wantsPrepare get() = prepared
    val pendingPosition get() = position
    val currentShuffleOrder get() = shuffledIndices()

    fun attach(player: Player) {
        listener?.let { delegate?.removeListener(it) }
        delegate = player
        val observed = player
        val l = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (delegate !== observed) return
                if (!advanceIfEnded()) invalidateState()
            }
        }
        listener = l; player.addListener(l); invalidateState()
    }
    fun seed(items: List<MediaItem>, current: Int, positionMs: Long, play: Boolean, isPrepared: Boolean, shuffleEnabled: Boolean = false, repeatMode: Int = Player.REPEAT_MODE_OFF, shuffleOrder: List<Int>? = null) {
        entries = items.map { Entry(++nextId, it) }; index = if (entries.isEmpty()) C.INDEX_UNSET else current.coerceIn(entries.indices)
        shuffle = shuffleEnabled; repeat = repeatMode
        if (shuffleOrder != null && shuffleOrder.size == entries.size && shuffleOrder.toSet() == entries.indices.toSet()) shuffledIds = shuffleOrder.map { entries[it].id }
        else rebuildShuffle()
        position = positionMs.coerceAtLeast(0); desired = play; prepared = isPrepared; generation++
        loading = false; invalidateState()
    }
    fun selected(request: Long) { if (request == generation) { loading = false; if (!advanceIfEnded()) invalidateState(); updateProgress() } }
    fun reselect() { if (index in entries.indices) navigate(index, position) }
    fun failed(request: Long) { if (request == generation) { loading = false; invalidateState() } }
    fun close() { handler.removeCallbacks(progress); listener?.let { delegate?.removeListener(it) }; delegate = null; listener = null }

    private fun advanceIfEnded(): Boolean {
        if (loading || delegate?.playbackState != Player.STATE_ENDED || !prepared || !desired || endedGeneration == generation) return false
        endedGeneration = generation
        val next = if (repeat == Player.REPEAT_MODE_ONE) index else neighbor(index, forward = true, wrap = repeat == Player.REPEAT_MODE_ALL)
        if (next == C.INDEX_UNSET) return false
        navigate(next, 0)
        return true
    }

    private fun rebuildShuffle() { shuffledIds = entries.map { it.id }.shuffled(random) }
    private fun shuffledIndices(): List<Int> {
        val indices = entries.withIndex().associate { it.value.id to it.index }
        return shuffledIds.mapNotNull(indices::get)
    }
    private fun traversal(): List<Int> = if (!shuffle) entries.indices.toList() else shuffledIndices()
    private fun neighbor(current: Int, forward: Boolean, wrap: Boolean): Int {
        val order = traversal(); val at = order.indexOf(current)
        if (at < 0 || order.isEmpty()) return C.INDEX_UNSET
        val next = at + if (forward) 1 else -1
        return if (next in order.indices) order[next] else if (wrap) order[if (forward) 0 else order.lastIndex] else C.INDEX_UNSET
    }

    /** Timeline navigation must match the queue traversal seen by local and remote controllers. */
    private class QueueTimeline(private val base: Timeline, private val order: List<Int>) : Timeline() {
        override fun getWindowCount() = base.windowCount
        override fun getPeriodCount() = base.periodCount
        override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window = base.getWindow(windowIndex, window, defaultPositionProjectionUs)
        override fun getPeriod(periodIndex: Int, period: Period, setIds: Boolean): Period = base.getPeriod(periodIndex, period, setIds)
        override fun getIndexOfPeriod(uid: Any) = base.getIndexOfPeriod(uid)
        override fun getUidOfPeriod(periodIndex: Int): Any = base.getUidOfPeriod(periodIndex)
        override fun getFirstWindowIndex(shuffleModeEnabled: Boolean) = if (shuffleModeEnabled) order.firstOrNull() ?: C.INDEX_UNSET else base.getFirstWindowIndex(false)
        override fun getLastWindowIndex(shuffleModeEnabled: Boolean) = if (shuffleModeEnabled) order.lastOrNull() ?: C.INDEX_UNSET else base.getLastWindowIndex(false)
        override fun getNextWindowIndex(windowIndex: Int, repeatMode: Int, shuffleModeEnabled: Boolean): Int = adjacent(windowIndex, repeatMode, shuffleModeEnabled, true)
        override fun getPreviousWindowIndex(windowIndex: Int, repeatMode: Int, shuffleModeEnabled: Boolean): Int = adjacent(windowIndex, repeatMode, shuffleModeEnabled, false)
        private fun adjacent(index: Int, repeatMode: Int, shuffled: Boolean, forward: Boolean): Int {
            if (!shuffled) return if (forward) base.getNextWindowIndex(index, repeatMode, false) else base.getPreviousWindowIndex(index, repeatMode, false)
            if (repeatMode == Player.REPEAT_MODE_ONE) return index
            val at = order.indexOf(index); if (at < 0) return C.INDEX_UNSET
            val next = at + if (forward) 1 else -1
            return if (next in order.indices) order[next] else if (repeatMode == Player.REPEAT_MODE_ALL && order.isNotEmpty()) order[if (forward) 0 else order.lastIndex] else C.INDEX_UNSET
        }
    }

    override fun getState(): State {
        val player = delegate
        val actualPosition = if (loading) position else player?.currentPosition ?: position
        val duration = player?.duration ?: C.TIME_UNSET
        val playlist = entries.mapIndexed { i, entry ->
            MediaItemData.Builder(entry.id).setMediaItem(entry.item).setIsSeekable(true)
                .setDurationUs(if (i == index && duration != C.TIME_UNSET && !loading) duration * 1000 else C.TIME_UNSET).build()
        }
        val timeline = QueueTimeline(State.Builder().setPlaylist(playlist).build().timeline, shuffledIndices())
        val previous = neighbor(index, forward = false, wrap = repeat == Player.REPEAT_MODE_ALL)
        val next = neighbor(index, forward = true, wrap = repeat == Player.REPEAT_MODE_ALL)
        val commands = Player.Commands.Builder().add(Player.COMMAND_PLAY_PAUSE).add(Player.COMMAND_PREPARE).add(Player.COMMAND_STOP)
            .add(Player.COMMAND_SET_MEDIA_ITEM).add(Player.COMMAND_CHANGE_MEDIA_ITEMS).add(Player.COMMAND_GET_CURRENT_MEDIA_ITEM).add(Player.COMMAND_GET_TIMELINE)
            .add(Player.COMMAND_SET_SHUFFLE_MODE).add(Player.COMMAND_SET_REPEAT_MODE)
            .add(Player.COMMAND_GET_METADATA).add(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM).add(Player.COMMAND_SEEK_TO_MEDIA_ITEM)
            .addIf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, previous != C.INDEX_UNSET).addIf(Player.COMMAND_SEEK_TO_PREVIOUS, previous != C.INDEX_UNSET || actualPosition > 3000)
            .addIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, next != C.INDEX_UNSET).addIf(Player.COMMAND_SEEK_TO_NEXT, next != C.INDEX_UNSET).build()
        val state = when { index == C.INDEX_UNSET || !prepared -> Player.STATE_IDLE; loading -> Player.STATE_BUFFERING; else -> player?.playbackState ?: Player.STATE_IDLE }
        val suppression = if (!loading && desired && player != null && !player.playWhenReady) Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
            else player?.playbackSuppressionReason ?: Player.PLAYBACK_SUPPRESSION_REASON_NONE
        return State.Builder().setPlaylist(timeline, player?.currentTracks ?: Tracks.EMPTY, entries.getOrNull(index)?.item?.mediaMetadata ?: MediaMetadata.EMPTY).setCurrentMediaItemIndex(index).setAvailableCommands(commands)
            .setPlaybackState(state).setPlayWhenReady(desired, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setShuffleModeEnabled(shuffle).setRepeatMode(repeat)
            .setPlaybackSuppressionReason(suppression)
            .setContentPositionMs(PositionSupplier { (if (loading) position else delegate?.currentPosition ?: position).coerceAtLeast(0) })
            .setPlayerError(if (loading) null else player?.playerError).build()
    }
    private fun navigate(target: Int, positionMs: Long) {
        if (target !in entries.indices) return
        index = target; position = positionMs.coerceAtLeast(0); generation++; loading = true; endedGeneration = -1L
        handler.removeCallbacks(progress); delegate?.pause(); invalidateState(); choose(generation, entries[index].item, position)
    }
    override fun handleSetMediaItems(mediaItems: List<MediaItem>, startIndex: Int, startPositionMs: Long): ListenableFuture<*> {
        entries = mediaItems.map { Entry(++nextId, it) }; rebuildShuffle(); desired = false; prepared = false
        if (entries.isEmpty()) { generation++; index = C.INDEX_UNSET; loading = false; cancel(); delegate?.stop() }
        else navigate(startIndex.coerceIn(entries.indices), if (startPositionMs == C.TIME_UNSET) 0 else startPositionMs)
        return Futures.immediateVoidFuture()
    }
    override fun handleAddMediaItems(index: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        val current = entries.getOrNull(this.index)?.id
        val at = index.coerceIn(0, entries.size)
        val added = mediaItems.map { Entry(++nextId, it) }
        entries = entries.toMutableList().apply { addAll(at, added) }
        // Existing shuffled entries retain their relative traversal; newly added items
        // join at the end. No edit silently starts a new random cycle.
        shuffledIds = shuffledIds + added.map { it.id }
        if (current != null) this.index = entries.indexOfFirst { it.id == current }
        else if (entries.isNotEmpty()) navigate(0, 0)
        return Futures.immediateVoidFuture()
    }
    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int): ListenableFuture<*> {
        val current = entries.getOrNull(index)?.id
        val from = fromIndex.coerceIn(0, entries.size); val to = toIndex.coerceIn(from, entries.size)
        val removed = entries.subList(from, to).map { it.id }.toSet()
        entries = entries.toMutableList().apply { subList(from, to).clear() }
        shuffledIds = shuffledIds.filterNot { it in removed }
        val retained = entries.indexOfFirst { it.id == current }
        if (retained >= 0) index = retained
        else if (entries.isNotEmpty()) navigate(from.coerceAtMost(entries.lastIndex), 0)
        else { generation++; index = C.INDEX_UNSET; loading = false; prepared = false; desired = false; cancel(); delegate?.stop() }
        return Futures.immediateVoidFuture()
    }
    override fun handleMoveMediaItems(fromIndex: Int, toIndex: Int, newIndex: Int): ListenableFuture<*> {
        val current = entries.getOrNull(index)?.id
        val from = fromIndex.coerceIn(0, entries.size); val to = toIndex.coerceIn(from, entries.size)
        val copy = entries.toMutableList(); val moving = copy.subList(from, to).toList(); copy.subList(from, to).clear()
        copy.addAll(newIndex.coerceIn(0, copy.size), moving); entries = copy
        // Physical reorder does not change an active shuffle traversal.
        index = entries.indexOfFirst { it.id == current }
        return Futures.immediateVoidFuture()
    }
    override fun handleReplaceMediaItems(fromIndex: Int, toIndex: Int, mediaItems: List<MediaItem>): ListenableFuture<*> {
        val current = entries.getOrNull(index)?.id
        val from = fromIndex.coerceIn(0, entries.size); val to = toIndex.coerceIn(from, entries.size)
        val copy = entries.toMutableList(); val removed = copy.subList(from, to).map { it.id }.toSet()
        copy.subList(from, to).clear(); val added = mediaItems.map { Entry(++nextId, it) }
        copy.addAll(from, added); entries = copy
        shuffledIds = shuffledIds.filterNot { it in removed } + added.map { it.id }
        val retained = entries.indexOfFirst { it.id == current }
        if (retained >= 0) index = retained
        else if (entries.isNotEmpty()) navigate(from.coerceAtMost(entries.lastIndex), 0)
        else { generation++; index = C.INDEX_UNSET; loading = false; prepared = false; desired = false; cancel(); delegate?.stop() }
        return Futures.immediateVoidFuture()
    }
    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        desired = playWhenReady
        if (playWhenReady && !loading && delegate?.playbackState == Player.STATE_ENDED && index in entries.indices) navigate(index, 0)
        else if (!loading) delegate?.playWhenReady = playWhenReady
        updateProgress()
        return Futures.immediateVoidFuture()
    }
    override fun handlePrepare(): ListenableFuture<*> { prepared = true; if (!loading) delegate?.prepare(); updateProgress(); return Futures.immediateVoidFuture() }
    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> { if (shuffle != shuffleModeEnabled) { shuffle = shuffleModeEnabled; if (shuffle) rebuildShuffle() }; return Futures.immediateVoidFuture() }
    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> { repeat = repeatMode; return Futures.immediateVoidFuture() }
    override fun handleStop(): ListenableFuture<*> { generation++; loading = false; desired = false; prepared = false; position = 0; handler.removeCallbacks(progress); cancel(); delegate?.stop(); return Futures.immediateVoidFuture() }
    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
        val target = if (mediaItemIndex == C.INDEX_UNSET) index else mediaItemIndex
        val pos = if (positionMs == C.TIME_UNSET) 0L else positionMs.coerceAtLeast(0)
        if (target != index || (!loading && delegate?.playbackState == Player.STATE_ENDED)) navigate(target, pos)
        else { position = pos; if (!loading) delegate?.seekTo(pos) }
        return Futures.immediateVoidFuture()
    }
}
