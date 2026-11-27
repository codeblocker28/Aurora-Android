package dev.aurora.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.playback.PlaybackEngineStatus
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurora.player.ui.design.AuroraArtwork
import dev.aurora.player.ui.design.AuroraColors
import dev.aurora.player.ui.design.AuroraShapes
import dev.aurora.player.ui.design.AuroraState
import dev.aurora.player.ui.design.AuroraStateView
import dev.aurora.player.ui.design.AuroraType

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val tabs = listOf(Tab("library", "Library", Icons.Default.LibraryMusic), Tab("nowPlaying", "Now Playing", Icons.Default.Album),
    Tab("queue", "Queue", Icons.Default.QueueMusic), Tab("playlists", "Playlists", Icons.Default.PlaylistPlay))

/** The shell consumes the controller snapshot; it does not own playback or a queue. */
@Composable
internal fun PlaybackNavigation(state: AuroraUiState, selectedTab: String, onToggle: () -> Unit, onNext: () -> Unit,
                                openTab: (String) -> Unit, showMini: Boolean) {
    Column(Modifier.fillMaxWidth().background(AuroraColors.Background)) {
        if (showMini && state.playback.hasCurrentItem) MiniPlayback(state, onToggle, onNext) { openTab("nowPlaying") }
        Row(Modifier.fillMaxWidth().background(AuroraColors.Surface).navigationBarsPadding().selectableGroup(),
            verticalAlignment = Alignment.CenterVertically) {
            tabs.forEach { tab ->
                val selected = selectedTab == tab.route
                Column(Modifier.weight(1f).heightIn(min = 56.dp).selectable(selected = selected, role = Role.Tab, onClick = { openTab(tab.route) }),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.width(56.dp).height(28.dp).clip(AuroraShapes.large)
                        .background(if (selected) AuroraColors.SelectedContainer else androidx.compose.ui.graphics.Color.Transparent), contentAlignment = Alignment.Center) {
                        Icon(tab.icon, contentDescription = null, modifier = Modifier.size(21.dp), tint = if (selected) AuroraColors.Accent else AuroraColors.SecondaryText)
                    }
                    Text(tab.label, style = AuroraType.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (selected) AuroraColors.Accent else AuroraColors.SecondaryText)
                }
            }
        }
    }
}

@Composable
internal fun MiniPlayback(state: AuroraUiState, onToggle: () -> Unit, onNext: () -> Unit, openPlaying: () -> Unit) {
    val playback = state.playback
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val current = playback.queueEntries.firstOrNull { it.isCurrent }
    val track = state.tracks.firstOrNull { it.mediaStoreId == playback.mediaStoreId }
    val title = playback.currentTitle?.takeIf { it.isNotBlank() } ?: current?.title?.takeIf { it.isNotBlank() } ?: track?.title ?: "Unknown title"
    val artist = playback.currentArtist?.takeIf { it.isNotBlank() } ?: current?.artist?.takeIf { it.isNotBlank() } ?: track?.artist ?: "Unknown artist"
    val artwork = playback.currentArtworkUri ?: current?.artworkUri ?: track?.artworkUri
    Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 6.dp).clip(AuroraShapes.medium)
        .background(AuroraColors.Elevated).border(1.dp, AuroraColors.Divider, AuroraShapes.medium).testTag("mini-player")) {
        Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "Open Now Playing", onClick = openPlaying), verticalAlignment = Alignment.CenterVertically) {
                AuroraArtwork(artwork, "Album artwork", size = 40.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = AuroraType.Track, color = AuroraColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(artist, style = AuroraType.Body, color = AuroraColors.SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        val actual = when (engine.actual) { "Native libFLAC + AudioTrack" -> " · libFLAC"; "Media3 ExoPlayer" -> " · Media3"; else -> "" }
                        if (actual.isNotEmpty()) Text(actual, style = AuroraType.Technical, color = AuroraColors.Accent, maxLines = 1)
                    }
                }
            }
            IconButton(onClick = onToggle, enabled = playback.canPlayPause) { Icon(if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (playback.isPlaying) "Pause" else "Play", tint = if (playback.canPlayPause) AuroraColors.Text else AuroraColors.Disabled) }
            IconButton(onClick = onNext, enabled = playback.canSkipNext) { Icon(Icons.Default.SkipNext, "Next track", tint = if (playback.canSkipNext) AuroraColors.SecondaryText else AuroraColors.Disabled) }
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(AuroraColors.Surface)) {
            if (playback.durationMs > 0) {
                val progress = (playback.positionMs.toDouble() / playback.durationMs).toFloat().coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(AuroraColors.Accent)
                    .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }.testTag("mini-progress"))
            }
        }
    }
}
