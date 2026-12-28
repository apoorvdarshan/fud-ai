package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.ui.theme.FudAITheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The calculator row of Quantity, on the other number boxes for food. */
@RunWith(AndroidJUnit4::class)
class FoodNumberSumsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun oneRowFollowsTheCursorAndSaveTakesTheSum() {
        var saved: MealIngredient? = null
        val target = IngredientEditorTarget(0, MealIngredient("Rice", 100.0, 131, 2.7, 28.3, 0.3))
        compose.setContent {
            FudAITheme { MealIngredientEditorDialog(target, onSave = { saved = it }, onDelete = {}, onDismiss = {}) }
        }
        val weight = compose.onNodeWithContentDescription(string(R.string.ingredients_weight))
        val protein = compose.onNodeWithContentDescription(string(R.string.nutrition_label_protein))
        val save = compose.onNodeWithText(string(R.string.action_save))

        compose.onAllNodesWithText("÷").fetchSemanticsNodes().let { assertEquals(0, it.size) }
        weight.performClick()
        weight.performTextReplacement("250")
        compose.onNodeWithText("−").performClick()
        save.assertIsNotEnabled()
        weight.performTextInput("30")
        compose.onNodeWithText("= 220").assertExists()
        protein.assertTextContains("5.9")

        // The sum is worked out, and the one row now belongs to protein.
        protein.performClick()
        weight.assertTextContains("220")
        compose.onNodeWithText("×").performClick()
        protein.performTextInput("2")
        save.assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(220.0, saved!!.grams, 0.0)
            assertEquals(288, saved!!.calories)
            assertEquals(11.8, saved!!.protein, 0.0)
        }
    }

    @Test
    fun manualEntrySavesASumAndWaitsForAnUnfinishedOne() {
        var saved: Pair<Int, Double?>? = null
        compose.setContent {
            FudAITheme { ManualEntryDialog(onDismiss = {}, onSave = { _, calories, _, _, _, fiber, _ -> saved = calories to fiber }) }
        }
        compose.onNodeWithTag("manual.name").performTextInput("Soup")
        compose.onNodeWithTag("manual.calories").performClick()
        compose.onNodeWithTag("manual.calories").performTextInput("100")
        compose.onNodeWithText("÷").performClick()
        compose.onNodeWithTag("manual.save").assertIsNotEnabled()
        compose.onNodeWithTag("manual.calories").performTextInput("3")
        compose.onNodeWithTag("manual.save").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(33 to null, saved) }
    }
}
