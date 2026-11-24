package dev.aurora.player.ui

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import android.util.Log
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.ConnectionType
import dev.aurora.player.domain.audio.FidelityStatus
import dev.aurora.player.domain.audio.SignalPath
import coil.compose.AsyncImage

private val AuroraBlack = androidx.compose.ui.graphics.Color(0xFF0B0D10)
private val AuroraPanel = androidx.compose.ui.graphics.Color(0xFF15191F)
private val AuroraMint = androidx.compose.ui.graphics.Color(0xFF6DE2C1)

@Composable fun AuroraRoot(viewModel: AuroraViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var screen by remember { mutableStateOf(Screen.Library) }
    MaterialTheme(colorScheme = androidx.compose.material3.darkColorScheme(primary = AuroraMint, surface = AuroraPanel, background = AuroraBlack)) {
        Surface(Modifier.fillMaxSize(), color = AuroraBlack) {
            when (screen) {
                Screen.Library -> LibraryScreen(state, viewModel::search, { track ->
                    viewModel.play(track)
                    screen = Screen.NowPlaying
                }, viewModel::togglePlayPause, { screen = Screen.SignalPath }, { screen = Screen.NowPlaying })
                Screen.SignalPath -> SignalPathScreen(state.path) { screen = Screen.Library }
                Screen.NowPlaying -> NowPlayingScreen(state.path, state.nowPlaying, state.playback.positionMs, state.playback.durationMs, state.playback.isPlaying, state.playback.error, viewModel::seekTo, viewModel::togglePlayPause, viewModel::skipPrevious, viewModel::skipNext, { screen = Screen.SignalPath }, { screen = Screen.Library })
            }
        }
    }
}
private enum class Screen { Library, SignalPath, NowPlaying }

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun LibraryScreen(state: AuroraUiState, onSearch: (String) -> Unit, onPlay: (TrackEntity) -> Unit, onToggle: () -> Unit, openPath: () -> Unit, openPlaying: () -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("AURORA", style = MaterialTheme.typography.titleLarge) }, actions = { IconButton(openPath) { Icon(Icons.Default.Equalizer, "Audio signal path") } }) },
        bottomBar = { Column { state.nowPlaying?.let { MiniPlayer(it, state.playback.isPlaying, onToggle, openPlaying) }; NavigationBar { NavigationBarItem(true, { }, { Icon(Icons.Default.LibraryMusic, null) }, label = { Text("Library") }); NavigationBarItem(false, openPlaying, { Icon(Icons.Default.PlayArrow, null) }, label = { Text("Now Playing") }); NavigationBarItem(false, { }, { Icon(Icons.Default.QueueMusic, null) }, label = { Text("Queue") }) } } }
    ) { padding ->
        Column(Modifier.padding(padding).padding(horizontal = 20.dp)) {
            OutputPill(state.path, openPath)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(state.query, onSearch, Modifier.fillMaxWidth(), label = { Text("Search library") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
            state.libraryError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            state.playback.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            Spacer(Modifier.height(14.dp))
            if (state.filteredTracks.isEmpty()) EmptyLibrary() else LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) { items(state.filteredTracks, key = { it.mediaStoreId }) { TrackRow(it, onPlay) } }
        }
    }
}
@Composable private fun OutputPill(path: SignalPath, openPath: () -> Unit) {
    val status = when (path.output?.type) { ConnectionType.USB -> "USB AUDIO"; ConnectionType.BLUETOOTH -> "WIRELESS • ${path.bluetoothCodec ?: "UNAVAILABLE"}"; else -> path.fidelity.label.uppercase() }
    Card(Modifier.fillMaxWidth().clickable(onClick = openPath), colors = CardDefaults.cardColors(containerColor = AuroraPanel)) { Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) { Column { Text(status, color = AuroraMint, style = MaterialTheme.typography.labelLarge); Text(path.output?.let { "Available: ${it.name}" } ?: "No output device reported", style = MaterialTheme.typography.bodyMedium) }; Icon(Icons.Default.Equalizer, null, tint = AuroraMint) } }
}
@Composable private fun EmptyLibrary() = Box(Modifier.fillMaxSize().padding(36.dp), contentAlignment = androidx.compose.ui.Alignment.Center) { Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) { Icon(Icons.Default.Album, null, Modifier.size(48.dp), tint = AuroraMint); Spacer(Modifier.height(12.dp)); Text("Your offline library is empty", style = MaterialTheme.typography.titleMedium); Text("Grant audio access and add music to this device.", style = MaterialTheme.typography.bodyMedium) } }
@Composable private fun TrackRow(track: TrackEntity, onPlay: (TrackEntity) -> Unit) { Row(Modifier.fillMaxWidth().clickable { Log.d("AURORA_AUDIO", "Song row clicked id=${track.mediaStoreId}"); onPlay(track) }.padding(vertical = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Artwork(track, Modifier.size(42.dp)); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text(track.title, maxLines = 1); Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1) }; Text(duration(track.durationMs), style = MaterialTheme.typography.labelSmall) } }
@Composable private fun Artwork(track: TrackEntity, modifier: Modifier) { if (track.artworkUri != null) AsyncImage(model = track.artworkUri, contentDescription = "Album artwork", modifier = modifier.background(AuroraPanel, RoundedCornerShape(8.dp))) else Icon(Icons.Default.Album, null, modifier, tint = AuroraMint) }
@Composable private fun MiniPlayer(track: TrackEntity, isPlaying: Boolean, onToggle: () -> Unit, openPlaying: () -> Unit) { Card(Modifier.fillMaxWidth().clickable(onClick = openPlaying), colors = CardDefaults.cardColors(containerColor = AuroraPanel)) { Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Artwork(track, Modifier.size(40.dp)); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(track.title, maxLines = 1); Text(track.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1) }; IconButton(onToggle) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "Pause" else "Play", tint = AuroraMint) } } } }
private fun duration(ms: Long) = "%d:%02d".format(ms / 60_000, (ms / 1_000) % 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun SignalPathScreen(path: SignalPath, back: () -> Unit) {
    Scaffold(topBar = { TopAppBar(navigationIcon = { IconButton(back) { Icon(Icons.Default.ArrowBack, "Back") } }, title = { Text("Audio Signal Path") }) }) { padding ->
        LazyColumn(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item { FidelityCard(path) }
            item { PathCard("SOURCE", listOf(path.source.container, path.source.codec, sourceDetails(path.source.sampleRateHz, path.source.bitDepth, path.source.channels), "Bitrate: ${path.source.bitrate?.let { "$it bps" } ?: "Unknown"}")) }
            item { PathCard("DECODER", listOf(path.decoder, path.decodedPcm)) }
            item { PathCard("AVAILABLE OUTPUT (ACTIVE ROUTE UNVERIFIED)", listOf(path.output?.name ?: "Unknown", path.engine.label, "Requested rate: ${path.requestedSampleRateHz?.let { "$it Hz" } ?: "Automatic"}", "Observed rate: ${path.observedOutputSampleRateHz?.let { "$it Hz" } ?: "Unverified"}", "Advertised rates: ${path.output?.sampleRates?.takeIf { it.isNotEmpty() }?.joinToString { "$it Hz" } ?: "Unavailable"}", "Advertised encodings: ${path.output?.encodings?.takeIf { it.isNotEmpty() }?.joinToString() ?: "Unavailable"}", "DSP: ${if (path.dspEnabled) "Enabled" else "Disabled"}")) }
            if (path.output?.type == ConnectionType.BLUETOOTH) item { PathCard("BLUETOOTH", listOf("Codec: ${path.bluetoothCodec ?: "Unavailable"}", "Bit-perfect: Not verified / not guaranteed")) }
            path.limitation?.let { item { PathCard("LIMITATION", listOf(it)) } }
        }
    }
}
@Composable private fun FidelityCard(path: SignalPath) { Card(colors = CardDefaults.cardColors(containerColor = if (path.fidelity == FidelityStatus.BIT_PERFECT_VERIFIED) AuroraMint.copy(alpha = .18f) else AuroraPanel)) { Column(Modifier.padding(18.dp)) { Text("AUDIO STATUS", style = MaterialTheme.typography.labelLarge, color = AuroraMint); Text(path.fidelity.label, style = MaterialTheme.typography.headlineSmall); if (path.fidelity != FidelityStatus.BIT_PERFECT_VERIFIED) Text("Verification is not asserted without evidence from the complete output path.", style = MaterialTheme.typography.bodySmall) } } }
@Composable private fun PathCard(title: String, values: List<String>) { Card(colors = CardDefaults.cardColors(containerColor = AuroraPanel)) { Column(Modifier.padding(18.dp)) { Text(title, color = AuroraMint, style = MaterialTheme.typography.labelLarge); values.filter { it.isNotBlank() }.forEachIndexed { index, text -> if (index > 0) Spacer(Modifier.height(5.dp)); Text(text, style = if (index == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium) } } } }
private fun sourceDetails(rate: Int?, depth: Int?, channels: Int?) = listOfNotNull(depth?.let { "$it-bit" }, rate?.let { "$it Hz" }, channels?.let { "$it ch" }).joinToString(" / ").ifBlank { "Unknown" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun NowPlayingScreen(path: SignalPath, track: TrackEntity?, positionMs: Long, durationMs: Long, isPlaying: Boolean, playbackError: String?, onSeek: (Long) -> Unit, onToggle: () -> Unit, previous: () -> Unit, next: () -> Unit, openPath: () -> Unit, back: () -> Unit) { Scaffold(topBar = { TopAppBar(navigationIcon = { IconButton(back) { Icon(Icons.Default.ArrowBack, "Back") } }, title = { Text("Now Playing") }) }) { padding -> Column(Modifier.padding(padding).padding(24.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) { if (track != null) Artwork(track, Modifier.fillMaxWidth().aspectRatio(1f).background(AuroraPanel, RoundedCornerShape(24.dp))) else Box(Modifier.fillMaxWidth().aspectRatio(1f).background(AuroraPanel, RoundedCornerShape(24.dp)), contentAlignment = androidx.compose.ui.Alignment.Center) { Icon(Icons.Default.Album, null, Modifier.size(120.dp), tint = AuroraMint) }; Spacer(Modifier.height(28.dp)); Text(track?.title ?: "Nothing selected", style = MaterialTheme.typography.headlineSmall); Text(track?.artist ?: "Choose a track from your library", style = MaterialTheme.typography.bodyMedium); playbackError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }; val displayDuration = durationMs.takeIf { it > 0 } ?: track?.durationMs.orEmptyDuration(); if (track != null) { Slider(value = positionMs.coerceIn(0, displayDuration).toFloat(), onValueChange = { onSeek(it.toLong()) }, valueRange = 0f..displayDuration.toFloat(), enabled = displayDuration > 0); Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(duration(positionMs)); Text(duration(displayDuration)) }; Row { IconButton(previous) { Icon(Icons.Default.SkipPrevious, "Previous") }; IconButton(onToggle) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "Pause" else "Play", Modifier.size(42.dp), tint = AuroraMint) }; IconButton(next) { Icon(Icons.Default.SkipNext, "Next") } } }; Spacer(Modifier.height(12.dp)); OutputPill(path, openPath) } } }
private fun Long?.orEmptyDuration() = this ?: 0L
