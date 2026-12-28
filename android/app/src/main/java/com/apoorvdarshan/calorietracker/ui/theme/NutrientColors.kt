package com.apoorvdarshan.calorietracker.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient

/**
 * The colours the user gave single nutrients (Settings > App Settings > Nutrient Colors). Every
 * other nutrient has the Theme Color. Saved as `protein:mint,carbs:blue` with the keys of
 * [HomeTopNutrient] and [AppThemeColor], the same as on iOS.
 */
@Immutable
@ConsistentCopyVisibility
data class NutrientColors private constructor(private val chosen: Map<HomeTopNutrient, AppThemeColor>) {
    /** How many nutrients have a colour of their own. */
    val count: Int get() = chosen.size

    /** The nutrient's own colour, null for the Theme Color. */
    operator fun get(nutrient: HomeTopNutrient): AppThemeColor? = chosen[nutrient]

    /** The colour and gradient to draw the nutrient in. */
    fun of(nutrient: HomeTopNutrient, theme: AppThemeColor): AppThemeColor = chosen[nutrient] ?: theme

    /** A null [color] follows the Theme Color again. */
    fun with(nutrient: HomeTopNutrient, color: AppThemeColor?): NutrientColors =
        NutrientColors(if (color == null) chosen - nutrient else chosen + (nutrient to color))

    fun toStorage(): String = chosen.entries.joinToString(",") { (nutrient, color) -> "${nutrient.storageKey}:${color.key}" }

    companion object {
        val None = NutrientColors(emptyMap())

        /** Leaves out nutrients and colours this version doesn't know. */
        fun fromStorage(raw: String?): NutrientColors {
            if (raw.isNullOrBlank()) return None
            return NutrientColors(
                raw.split(",").mapNotNull { pair ->
                    val nutrient = HomeTopNutrient.fromStorageKey(pair.substringBefore(':').trim())
                    val key = pair.substringAfter(':', missingDelimiterValue = "").trim()
                    val color = AppThemeColor.entries.firstOrNull { it.key == key }
                    if (nutrient != null && color != null) nutrient to color else null
                }.toMap()
            )
        }
    }
}

/** Read from the settings once, at the Compose root in MainActivity, so rows only look it up. */
val LocalNutrientColors = staticCompositionLocalOf { NutrientColors.None }

/** The colour of this nutrient's bars, icons and accents. Calories and water have their own. */
@Composable
fun nutrientColor(nutrient: HomeTopNutrient): Color =
    LocalNutrientColors.current.of(nutrient, AppColors.ThemeColor).start

/** Mono- and polyunsaturated fat can't be chosen, so they keep the Theme Color. */
@Composable
fun nutrientColor(nutrient: FoodNutrient): Color =
    HomeTopNutrient.of(nutrient)?.let { nutrientColor(it) } ?: AppColors.Calorie
