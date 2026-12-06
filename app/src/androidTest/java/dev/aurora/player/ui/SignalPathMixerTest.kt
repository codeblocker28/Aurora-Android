package dev.aurora.player.ui

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.aurora.player.domain.audio.SignalPath
import dev.aurora.player.nativeaudio.NativeOutputDiagnostics
import dev.aurora.player.nativeaudio.UsbMixerConfiguration
import dev.aurora.player.nativeaudio.UsbMixerPhase
import dev.aurora.player.nativeaudio.UsbMixerReport
import dev.aurora.player.playback.EngineStatus
import dev.aurora.player.playback.PlaybackEngineStatus
import dev.aurora.player.ui.screens.AudioSignalPathScreen
import dev.aurora.player.ui.theme.AuroraTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SignalPathMixerTest {
    @get:Rule val compose = createComposeRule()

    @Test fun advertisedMixerDetailsStartCollapsedAndExpand() {
        val previous = PlaybackEngineStatus.state.value
        val selected = UsbMixerConfiguration(44100, 2, 12, 2, 0)
        val other = UsbMixerConfiguration(96000, 21, 0, 2, 0, channelIndexMask = 3)
        try {
            PlaybackEngineStatus.mutable.value = EngineStatus(actual = "Native libFLAC + AudioTrack", transition = "Ready",
                nativeOutput = NativeOutputDiagnostics(44100, "PCM 16-bit", 2, 4096, 0, null, null,
                    mixerReport = UsbMixerReport(UsbMixerPhase.PREFERENCE_CONFIRMED, listOf(selected, other), selected, requestAttempted = true, requestAccepted = true)))
            compose.setContent { AuroraTheme { AudioSignalPathScreen(SignalPath()) {} } }
            compose.onNodeWithText("Supported mixer configurations (2)").performScrollTo()
            compose.onNodeWithText(selected.describe()).assertExists()
            compose.onNodeWithText(other.describe()).assertDoesNotExist()
            compose.onNodeWithText("Supported mixer configurations (2)").performClick()
            compose.onNodeWithText(other.describe()).assertExists()
        } finally { PlaybackEngineStatus.mutable.value = previous }
    }
}
