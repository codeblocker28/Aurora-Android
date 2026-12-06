package dev.aurora.player.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi

/** A read-only projection; index refers to the authoritative timeline, not display order. */
data class QueueEntry(
    val index: Int,
    val mediaId: String,
    val title: String?,
    val artist: String?,
    val artworkUri: String?,
    val durationMs: Long?,
    val isCurrent: Boolean
)

@UnstableApi
internal object QueueProjection {
    fun signature(player: Player): List<Pair<Any, MediaItem>> {
        val timeline = player.currentTimeline
        val window = Timeline.Window()
        return (0 until timeline.windowCount).map { timeline.getWindow(it, window).let { w -> w.uid to w.mediaItem } }
    }

    fun entries(player: Player): List<QueueEntry> {
        val timeline = player.currentTimeline
        val count = timeline.windowCount
        val order = mutableListOf<Int>()
        val seen = BooleanArray(count)
        var current = timeline.getFirstWindowIndex(player.shuffleModeEnabled)
        while (current in 0 until count && !seen[current]) {
            order.add(current); seen[current] = true
            current = timeline.getNextWindowIndex(current, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
        }
        // A malformed or unavailable traversal must never hide queue entries.
        for (index in 0 until count) if (!seen[index]) order.add(index)
        val window = Timeline.Window()
        return order.map { index ->
            timeline.getWindow(index, window)
            val metadata = window.mediaItem.mediaMetadata
            QueueEntry(index, window.mediaItem.mediaId, metadata.title?.toString(), metadata.artist?.toString(),
                metadata.artworkUri?.toString(), window.durationMs.takeIf { it != C.TIME_UNSET && it >= 0 }
                    ?: metadata.durationMs?.takeIf { it >= 0 }, index == player.currentMediaItemIndex)
        }
    }

    fun select(player: Player, index: Int, expected: List<Pair<Any, MediaItem>>): Boolean {
        if (!player.isCommandAvailable(Player.COMMAND_SEEK_TO_MEDIA_ITEM) || !player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE) || index !in expected.indices || signature(player) != expected) return false
        player.seekTo(index, 0)
        player.play()
        return true
    }
}
