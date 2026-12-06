package dev.aurora.player.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImagePainter
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import dev.aurora.player.ui.theme.AuroraColors
import dev.aurora.player.ui.theme.AuroraShapes
import dev.aurora.player.ui.theme.AuroraSpacing
import dev.aurora.player.ui.theme.AuroraType

/**
 * Icon button enforcing a minimum 48x48dp accessible touch target.
 */
@Composable
fun AuroraIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    iconSize: Dp = 22.dp
) {
    val resolvedTint = tint ?: when {
        !enabled -> AuroraColors.Disabled
        selected -> AuroraColors.Selected
        else -> AuroraColors.Text
    }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .sizeIn(minWidth = AuroraSpacing.TouchTarget, minHeight = AuroraSpacing.TouchTarget)
            .semantics { this.selected = selected }
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = resolvedTint,
            modifier = Modifier.size(iconSize)
        )
    }
}

enum class AuroraButtonStyle { Primary, Secondary, Outline, Text }

@Composable
fun AuroraButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: AuroraButtonStyle = AuroraButtonStyle.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val colors = ButtonDefaults.buttonColors(
        containerColor = when (style) {
            AuroraButtonStyle.Primary -> AuroraColors.Accent
            AuroraButtonStyle.Secondary -> AuroraColors.Elevated
            AuroraButtonStyle.Outline, AuroraButtonStyle.Text -> Color.Transparent
        },
        contentColor = if (style == AuroraButtonStyle.Primary) AuroraColors.Background else AuroraColors.Text,
        disabledContainerColor = AuroraColors.Elevated,
        disabledContentColor = AuroraColors.Disabled
    )
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = AuroraSpacing.TouchTarget),
        enabled = enabled && !loading,
        shape = AuroraShapes.medium,
        colors = colors,
        border = if (style == AuroraButtonStyle.Outline || style == AuroraButtonStyle.Secondary) {
            BorderStroke(AuroraSpacing.Divider, AuroraColors.Divider)
        } else null
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(18.dp)
                    .semantics { contentDescription = "Loading" },
                strokeWidth = 2.dp
            )
            Spacer(Modifier.width(AuroraSpacing.Small))
        } else if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(AuroraSpacing.Small))
        }
        Text(label, style = AuroraType.Track, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun AuroraArtwork(
    uri: Any?,
    description: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    shape: Shape = AuroraShapes.small
) {
    AuroraArtworkBox(uri = uri, description = description, modifier = modifier.size(size), shape = shape)
}

@Composable
fun AuroraArtworkBox(
    uri: Any?,
    description: String,
    modifier: Modifier = Modifier,
    shape: Shape = AuroraShapes.large
) {
    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(AuroraColors.Elevated)
            .border(1.dp, AuroraColors.Divider.copy(alpha = 0.5f), shape),
        contentAlignment = Alignment.Center
    ) {
        val fallbackSize = if (maxWidth >= 120.dp) 72.dp else 22.dp
        if (uri == null) {
            ArtworkFallback(description, fallbackSize)
        } else {
            SubcomposeAsyncImage(
                model = uri,
                contentDescription = description,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            ) {
                when (painter.state) {
                    is AsyncImagePainter.State.Error,
                    is AsyncImagePainter.State.Empty -> ArtworkFallback(description, fallbackSize)
                    else -> SubcomposeAsyncImageContent()
                }
            }
        }
    }
}

@Composable
private fun ArtworkFallback(description: String, size: Dp) {
    Icon(
        imageVector = Icons.Rounded.Album,
        contentDescription = description,
        tint = AuroraColors.Disabled,
        modifier = Modifier.size(size)
    )
}

enum class AuroraBadgeTone { Neutral, Accent, Warning, Error }

/**
 * Technical metadata / status pill. Conveys verified source or runtime state only.
 */
