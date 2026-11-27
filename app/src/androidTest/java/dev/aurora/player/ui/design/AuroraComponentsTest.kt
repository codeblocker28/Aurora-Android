package dev.aurora.player.ui.design

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AuroraComponentsTest {
    @get:Rule val compose = createComposeRule()
    @Test fun buttonsAndStateViewsExposeTheirState() {
        compose.setContent { AuroraTheme { androidx.compose.foundation.layout.Column {
            AuroraButton("Enabled", {}); AuroraButton("Disabled", {}, enabled = false)
            AuroraStateView(AuroraState.Loading, "Loading library", "Please wait")
            AuroraStateView(AuroraState.Error, "Playback error", "Please retry")
        } } }
        compose.onNodeWithText("Enabled").assertIsEnabled()
        compose.onNodeWithText("Disabled").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Loading").assertExists()
        compose.onNodeWithText("Playback error").assertExists()
    }
    @Test fun trackRowExposesSelectionAndFallbackMetadata() {
        compose.setContent { AuroraTheme { AuroraTrackRow(null, null, null, {}, selected = true, isPlaying = true) } }
        compose.onNodeWithText("Unknown title").assertExists()
        compose.onNodeWithText("Unknown artist").assertExists()
        compose.onNodeWithContentDescription("Album artwork").assertExists()
        compose.onNodeWithContentDescription("Playing").assertExists()
        compose.onNode(isSelected()).assertExists()
    }
    @Test fun selectedAndDisabledIconsRemainAccessibleAtLargeFontScale() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.8f)) {
                AuroraTheme { androidx.compose.foundation.layout.Column {
                    AuroraIconButton(Icons.Default.Favorite, "Selected favorite", {}, selected = true)
                    AuroraIconButton(Icons.Default.Favorite, "Unavailable favorite", {}, enabled = false)
                    AuroraTrackRow("A long title that must remain readable", "Artist", null, {})
                } }
            }
        }
        compose.onNodeWithContentDescription("Selected favorite").assertIsSelected().assertIsEnabled()
        compose.onNodeWithContentDescription("Unavailable favorite").assertIsNotEnabled()
        compose.onNodeWithText("A long title that must remain readable").assertExists()
    }
}
