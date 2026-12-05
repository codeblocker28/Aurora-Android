package dev.aurora.player.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.nativeaudio.formatSampleRate
import dev.aurora.player.ui.LibraryDiscovery
import dev.aurora.player.ui.components.AuroraArtwork
import dev.aurora.player.ui.components.AuroraArtworkBox
import dev.aurora.player.ui.components.AuroraBadgeTone
import dev.aurora.player.ui.components.AuroraButton
import dev.aurora.player.ui.components.AuroraButtonStyle
import dev.aurora.player.ui.components.AuroraIconButton
import dev.aurora.player.ui.components.AuroraQualityBadge
import dev.aurora.player.ui.components.AuroraSectionCard
import dev.aurora.player.ui.components.AuroraStateKind
import dev.aurora.player.ui.components.AuroraStateView
import dev.aurora.player.ui.components.AuroraTrackRow
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraType

@Composable
fun AlbumDetailScreen(
    albumTitle: String,
    tracks: List<TrackEntity>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayAll: (List<TrackEntity>, Int) -> Unit,
    onOpenTrackInfo: (TrackEntity) -> Unit,
    onBack: () -> Unit
) {
    val first = tracks.firstOrNull()
    val totalMs = tracks.sumOf { it.durationMs.coerceAtLeast(0L) }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader(title = "Album", onBack = onBack) }
    ) { padding ->
        if (tracks.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                AuroraStateView(
                    state = AuroraStateKind.Empty,
                    title = "Album unavailable",
                    description = "No local tracks found for $albumTitle."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AuroraArtworkBox(
                            uri = first?.artworkUri,
                            description = "Album artwork",
                            modifier = Modifier.size(104.dp),
                            shape = AuroraShapes.medium
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = first?.album ?: albumTitle,
                                style = AuroraType.Heading,
                                color = AuroraColors.Text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = first?.artist ?: "Unknown artist",
                                style = AuroraType.Body,
                                color = AuroraColors.SecondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${tracks.size} tracks · ${totalMs / 60000} min",
                                style = AuroraType.Technical,
                                color = AuroraColors.SecondaryText
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    AuroraButton(
                        label = "Play album",
                        leadingIcon = Icons.Rounded.PlayArrow,
                        onClick = { onPlayAll(tracks, 0) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                items(tracks, key = { it.mediaStoreId }) { track ->
                    AuroraTrackRow(
                        title = track.title,
                        artist = track.artist,
                        artworkUri = track.artworkUri,
                        duration = "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                        selected = currentTrackId == track.mediaStoreId,
                        isPlaying = isPlaying,
                        onClick = { onPlayAll(tracks, tracks.indexOf(track)) },
                        overflow = {
                            AuroraIconButton(
                                icon = Icons.Rounded.MoreVert,
                                label = "Track info for ${track.title}",
                                onClick = { onOpenTrackInfo(track) },
                                tint = AuroraColors.SecondaryText
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun ArtistDetailScreen(
    artistName: String,
    tracks: List<TrackEntity>,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onPlayAll: (List<TrackEntity>, Int) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenTrackInfo: (TrackEntity) -> Unit,
    onBack: () -> Unit
) {
    val albums = remember(tracks) { LibraryDiscovery.albums(tracks) }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader(title = "Artist", onBack = onBack) }
    ) { padding ->
        if (tracks.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                AuroraStateView(
                    state = AuroraStateKind.Empty,
                    title = "Artist unavailable",
                    description = "No local tracks found for $artistName."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Surface(
                        color = AuroraColors.Surface,
                        shape = AuroraShapes.medium,
                        border = BorderStroke(1.dp, AuroraColors.Divider)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .background(AuroraColors.SelectedContainer, AuroraShapes.medium),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Person, contentDescription = null, tint = AuroraColors.Accent)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(artistName, style = AuroraType.Heading, color = AuroraColors.Text)
                                Text(
                                    text = "${albums.size} albums · ${tracks.size} tracks",
                                    style = AuroraType.Technical,
                                    color = AuroraColors.SecondaryText
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    AuroraButton(
                        label = "Play all tracks",
                        leadingIcon = Icons.Rounded.PlayArrow,
                        onClick = { onPlayAll(tracks, 0) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (albums.isNotEmpty()) {
                    item {
                        Text(
                            text = "ALBUMS (${albums.size})",
                            style = AuroraType.Caption,
                            color = AuroraColors.SecondaryText,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(albums) { albumTracks ->
                        val first = albumTracks.first()
                        Surface(
                            onClick = { onOpenAlbum(first.album) },
                            color = AuroraColors.Surface,
                            shape = AuroraShapes.medium,
                            border = BorderStroke(1.dp, AuroraColors.Divider)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AuroraArtwork(first.artworkUri, "Album artwork", size = 44.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(first.album, style = AuroraType.Track, color = AuroraColors.Text)
                                    Text(
                                        text = "${albumTracks.size} tracks",
                                        style = AuroraType.Technical,
                                        color = AuroraColors.SecondaryText
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "TRACKS (${tracks.size})",
                        style = AuroraType.Caption,
                        color = AuroraColors.SecondaryText,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                items(tracks, key = { it.mediaStoreId }) { track ->
                    AuroraTrackRow(
                        title = track.title,
                        artist = track.album,
                        artworkUri = track.artworkUri,
                        duration = "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                        selected = currentTrackId == track.mediaStoreId,
                        isPlaying = isPlaying,
                        onClick = { onPlayAll(tracks, tracks.indexOf(track)) },
                        overflow = {
                            AuroraIconButton(
                                icon = Icons.Rounded.MoreVert,
                                label = "Track info for ${track.title}",
                                onClick = { onOpenTrackInfo(track) },
                                tint = AuroraColors.SecondaryText
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun TrackInfoScreen(
    track: TrackEntity?,
    path: SignalPath,
    onPlay: (TrackEntity) -> Unit,
    onToggleFavorite: (TrackEntity) -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader(title = "Track Information", onBack = onBack) }
    ) { padding ->
        if (track == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                AuroraStateView(
                    state = AuroraStateKind.Empty,
                    title = "Track unavailable",
                    description = "The selected track could not be found in the local library."
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AuroraArtworkBox(
                            uri = track.artworkUri,
                            description = "Album artwork",
                            modifier = Modifier.size(80.dp),
                            shape = AuroraShapes.medium
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(track.title, style = AuroraType.Heading, color = AuroraColors.Text)
                            Text("${track.artist} · ${track.album}", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                            track.mimeType?.let {
                                AuroraQualityBadge(label = it, tone = AuroraBadgeTone.Accent)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AuroraButton(
                            label = "Play track",
                            leadingIcon = Icons.Rounded.PlayArrow,
                            onClick = { onPlay(track) },
                            modifier = Modifier.weight(1f)
                        )
                        AuroraButton(
                            label = if (track.isFavorite) "Favorited" else "Favorite",
                            leadingIcon = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            style = AuroraButtonStyle.Secondary,
                            onClick = { onToggleFavorite(track) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                item {
                    AuroraSectionCard("AUDIO METADATA") {
                        InfoRow("MIME type", track.mimeType ?: "Unknown")
                        InfoRow("Sample rate", track.sampleRateHz?.let(::formatSampleRate) ?: "Unknown")
                        InfoRow("Bit depth", track.bitDepth?.let { "$it-bit" } ?: "Unknown")
                        InfoRow("Channels", track.channels?.toString() ?: "Unknown")
                        InfoRow("Average bitrate", track.averageBitrate?.let { "${it / 1000} kbps" } ?: "Unknown")
                        InfoRow("Duration", "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60))
                        InfoRow("File size", track.fileSizeBytes?.let { "%.2f MB".format(it / (1024.0 * 1024.0)) } ?: "Unknown")
                    }
                }

                item {
                    AuroraSectionCard("STORAGE & PIPELINE") {
                        InfoRow("MediaStore ID", track.mediaStoreId.toString())
                        InfoRow("URI", track.uri)
                        InfoRow("Active decoder", path.decoder)
                    }
                }
            }
        }
    }
}

@Composable
fun SearchScreen(
    tracks: List<TrackEntity>,
    query: String,
    currentTrackId: Long?,
    isPlaying: Boolean,
    onSearch: (String) -> Unit,
    onPlayTrack: (TrackEntity) -> Unit,
    onOpenTrackInfo: (TrackEntity) -> Unit,
    onBack: () -> Unit
) {
    val results = remember(tracks, query) { LibraryDiscovery.search(tracks, query) }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = { DetailHeader(title = "Search Library", onBack = onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onSearch,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Search songs, albums, and artists") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${results.size} matching tracks",
                style = AuroraType.Technical,
                color = AuroraColors.SecondaryText
            )
            Spacer(Modifier.height(6.dp))
            if (results.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AuroraStateView(
                        state = AuroraStateKind.Empty,
                        title = "No matching tracks",
                        description = "Try searching by track title, artist, or album."
                    )
                }
            } else {
                LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
                    items(results, key = { it.mediaStoreId }) { track ->
                        AuroraTrackRow(
                            title = track.title,
                            artist = track.artist,
                            subtitleExtra = track.album,
                            artworkUri = track.artworkUri,
                            duration = "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                            selected = currentTrackId == track.mediaStoreId,
                            isPlaying = isPlaying,
                            onClick = { onPlayTrack(track) },
                            overflow = {
                                AuroraIconButton(
                                    icon = Icons.Rounded.MoreVert,
                                    label = "Track info for ${track.title}",
                                    onClick = { onOpenTrackInfo(track) },
                                    tint = AuroraColors.SecondaryText
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DetailHeader(title: String, onBack: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(AuroraColors.Background)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AuroraIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                label = "Back",
                onClick = onBack,
                tint = AuroraColors.SecondaryText
            )
            Text(title, style = AuroraType.Heading, color = AuroraColors.Text)
        }
        HorizontalDivider(color = AuroraColors.Divider)
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = AuroraType.Body, color = AuroraColors.SecondaryText, modifier = Modifier.weight(1f))
        Text(value, style = AuroraType.Technical, color = AuroraColors.Text, modifier = Modifier.weight(1.3f))
    }
}
