package com.apoorvdarshan.calorietracker.ui.wrapped

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.theme.FudAITheme
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Wrapped stays on screen until Close on its last card: saved state (rotation, a theme change,
 * Android ending the app in the background) brings it back on the same card, and Back only goes
 * to the previous card. The state is held the way PostUpdatePromptsHost and the Progress banner
 * hold it.
 */
@RunWith(AndroidJUnit4::class)
class WrappedStoryRestorationTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /**
     * Back as a key event to the focused window (the story's dialog). Espresso's pressBack can
     * pick the activity behind the dialog as its root and time out waiting for it to get focus.
     */
    private fun pressBack() {
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
    }

    private fun cardShowing(kicker: Int) =
        compose.onAllNodes(hasText(context.getString(kicker), substring = true, ignoreCase = true))
            .assertCountEquals(1)

    @Test
    fun storyKeepsItsCardAcrossRestorationAndBackNeverClosesIt() {
        val restoration = StateRestorationTester(compose)
        val data = WrappedDebug.sample()
        var closed = false
        restoration.setContent {
            FudAITheme {
                var open by rememberSaveable { mutableStateOf(true) }
                var card by rememberSaveable { mutableIntStateOf(0) }
                if (open) {
                    WrappedStoryOrLoading(
                        data,
                        onClose = { open = false; closed = true },
                        startCard = card,
                        onCardChange = { card = it }
                    )
                }
            }
        }
        val next = context.getString(R.string.wrapped_next)
        compose.onNodeWithContentDescription(next).performClick()
        compose.onNodeWithContentDescription(next).performClick()
        compose.waitForIdle()
        cardShowing(R.string.wrapped_food_kicker)

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        cardShowing(R.string.wrapped_food_kicker)

        pressBack()
        compose.waitForIdle()
        cardShowing(R.string.wrapped_logs_kicker)
        // Back on the first card does nothing: the story stays.
        repeat(3) {
            pressBack()
            compose.waitForIdle()
        }
        cardShowing(R.string.wrapped_intro_kicker)
        assertFalse(closed)
    }

    @Test
    fun aStoryWhoseYearIsStillLoadingShowsTheLoadingScreen() {
        compose.setContent { FudAITheme { WrappedStoryOrLoading(data = null, onClose = {}) } }
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag("wrapped.loading")).assertCountEquals(1)
        // Back does not take it away either.
        pressBack()
        compose.waitForIdle()
        compose.onAllNodes(androidx.compose.ui.test.hasTestTag("wrapped.loading")).assertCountEquals(1)
    }
}