@Composable
fun AuroraQualityBadge(
    label: String,
    modifier: Modifier = Modifier,
    tone: AuroraBadgeTone = AuroraBadgeTone.Neutral
) {
    if (label.isBlank()) return
    val (bg, border, text) = when (tone) {
        AuroraBadgeTone.Accent -> Triple(AuroraColors.SelectedContainer, AuroraColors.AccentBorder, AuroraColors.Accent)
        AuroraBadgeTone.Warning -> Triple(AuroraColors.WarningContainer, AuroraColors.WarningBorder, AuroraColors.Warning)
        AuroraBadgeTone.Error -> Triple(AuroraColors.ErrorContainer, AuroraColors.ErrorBorder, AuroraColors.Error)
        AuroraBadgeTone.Neutral -> Triple(AuroraColors.Elevated, AuroraColors.Divider, AuroraColors.SecondaryText)
    }
    Text(
        text = label,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(AuroraSpacing.Divider, border, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = text,
        style = AuroraType.Technical,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun AuroraPlayingIndicator(isPlaying: Boolean, modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Rounded.GraphicEq,
        contentDescription = if (isPlaying) "Playing" else "Paused",
        modifier = modifier.size(20.dp),
        tint = if (isPlaying) AuroraColors.Accent else AuroraColors.SecondaryText
    )
}

@Composable
fun AuroraTrackRow(
    title: String?,
    artist: String?,
    artworkUri: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitleExtra: String? = null,
    duration: String? = null,
    quality: String? = null,
    selected: Boolean = false,
    isPlaying: Boolean = false,
    overflow: @Composable (() -> Unit)? = null
) {
    val resolvedTitle = title?.takeIf { it.isNotBlank() } ?: "Unknown title"
    val resolvedArtist = artist?.takeIf { it.isNotBlank() } ?: "Unknown artist"
    val subtitle = if (!subtitleExtra.isNullOrBlank()) "$resolvedArtist · $subtitleExtra" else resolvedArtist

    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { this.selected = selected }
            .clip(AuroraShapes.small)
            .background(if (selected) AuroraColors.SelectedContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = AuroraSpacing.TouchTarget)
            .padding(horizontal = AuroraSpacing.Small, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AuroraArtwork(artworkUri, "Album artwork", size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = resolvedTitle,
                style = AuroraType.Track,
                color = if (selected) AuroraColors.Accent else AuroraColors.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = subtitle,
                    style = AuroraType.Body,
                    color = AuroraColors.SecondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!quality.isNullOrBlank()) {
                    AuroraQualityBadge(quality)
                }
            }
        }
        if (duration != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = duration,
                style = AuroraType.Technical,
                color = AuroraColors.SecondaryText
            )
        }
        if (selected) {
            Spacer(Modifier.width(6.dp))
            AuroraPlayingIndicator(isPlaying)
        }
        overflow?.invoke()
    }
}

enum class AuroraStateKind { Empty, Loading, Error, PermissionRequired, Disconnected }

@Composable
fun AuroraStateView(
    state: AuroraStateKind,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val tone = when (state) {
        AuroraStateKind.Error -> AuroraColors.Error
        AuroraStateKind.PermissionRequired, AuroraStateKind.Disconnected -> AuroraColors.Warning
        else -> AuroraColors.Accent
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AuroraSpacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (state == AuroraStateKind.Loading) {
            CircularProgressIndicator(
                modifier = Modifier
                    .size(32.dp)
                    .semantics { contentDescription = "Loading" },
                color = tone
            )
        } else {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(tone.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp),
                    tint = tone
                )
            }
        }
        Spacer(Modifier.height(AuroraSpacing.Medium))
        Text(
            text = title,
            style = AuroraType.Album,
            color = AuroraColors.Text,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(AuroraSpacing.Compact))
        Text(
            text = description,
            style = AuroraType.Body,
            color = AuroraColors.SecondaryText,
            textAlign = TextAlign.Center
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(AuroraSpacing.Medium))
            AuroraButton(actionLabel, onAction)
        }
    }
}

@Composable
fun AuroraSectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = AuroraColors.Surface,
        shape = AuroraShapes.medium,
        border = BorderStroke(AuroraSpacing.Divider, AuroraColors.Divider)
    ) {
        Column {
            Text(
                text = title,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                style = AuroraType.Caption,
                color = AuroraColors.SecondaryText
            )
            HorizontalDivider(color = AuroraColors.Divider)
            content()
        }
    }
}
