package dev.aurora.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.playback.PlaybackEngineStatus
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.ui.design.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun LibraryScreen(state: AuroraUiState, onSearch: (String) -> Unit, onPlay: (TrackEntity) -> Unit,
    onToggle: () -> Unit, onNext: () -> Unit, onAdd: (List<TrackEntity>, Boolean) -> Unit, onFavorite: (TrackEntity) -> Unit, openPath: () -> Unit, openTab: (String) -> Unit, openSettings: () -> Unit, folders: List<String> = emptyList(), folderMembers: Map<String, Set<Long>> = emptyMap(), folderNodes: Map<String, List<dev.aurora.player.data.library.FolderNode>> = emptyMap(), onPlayFolder: (List<TrackEntity>, Int) -> Unit = { _, _ -> }) {
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val observed = observedNativeRoute(engine.actual == "Native libFLAC + AudioTrack", engine.transition, engine.nativeOutput?.routedDeviceId, state.path.availableOutputs)
    var section by remember { mutableStateOf("Songs") }
    var order by remember { mutableStateOf(LibrarySort.TITLE) }
    var group by remember { mutableStateOf<List<TrackEntity>?>(null) }
    var menu by remember { mutableStateOf<TrackEntity?>(null) }
    var info by remember { mutableStateOf<TrackEntity?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }
    val tracks = remember(state.tracks, state.query, order, section) { val found = LibraryDiscovery.search(state.tracks, state.query); when (section) { "Favorites" -> LibraryDiscovery.sort(found.filter { it.isFavorite }, order); "Recently played" -> found.filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }; else -> LibraryDiscovery.sort(found, order) } }
    Scaffold(containerColor = AuroraColors.Background, topBar = { Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(dev.aurora.player.R.drawable.aurora_waveform), contentDescription = "Aurora", modifier = Modifier.size(28.dp).background(AuroraColors.SelectedContainer, RoundedCornerShape(8.dp)).padding(4.dp))
        Spacer(Modifier.width(10.dp)); Text("AURORA", style = AuroraType.Heading.copy(letterSpacing = 2.sp), modifier = Modifier.weight(1f), color = AuroraColors.Text)
        TextButton(openPath) { Text(outputBadgeLabel(observed), style = AuroraType.Technical, color = AuroraColors.SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        IconButton(onClick = { searchOpen = !searchOpen }) { Icon(Icons.Default.Search, "Search local library", tint = AuroraColors.SecondaryText) }
        IconButton(openSettings) { Icon(Icons.Default.Settings, "Settings", tint = AuroraColors.SecondaryText) }
    } }, bottomBar = { PlaybackNavigation(state, "library", onToggle, onNext, openTab, true) }) { padding ->
        Column(Modifier.padding(padding)) {
            if (searchOpen) OutlinedTextField(state.query, onSearch, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("Search songs, albums and artists") }, singleLine = true)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf("Songs", "Albums", "Artists", "Folders", "Favorites", "Recently played").forEach { name ->
                    Column(Modifier.clickable { section = name; group = null }.heightIn(min = 48.dp).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Text(name, color = if (section == name && group == null) AuroraColors.Accent else AuroraColors.SecondaryText, style = AuroraType.Body)
                        Spacer(Modifier.height(12.dp)); Box(Modifier.width(32.dp).height(2.dp).background(if (section == name && group == null) AuroraColors.Accent else Color.Transparent))
                    }
                }
            }
            Box(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 4.dp)) {
                Surface(onClick = { sortOpen = true }, shape = AuroraShapes.small, color = AuroraColors.Surface, border = androidx.compose.foundation.BorderStroke(1.dp, AuroraColors.Divider)) {
                    Text("↑  ${order.label} · ${tracks.size}", modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), style = AuroraType.Body, color = AuroraColors.SecondaryText)
                }
                DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) { LibrarySort.entries.forEach { option -> DropdownMenuItem(text = { Text(option.label) }, onClick = { order = option; sortOpen = false }) } }
            }
            state.libraryError?.let { Text(it, color = AuroraColors.Error) }
            state.playback.error?.let { Text(it, color = AuroraColors.Error) }
            val visible = remember(group, tracks) {
                group?.let { selected ->
                    val ids = selected.mapTo(HashSet()) { it.mediaStoreId }
                    tracks.filter { it.mediaStoreId in ids }
                }
            }
            if (group != null) TextButton(onClick = { group = null }) { Text("Back to $section") }
            if (tracks.isEmpty() && section != "Folders") Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) { Text(if (state.query.isBlank()) "Your offline library is empty" else "No matching music") }
            else if (visible != null && visible.isEmpty()) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No tracks in this selection", color = AuroraColors.SecondaryText) }
            else if (section in listOf("Songs", "Favorites", "Recently played") || visible != null) LazyColumn {
                items(visible ?: tracks, key = { it.mediaStoreId }) { track ->
                    val current = state.playback.hasCurrentItem && state.playback.mediaStoreId == track.mediaStoreId
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 1.dp).background(if (current) Brush.horizontalGradient(listOf(AuroraColors.Accent.copy(alpha = .12f), Color.Transparent)) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)), AuroraShapes.medium)
                        .border(1.dp, if (current) AuroraColors.Accent.copy(alpha = .25f) else Color.Transparent, AuroraShapes.medium).heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.weight(1f).clickable { onPlay(track) }.padding(start = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box { AuroraArtwork(track.artworkUri, "Album artwork", size = 48.dp); if (current) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .55f), AuroraShapes.small), contentAlignment = Alignment.Center) { AuroraPlayingIndicator(state.playback.isPlaying) } }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.title, style = AuroraType.Track, color = if (current) AuroraColors.Accent else AuroraColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(track.artist, style = AuroraType.Body, color = AuroraColors.SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                    Text(" · %d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60), style = AuroraType.Technical, color = AuroraColors.SecondaryText)
                                    if (track.mimeType in listOf("audio/flac", "audio/x-flac")) { Spacer(Modifier.width(6.dp)); AuroraQualityBadge("FLAC") }
                                }
                            }
                        }
                        IconButton(onClick = { menu = track }) { Icon(Icons.Default.MoreVert, "More options for ${track.title}", tint = AuroraColors.SecondaryText) }
                    }
                }
            } else if (section == "Folders") {
                FolderBrowser(folders, folderMembers, folderNodes, tracks, state.playback.mediaStoreId, state.playback.isPlaying, onPlayFolder) { menu = it }
            } else {
                val groups = if (section == "Albums") LibraryDiscovery.albums(tracks) else LibraryDiscovery.artists(tracks)
                LazyColumn { items(groups) { items ->
                    val first = items.first()
                    ListItem(headlineContent = { Text(if (section == "Albums") first.album else first.artist) },
                        supportingContent = { Text("${items.size} songs") }, modifier = Modifier.clickable { group = items })
                } }
            }
        }
    }
    menu?.let { track ->
        ModalBottomSheet(onDismissRequest = { menu = null }) {
            Text(track.title, style = AuroraType.Heading, modifier = Modifier.padding(16.dp))
            TextButton(onClick = { menu = null; onPlay(track) }) { Text("Play") }
            TextButton(onClick = { menu = null; onAdd(listOf(track), true) }, enabled = !state.playback.shuffleEnabled) { Text("Play next") }
            TextButton(onClick = { menu = null; onAdd(listOf(track), false) }, enabled = !state.playback.shuffleEnabled) { Text("Add to queue") }
            if (state.playback.shuffleEnabled) Text("Turn off shuffle to edit the queue.", color = AuroraColors.Warning, modifier = Modifier.padding(horizontal = 16.dp))
            TextButton(onClick = { menu = null; onFavorite(track) }) { Text(if (track.isFavorite) "Remove from favorites" else "Add to favorites") }
            TextButton(onClick = { menu = null; info = track }) { Text("Track information") }
            TextButton(onClick = { menu = null; section = "Albums"; group = state.tracks.filter { if (track.albumId > 0) it.albumId == track.albumId else it.album == track.album && it.artist == track.artist } }) { Text("Go to album") }
            TextButton(onClick = { menu = null; section = "Artists"; group = state.tracks.filter { it.artist.equals(track.artist, true) } }) { Text("Go to artist") }
        }
    }
    info?.let { track -> AlertDialog(onDismissRequest = { info = null }, confirmButton = { TextButton(onClick = { info = null }) { Text("Close") } }, title = { Text(track.title) }, text = { Text(buildString {
        appendLine(track.artist); appendLine(track.album); appendLine(track.mimeType ?: "Unknown format")
        track.sampleRateHz?.let { appendLine("Sample rate: $it Hz") }
        track.bitDepth?.let { appendLine("Bit depth: $it-bit") }
        track.channels?.let { appendLine("Channels: $it") }
        track.fileSizeBytes?.let { appendLine("File size: $it bytes") }
        track.averageBitrate?.let { appendLine("Average file bitrate: ${it / 1000} kbps") }
    }.trim()) }) }
}

