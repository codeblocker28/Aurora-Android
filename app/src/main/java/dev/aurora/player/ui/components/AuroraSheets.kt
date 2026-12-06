package dev.aurora.player.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurora.player.data.library.PlaylistEntity
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraSpacing
import dev.aurora.player.ui.theme.AuroraType

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionBottomSheet(
    track: TrackEntity,
    shuffleEnabled: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrackInfo: () -> Unit,
    onGoToAlbum: () -> Unit,
    onGoToArtist: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AuroraColors.Elevated,
        shape = AuroraShapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AuroraSpacing.Medium)
                .padding(bottom = AuroraSpacing.Large)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AuroraArtwork(track.artworkUri, "Album artwork", size = 48.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = AuroraType.Album,
                        color = AuroraColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${track.artist} · ${track.album}",
                        style = AuroraType.Body,
                        color = AuroraColors.SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = AuroraColors.Divider)
            Spacer(Modifier.height(6.dp))

            SheetActionRow(Icons.Rounded.PlayArrow, "Play", onClick = { onDismiss(); onPlay() })
            SheetActionRow(
                icon = Icons.Rounded.SkipNext,
                label = "Play next",
                enabled = !shuffleEnabled,
                onClick = { onDismiss(); onPlayNext() }
            )
            SheetActionRow(
                icon = Icons.Rounded.QueueMusic,
                label = "Add to queue",
                enabled = !shuffleEnabled,
                onClick = { onDismiss(); onAddToQueue() }
            )
            if (shuffleEnabled) {
                Text(
                    text = "Turn off shuffle to edit the queue.",
                    style = AuroraType.Body,
                    color = AuroraColors.Warning,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
            SheetActionRow(
                icon = Icons.Rounded.PlaylistAdd,
                label = "Add to playlist",
                onClick = { onDismiss(); onAddToPlaylist() }
            )
            SheetActionRow(
                icon = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                label = if (track.isFavorite) "Remove from favorites" else "Add to favorites",
                tintAccent = track.isFavorite,
                onClick = { onDismiss(); onToggleFavorite() }
            )
            HorizontalDivider(color = AuroraColors.Divider, modifier = Modifier.padding(vertical = 6.dp))
            SheetActionRow(Icons.Rounded.Album, "Go to album", onClick = { onDismiss(); onGoToAlbum() })
            SheetActionRow(Icons.Rounded.Person, "Go to artist", onClick = { onDismiss(); onGoToArtist() })
            SheetActionRow(Icons.Rounded.Info, "Track information", onClick = { onDismiss(); onTrackInfo() })
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    tintAccent: Boolean = false,
    onClick: () -> Unit
) {
    val contentColor = when {
        !enabled -> AuroraColors.Disabled
        tintAccent -> AuroraColors.Accent
        else -> AuroraColors.Text
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AuroraSpacing.TouchTarget)
            .clip(AuroraShapes.small)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled && !tintAccent) AuroraColors.SecondaryText else contentColor,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = label,
            style = AuroraType.Track,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistBottomSheet(
    playlists: List<PlaylistEntity>,
    onDismiss: () -> Unit,
    onSelectPlaylist: (PlaylistEntity) -> Unit,
    onCreatePlaylist: (String) -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AuroraColors.Elevated,
        shape = AuroraShapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AuroraSpacing.Medium)
                .padding(bottom = AuroraSpacing.Large)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Add to playlist", style = AuroraType.Heading, color = AuroraColors.Text)
                TextButton(onClick = { creating = !creating }) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New")
                }
            }

            if (creating) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text("Playlist name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    AuroraButton(
                        label = "Create",
                        enabled = newName.isNotBlank(),
                        onClick = {
                            onCreatePlaylist(newName.trim())
                            newName = ""
                            creating = false
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Create one above to save tracks.",
                    style = AuroraType.Body,
                    color = AuroraColors.SecondaryText,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(playlists, key = { it.id }) { playlist ->
                        Surface(
                            onClick = {
                                onSelectPlaylist(playlist)
                                onDismiss()
                            },
                            color = AuroraColors.Surface,
                            shape = AuroraShapes.small,
                            border = BorderStroke(1.dp, AuroraColors.Divider)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = AuroraSpacing.TouchTarget)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlaylistAdd,
                                    contentDescription = null,
                                    tint = AuroraColors.Accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = playlist.name,
                                    style = AuroraType.Track,
                                    color = AuroraColors.Text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddSongsBottomSheet(
    tracks: List<TrackEntity>,
    shuffleEnabled: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<TrackEntity>) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    val filtered = remember(tracks, query) {
        if (query.isBlank()) tracks
        else tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artist.contains(query, ignoreCase = true) ||
                it.album.contains(query, ignoreCase = true)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = AuroraColors.Elevated,
        shape = AuroraShapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AuroraSpacing.Medium)
                .padding(bottom = AuroraSpacing.Large)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Add songs", style = AuroraType.Heading, color = AuroraColors.Text)
                AuroraButton(
                    label = "Add (${selectedIds.size})",
                    enabled = !shuffleEnabled && selectedIds.isNotEmpty(),
                    onClick = {
                        onConfirm(tracks.filter { it.mediaStoreId in selectedIds })
                        onDismiss()
                    }
                )
            }

            if (shuffleEnabled) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Turn off shuffle to add songs to the queue.",
                    style = AuroraType.Body,
                    color = AuroraColors.Warning
                )
            }

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Filter library tracks") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(filtered, key = { it.mediaStoreId }) { track ->
                    val checked = track.mediaStoreId in selectedIds
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = AuroraSpacing.TouchTarget)
                            .clip(AuroraShapes.small)
                            .background(if (checked) AuroraColors.SelectedContainer else AuroraColors.Surface)
                            .clickable(enabled = !shuffleEnabled) {
                                selectedIds = if (checked) selectedIds - track.mediaStoreId else selectedIds + track.mediaStoreId
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            enabled = !shuffleEnabled,
                            onCheckedChange = null,
                            colors = CheckboxDefaults.colors(checkedColor = AuroraColors.Accent)
                        )
                        Spacer(Modifier.width(8.dp))
                        AuroraArtwork(track.artworkUri, "Album artwork", size = 38.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = AuroraType.Track,
                                color = AuroraColors.Text,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = track.artist,
                                style = AuroraType.Body,
                                color = AuroraColors.SecondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
