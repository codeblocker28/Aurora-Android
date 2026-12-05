package dev.aurora.player.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import dev.aurora.player.data.library.TrackEntity
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.nativeaudio.formatSampleRate
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.ui.components.AuroraArtworkBox
import dev.aurora.player.ui.components.AuroraBadgeTone
import dev.aurora.player.ui.components.AuroraButton
import dev.aurora.player.ui.components.AuroraButtonStyle
import dev.aurora.player.ui.components.AuroraIconButton
import dev.aurora.player.ui.components.AuroraQualityBadge
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraType

@Composable
fun NowPlayingScreen(
    path: SignalPath,
    track: TrackEntity?,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    playbackError: String?,
    canPrevious: Boolean,
    canNext: Boolean,
    canShuffle: Boolean,
    canRepeat: Boolean,
    shuffleEnabled: Boolean,
    repeatMode: Int,
    onSeek: (Long) -> Unit,
    onToggle: () -> Unit,
    previous: () -> Unit,
    next: () -> Unit,
    shuffle: () -> Unit,
    repeat: () -> Unit,
    onFavorite: (TrackEntity) -> Unit,
    openQueue: () -> Unit,
    openPath: () -> Unit,
    openDiagnostics: () -> Unit,
    back: () -> Unit
) {
    val engine by PlaybackEngineStatus.state.collectAsStateWithLifecycle()
    val length = durationMs.takeIf { it > 0 } ?: track?.durationMs?.takeIf { it > 0 }
    var pendingSeek by remember(track?.mediaStoreId) { mutableStateOf<Float?>(null) }

    Scaffold(
        containerColor = AuroraColors.Background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                AuroraIconButton(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    label = "Back",
                    onClick = back,
                    tint = AuroraColors.SecondaryText
                )
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("NOW PLAYING", style = AuroraType.Caption, color = AuroraColors.SecondaryText)
                    Text("Local music", style = AuroraType.Technical, color = AuroraColors.Disabled)
                }
                AuroraIconButton(
                    icon = Icons.Rounded.AccountTree,
                    label = "Audio signal path",
                    onClick = openPath,
                    tint = AuroraColors.Accent
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(8.dp))
            AuroraArtworkBox(
                uri = track?.artworkUri,
                description = "Album artwork",
                modifier = Modifier
                    .widthIn(max = 318.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = AuroraShapes.large
            )
            Spacer(Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = track?.title ?: "Nothing selected",
                        style = AuroraType.Heading,
                        color = AuroraColors.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (track != null) "${track.artist} · ${track.album}" else "Choose a track from your library",
                        style = AuroraType.Body,
                        color = AuroraColors.SecondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (track != null) {
                    AuroraIconButton(
                        icon = if (track.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        label = if (track.isFavorite) "Remove from favorites" else "Add to favorites",
                        onClick = { onFavorite(track) },
                        selected = track.isFavorite,
                        tint = AuroraColors.Accent,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (track.isFavorite) AuroraColors.SelectedContainer else AuroraColors.Surface)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = openPath),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val source = when (track?.mimeType?.lowercase()) {
                    "audio/flac", "audio/x-flac" -> "FLAC"
                    "audio/mpeg" -> "MP3"
                    "audio/mp4", "audio/aac" -> "AAC"
                    "audio/ogg", "application/ogg" -> "OGG"
                    "audio/wav", "audio/x-wav" -> "WAV"
                    else -> null
                }
                source?.let {
                    val formatLabel = listOfNotNull(
                        it,
                        path.source.bitDepth?.let { d -> "$d-bit" },
                        path.source.sampleRateHz?.let(::formatSampleRate)
                    ).joinToString(" · ")
                    AuroraQualityBadge(label = formatLabel, tone = AuroraBadgeTone.Accent)
                }
                AuroraQualityBadge(
                    label = engine.actual,
                    tone = if (engine.transition == "Fallback to Media3") AuroraBadgeTone.Warning else AuroraBadgeTone.Neutral
                )
            }

            if (playbackError != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Playback unavailable",
                        color = AuroraColors.Error,
                        style = AuroraType.Body,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = openDiagnostics) {
                        Text("View diagnostics")
                    }
                }
            }

            if (track != null) {
                Spacer(Modifier.height(14.dp))
                val max = (length ?: 1L).toFloat().coerceAtLeast(1f)
                val value = (pendingSeek ?: positionMs.toFloat()).coerceIn(0f, max)
                AuroraThinSeek(
                    value = value,
                    max = max,
                    enabled = length != null,
                    onChange = { pendingSeek = it },
                    onCommit = { onSeek(it.toLong()); pendingSeek = null }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatPlayingTime(value.toLong()),
                        style = AuroraType.Technical,
                        color = AuroraColors.SecondaryText
                    )
                    Text(
                        text = length?.let(::formatPlayingTime) ?: "Unknown",
                        style = AuroraType.Technical,
                        color = AuroraColors.SecondaryText
                    )
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AuroraIconButton(
                        icon = Icons.Rounded.Shuffle,
                        label = if (shuffleEnabled) "Shuffle on" else "Shuffle off",
                        onClick = shuffle,
                        enabled = canShuffle,
                        selected = shuffleEnabled,
                        tint = if (shuffleEnabled) AuroraColors.Accent else AuroraColors.SecondaryText
                    )
                    AuroraIconButton(
                        icon = Icons.Rounded.SkipPrevious,
                        label = "Previous",
                        onClick = previous,
                        enabled = canPrevious,
                        tint = if (canPrevious) AuroraColors.Text else AuroraColors.Disabled,
                        iconSize = 28.dp
                    )
                    IconButton(
                        onClick = onToggle,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(AuroraColors.Accent)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            modifier = Modifier.size(32.dp),
                            tint = AuroraColors.Background
                        )
                    }
                    AuroraIconButton(
                        icon = Icons.Rounded.SkipNext,
                        label = "Next",
                        onClick = next,
                        enabled = canNext,
                        tint = if (canNext) AuroraColors.Text else AuroraColors.Disabled,
                        iconSize = 28.dp
                    )
                    AuroraIconButton(
                        icon = if (repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        label = when (repeatMode) {
                            Player.REPEAT_MODE_ONE -> "Repeat one"
                            Player.REPEAT_MODE_ALL -> "Repeat all"
                            else -> "Repeat off"
                        },
                        onClick = repeat,
                        enabled = canRepeat,
                        selected = repeatMode != Player.REPEAT_MODE_OFF,
                        tint = if (repeatMode != Player.REPEAT_MODE_OFF) AuroraColors.Accent else AuroraColors.SecondaryText
                    )
                }

                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AuroraButton(
                        label = "Signal path",
                        onClick = openPath,
                        style = AuroraButtonStyle.Secondary,
                        leadingIcon = Icons.Rounded.AccountTree,
                        modifier = Modifier.weight(1f)
                    )
                    AuroraButton(
                        label = "Queue",
                        onClick = openQueue,
                        style = AuroraButtonStyle.Secondary,
                        leadingIcon = Icons.AutoMirrored.Rounded.QueueMusic,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

private fun formatPlayingTime(ms: Long): String = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
private fun AuroraThinSeek(
    value: Float,
    max: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit,
    onCommit: (Float) -> Unit
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = "Seek playback position"
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..max)
                if (enabled) setProgress { onCommit(it.coerceIn(0f, max)); true }
            }
    ) {
        val availableWidth = maxWidth
        val density = LocalDensity.current
        val widthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val touch = if (enabled) {
            Modifier
                .pointerInput(max, widthPx) {
                    detectTapGestures { onCommit((it.x / widthPx * max).coerceIn(0f, max)) }
                }
                .pointerInput(max, widthPx) {
                    var dragValue = value
                    detectDragGestures(onDragEnd = { onCommit(dragValue) }) { change, _ ->
                        dragValue = (change.position.x / widthPx * max).coerceIn(0f, max)
                        onChange(dragValue)
                        change.consume()
                    }
                }
        } else Modifier

        Box(Modifier.fillMaxSize().then(touch), contentAlignment = Alignment.CenterStart) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(AuroraColors.Elevated, CircleShape)
            )
            Box(
                Modifier
                    .fillMaxWidth((value / max).coerceIn(0f, 1f))
                    .height(4.dp)
                    .background(AuroraColors.Accent, CircleShape)
            )
            Box(
                Modifier
                    .offset(x = (availableWidth - 14.dp) * (value / max).coerceIn(0f, 1f))
                    .size(14.dp)
                    .background(AuroraColors.Accent, CircleShape)
            )
        }
    }
}
