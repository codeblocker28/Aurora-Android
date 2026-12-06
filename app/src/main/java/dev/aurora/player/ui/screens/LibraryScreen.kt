package dev.aurora.player.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.R
import dev.aurora.player.data.library.FolderNode
import dev.aurora.player.data.library.PlaylistEntity
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.OutputDevice
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.ui.AuroraUiState
import dev.aurora.player.ui.LibraryDiscovery
import dev.aurora.player.ui.LibrarySort
import dev.aurora.player.ui.components.AddToPlaylistBottomSheet
import dev.aurora.player.ui.components.AuroraArtwork
import dev.aurora.player.ui.components.AuroraButton
import dev.aurora.player.ui.components.AuroraButtonStyle
import dev.aurora.player.ui.components.AuroraIconButton
import dev.aurora.player.ui.components.AuroraPlayingIndicator
import dev.aurora.player.ui.components.AuroraQualityBadge
import dev.aurora.player.ui.components.AuroraShellBottomBar
import dev.aurora.player.ui.components.AuroraStateKind
import dev.aurora.player.ui.components.AuroraStateView
import dev.aurora.player.ui.components.AuroraTrackRow
import dev.aurora.player.ui.components.TrackActionBottomSheet
import dev.aurora.player.ui.observedNativeRoute
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraSpacing
import dev.aurora.player.ui.theme.AuroraType

