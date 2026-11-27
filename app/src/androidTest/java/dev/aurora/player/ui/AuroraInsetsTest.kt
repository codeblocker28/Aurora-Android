package dev.aurora.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class AuroraInsetsTest {
    @get:Rule val compose = createComposeRule()
    @Test fun safeAreaConsumesTopAndSidesOnceWithoutConsumingBottom() {
        var bounds by mutableStateOf(IntSize.Zero)
        var origin by mutableStateOf(IntOffset.Zero)
        compose.setContent {
            Box(Modifier.size(androidx.compose.ui.unit.Dp(200f)).auroraSafeArea(WindowInsets(12, 24, 8, 20))) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets(12, 24, 8, 20)).onGloballyPositioned {
                    bounds = it.size
                    origin = IntOffset(it.positionInRoot().x.toInt(), it.positionInRoot().y.toInt())
                })
            }
        }
        compose.runOnIdle {
            // Insets constructor values and layout coordinates are pixels, independent of density.
            assertEquals(12, origin.x); assertEquals(24, origin.y)
            val density = compose.density.density
            assertEquals((200 * density).roundToInt() - 20, bounds.width)
            assertEquals((200 * density).roundToInt() - 44, bounds.height)
        }
    }
}
