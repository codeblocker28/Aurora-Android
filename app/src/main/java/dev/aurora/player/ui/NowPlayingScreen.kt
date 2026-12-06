package dev.aurora.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import coil.compose.AsyncImage
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.nativeaudio.formatSampleRate
import dev.aurora.player.ui.design.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun NowPlayingScreen(path: SignalPath, track: TrackEntity?, positionMs: Long, durationMs: Long, isPlaying: Boolean,
    playbackError: String?, canPrevious: Boolean, canNext: Boolean, canShuffle: Boolean, canRepeat: Boolean, shuffleEnabled: Boolean,
    repeatMode: Int, onSeek: (Long) -> Unit, onToggle: () -> Unit, previous: () -> Unit, next: () -> Unit, shuffle: () -> Unit,
    repeat: () -> Unit, onFavorite: (TrackEntity) -> Unit, openQueue: () -> Unit, openPath: () -> Unit, openDiagnostics: () -> Unit, back: () -> Unit) {
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val length = durationMs.takeIf { it > 0 } ?: track?.durationMs?.takeIf { it > 0 }
    var pendingSeek by remember(track?.mediaStoreId) { mutableStateOf<Float?>(null) }
    Scaffold(containerColor = AuroraColors.Background, topBar = { Row(Modifier.fillMaxWidth().height(52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton(back) { Icon(Icons.Default.KeyboardArrowDown, "Back", tint = AuroraColors.SecondaryText) }
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("NOW PLAYING", style = AuroraType.Caption, color = AuroraColors.SecondaryText); Text("Local music", style = AuroraType.Technical, color = AuroraColors.Disabled) }
        IconButton(openPath) { Icon(Icons.Default.AccountTree, "Audio signal path", tint = AuroraColors.Accent) }
    } }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AuroraArtworkBox(track?.artworkUri, "Album artwork", Modifier.widthIn(max = 318.dp).fillMaxWidth().aspectRatio(1f))
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track?.title ?: "Nothing selected", style = AuroraType.Heading, color = AuroraColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (track != null) "${track.artist} · ${track.album}" else "Choose a track from your library", style = AuroraType.Body, color = AuroraColors.SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (track != null) IconButton(onClick = { onFavorite(track) }, modifier = Modifier.background(if (track.isFavorite) AuroraColors.SelectedContainer else AuroraColors.Surface, CircleShape)) { Icon(if (track.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder, if (track.isFavorite) "Remove from favorites" else "Add to favorites", tint = AuroraColors.Accent) }
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val source = when (track?.mimeType?.lowercase()) { "audio/flac", "audio/x-flac" -> "FLAC"; "audio/mpeg" -> "MP3"; else -> null }
                source?.let { AuroraQualityBadge(listOfNotNull(it, path.source.bitDepth?.let { d -> "$d-bit" }, path.source.sampleRateHz?.let(::formatSampleRate)).joinToString(" · ")) }
                AuroraQualityBadge(engine.actual)
            }
            if (playbackError != null) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Playback unavailable", color = AuroraColors.Error, style = AuroraType.Body, maxLines = 1, modifier = Modifier.weight(1f))
                    TextButton(onClick = openDiagnostics) { Text("View diagnostics") }
                }
            }
            if (track != null) {
                Spacer(Modifier.height(12.dp))
                val max = (length ?: 1L).toFloat().coerceAtLeast(1f)
                val value = (pendingSeek ?: positionMs.toFloat()).coerceIn(0f, max)
                ThinSeek(value, max, length != null, { pendingSeek = it }, { onSeek(it.toLong()); pendingSeek = null })
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(formatPlayingTime(value.toLong()), style = AuroraType.Technical, color = AuroraColors.SecondaryText); Text(length?.let(::formatPlayingTime) ?: "Unknown", style = AuroraType.Technical, color = AuroraColors.SecondaryText) }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(shuffle, enabled = canShuffle) { Icon(Icons.Default.Shuffle, if (shuffleEnabled) "Shuffle on" else "Shuffle off", tint = if (shuffleEnabled) AuroraColors.Accent else AuroraColors.SecondaryText) }
                    IconButton(previous, enabled = canPrevious) { Icon(Icons.Default.SkipPrevious, "Previous", tint = if (canPrevious) AuroraColors.SecondaryText else AuroraColors.Disabled) }
                    IconButton(onToggle, modifier = Modifier.size(64.dp).background(AuroraColors.Accent, CircleShape)) { Icon(if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, if (isPlaying) "Pause" else "Play", Modifier.size(32.dp), tint = AuroraColors.Background) }
                    IconButton(next, enabled = canNext) { Icon(Icons.Default.SkipNext, "Next", tint = if (canNext) AuroraColors.SecondaryText else AuroraColors.Disabled) }
                    IconButton(repeat, enabled = canRepeat) { Icon(if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, when (repeatMode) { Player.REPEAT_MODE_ONE -> "Repeat one"; Player.REPEAT_MODE_ALL -> "Repeat all"; else -> "Repeat off" }, tint = if (repeatMode != Player.REPEAT_MODE_OFF) AuroraColors.Accent else AuroraColors.SecondaryText) }
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = openPath, modifier = Modifier.weight(1f)) { Text("Signal path", maxLines = 1) }
                    OutlinedButton(onClick = openQueue, modifier = Modifier.weight(1f)) { Text("Queue", maxLines = 1) }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
private fun formatPlayingTime(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable private fun ThinSeek(value: Float, max: Float, enabled: Boolean, onChange: (Float) -> Unit, onCommit: (Float) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().height(48.dp).semantics {
        contentDescription = "Seek playback position"
        progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..max)
        if (enabled) setProgress { onCommit(it.coerceIn(0f, max)); true }
    }) {
        val availableWidth = maxWidth; val density = LocalDensity.current; val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val touch = if (enabled) Modifier.pointerInput(max, widthPx) { detectTapGestures { onCommit((it.x / widthPx * max).coerceIn(0f, max)) } }
            .pointerInput(max, widthPx) { var dragValue = value; detectDragGestures(onDragEnd = { onCommit(dragValue) }) { change, _ -> dragValue = (change.position.x / widthPx * max).coerceIn(0f, max); onChange(dragValue); change.consume() } } else Modifier
        Box(Modifier.fillMaxSize().then(touch), contentAlignment = Alignment.CenterStart) {
            Box(Modifier.fillMaxWidth().height(4.dp).background(AuroraColors.Elevated, CircleShape))
            Box(Modifier.fillMaxWidth((value / max).coerceIn(0f, 1f)).height(4.dp).background(AuroraColors.Accent, CircleShape))
            Box(Modifier.offset(x = (availableWidth - 14.dp) * (value / max).coerceIn(0f, 1f)).size(14.dp).background(AuroraColors.Accent, CircleShape))
        }
    }
}