private val LIBRARY_SECTIONS = listOf(
    "Songs",
    "Albums",
    "Artists",
    "Folders",
    "Favorites",
    "Recently played"
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    state: AuroraUiState,
    onSearch: (String) -> Unit,
    onPlay: (TrackEntity) -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onAdd: (List<TrackEntity>, Boolean) -> Unit,
    onFavorite: (TrackEntity) -> Unit,
    openPath: () -> Unit,
    openOutput: () -> Unit = openPath,
    openSearch: (() -> Unit)? = null,
    openTab: (String) -> Unit,
    openSettings: () -> Unit,
    folders: List<String> = emptyList(),
    folderMembers: Map<String, Set<Long>> = emptyMap(),
    folderNodes: Map<String, List<FolderNode>> = emptyMap(),
    playlists: List<PlaylistEntity> = emptyList(),
    onAddToPlaylist: (Long, List<TrackEntity>) -> Unit = { _, _ -> },
    onCreatePlaylist: (String) -> Unit = {},
    onRescan: () -> Unit = {},
    onOpenTrackInfo: (TrackEntity) -> Unit = {},
    onPlayFolder: (List<TrackEntity>, Int) -> Unit = { _, _ -> }
) {
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val observed = observedNativeRoute(
        native = engine.actual == "Native libFLAC + AudioTrack",
        transition = engine.transition,
        routeId = engine.nativeOutput?.routedDeviceId,
        devices = state.path.availableOutputs
    )
    val badgeDevice = observed ?: state.path.output

    var section by remember { mutableStateOf("Songs") }
    var order by remember { mutableStateOf(LibrarySort.TITLE) }
    var group by remember { mutableStateOf<List<TrackEntity>?>(null) }
    var menuTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var playlistTargetTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }
    var searchOpen by remember { mutableStateOf(false) }
    var sortOpen by remember { mutableStateOf(false) }

    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedSongIds by remember { mutableStateOf(setOf<Long>()) }

    val tracks = remember(state.tracks, state.query, order, section) {
        val found = LibraryDiscovery.search(state.tracks, state.query)
        when (section) {
            "Favorites" -> LibraryDiscovery.sort(found.filter { it.isFavorite }, order)
            "Recently played" -> found.filter { it.lastPlayedAt != null }.sortedByDescending { it.lastPlayedAt }
            else -> LibraryDiscovery.sort(found, order)
        }
    }

    val exitMultiSelect = {
        multiSelectMode = false
        selectedSongIds = emptySet()
    }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp)
                    .heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(R.drawable.aurora_waveform),
                    contentDescription = "Aurora",
                    modifier = Modifier
                        .size(28.dp)
                        .background(AuroraColors.SelectedContainer, RoundedCornerShape(8.dp))
                        .padding(4.dp)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "AURORA",
                    style = AuroraType.Heading.copy(letterSpacing = 2.sp),
                    modifier = Modifier.weight(1f),
                    color = AuroraColors.Text
                )
                Surface(
                    onClick = openOutput,
                    shape = RoundedCornerShape(50),
                    color = AuroraColors.Elevated,
                    border = BorderStroke(1.dp, AuroraColors.Divider)
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 34.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        val outputIcon = when (badgeDevice?.type) {
                            ConnectionType.USB -> Icons.Rounded.Usb
                            ConnectionType.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                            ConnectionType.WIRED -> Icons.Rounded.Headphones
                            else -> Icons.Rounded.Speaker
                        }
                        Icon(
                            imageVector = outputIcon,
                            contentDescription = null,
                            tint = if (observed != null) AuroraColors.Accent else AuroraColors.SecondaryText,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = libraryOutputBadgeLabel(badgeDevice),
                            style = AuroraType.Technical,
                            color = if (observed != null) AuroraColors.Accent else AuroraColors.SecondaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                AuroraIconButton(
                    icon = Icons.Rounded.Refresh,
                    label = "Rescan library",
                    onClick = onRescan,
                    tint = AuroraColors.SecondaryText
                )
                AuroraIconButton(
                    icon = Icons.Rounded.Search,
                    label = "Search local library",
                    onClick = {
                        if (openSearch != null) openSearch()
                        else searchOpen = !searchOpen
                    },
                    selected = searchOpen,
                    tint = if (searchOpen) AuroraColors.Accent else AuroraColors.SecondaryText
                )
                AuroraIconButton(
                    icon = Icons.Rounded.Settings,
                    label = "Settings",
                    onClick = openSettings,
                    tint = AuroraColors.SecondaryText
                )
            }
        },
        bottomBar = {
            AuroraShellBottomBar(
                state = state,
                selectedTab = "library",
                onTogglePlayPause = onToggle,
                onSkipNext = onNext,
                onSelectTab = openTab,
                showMiniPlayer = true
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            if (searchOpen && openSearch == null) {
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onSearch,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    label = { Text("Search songs, albums and artists") },
                    singleLine = true
                )
            }

            Column(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LIBRARY_SECTIONS.forEach { name ->
                        val isSelected = section == name && group == null
                        Column(
                            modifier = Modifier
                                .width(IntrinsicSize.Max)
                                .clickable {
                                    section = name
                                    group = null
                                    if (multiSelectMode) exitMultiSelect()
                                }
                                .heightIn(min = AuroraSpacing.TouchTarget)
                                .padding(horizontal = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Bottom
                        ) {
                            Text(
                                text = name,
                                color = if (isSelected) AuroraColors.Accent else AuroraColors.SecondaryText,
                                style = AuroraType.Track
                            )
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp)
                                    .background(if (isSelected) AuroraColors.Accent else Color.Transparent)
                            )
                        }
                    }
                }
                HorizontalDivider(color = AuroraColors.Divider)
            }

            if (multiSelectMode) {
                val selectedTracks = tracks.filter { it.mediaStoreId in selectedSongIds }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    color = AuroraColors.Elevated,
                    shape = AuroraShapes.medium,
                    border = BorderStroke(1.dp, AuroraColors.AccentBorder)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${selectedSongIds.size} selected",
                                style = AuroraType.Track,
                                color = AuroraColors.Text
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { selectedSongIds = tracks.mapTo(HashSet()) { it.mediaStoreId } }) {
                                    Text("Select all")
                                }
                                TextButton(onClick = exitMultiSelect) {
                                    Text("Done")
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AuroraButton(
                                label = "Add to queue",
                                leadingIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                                style = AuroraButtonStyle.Secondary,
                                enabled = selectedTracks.isNotEmpty() && !state.playback.shuffleEnabled,
                                onClick = {
                                    onAdd(selectedTracks, false)
                                    exitMultiSelect()
                                },
                                modifier = Modifier.weight(1f)
                            )
                            AuroraButton(
                                label = "Add to playlist",
                                leadingIcon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                style = AuroraButtonStyle.Primary,
                                enabled = selectedTracks.isNotEmpty(),
                                onClick = {
                                    playlistTargetTracks = selectedTracks
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (state.playback.shuffleEnabled) {
                            Text(
                                text = "Turn off shuffle to add tracks to the queue.",
                                style = AuroraType.Body,
                                color = AuroraColors.Warning
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box {
                    Surface(
                        onClick = { sortOpen = true },
                        shape = AuroraShapes.small,
                        color = AuroraColors.Surface,
                        border = BorderStroke(1.dp, AuroraColors.Divider)
                    ) {
                        Text(
                            text = "↑  ${order.label} · ${tracks.size}",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            style = AuroraType.Technical,
                            color = AuroraColors.SecondaryText
                        )
                    }
                    DropdownMenu(expanded = sortOpen, onDismissRequest = { sortOpen = false }) {
                        LibrarySort.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = { order = option; sortOpen = false }
                            )
                        }
                    }
                }
                if (group != null) {
                    TextButton(onClick = { group = null }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Back to $section")
                    }
                }
            }

            state.libraryError?.let {
                Text(
                    text = it,
                    color = AuroraColors.Error,
                    style = AuroraType.Body,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }
            state.playback.error?.let {
                Text(
                    text = it,
                    color = AuroraColors.Error,
                    style = AuroraType.Body,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            val visible = remember(group, tracks) {
                group?.let { selected ->
                    val ids = selected.mapTo(HashSet()) { it.mediaStoreId }
                    tracks.filter { it.mediaStoreId in ids }
                }
            }

            if (tracks.isEmpty() && section != "Folders") {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AuroraStateView(
                        state = AuroraStateKind.Empty,
                        title = if (state.query.isBlank()) "Your offline library is empty" else "No matching music",
                        description = if (state.query.isBlank()) {
                            "Grant audio access or select music folders in Settings."
                        } else {
                            "Try a different song title, artist, or album."
                        },
                        actionLabel = if (state.query.isBlank()) "Rescan library" else null,
                        onAction = if (state.query.isBlank()) onRescan else null
                    )
                }
            } else if (visible != null && visible.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No tracks in this selection", color = AuroraColors.SecondaryText, style = AuroraType.Body)
                }
            } else if (section in listOf("Songs", "Favorites", "Recently played") || visible != null) {
                val displayList = visible ?: tracks
                LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(displayList, key = { it.mediaStoreId }) { track ->
                        val current = state.playback.hasCurrentItem && state.playback.mediaStoreId == track.mediaStoreId
                        val checked = track.mediaStoreId in selectedSongIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 1.dp)
                                .background(
                                    brush = if (current || checked) {
                                        Brush.horizontalGradient(listOf(AuroraColors.SelectedContainer, Color.Transparent))
                                    } else {
                                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                    },
                                    shape = AuroraShapes.medium
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (current || checked) AuroraColors.AccentBorder else Color.Transparent,
                                    shape = AuroraShapes.medium
                                )
                                .heightIn(min = 64.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(AuroraShapes.medium)
                                    .combinedClickable(
                                        onClick = {
                                            if (multiSelectMode) {
                                                selectedSongIds = if (checked) {
                                                    selectedSongIds - track.mediaStoreId
                                                } else {
                                                    selectedSongIds + track.mediaStoreId
                                                }
                                            } else if (visible != null) {
                                                onPlayFolder(displayList, displayList.indexOf(track))
                                            } else {
                                                onPlay(track)
                                            }
                                        },
                                        onLongClick = {
                                            multiSelectMode = true
                                            selectedSongIds = selectedSongIds + track.mediaStoreId
                                        }
                                    )
                                    .padding(start = 10.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (multiSelectMode) {
                                    Icon(
                                        imageVector = if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        contentDescription = if (checked) "Selected" else "Not selected",
                                        tint = if (checked) AuroraColors.Accent else AuroraColors.SecondaryText,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                }
                                Box {
                                    AuroraArtwork(track.artworkUri, "Album artwork", size = 48.dp)
                                    if (current) {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .background(Color.Black.copy(alpha = 0.55f), AuroraShapes.small),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AuroraPlayingIndicator(state.playback.isPlaying)
                                        }
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = AuroraType.Track,
                                        color = if (current || checked) AuroraColors.Accent else AuroraColors.Text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = track.artist,
                                            style = AuroraType.Body,
                                            color = AuroraColors.SecondaryText,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Text(
                                            text = " · %d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                                            style = AuroraType.Technical,
                                            color = AuroraColors.SecondaryText
                                        )
                                        if (track.mimeType in listOf("audio/flac", "audio/x-flac")) {
                                            Spacer(Modifier.width(6.dp))
                                            AuroraQualityBadge("FLAC")
                                        }
                                    }
                                }
                            }
                            if (!multiSelectMode) {
                                AuroraIconButton(
                                    icon = Icons.Rounded.MoreVert,
                                    label = "More options for ${track.title}",
                                    onClick = { menuTrack = track },
                                    tint = AuroraColors.SecondaryText
                                )
                            }
                        }
                    }
                }
            } else if (section == "Folders") {
                FolderBrowserView(
                    folders = folders,
                    members = folderMembers,
                    allNodes = folderNodes,
                    tracks = tracks,
                    currentId = state.playback.mediaStoreId,
                    isPlaying = state.playback.isPlaying,
                    play = onPlayFolder,
                    more = { menuTrack = it }
                )
            } else {
                val groups = if (section == "Albums") LibraryDiscovery.albums(tracks) else LibraryDiscovery.artists(tracks)
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(groups) { items ->
                        val first = items.first()
                        Surface(
                            onClick = { group = items },
                            color = AuroraColors.Surface,
                            shape = AuroraShapes.medium,
                            border = BorderStroke(1.dp, AuroraColors.Divider)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 64.dp)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AuroraArtwork(first.artworkUri, "Group artwork", size = 48.dp)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = if (section == "Albums") first.album else first.artist,
                                        style = AuroraType.Track,
                                        color = AuroraColors.Text,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (section == "Albums") "${first.artist} · ${items.size} songs" else "${items.size} songs",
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
    }

    menuTrack?.let { track ->
        TrackActionBottomSheet(
            track = track,
            shuffleEnabled = state.playback.shuffleEnabled,
            onDismiss = { menuTrack = null },
            onPlay = { onPlay(track) },
            onPlayNext = { onAdd(listOf(track), true) },
            onAddToQueue = { onAdd(listOf(track), false) },
            onAddToPlaylist = { playlistTargetTracks = listOf(track) },
            onToggleFavorite = { onFavorite(track) },
            onTrackInfo = { onOpenTrackInfo(track) },
            onGoToAlbum = {
                section = "Albums"
                group = state.tracks.filter {
                    if (track.albumId > 0) it.albumId == track.albumId
                    else it.album == track.album && it.artist == track.artist
                }
            },
            onGoToArtist = {
                section = "Artists"
                group = state.tracks.filter { it.artist.equals(track.artist, ignoreCase = true) }
            }
        )
    }

    playlistTargetTracks?.let { targets ->
        AddToPlaylistBottomSheet(
            playlists = playlists,
            onDismiss = { playlistTargetTracks = null },
            onSelectPlaylist = { playlist ->
                onAddToPlaylist(playlist.id, targets)
                if (multiSelectMode) exitMultiSelect()
            },
            onCreatePlaylist = onCreatePlaylist
        )
    }
}

@Composable
private fun FolderBrowserView(
    folders: List<String>,
    members: Map<String, Set<Long>>,
    allNodes: Map<String, List<FolderNode>>,
    tracks: List<TrackEntity>,
    currentId: Long?,
    isPlaying: Boolean,
    play: (List<TrackEntity>, Int) -> Unit,
    more: (TrackEntity) -> Unit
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
        val result = mutableListOf<FolderNode>()
        var node = current
        while (node != null) {
            val currentNode = node
            if (result.any { it.id == currentNode.id }) break
            result.add(currentNode)
            node = nodes.firstOrNull { it.id == currentNode.parent }
        }
        result.reversed()
    }

    Column {
        if (tree != null) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { selectedTree = null; selectedId = null }) { Text("Folders") }
                breadcrumbs.forEach { node ->
                    Text("/", color = AuroraColors.Disabled)
                    TextButton(onClick = { selectedId = node.id }) { Text(node.name) }
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (tree == null) {
                if (folders.isEmpty()) {
                    item {
                        Text(
                            text = "No music folders selected. Add one in Settings.",
                            modifier = Modifier.padding(16.dp),
                            color = AuroraColors.SecondaryText,
                            style = AuroraType.Body
                        )
                    }
                }
                items(folders) { folder ->
                    val rootId = runCatching {
                        android.provider.DocumentsContract.getTreeDocumentId(android.net.Uri.parse(folder))
                    }.getOrNull()
                    val count = tracks.count { it.mediaStoreId in members[folder].orEmpty() }
                    Surface(
                        onClick = { selectedTree = folder; selectedId = null },
                        color = AuroraColors.Surface,
                        shape = AuroraShapes.medium,
                        border = BorderStroke(1.dp, AuroraColors.Divider)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = AuroraColors.Accent)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(android.net.Uri.decode(rootId ?: folder), style = AuroraType.Track, color = AuroraColors.Text)
                                Text("$count songs", style = AuroraType.Body, color = AuroraColors.SecondaryText)
                            }
                        }
                    }
                }
            } else if (current == null) {
                item {
                    Text(
                        text = "Folder contents unavailable. Rescan in Settings.",
                        modifier = Modifier.padding(16.dp),
                        color = AuroraColors.SecondaryText
                    )
                }
            } else {
                if (current.parent != null) {
                    item {
                        TextButton(onClick = { selectedId = current.parent }) { Text("Up one folder") }
                    }
                }
                items(children, key = { it.id }) { child ->
                    Surface(
                        onClick = { selectedId = child.id },
                        color = AuroraColors.Surface,
                        shape = AuroraShapes.small,
                        border = BorderStroke(1.dp, AuroraColors.Divider)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, contentDescription = null, tint = AuroraColors.SecondaryText)
                            Spacer(Modifier.width(12.dp))
                            Text(child.name, style = AuroraType.Track, color = AuroraColors.Text)
                        }
                    }
                }
                if (direct.isEmpty() && children.isEmpty()) {
                    item {
                        Text(
                            text = "No tracks in this folder",
                            modifier = Modifier.padding(16.dp),
                            color = AuroraColors.SecondaryText
                        )
                    }
                }
                items(direct, key = { it.mediaStoreId }) { track ->
                    AuroraTrackRow(
                        title = track.title,
                        artist = track.artist,
                        artworkUri = track.artworkUri,
                        onClick = { play(direct, direct.indexOf(track)) },
                        duration = "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                        selected = currentId == track.mediaStoreId,
                        isPlaying = isPlaying,
                        overflow = {
                            AuroraIconButton(
                                icon = Icons.Rounded.MoreVert,
                                label = "More options for ${track.title}",
                                onClick = { more(track) },
                                tint = AuroraColors.SecondaryText
                            )
                        }
                    )
                }
            }
        }
    }
}

internal fun libraryOutputBadgeLabel(device: OutputDevice?): String = when (device?.type) {
    ConnectionType.USB -> "USB"
    ConnectionType.BLUETOOTH -> "Bluetooth"
    ConnectionType.SPEAKER -> "Speaker"
    ConnectionType.WIRED -> "Wired"
    else -> "Output"
}
