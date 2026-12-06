package dev.aurora.player.ui.screens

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.data.library.PlaylistEntity
import dev.aurora.player.ui.AuroraUiState
import dev.aurora.player.ui.AuroraViewModel
import dev.aurora.player.ui.components.AddSongsBottomSheet
import dev.aurora.player.ui.components.AuroraArtwork
import dev.aurora.player.ui.components.AuroraButton
import dev.aurora.player.ui.components.AuroraButtonStyle
import dev.aurora.player.ui.components.AuroraIconButton
import dev.aurora.player.ui.components.AuroraShellBottomBar
import dev.aurora.player.ui.components.AuroraStateKind
import dev.aurora.player.ui.components.AuroraStateView
import dev.aurora.player.ui.components.AuroraTrackRow
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraSpacing
import dev.aurora.player.ui.theme.AuroraType

@Composable
fun PlaylistsScreen(
    state: AuroraUiState,
    viewModel: AuroraViewModel,
    openTab: (String) -> Unit
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val entries by viewModel.playlistEntries.collectAsStateWithLifecycle()
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var smart by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<PlaylistEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<PlaylistEntity?>(null) }
    var adding by remember { mutableStateOf(false) }

    val selected = playlists.firstOrNull { it.id == selectedId }
    val rows = entries.filter { it.playlistId == selectedId }
    val byId = remember(state.tracks) { state.tracks.associateBy { it.mediaStoreId } }

    Scaffold(
        containerColor = AuroraColors.Background,
        bottomBar = {
            AuroraShellBottomBar(
                state = state,
                selectedTab = "playlists",
                onTogglePlayPause = viewModel::togglePlayPause,
                onSkipNext = viewModel::skipNext,
                onSelectTab = openTab,
                showMiniPlayer = true
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selected != null || smart != null) {
                        AuroraIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            label = "Back to playlists",
                            onClick = { selectedId = null; smart = null },
                            tint = AuroraColors.SecondaryText
                        )
                    }
                    Column {
                        Text(
                            text = selected?.name ?: smart ?: "Playlists",
                            style = AuroraType.Heading,
                            color = AuroraColors.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selected == null && smart == null) {
                            Text(
                                text = "Offline collections & smart lists",
                                style = AuroraType.Body,
                                color = AuroraColors.SecondaryText
                            )
                        }
                    }
                }
                if (selected == null && smart == null) {
                    AuroraButton(
                        label = "New playlist",
                        leadingIcon = Icons.Rounded.Add,
                        onClick = { creating = true }
                    )
                } else if (selected != null) {
                    AuroraButton(
                        label = "Add songs",
                        style = AuroraButtonStyle.Secondary,
                        onClick = { adding = true }
                    )
                }
            }

            state.libraryError?.let {
                Text(it, color = AuroraColors.Error, style = AuroraType.Body)
            }

            if (selected == null && smart == null) {
                Spacer(Modifier.height(14.dp))
                Text("AUTOMATIC COLLECTIONS", style = AuroraType.Caption, color = AuroraColors.SecondaryText)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("Favorites", "Recently played").forEach { name ->
                        val count = if (name == "Favorites") {
                            state.tracks.count { it.isFavorite }
                        } else {
                            state.tracks.count { it.lastPlayedAt != null }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(AuroraShapes.medium)
                                .background(AuroraColors.Surface)
                                .border(1.dp, AuroraColors.Divider, AuroraShapes.medium)
                                .clickable { smart = name }
                                .padding(14.dp)
                        ) {
                            Icon(
                                imageVector = if (name == "Favorites") Icons.Rounded.Favorite else Icons.Rounded.History,
                                contentDescription = null,
                                tint = AuroraColors.Accent
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(name, style = AuroraType.Track, color = AuroraColors.Text)
                            Text("$count tracks", style = AuroraType.Technical, color = AuroraColors.SecondaryText)
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))
                Text(
                    text = "USER PLAYLISTS (${playlists.size})",
                    style = AuroraType.Caption,
                    color = AuroraColors.SecondaryText
                )
                Spacer(Modifier.height(8.dp))
                if (playlists.isEmpty()) {
                    AuroraStateView(
                        state = AuroraStateKind.Empty,
                        title = "No playlists yet",
                        description = "Create a playlist to organize your local tracks."
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(playlists, key = { it.id }) { playlist ->
                            val members = entries.filter { it.playlistId == playlist.id }
                            val first = members.firstNotNullOfOrNull { byId[it.trackId] }
                            var menuOpen by remember { mutableStateOf(false) }
                            val knownDuration = members.mapNotNull {
                                byId[it.trackId]?.durationMs?.takeIf { ms -> ms > 0 }
                            }.sum()

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AuroraShapes.medium)
                                    .background(AuroraColors.Surface)
                                    .border(1.dp, AuroraColors.Divider, AuroraShapes.medium)
                                    .clickable { selectedId = playlist.id }
                                    .heightIn(min = AuroraSpacing.TouchTarget)
                                    .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AuroraArtwork(first?.artworkUri, "Playlist artwork", size = 48.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = playlist.name,
                                        style = AuroraType.Track,
                                        color = AuroraColors.Text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${members.size} songs" + if (knownDuration > 0) " · ${knownDuration / 60000} min known" else "",
                                        style = AuroraType.Technical,
                                        color = AuroraColors.SecondaryText
                                    )
                                }
                                Box {
                                    AuroraIconButton(
                                        icon = Icons.Rounded.MoreVert,
                                        label = "Playlist options",
                                        onClick = { menuOpen = true },
                                        tint = AuroraColors.SecondaryText
                                    )
                                    DropdownMenu(menuOpen, { menuOpen = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Rename") },
                                            onClick = { menuOpen = false; editing = playlist }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete") },
                                            onClick = { menuOpen = false; deleting = playlist }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (smart != null) {
                val found = if (smart == "Favorites") {
                    state.tracks.filter { it.isFavorite }
                } else {
                    state.tracks.filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }
                }
                if (found.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AuroraStateView(
                            state = AuroraStateKind.Empty,
                            title = "No tracks in $smart",
                            description = if (smart == "Favorites") "Mark songs as favorites to see them here." else "Play a song to record playback history."
                        )
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(found, key = { it.mediaStoreId }) { track ->
                            AuroraTrackRow(
                                title = track.title,
                                artist = track.artist,
                                artworkUri = track.artworkUri,
                                duration = "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                                onClick = {
                                    viewModel.playPlaylist(found, found.indexOf(track))
                                    openTab("nowPlaying")
                                }
                            )
                        }
                    }
                }
            } else if (selected != null) {
                if (rows.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        AuroraStateView(
                            state = AuroraStateKind.Empty,
                            title = "This playlist is empty",
                            description = "Add local tracks to build your collection.",
                            actionLabel = "Add songs",
                            onAction = { adding = true }
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(rows, key = { it.id }) { entry ->
                            val track = byId[entry.trackId]
                            var actionsOpen by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(AuroraShapes.medium)
                                    .background(AuroraColors.Surface)
                                    .border(1.dp, AuroraColors.Divider, AuroraShapes.medium),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (track == null) {
                                    Text(
                                        text = "Unavailable track (${entry.trackId})",
                                        color = AuroraColors.SecondaryText,
                                        style = AuroraType.Body,
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(12.dp)
                                    )
                                } else {
                                    AuroraTrackRow(
                                        title = track.title,
                                        artist = track.artist,
                                        artworkUri = track.artworkUri,
                                        duration = "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                                        onClick = {
                                            val available = rows.mapNotNull { byId[it.trackId] }
                                            val index = rows.takeWhile { it.id != entry.id }.count { byId[it.trackId] != null }
                                            viewModel.playPlaylist(available, index)
                                            openTab("nowPlaying")
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Box {
                                    AuroraIconButton(
                                        icon = Icons.Rounded.MoreVert,
                                        label = "Track options",
                                        onClick = { actionsOpen = true },
                                        tint = AuroraColors.SecondaryText
                                    )
                                    DropdownMenu(actionsOpen, { actionsOpen = false }) {
                                        val position = rows.indexOfFirst { it.id == entry.id }
                                        DropdownMenuItem(
                                            text = { Text("Move up") },
                                            onClick = { actionsOpen = false; viewModel.movePlaylistTrack(selected.id, entry.id, -1) },
                                            enabled = position > 0
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Move down") },
                                            onClick = { actionsOpen = false; viewModel.movePlaylistTrack(selected.id, entry.id, 1) },
                                            enabled = position < rows.lastIndex
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Remove") },
                                            onClick = { actionsOpen = false; viewModel.removePlaylistTrack(selected.id, entry.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (creating || editing != null) {
        var name by remember(creating, editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
        AlertDialog(
            onDismissRequest = { creating = false; editing = null },
            title = { Text(if (creating) "Create playlist" else "Rename playlist") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        if (creating) viewModel.createPlaylist(name)
                        else editing?.let { viewModel.renamePlaylist(it.id, name) }
                        creating = false
                        editing = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { creating = false; editing = null }) { Text("Cancel") }
            }
        )
    }

    deleting?.let { playlist ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${playlist.name}?") },
            text = { Text("The audio files will remain on your device.") },
            confirmButton = {
                TextButton(onClick = { viewModel.deletePlaylist(playlist.id); deleting = null }) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text("Cancel") }
            }
        )
    }

    if (adding && selected != null) {
        AddSongsBottomSheet(
            tracks = state.tracks,
            shuffleEnabled = false,
            onDismiss = { adding = false },
            onConfirm = { tracks ->
                viewModel.addPlaylistTracks(selected.id, tracks)
                adding = false
            }
        )
    }
}
