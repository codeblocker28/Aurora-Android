package dev.aurora.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.data.library.PlaylistEntity
import dev.aurora.player.ui.design.*

@Composable
internal fun PlaylistsScreen(state: AuroraUiState, viewModel: AuroraViewModel, openTab: (String) -> Unit) {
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
    Scaffold(containerColor = AuroraColors.Background, bottomBar = { PlaybackNavigation(state, "playlists", viewModel::togglePlayPause, viewModel::skipNext, openTab, true) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(selected?.name ?: smart ?: "Playlists", style = AuroraType.Heading, color = AuroraColors.Text); if (selected == null && smart == null) Text("Offline collections & smart lists", style = AuroraType.Body, color = AuroraColors.SecondaryText) }
                if (selected == null && smart == null) AuroraButton("+ New playlist", { creating = true })
                else TextButton(onClick = { selectedId = null; smart = null }) { Text("Back") }
            }
            state.libraryError?.let { Text(it, color = AuroraColors.Error) }
            if (selected == null && smart == null) {
                Spacer(Modifier.height(20.dp)); Text("AUTOMATIC COLLECTIONS", style = AuroraType.Caption, color = AuroraColors.SecondaryText)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf("Favorites", "Recently played").forEach { name ->
                        val count = if (name == "Favorites") state.tracks.count { it.isFavorite } else state.tracks.count { it.lastPlayedAt != null }
                        Column(Modifier.weight(1f).background(AuroraColors.Surface, AuroraShapes.medium).border(1.dp, AuroraColors.Divider, AuroraShapes.medium).clickable { smart = name }.padding(14.dp)) {
                            Icon(if (name == "Favorites") Icons.Default.Favorite else Icons.Default.History, null, tint = AuroraColors.Accent)
                            Spacer(Modifier.height(12.dp)); Text(name, style = AuroraType.Track); Text("$count tracks", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp)); Text("USER PLAYLISTS (${playlists.size})", style = AuroraType.Caption, color = AuroraColors.SecondaryText)
                if (playlists.isEmpty()) Text("No playlists yet. Create one to save your music.", color = AuroraColors.SecondaryText)
                LazyColumn { items(playlists, key = { it.id }) { playlist ->
                    val members = entries.filter { it.playlistId == playlist.id }; val first = members.firstNotNullOfOrNull { byId[it.trackId] }
                    var menuOpen by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).background(AuroraColors.Surface, AuroraShapes.medium).border(1.dp, AuroraColors.Divider, AuroraShapes.medium).clickable { selectedId = playlist.id }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AuroraArtwork(first?.artworkUri, "Playlist artwork", size = 48.dp); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            val knownDuration = members.mapNotNull { byId[it.trackId]?.durationMs?.takeIf { ms -> ms > 0 } }.sum()
                            Text(playlist.name, style = AuroraType.Track, maxLines = 1)
                            Text("${members.size} songs" + if (knownDuration > 0) " · ${knownDuration / 60000} min known" else "", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                        }
                        Box { IconButton({ menuOpen = true }) { Icon(Icons.Default.MoreVert, "Playlist options") }; DropdownMenu(menuOpen, { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; editing = playlist }); DropdownMenuItem(text = { Text("Delete") }, onClick = { menuOpen = false; deleting = playlist })
                        } }
                    }
                } }
            } else if (smart != null) {
                val found = if (smart == "Favorites") state.tracks.filter { it.isFavorite } else state.tracks.filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }
                LazyColumn { items(found, key = { it.mediaStoreId }) { track -> AuroraTrackRow(track.title, track.artist, track.artworkUri, { viewModel.playPlaylist(found, found.indexOf(track)); openTab("nowPlaying") }) } }
            } else if (selected != null) {
                TextButton(onClick = { adding = true }) { Text("Add songs") }
                if (rows.isEmpty()) Text("This playlist is empty.", color = AuroraColors.SecondaryText)
                LazyColumn { items(rows, key = { it.id }) { entry ->
                    val track = byId[entry.trackId]
                    var actionsOpen by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).background(AuroraColors.Surface, AuroraShapes.medium).border(1.dp, AuroraColors.Divider, AuroraShapes.medium), verticalAlignment = Alignment.CenterVertically) {
                        if (track == null) Text("Unavailable track (${entry.trackId})", color = AuroraColors.SecondaryText, modifier = Modifier.weight(1f).padding(12.dp))
                        else AuroraTrackRow(track.title, track.artist, track.artworkUri, {
                            val available = rows.mapNotNull { byId[it.trackId] }
                            val index = rows.takeWhile { it.id != entry.id }.count { byId[it.trackId] != null }
                            viewModel.playPlaylist(available, index); openTab("nowPlaying")
                        }, modifier = Modifier.weight(1f))
                        Box { IconButton({ actionsOpen = true }) { Icon(Icons.Default.MoreVert, "Track options") }; DropdownMenu(actionsOpen, { actionsOpen = false }) {
                            val position = rows.indexOfFirst { it.id == entry.id }
                            DropdownMenuItem(text = { Text("Move up") }, onClick = { actionsOpen = false; viewModel.movePlaylistTrack(selected.id, entry.id, -1) }, enabled = position > 0)
                            DropdownMenuItem(text = { Text("Move down") }, onClick = { actionsOpen = false; viewModel.movePlaylistTrack(selected.id, entry.id, 1) }, enabled = position < rows.lastIndex)
                            DropdownMenuItem(text = { Text("Remove") }, onClick = { actionsOpen = false; viewModel.removePlaylistTrack(selected.id, entry.id) })
                        } }
                    }
                } }
            }
        }
    }
    if (creating || editing != null) {
        var name by remember(creating, editing?.id) { mutableStateOf(editing?.name.orEmpty()) }
        AlertDialog(onDismissRequest = { creating = false; editing = null }, title = { Text(if (creating) "Create playlist" else "Rename playlist") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { if (creating) viewModel.createPlaylist(name) else editing?.let { viewModel.renamePlaylist(it.id, name) }; creating = false; editing = null }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { creating = false; editing = null }) { Text("Cancel") } })
    }
    deleting?.let { playlist -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete ${playlist.name}?") }, text = { Text("The audio files will remain on your device.") },
        confirmButton = { TextButton(onClick = { viewModel.deletePlaylist(playlist.id); deleting = null }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } }) }
    if (adding && selected != null) AddSongsDialog(state.tracks, false, { adding = false }) { tracks -> viewModel.addPlaylistTracks(selected.id, tracks); adding = false }
}
