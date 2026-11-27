package dev.aurora.player.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.compose.AsyncImagePainter

@Composable
fun AuroraIconButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                     selected: Boolean = false, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.sizeIn(minWidth = AuroraSpacing.TouchTarget, minHeight = AuroraSpacing.TouchTarget)
        .semantics { this.selected = selected }) {
        Icon(icon, contentDescription = label, tint = when { !enabled -> AuroraColors.Disabled; selected -> AuroraColors.Selected; else -> AuroraColors.Text })
    }
}

enum class AuroraButtonStyle { Primary, Secondary, Outline, Text }

@Composable
fun AuroraButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
                 style: AuroraButtonStyle = AuroraButtonStyle.Primary, enabled: Boolean = true, loading: Boolean = false) {
    val colors = ButtonDefaults.buttonColors(
        containerColor = when (style) { AuroraButtonStyle.Primary -> AuroraColors.Accent; AuroraButtonStyle.Secondary -> AuroraColors.Elevated; else -> androidx.compose.ui.graphics.Color.Transparent },
        contentColor = if (style == AuroraButtonStyle.Primary) AuroraColors.Background else AuroraColors.Text,
        disabledContainerColor = AuroraColors.Elevated, disabledContentColor = AuroraColors.Disabled)
    Button(onClick = onClick, modifier = modifier.heightIn(min = AuroraSpacing.TouchTarget), enabled = enabled && !loading,
        shape = AuroraShapes.medium, colors = colors,
        border = if (style == AuroraButtonStyle.Outline || style == AuroraButtonStyle.Secondary) androidx.compose.foundation.BorderStroke(AuroraSpacing.Divider, AuroraColors.Divider) else null) {
        if (loading) { CircularProgressIndicator(Modifier.size(18.dp).semantics { contentDescription = "Loading" }, strokeWidth = 2.dp); Spacer(Modifier.width(AuroraSpacing.Small)) }
        Text(label, style = AuroraType.Track, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun AuroraArtwork(uri: Any?, description: String, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    AuroraArtworkBox(uri, description, modifier.size(size), AuroraShapes.small)
}

@Composable
fun AuroraArtworkBox(uri: Any?, description: String, modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = AuroraShapes.large) {
    BoxWithConstraints(modifier.clip(shape).background(AuroraColors.Elevated), contentAlignment = Alignment.Center) {
        val fallbackSize = if (maxWidth >= 120.dp) 72.dp else 24.dp
        if (uri == null) ArtworkFallback(description, fallbackSize)
        else SubcomposeAsyncImage(model = uri, contentDescription = description, modifier = Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop) {
            when (painter.state) {
                is AsyncImagePainter.State.Error, is AsyncImagePainter.State.Empty -> ArtworkFallback(description, fallbackSize)
                else -> SubcomposeAsyncImageContent()
            }
        }
    }
}

@Composable private fun ArtworkFallback(description: String, size: Dp) {
    Icon(Icons.Default.Album, contentDescription = description, tint = AuroraColors.Disabled, modifier = Modifier.size(size))
}

/** A source label only; it conveys no information about hardware output. */
@Composable
fun AuroraQualityBadge(label: String, modifier: Modifier = Modifier) {
    if (label.isNotBlank()) Text(label, modifier = modifier.clip(RoundedCornerShape(6.dp)).background(AuroraColors.Elevated)
        .border(AuroraSpacing.Divider, AuroraColors.Divider, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color = AuroraColors.SecondaryText, style = AuroraType.Technical)
}

@Composable
fun AuroraPlayingIndicator(isPlaying: Boolean, modifier: Modifier = Modifier) {
    // Static by design: always respects reduced-motion settings.
    Icon(Icons.Default.GraphicEq, contentDescription = if (isPlaying) "Playing" else "Paused", modifier = modifier.size(20.dp),
        tint = if (isPlaying) AuroraColors.Accent else AuroraColors.SecondaryText)
}

@Composable
fun AuroraTrackRow(title: String?, artist: String?, artworkUri: Any?, onClick: () -> Unit,
                   modifier: Modifier = Modifier, duration: String? = null, quality: String? = null,
                   selected: Boolean = false, isPlaying: Boolean = false, overflow: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().semantics { this.selected = selected }.clip(AuroraShapes.small)
        .background(if (selected) AuroraColors.SelectedContainer else androidx.compose.ui.graphics.Color.Transparent)
        .clickable(onClick = onClick).heightIn(min = AuroraSpacing.TouchTarget).padding(AuroraSpacing.Small), verticalAlignment = Alignment.CenterVertically) {
        AuroraArtwork(artworkUri, "Album artwork", size = 48.dp)
        Spacer(Modifier.width(AuroraSpacing.Medium))
        Column(Modifier.weight(1f)) {
            Text(title?.takeIf { it.isNotBlank() } ?: "Unknown title", style = AuroraType.Track, color = AuroraColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist?.takeIf { it.isNotBlank() } ?: "Unknown artist", style = AuroraType.Body, color = AuroraColors.SecondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            quality?.let { AuroraQualityBadge(it) }
        }
        duration?.let { Text(it, style = AuroraType.Technical, color = AuroraColors.SecondaryText) }
        if (selected) AuroraPlayingIndicator(isPlaying)
        overflow?.invoke()
    }
}

enum class AuroraState { Empty, Loading, Error, PermissionRequired, Disconnected }

@Composable
fun AuroraStateView(state: AuroraState, title: String, description: String, modifier: Modifier = Modifier,
                    actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    val tone = when (state) { AuroraState.Error -> AuroraColors.Error; AuroraState.PermissionRequired, AuroraState.Disconnected -> AuroraColors.Warning; else -> AuroraColors.Accent }
    Column(modifier.fillMaxWidth().padding(AuroraSpacing.Large), horizontalAlignment = Alignment.CenterHorizontally) {
        if (state == AuroraState.Loading) CircularProgressIndicator(Modifier.size(32.dp).semantics { contentDescription = "Loading" }, color = tone)
        else Icon(Icons.Default.Album, contentDescription = null, modifier = Modifier.size(32.dp), tint = tone)
        Spacer(Modifier.height(AuroraSpacing.Medium))
        Text(title, style = AuroraType.Album, color = AuroraColors.Text)
        Text(description, style = AuroraType.Body, color = AuroraColors.SecondaryText)
        if (actionLabel != null && onAction != null) { Spacer(Modifier.height(AuroraSpacing.Medium)); AuroraButton(actionLabel, onAction) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuroraBottomSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = AuroraColors.Surface, shape = AuroraShapes.large) {
        Column(Modifier.fillMaxWidth().heightIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(horizontal = AuroraSpacing.Medium)) {
            Text(title, style = AuroraType.Heading, color = AuroraColors.Text, modifier = Modifier.padding(bottom = AuroraSpacing.Medium).semantics { heading() })
            content()
            Spacer(Modifier.height(AuroraSpacing.Large))
        }
    }
}
