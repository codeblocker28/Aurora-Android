package dev.aurora.player.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.platform.testTag
import android.util.Log
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.BuildConfig
import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.FidelityStatus
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.playback.AudioDiagnostics
import dev.aurora.player.playback.LifecycleDiagnostics
import dev.aurora.player.playback.ExperimentalPlaybackPreference
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.playback.QueueEntry
import dev.aurora.player.playback.ControllerConnection
import dev.aurora.player.nativeaudio.NativeFlacValidationReport
import dev.aurora.player.nativeaudio.NativeFlacValidator
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AuroraBlack = dev.aurora.player.ui.design.AuroraColors.Background
private val AuroraPanel = dev.aurora.player.ui.design.AuroraColors.Surface
private val AuroraMint = dev.aurora.player.ui.design.AuroraColors.Accent

@Composable fun AuroraRoot(viewModel: AuroraViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val externalNavigation by viewModel.externalNavigation.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val folderMembers by viewModel.folderMembers.collectAsStateWithLifecycle()
    val folderNodes by viewModel.folderNodes.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val entry by navController.currentBackStackEntryAsState()
    val openTab: (String) -> Unit = openTab@ { route ->
        if (entry?.destination?.route == route) return@openTab
        if (route == "library") navController.popBackStack("library", false)
        else navController.navigate(route) { popUpTo("library"); launchSingleTop = true }
    }
    androidx.compose.runtime.LaunchedEffect(externalNavigation) {
        if (externalNavigation > 0) {
            navController.navigate("nowPlaying") { launchSingleTop = true }
            viewModel.consumeExternalNavigation()
        }
    }
    androidx.compose.runtime.LaunchedEffect(entry?.destination?.route) {
        entry?.destination?.route?.let { Log.d("AURORA_AUDIO", "Navigation destination=$it") }
    }
    dev.aurora.player.ui.design.AuroraTheme {
        Surface(Modifier.fillMaxSize().auroraSafeArea(), color = AuroraBlack) {
            NavHost(navController, startDestination = "library") {
                composable("library") { LibraryScreen(state, viewModel::search, { track ->
                    viewModel.play(track)
                    navController.navigate("nowPlaying") { launchSingleTop = true }
                }, viewModel::togglePlayPause, viewModel::skipNext, viewModel::queueTracks, viewModel::toggleFavorite, { navController.navigate("signalPath") { launchSingleTop = true } }, openTab, { navController.navigate("settings") { launchSingleTop = true } }, folders, folderMembers, folderNodes) { list, index ->
                    viewModel.playPlaylist(list, index)
                    navController.navigate("nowPlaying") { launchSingleTop = true }
                } }
                composable("queue") { QueueScreen(state, { index -> viewModel.playQueueEntry(index, state.playback.queueRevision) }, viewModel::togglePlayPause, openTab, viewModel::skipNext, viewModel::queueTracks, viewModel::removeQueueEntry, viewModel::moveQueueEntry, viewModel::clearUpcoming, viewModel::toggleShuffle, viewModel::cycleRepeatMode) }
                composable("playlists") { PlaylistsScreen(state, viewModel, openTab) }
                composable("settings") {
                    val context = androidx.compose.ui.platform.LocalContext.current
                    SettingsScreen({ navController.popBackStack() }, { navController.navigate(it) }, state.libraryError) { uri ->
                        viewModel.openAudio(context, uri)
                    }
                }
                composable("musicFolders") { MusicFoldersScreen(viewModel) { navController.popBackStack() } }
                composable("profiles") { AudioProfilesScreen { navController.popBackStack() } }
                composable("about") { AboutAuroraScreen { navController.popBackStack() } }
                composable("signalPath") { SignalPathScreen(state.path) { navController.popBackStack() } }
                composable("nowPlaying") { Scaffold(bottomBar = { PlaybackNavigation(state, "nowPlaying", viewModel::togglePlayPause, viewModel::skipNext, openTab, showMini = false) }) { padding -> Box(Modifier.padding(padding).consumeWindowInsets(padding)) { NowPlayingScreen(state.path, state.nowPlaying, state.playback.positionMs, state.playback.durationMs, state.playback.isPlaying, state.playback.error, state.playback.canSkipPrevious, state.playback.canSkipNext, state.playback.canShuffle, state.playback.canRepeat, state.playback.shuffleEnabled, state.playback.repeatMode, viewModel::seekTo, viewModel::togglePlayPause, viewModel::skipPrevious, viewModel::skipNext, viewModel::toggleShuffle, viewModel::cycleRepeatMode, viewModel::toggleFavorite, { openTab("queue") }, { navController.navigate("signalPath") { launchSingleTop = true } }, { navController.navigate("lifecycleDiagnostics") { launchSingleTop = true } }, { navController.popBackStack() }) } } }
                if (BuildConfig.DEBUG) composable("diagnostics") { DiagnosticsScreen(state, { navController.popBackStack() }, { navController.navigate("nativeDecoder") }) }
                if (BuildConfig.DEBUG) composable("nativeDecoder") { NativeDecoderDiagnosticsScreen { navController.popBackStack() } }
                if (BuildConfig.DEBUG) composable("nativePlaybackTest") { NativePlaybackTestScreen { navController.popBackStack() } }
                composable("lifecycleDiagnostics") { LifecycleDiagnosticsScreen(state) { navController.popBackStack() } }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun QueueScreen(state: AuroraUiState, onSelect: (Int) -> Unit, onToggle: () -> Unit, openTab: (String) -> Unit, onNext: () -> Unit = {}, onAdd: (List<TrackEntity>, Boolean) -> Unit = { _, _ -> }, onRemove: (Int, Long) -> Unit = { _, _ -> }, onMove: (Int, Int, Long) -> Unit = { _, _, _ -> }, onClear: (Long) -> Unit = {}, onShuffle: () -> Unit = {}, onRepeat: () -> Unit = {}) {
    var addSongs by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val library = remember(state.tracks) { state.tracks.associateBy { it.mediaStoreId.toString() } }
    val currentOrder = state.playback.queueEntries.indexOfFirst { it.isCurrent }
    val remaining = if (currentOrder >= 0) state.playback.queueEntries.drop(currentOrder).mapIndexedNotNull { index, item -> item.durationMs?.takeIf { it > 0 }?.let { if (index == 0) (it - state.playback.positionMs).coerceAtLeast(0) else it } }.sum() else 0L
    Scaffold(containerColor = dev.aurora.player.ui.design.AuroraColors.Background, topBar = { Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Playback Queue", style = dev.aurora.player.ui.design.AuroraType.Heading); Text("${state.playback.queueSize} tracks" + if (remaining > 0) " · ${remaining / 60000} min known" else "", style = dev.aurora.player.ui.design.AuroraType.Technical, color = dev.aurora.player.ui.design.AuroraColors.SecondaryText) }
            dev.aurora.player.ui.design.AuroraButton("+ Add songs", { addSongs = true }, style = dev.aurora.player.ui.design.AuroraButtonStyle.Secondary)
            var queueMenu by remember { mutableStateOf(false) }
            Box { IconButton({ queueMenu = true }) { Icon(Icons.Default.MoreVert, "Queue options") }; androidx.compose.material3.DropdownMenu(queueMenu, { queueMenu = false }) {
                androidx.compose.material3.DropdownMenuItem(text = { Text("Clear upcoming") }, enabled = !state.playback.shuffleEnabled && state.playback.queueIndex >= 0 && state.playback.queueIndex < state.playback.queueSize - 1, onClick = { queueMenu = false; confirmClear = true })
            } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.material3.OutlinedButton(onClick = onShuffle, enabled = state.playback.canShuffle) { Text(if (state.playback.shuffleEnabled) "Shuffle on" else "Shuffle off", style = dev.aurora.player.ui.design.AuroraType.Body) }
            androidx.compose.material3.OutlinedButton(onClick = onRepeat, enabled = state.playback.canRepeat) { Text(when (state.playback.repeatMode) { androidx.media3.common.Player.REPEAT_MODE_ONE -> "Repeat one"; androidx.media3.common.Player.REPEAT_MODE_ALL -> "Repeat all"; else -> "Repeat off" }, style = dev.aurora.player.ui.design.AuroraType.Body) }
        }
    } },
        bottomBar = { PlaybackNavigation(state, "queue", onToggle, onNext, openTab, showMini = true) }) { padding ->
        if (state.playback.queueEntries.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = androidx.compose.ui.Alignment.Center) {
                Column { Text(if (state.playback.connection == ControllerConnection.CONNECTING || state.playback.connection == ControllerConnection.DISCONNECTED) "Connecting to playback…" else "Your playback queue is empty. Select a song from your library."); state.playback.error?.let { Text(it, color = MaterialTheme.colorScheme.error) } }
            }
        } else {
            LazyColumn(Modifier.padding(padding).padding(horizontal = 20.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                if (state.playback.shuffleEnabled) item { Text("Turn off shuffle to edit the queue.", color = dev.aurora.player.ui.design.AuroraColors.Warning) }
                state.playback.error?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(12.dp)) } }
                val currentPosition = state.playback.queueEntries.indexOfFirst { it.isCurrent }
                if (currentPosition >= 0) item { Text("Current track", style = MaterialTheme.typography.titleMedium) }
                val current = state.playback.queueEntries.getOrNull(currentPosition)
                if (current != null) item(key = "current:${state.playback.queueRevision}:${current.index}") { QueueRow(current, library[current.mediaId], { onSelect(current.index) }) }
                if (currentPosition >= 0) item { Text("Upcoming", style = MaterialTheme.typography.titleMedium) }
                val upcoming = if (currentPosition >= 0) state.playback.queueEntries.drop(currentPosition + 1) else state.playback.queueEntries
                items(upcoming, key = { "${state.playback.queueRevision}:${it.index}" }) { entry ->
                    var rowMenu by remember { mutableStateOf(false) }
                    QueueRow(entry, library[entry.mediaId], { onSelect(entry.index) }) {
                        Box { IconButton({ rowMenu = true }) { Icon(Icons.Default.MoreVert, "Queue actions for ${entry.title ?: "track"}") }
                            androidx.compose.material3.DropdownMenu(rowMenu, { rowMenu = false }) {
                                androidx.compose.material3.DropdownMenuItem(text = { Text("Move up") }, enabled = !state.playback.shuffleEnabled && entry.index > state.playback.queueIndex + 1, onClick = { rowMenu = false; onMove(entry.index, entry.index - 1, state.playback.queueRevision) })
                                androidx.compose.material3.DropdownMenuItem(text = { Text("Move down") }, enabled = !state.playback.shuffleEnabled && entry.index > state.playback.queueIndex && entry.index < state.playback.queueSize - 1, onClick = { rowMenu = false; onMove(entry.index, entry.index + 1, state.playback.queueRevision) })
                                androidx.compose.material3.DropdownMenuItem(text = { Text("Remove") }, enabled = !state.playback.shuffleEnabled && entry.index > state.playback.queueIndex, onClick = { rowMenu = false; onRemove(entry.index, state.playback.queueRevision) })
                            }
                        }
                    }
                }
                // A timeline prefix is not proof that an item was played. Keep it
                // selectable without presenting it as playback history.
                if (currentPosition > 0) {
                    item { Text("Other queue entries", style = MaterialTheme.typography.titleMedium) }
                    items(state.playback.queueEntries.take(currentPosition), key = { "other:${state.playback.queueRevision}:${it.index}" }) { entry ->
                        QueueRow(entry, library[entry.mediaId], { onSelect(entry.index) })
                    }
                }
            }
        }
    }
    if (confirmClear) androidx.compose.material3.AlertDialog(onDismissRequest = { confirmClear = false },
        title = { Text("Clear upcoming tracks?") }, text = { Text("The current track will continue playing.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; onClear(state.playback.queueRevision) }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
    if (addSongs) AddSongsDialog(state.tracks, state.playback.shuffleEnabled, { addSongs = false }) { tracks -> onAdd(tracks, false); addSongs = false }
}

@Composable private fun QueueRow(entry: QueueEntry, track: TrackEntity?, onSelect: () -> Unit, actions: @Composable (() -> Unit)? = null) {
    val artwork = entry.artworkUri ?: track?.artworkUri
    val title = entry.title?.takeIf { it.isNotBlank() } ?: track?.title ?: "Unknown title"
    val artist = entry.artist?.takeIf { it.isNotBlank() } ?: track?.artist ?: "Unknown artist"
    val length = entry.durationMs ?: track?.durationMs?.takeIf { it > 0 }
    Row(Modifier.fillMaxWidth().testTag("queue-entry-${entry.index}").semantics { selected = entry.isCurrent }.padding(vertical = 3.dp).background(if (entry.isCurrent) AuroraMint.copy(alpha = .12f) else AuroraPanel, RoundedCornerShape(14.dp)).clickable(onClick = onSelect).padding(start = 10.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        dev.aurora.player.ui.design.AuroraArtwork(artwork, "Album artwork", size = 42.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) { Text(title, style = dev.aurora.player.ui.design.AuroraType.Track, color = if (entry.isCurrent) AuroraMint else dev.aurora.player.ui.design.AuroraColors.Text, maxLines = 1); Text(artist, style = dev.aurora.player.ui.design.AuroraType.Body, color = dev.aurora.player.ui.design.AuroraColors.SecondaryText, maxLines = 1); if (entry.isCurrent) Text("Current", color = AuroraMint, style = dev.aurora.player.ui.design.AuroraType.Technical) }
        length?.let { Text(duration(it), style = dev.aurora.player.ui.design.AuroraType.Technical, color = dev.aurora.player.ui.design.AuroraColors.SecondaryText) }
        actions?.invoke()
    }
}
@Composable private fun OutputPill(path: SignalPath, openPath: () -> Unit) {
    val status = when (path.output?.type) { ConnectionType.USB -> "USB AUDIO"; ConnectionType.BLUETOOTH -> "WIRELESS • ${path.bluetoothCodec ?: "UNAVAILABLE"}"; else -> path.fidelity.label.uppercase() }
    Card(Modifier.fillMaxWidth().clickable(onClick = openPath), colors = CardDefaults.cardColors(containerColor = AuroraPanel)) { Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) { Column { Text(status, color = AuroraMint, style = MaterialTheme.typography.labelLarge); Text(path.output?.let { "Available: ${it.name}" } ?: "No output device reported", style = MaterialTheme.typography.bodyMedium) }; Icon(Icons.Default.Equalizer, null, tint = AuroraMint) } }
}
@Composable private fun EmptyLibrary() = Box(Modifier.fillMaxSize().padding(36.dp), contentAlignment = androidx.compose.ui.Alignment.Center) { Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) { Icon(Icons.Default.Album, null, Modifier.size(48.dp), tint = AuroraMint); Spacer(Modifier.height(12.dp)); Text("Your offline library is empty", style = MaterialTheme.typography.titleMedium); Text("Grant audio access and add music to this device.", style = MaterialTheme.typography.bodyMedium) } }
@Composable private fun TrackRow(track: TrackEntity, onPlay: (TrackEntity) -> Unit) { Row(Modifier.fillMaxWidth().clickable { Log.d("AURORA_AUDIO", "Song row clicked id=${track.mediaStoreId}"); onPlay(track) }.padding(vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Artwork(track, Modifier.size(42.dp)); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text(track.title, maxLines = 1); Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1) }; Text(duration(track.durationMs), style = MaterialTheme.typography.labelSmall) } }
@Composable private fun Artwork(track: TrackEntity, modifier: Modifier) { if (track.artworkUri != null) AsyncImage(model = track.artworkUri, contentDescription = "Album artwork", modifier = modifier.background(AuroraPanel, RoundedCornerShape(8.dp))) else Icon(Icons.Default.Album, null, modifier, tint = AuroraMint) }
private fun duration(ms: Long) = "%d:%02d".format(ms / 60_000, (ms / 1_000) % 60)

@Composable private fun PathCard(title: String, values: List<String>) {
    androidx.compose.material3.Surface(color = AuroraPanel, shape = dev.aurora.player.ui.design.AuroraShapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) { Text(title, color = AuroraMint, style = dev.aurora.player.ui.design.AuroraType.Caption); values.forEach { Text(it, style = dev.aurora.player.ui.design.AuroraType.Body, modifier = Modifier.padding(top = 4.dp)) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun LifecycleDiagnosticsScreen(state: AuroraUiState, back: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val playback = state.playback
    val events = LifecycleDiagnostics.history()
    val report = buildString {
        appendLine("Aurora ${BuildConfig.VERSION_NAME} commit ${BuildConfig.BUILD_COMMIT}")
        appendLine("Controller: ${playback.connection}; identity=${playback.controllerIdentity}; generation=${playback.connectionGeneration}; attempts=${playback.connectionAttempts}")
        appendLine("Last connection epoch ms: ${playback.lastConnectedAt ?: "Unknown"}; last disconnect: ${playback.lastDisconnection}")
        appendLine("Service state: see lifecycle events; error: ${playback.error ?: "None"}")
        events.forEach { appendLine(it) }
    }
    Scaffold(topBar = { TopAppBar(title = { Text("Playback Lifecycle Diagnostics") }, navigationIcon = { TextButton(onClick = back) { Text("Back") } }) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Button(onClick = { clipboard.setText(AnnotatedString(report)) }) { Text("Copy Full Diagnostic Report") } }
            item { PathCard("CURRENT STATE", report.lines().take(4)) }
            item { PathCard("RECENT EVENTS", events.ifEmpty { listOf("No events recorded") }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun InfoScreen(title: String, values: List<String>, back: () -> Unit) {
    Scaffold(topBar = { TopAppBar(navigationIcon = { IconButton(back) { Icon(Icons.Default.ArrowBack, "Back") } }, title = { Text(title) }) }) { padding ->
        Column(Modifier.padding(padding).padding(20.dp)) { PathCard(title.uppercase(), values) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun DiagnosticsScreen(state: AuroraUiState, back: () -> Unit, openNativeDecoder: () -> Unit) {
    val events by AudioDiagnostics.events.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val playback = state.playback
    val report = buildString {
        appendLine("Aurora ${BuildConfig.VERSION_NAME}")
        appendLine("Controller: ${playback.connection}")
        appendLine("Player state: ${playback.playerState}; playing=${playback.isPlaying}")
        appendLine("Media: ${playback.mediaStoreId ?: "none"}; queue=${playback.queueIndex}/${playback.queueSize}")
        appendLine("Last command: ${playback.lastCommand ?: "none"} (${playback.lastCommandResult ?: "none"})")
        appendLine("Error: ${playback.error ?: "none"}")
        appendLine("Route: ${state.path.output?.type ?: "unknown"}")
        events.forEach { appendLine(it) }
    }
    Scaffold(topBar = { TopAppBar(navigationIcon = { IconButton(back) { Icon(Icons.Default.ArrowBack, "Back") } }, title = { Text("Diagnostics") }) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Button(onClick = { clipboard.setText(AnnotatedString(report)) }) { Text("Copy Diagnostics") } }
            item { Button(onClick = openNativeDecoder) { Text("Native FLAC Validation") } }
            item { PathCard("PLAYBACK", report.lines().filter { it.isNotBlank() }.take(7)) }
            item { PathCard("RECENT EVENTS", events.ifEmpty { listOf("No events recorded") }) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun NativeDecoderDiagnosticsScreen(back: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf<NativeFlacValidationReport?>(null) }
    var running by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        running = true
        scope.launch {
            report = withContext(Dispatchers.IO) { NativeFlacValidator.validate(context, uri) }
            running = false
        }
    }
    Scaffold(topBar = { TopAppBar(navigationIcon = { IconButton(back) { Icon(Icons.Default.ArrowBack, "Back") } }, title = { Text("Native FLAC Validation") }) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { Text("Debug-only decoder diagnostic. It reads a selected FLAC with libFLAC and does not change Media3 playback.", style = MaterialTheme.typography.bodyMedium) }
            item { Button(enabled = !running, onClick = { picker.launch(arrayOf("audio/flac", "audio/x-flac", "application/octet-stream")) }) { Text(if (running) "Validating…" else "Select FLAC File") } }
            report?.let { result ->
                item { Button(onClick = { clipboard.setText(AnnotatedString(result.asText())) }) { Text("Copy Report") } }
                item { PathCard("INITIALIZATION", listOf(if (result.initialized) "Success" else "Failed", "Decoder: ${result.decoderVersion}", "Result: ${if (result.passed) "PASS — decode completed" else "FAIL"}")) }
                item { PathCard("SOURCE / PCM", listOf("Source: ${result.sourceFormat ?: "Unavailable"}", "Decoded PCM: ${result.decodedPcmFormat ?: "Unavailable"}", "Decoded PCM frames: ${result.decodedSamples}", "Decoded bytes: ${result.decodedBytes}", "Decode duration: ${result.durationMs} ms", "PCM CRC-32: ${result.checksum ?: "Unavailable"}")) }
                result.error?.let { error -> item { PathCard("DECODE ERROR", listOf(error)) } }
            }
            item { PathCard("LIMITATION", listOf("A PCM checksum verifies only Aurora's decoded app buffer. It does not establish bit-perfect speaker, Bluetooth, USB, or DAC output.")) }
        }
    }
}

/** Top and lateral safe drawing are owned by the root; bottom insets remain for each screen/navigation bar. */
internal fun Modifier.auroraSafeArea(insets: WindowInsets): Modifier = windowInsetsPadding(insets.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
@Composable internal fun Modifier.auroraSafeArea(): Modifier = auroraSafeArea(WindowInsets.safeDrawing)
