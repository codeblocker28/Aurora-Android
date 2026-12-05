package dev.aurora.player.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.playback.ControllerConnection
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.ui.AuroraUiState
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraType

private data class AuroraNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val AuroraTabs = listOf(
    AuroraNavTab("library", "Library", Icons.Rounded.LibraryMusic),
    AuroraNavTab("nowPlaying", "Now Playing", Icons.Rounded.Album),
    AuroraNavTab("queue", "Queue", Icons.Rounded.QueueMusic),
    AuroraNavTab("playlists", "Playlists", Icons.Rounded.PlaylistPlay)
)

/**
 * Truthful lifecycle & playback-engine banners driven strictly by PlaybackSnapshot & PlaybackEngineStatus.
 */
@Composable
fun AuroraSystemBanners(
    state: AuroraUiState,
    onOpenSignalPath: () -> Unit,
    modifier: Modifier = Modifier
) {
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val isReconnecting = state.playback.connection == ControllerConnection.DISCONNECTED ||
        state.playback.connection == ControllerConnection.FAILED
    val isNativeFallback = engine.transition == "Fallback to Media3"

    Column(modifier = modifier.fillMaxWidth()) {
        if (isReconnecting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AuroraColors.WarningContainer)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sync,
                    contentDescription = null,
                    tint = AuroraColors.Warning,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Reconnecting MediaController to AuroraPlaybackService…",
                    style = AuroraType.Body,
                    color = AuroraColors.Warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = AuroraColors.WarningBorder)
        }

        if (isNativeFallback) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AuroraColors.WarningContainer)
                    .clickable(onClick = onOpenSignalPath)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = null,
                    tint = AuroraColors.Warning,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Native AudioTrack fallback → Active: ${engine.actual}",
                    style = AuroraType.Body,
                    color = AuroraColors.Warning,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = AuroraColors.WarningBorder)
        }
    }
}

/**
 * Persistent bottom shell combining the floating mini-player and 4-destination navigation bar.
 */
@Composable
fun AuroraShellBottomBar(
    state: AuroraUiState,
    selectedTab: String,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSelectTab: (String) -> Unit,
    showMiniPlayer: Boolean,
    showBottomNav: Boolean = true
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(AuroraColors.Background)
    ) {
        if (showMiniPlayer && state.playback.hasCurrentItem) {
            AuroraMiniPlayer(
                state = state,
                onTogglePlayPause = onTogglePlayPause,
                onSkipNext = onSkipNext,
                onOpenNowPlaying = { onSelectTab("nowPlaying") }
            )
        }
        if (showBottomNav) {
            AuroraBottomBar(
                selectedTab = selectedTab,
                onSelectTab = onSelectTab
            )
        }
    }
}

/**
 * 64dp-class floating mini-player card with 48dp touch targets and live progress bar.
 */
@Composable
fun AuroraMiniPlayer(
    state: AuroraUiState,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier
) {
    val playback = state.playback
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val current = playback.queueEntries.firstOrNull { it.isCurrent }
    val track = state.tracks.firstOrNull { it.mediaStoreId == playback.mediaStoreId }
    val title = playback.currentTitle?.takeIf { it.isNotBlank() }
        ?: current?.title?.takeIf { it.isNotBlank() }
        ?: track?.title
        ?: "Unknown title"
    val artist = playback.currentArtist?.takeIf { it.isNotBlank() }
        ?: current?.artist?.takeIf { it.isNotBlank() }
        ?: track?.artist
        ?: "Unknown artist"
    val artwork = playback.currentArtworkUri ?: current?.artworkUri ?: track?.artworkUri

    val engineTag = when (engine.actual) {
        "Native libFLAC + AudioTrack" -> "libFLAC"
        "Media3 ExoPlayer" -> "Media3"
        else -> null
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 10.dp, bottom = 6.dp)
            .testTag("mini-player"),
        color = AuroraColors.Elevated,
        shape = AuroraShapes.medium,
        border = BorderStroke(1.dp, AuroraColors.Divider)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(AuroraShapes.small)
                        .clickable(onClickLabel = "Open Now Playing", onClick = onOpenNowPlaying),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AuroraArtwork(artwork, "Album artwork", size = 40.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = AuroraType.Track,
                            color = AuroraColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = artist,
                                style = AuroraType.Body,
                                color = AuroraColors.SecondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (engineTag != null) {
                                Text(
                                    text = " · $engineTag",
                                    style = AuroraType.Technical,
                                    color = AuroraColors.Accent,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                AuroraIconButton(
                    icon = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    label = if (playback.isPlaying) "Pause" else "Play",
                    onClick = onTogglePlayPause,
                    enabled = playback.canPlayPause,
                    tint = if (playback.canPlayPause) AuroraColors.Text else AuroraColors.Disabled,
                    iconSize = 25.dp
                )
                AuroraIconButton(
                    icon = Icons.Rounded.SkipNext,
                    label = "Next track",
                    onClick = onSkipNext,
                    enabled = playback.canSkipNext,
                    tint = if (playback.canSkipNext) AuroraColors.SecondaryText else AuroraColors.Disabled,
                    iconSize = 23.dp
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(AuroraColors.Surface)
            ) {
                if (playback.durationMs > 0) {
                    val progress = (playback.positionMs.toDouble() / playback.durationMs)
                        .toFloat()
                        .coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .background(AuroraColors.Accent)
                            .semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }
                            .testTag("mini-progress")
                    )
                }
            }
        }
    }
}

/**
 * 4-destination bottom navigation bar with Material3-style pill indicator and system nav bar inset.
 */
@Composable
fun AuroraBottomBar(
    selectedTab: String,
    onSelectTab: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(AuroraColors.Surface)
    ) {
        HorizontalDivider(color = AuroraColors.Divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AuroraTabs.forEach { tab ->
                val selected = selectedTab == tab.route
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .clip(AuroraShapes.small)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab.route) }
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(28.dp)
                            .clip(AuroraShapes.large)
                            .background(if (selected) AuroraColors.SelectedContainer else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            modifier = Modifier.size(21.dp),
                            tint = if (selected) AuroraColors.Accent else AuroraColors.SecondaryText
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = AuroraType.Caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = if (selected) AuroraColors.Accent else AuroraColors.SecondaryText
                    )
                }
            }
        }
    }
}
