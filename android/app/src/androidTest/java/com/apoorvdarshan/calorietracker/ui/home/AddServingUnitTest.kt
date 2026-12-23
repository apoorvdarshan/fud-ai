package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import com.apoorvdarshan.calorietracker.ui.theme.FudAITheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** #843: a food can be logged as "1 yogurt", and keeps that unit with Default to Grams on. */
@RunWith(AndroidJUnit4::class)
class AddServingUnitTest {
    @get:Rule
    val compose = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun string(id: Int) = context.getString(id)

    @Test
    fun aFoodKeepsAUnitTheUserAdds() {
        val container = (context.applicationContext as FudAIApp).container
        var review by mutableStateOf(
            FoodAnalysis(
                name = "Greek Yogurt", calories = 120, protein = 10.0, carbs = 8.0, fat = 4.0, servingSizeGrams = 150.0
            )
        )
        var isNewFood by mutableStateOf(true)
        var saved: FoodAnalysis? = null
        var savedGrams = 0.0
        compose.setContent {
            FudAITheme {
                FoodResultSheet(
                    analysis = review,
                    preferGramsByDefault = true,
                    isNewFood = isNewFood,
                    container = container,
                    analyzeIngredientText = { error("No analysis should run") },
                    lookupIngredientBarcode = { error("No lookup should run") },
                    analyzeIngredientImage = { error("No analysis should run") },
                    onSave = { _, grams, _, _, _, unit, quantity, edited, _ ->
                        savedGrams = grams
                        saved = edited.copy(selectedServingUnit = unit, selectedServingQuantity = quantity)
                    },
                    onDismiss = {}
                )
            }
        }
        val list = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)
        compose.onNode(list).performScrollToNode(hasSetTextAction() and hasText("150"))
        // Grams are the only unit until one is added.
        compose.onNodeWithTag("food.unit").performClick()
        compose.onNodeWithText(string(R.string.serving_unit_add)).performClick()

        val add = compose.onNodeWithText(string(R.string.coach_proposal_add))
        add.assertIsNotEnabled()
        compose.onNodeWithContentDescription(string(R.string.serving_unit_weight)).assertTextContains("150")
        // The sheet behind the dialog has a Name of its own; the empty one shows its label.
        val name = string(R.string.sheet_name)
        compose.onNode(hasContentDescription(name) and hasText(name))
            .performTextReplacement("yogurt")
        add.performClick()

        compose.onNodeWithTag("food.unit").assertTextContains("yogurt")
        compose.onNodeWithText("~150 g").assertExists()
        compose.onNodeWithText(string(R.string.action_log)).performClick()
        compose.runOnIdle {
            assertEquals(150.0, savedGrams, 0.0)
            assertEquals("yogurt", saved?.selectedServingUnit)
            assertEquals(1.0, saved?.selectedServingQuantity)
            assertEquals(listOf(ServingUnitOption("yogurt", 150.0, custom = true)), saved?.servingUnitOptions)
            assertEquals(120, saved?.calories)
            // Logged again from Saved Meals.
            review = saved!!.copy(name = "Yogurt again")
            isNewFood = false
        }
        compose.onNode(list).performScrollToNode(hasText("~150 g"))
        compose.onNodeWithTag("food.unit").assertTextContains("yogurt")
    }
}
