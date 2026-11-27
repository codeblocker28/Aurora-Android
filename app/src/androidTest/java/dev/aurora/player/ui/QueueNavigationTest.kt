package dev.aurora.player.ui

import android.Manifest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.rule.GrantPermissionRule
import dev.aurora.player.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 33)
class QueueNavigationTest {
    @get:Rule(order = 0) val permissions: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.POST_NOTIFICATIONS)
    @get:Rule(order = 1) val compose = createAndroidComposeRule<MainActivity>()

    @Test fun queueNowPlayingAndLibraryTabsNavigate() {
        compose.onNode(hasText("Queue")).performClick()
        compose.onNode(hasText("Queue") and isSelected()).assertIsSelected().assertIsDisplayed()
        compose.onNode(hasText("Playlists")).performClick()
        compose.onNode(hasText("Playlists") and isSelected()).assertIsSelected().assertIsDisplayed()
        compose.onNode(hasText("Playlists") and isSelected()).performClick()
        compose.onNode(hasText("No playlists yet. Create one to save your music.")).assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasText("Library") and isSelected()).assertIsSelected()
        compose.onNode(hasText("Queue")).performClick()
        compose.onNode(hasText("Now Playing")).performClick()
        compose.onNode(hasText("Now Playing") and isSelected()).assertIsSelected().assertIsDisplayed()
        compose.onNode(hasText("Library")).performClick()
        compose.onNode(hasText("Library") and isSelected()).assertIsSelected().assertIsDisplayed()
    }
}
