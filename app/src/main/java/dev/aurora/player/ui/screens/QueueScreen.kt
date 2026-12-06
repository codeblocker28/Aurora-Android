package dev.aurora.player.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.playback.ControllerConnection
import dev.aurora.player.playback.QueueEntry
import dev.aurora.player.ui.AuroraUiState
import dev.aurora.player.ui.components.AddSongsBottomSheet
import dev.aurora.player.ui.components.AuroraArtwork
import dev.aurora.player.ui.components.AuroraButton
import dev.aurora.player.ui.components.AuroraButtonStyle
import dev.aurora.player.ui.components.AuroraIconButton
import dev.aurora.player.ui.components.AuroraPlayingIndicator
import dev.aurora.player.ui.components.AuroraShellBottomBar
import dev.aurora.player.ui.components.AuroraStateKind
import dev.aurora.player.ui.components.AuroraStateView
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraSpacing
import dev.aurora.player.ui.theme.AuroraType

@Composable
fun QueueScreen(
    state: AuroraUiState,
    onSelect: (Int) -> Unit,
    onToggle: () -> Unit,
    openTab: (String) -> Unit,
    onNext: () -> Unit = {},
    onAdd: (List<TrackEntity>, Boolean) -> Unit = { _, _ -> },
    onRemove: (Int, Long) -> Unit = { _, _ -> },
    onMove: (Int, Int, Long) -> Unit = { _, _, _ -> },
    onClear: (Long) -> Unit = {},
    onShuffle: () -> Unit = {},
    onRepeat: () -> Unit = {}
) {
    var addSongs by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val library = remember(state.tracks) { state.tracks.associateBy { it.mediaStoreId.toString() } }
    val currentOrder = state.playback.queueEntries.indexOfFirst { it.isCurrent }
    val remaining = if (currentOrder >= 0) {
        state.playback.queueEntries.drop(currentOrder).mapIndexedNotNull { index, item ->
            item.durationMs?.takeIf { it > 0 }?.let {
                if (index == 0) (it - state.playback.positionMs).coerceAtLeast(0) else it
            }
        }.sum()
    } else 0L

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Playback Queue", style = AuroraType.Heading, color = AuroraColors.Text)
                        Text(
                            text = "${state.playback.queueSize} tracks" + if (remaining > 0) " · ${remaining / 60000} min known" else "",
                            style = AuroraType.Technical,
                            color = AuroraColors.SecondaryText
                        )
                    }
                    AuroraButton(
                        label = "+ Add songs",
                        onClick = { addSongs = true },
                        style = AuroraButtonStyle.Secondary
                    )
                    var queueMenu by remember { mutableStateOf(false) }
                    Box {
                        AuroraIconButton(
                            icon = Icons.Rounded.MoreVert,
                            label = "Queue options",
                            onClick = { queueMenu = true },
                            tint = AuroraColors.SecondaryText
                        )
                        DropdownMenu(queueMenu, { queueMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Clear upcoming") },
                                enabled = !state.playback.shuffleEnabled &&
                                    state.playback.queueIndex >= 0 &&
                                    state.playback.queueIndex < state.playback.queueSize - 1,
                                onClick = { queueMenu = false; confirmClear = true }
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = onShuffle,
                        enabled = state.playback.canShuffle,
                        border = BorderStroke(
                            1.dp,
                            if (state.playback.shuffleEnabled) AuroraColors.AccentBorder else AuroraColors.Divider
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shuffle,
                            contentDescription = null,
                            tint = if (state.playback.shuffleEnabled) AuroraColors.Accent else AuroraColors.SecondaryText
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (state.playback.shuffleEnabled) "Shuffle on" else "Shuffle off",
                            style = AuroraType.Body,
                            color = if (state.playback.shuffleEnabled) AuroraColors.Accent else AuroraColors.Text
                        )
                    }
                    OutlinedButton(
                        onClick = onRepeat,
                        enabled = state.playback.canRepeat,
                        border = BorderStroke(
                            1.dp,
                            if (state.playback.repeatMode != Player.REPEAT_MODE_OFF) AuroraColors.AccentBorder else AuroraColors.Divider
                        )
                    ) {
                        Icon(
                            imageVector = if (state.playback.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            contentDescription = null,
                            tint = if (state.playback.repeatMode != Player.REPEAT_MODE_OFF) AuroraColors.Accent else AuroraColors.SecondaryText
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when (state.playback.repeatMode) {
                                Player.REPEAT_MODE_ONE -> "Repeat one"
                                Player.REPEAT_MODE_ALL -> "Repeat all"
                                else -> "Repeat off"
                            },
                            style = AuroraType.Body,
                            color = if (state.playback.repeatMode != Player.REPEAT_MODE_OFF) AuroraColors.Accent else AuroraColors.Text
                        )
                    }
                }
            }
        },
        bottomBar = {
            AuroraShellBottomBar(
                state = state,
                selectedTab = "queue",
                onTogglePlayPause = onToggle,
                onSkipNext = onNext,
                onSelectTab = openTab,
                showMiniPlayer = true
            )
        }
    ) { padding ->
        if (state.playback.queueEntries.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                val connecting = state.playback.connection == ControllerConnection.CONNECTING ||
                    state.playback.connection == ControllerConnection.DISCONNECTED
                AuroraStateView(
                    state = if (connecting) AuroraStateKind.Disconnected else AuroraStateKind.Empty,
                    title = if (connecting) "Connecting to playback…" else "Your playback queue is empty",
                    description = state.playback.error ?: "Select a song from your library to start listening."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (state.playback.shuffleEnabled) {
                    item {
                        Text(
                            text = "Turn off shuffle to edit the queue.",
                            style = AuroraType.Body,
                            color = AuroraColors.Warning,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
                state.playback.error?.let { error ->
                    item {
                        Text(
                            text = error,
                            style = AuroraType.Body,
                            color = AuroraColors.Error,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }

                val currentPosition = state.playback.queueEntries.indexOfFirst { it.isCurrent }
                val current = state.playback.queueEntries.getOrNull(currentPosition)
                if (current != null) {
                    item {
                        Text(
                            text = "NOW PLAYING",
                            style = AuroraType.Caption,
                            color = AuroraColors.SecondaryText,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                    item(key = "current:${state.playback.queueRevision}:${current.index}") {
                        QueueEntryRow(
                            entry = current,
                            track = library[current.mediaId],
                            isPlaying = state.playback.isPlaying,
                            onSelect = { onSelect(current.index) }
                        )
                    }
                }

                val upcoming = if (currentPosition >= 0) {
                    state.playback.queueEntries.drop(currentPosition + 1)
                } else {
                    state.playback.queueEntries
                }
                if (upcoming.isNotEmpty()) {
                    item {
                        Text(
                            text = "UPCOMING",
                            style = AuroraType.Caption,
                            color = AuroraColors.SecondaryText,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                }
                items(upcoming, key = { "${state.playback.queueRevision}:${it.index}" }) { entry ->
                    var rowMenu by remember { mutableStateOf(false) }
                    QueueEntryRow(
                        entry = entry,
                        track = library[entry.mediaId],
                        isPlaying = state.playback.isPlaying,
                        onSelect = { onSelect(entry.index) }
                    ) {
                        Box {
                            AuroraIconButton(
                                icon = Icons.Rounded.MoreVert,
                                label = "Queue actions for ${entry.title ?: "track"}",
                                onClick = { rowMenu = true },
                                tint = AuroraColors.SecondaryText
                            )
                            DropdownMenu(rowMenu, { rowMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Move up") },
                                    enabled = !state.playback.shuffleEnabled && entry.index > state.playback.queueIndex + 1,
                                    onClick = { rowMenu = false; onMove(entry.index, entry.index - 1, state.playback.queueRevision) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Move down") },
                                    enabled = !state.playback.shuffleEnabled &&
                                        entry.index > state.playback.queueIndex &&
                                        entry.index < state.playback.queueSize - 1,
                                    onClick = { rowMenu = false; onMove(entry.index, entry.index + 1, state.playback.queueRevision) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Remove") },
                                    enabled = !state.playback.shuffleEnabled && entry.index > state.playback.queueIndex,
                                    onClick = { rowMenu = false; onRemove(entry.index, state.playback.queueRevision) }
                                )
                            }
                        }
                    }
                }

                if (currentPosition > 0) {
                    item {
                        Text(
                            text = "OTHER QUEUE ENTRIES",
                            style = AuroraType.Caption,
                            color = AuroraColors.SecondaryText,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                        )
                    }
                    items(
                        state.playback.queueEntries.take(currentPosition),
                        key = { "other:${state.playback.queueRevision}:${it.index}" }
                    ) { entry ->
                        QueueEntryRow(
                            entry = entry,
                            track = library[entry.mediaId],
                            isPlaying = state.playback.isPlaying,
                            onSelect = { onSelect(entry.index) }
                        )
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear upcoming tracks?") },
            text = { Text("The current track will continue playing.") },
            confirmButton = {
                TextButton(onClick = { confirmClear = false; onClear(state.playback.queueRevision) }) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (addSongs) {
        AddSongsBottomSheet(
            tracks = state.tracks,
            shuffleEnabled = state.playback.shuffleEnabled,
            onDismiss = { addSongs = false },
            onConfirm = { tracks ->
                onAdd(tracks, false)
                addSongs = false
            }
        )
    }
}

@Composable
private fun QueueEntryRow(
    entry: QueueEntry,
    track: TrackEntity?,
    isPlaying: Boolean,
    onSelect: () -> Unit,
    actions: @Composable (() -> Unit)? = null
) {
    val artwork = entry.artworkUri ?: track?.artworkUri
    val title = entry.title?.takeIf { it.isNotBlank() } ?: track?.title ?: "Unknown title"
    val artist = entry.artist?.takeIf { it.isNotBlank() } ?: track?.artist ?: "Unknown artist"
    val length = entry.durationMs ?: track?.durationMs?.takeIf { it > 0 }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("queue-entry-${entry.index}")
            .semantics { selected = entry.isCurrent }
            .clip(AuroraShapes.medium)
            .background(if (entry.isCurrent) AuroraColors.SelectedContainer else AuroraColors.Surface)
            .border(
                width = 1.dp,
                color = if (entry.isCurrent) AuroraColors.AccentBorder else AuroraColors.Divider,
                shape = AuroraShapes.medium
            )
            .clickable(onClick = onSelect)
            .heightIn(min = AuroraSpacing.TouchTarget)
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AuroraArtwork(artwork, "Album artwork", size = 42.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuroraType.Track,
                color = if (entry.isCurrent) AuroraColors.Accent else AuroraColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = artist,
                style = AuroraType.Body,
                color = AuroraColors.SecondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (entry.isCurrent) {
            AuroraPlayingIndicator(isPlaying)
            Spacer(Modifier.width(8.dp))
        }
        length?.let {
            Text(
                text = "%d:%02d".format(it / 60_000, (it / 1_000) % 60),
                style = AuroraType.Technical,
                color = AuroraColors.SecondaryText,
                modifier = Modifier.padding(end = if (actions == null) 8.dp else 0.dp)
            )
        }
        actions?.invoke()
    }
}