@Composable private fun FolderBrowser(
    folders: List<String>, members: Map<String, Set<Long>>,
    allNodes: Map<String, List<dev.aurora.player.data.library.FolderNode>>, tracks: List<TrackEntity>,
    currentId: Long?, isPlaying: Boolean, play: (List<TrackEntity>, Int) -> Unit, more: (TrackEntity) -> Unit
) {
    var selectedTree by remember { mutableStateOf<String?>(null) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    val tree = selectedTree?.takeIf { it in folders }
    val nodes = allNodes[tree].orEmpty()
    val root = nodes.firstOrNull { it.parent == null }
    val current = nodes.firstOrNull { it.id == selectedId } ?: root
    val byId = tracks.associateBy { it.mediaStoreId }
    val direct = current?.trackIds.orEmpty().mapNotNull(byId::get).sortedBy { it.title.lowercase() }
    val children = nodes.filter { it.parent == current?.id && it.parent != null }.sortedBy { it.name.lowercase() }
    val breadcrumbs = remember(nodes, current) {
        val result = mutableListOf<dev.aurora.player.data.library.FolderNode>()
        var node = current
        while (node != null) {
            val currentNode = node
            if (result.any { it.id == currentNode.id }) { break }
            result.add(currentNode)
            node = nodes.firstOrNull { it.id == currentNode.parent }
        }
        result.reversed()
    }
    Column {
        if (tree != null) Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { selectedTree = null; selectedId = null }) { Text("Folders") }
            breadcrumbs.forEach { node -> Text("/"); TextButton(onClick = { selectedId = node.id }) { Text(node.name) } }
        }
        LazyColumn {
            if (tree == null) {
                if (folders.isEmpty()) item { Text("No music folders selected. Add one in Settings.", Modifier.padding(16.dp), color = AuroraColors.SecondaryText) }
                items(folders) { folder ->
                    val rootId = runCatching { android.provider.DocumentsContract.getTreeDocumentId(android.net.Uri.parse(folder)) }.getOrNull()
                    val count = tracks.count { it.mediaStoreId in members[folder].orEmpty() }
                    ListItem(headlineContent = { Text(android.net.Uri.decode(rootId ?: folder)) }, supportingContent = { Text("$count songs") }, modifier = Modifier.clickable { selectedTree = folder; selectedId = null })
                }
            } else if (current == null) {
                item { Text("Folder contents unavailable. Rescan in Settings.", Modifier.padding(16.dp), color = AuroraColors.SecondaryText) }
            } else {
                if (current.parent != null) item { TextButton(onClick = { selectedId = current.parent }) { Text("Up one folder") } }
                items(children, key = { it.id }) { child ->
                    ListItem(headlineContent = { Text(child.name) }, supportingContent = { Text("Folder") }, modifier = Modifier.clickable { selectedId = child.id })
                }
                if (direct.isEmpty() && children.isEmpty()) item { Text("No tracks in this folder", Modifier.padding(16.dp), color = AuroraColors.SecondaryText) }
                items(direct, key = { it.mediaStoreId }) { track ->
                    AuroraTrackRow(track.title, track.artist, track.artworkUri, { play(direct, direct.indexOf(track)) },
                        duration = "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                        selected = currentId == track.mediaStoreId, isPlaying = isPlaying,
                        overflow = { IconButton(onClick = { more(track) }) { Icon(Icons.Default.MoreVert, "More options for ${track.title}") } })
                }
            }
        }
    }
}

internal fun outputBadgeLabel(device: dev.aurora.player.domain.audio.OutputDevice?): String = when (device?.type) {
    dev.aurora.player.domain.audio.ConnectionType.USB -> "USB"
    dev.aurora.player.domain.audio.ConnectionType.BLUETOOTH -> "Bluetooth"
    dev.aurora.player.domain.audio.ConnectionType.SPEAKER -> "Speaker"
    dev.aurora.player.domain.audio.ConnectionType.WIRED -> "Wired"
    else -> "Output"
}
