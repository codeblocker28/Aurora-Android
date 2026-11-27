package dev.aurora.player.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/** Preview-only fixtures: no player or MediaSession is created. */
@Preview(name = "Aurora design system", showBackground = true, backgroundColor = 0xFF0D0F12, heightDp = 1200)
@Composable
private fun AuroraDesignGallery() {
    AuroraTheme {
        Column(Modifier.background(AuroraColors.Background).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Aurora design system", style = AuroraType.Display, color = AuroraColors.Text)
            Text("Heading · Album · Track", style = AuroraType.Heading, color = AuroraColors.SecondaryText)
            Text("Source metadata · 24-bit / 96 kHz", style = AuroraType.Technical, color = AuroraColors.Warning)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(AuroraColors.Surface, AuroraColors.Elevated, AuroraColors.Accent, AuroraColors.Error, AuroraColors.Warning, AuroraColors.Success).forEach { Box(Modifier.size(32.dp).background(it)) }
            }
            AuroraButton("Primary", {}); AuroraButton("Secondary", {}, style = AuroraButtonStyle.Secondary)
            AuroraButton("Outline", {}, style = AuroraButtonStyle.Outline); AuroraButton("Disabled", {}, enabled = false)
            AuroraButton("Loading", {}, loading = true)
            Row { AuroraIconButton(Icons.Default.Favorite, "Favorite", {}, selected = true); AuroraIconButton(Icons.Default.Favorite, "Favorite disabled", {}, enabled = false); AuroraArtwork(null, "Missing artwork") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AuroraQualityBadge("FLAC"); AuroraQualityBadge("MP3"); AuroraQualityBadge("HI-RES SOURCE"); AuroraPlayingIndicator(true); AuroraPlayingIndicator(false) }
            AuroraTrackRow("A long sample title", "Sample artist", null, {}, duration = "3:24", quality = "FLAC", selected = true, isPlaying = true)
            AuroraTrackRow(null, null, null, {})
            AuroraStateView(AuroraState.Empty, "Queue is empty", "Choose a song to begin.")
            AuroraStateView(AuroraState.Error, "Unable to play", "Please try again.")
        }
    }
}
