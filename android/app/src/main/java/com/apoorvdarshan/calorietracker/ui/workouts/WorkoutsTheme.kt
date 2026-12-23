package com.apoorvdarshan.calorietracker.ui.workouts

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/**
 * Workouts theme bridge — the exercise library is ported from Delts
 * (github.com/apoorvdarshan/delts), whose screens read a small resolved palette
 * (`LocalDeltsColors.current`). This file re-implements that exact field surface
 * on top of Fud AI's theme (AppColors + the user-selectable accent), so the ported
 * screens render with Fud AI's default look while keeping their code unchanged.
 */
data class WorkoutsColors(
    val background: Color,
    /** Behind an exercise picture. The figures wear black, so dark mode needs a lighter grey. */
    val visual: Color,
    val charcoal: Color,
    val card: Color,
    val panel: Color,
    val hairline: Color,
    val accent: Color,
    val secondaryAccent: Color,
    val onAccent: Color,
    val mutedText: Color,
    val isDark: Boolean
)

@Composable
fun workoutsColors(): WorkoutsColors {
    // Same dark-detection trick as FudAIBottomNavBar: the resolved background
    // luminance tracks the user's appearance override, not just the system.
    // Read the selected scheme so Dark gray is not painted back over with the
    // fixed near-black palette. Non-gray dark still resolves to those colors.
    val scheme = MaterialTheme.colorScheme
    val bg = scheme.background
    val isDark = (bg.red + bg.green + bg.blue) / 3f < 0.5f

    return WorkoutsColors(
        background = bg,
        visual = if (isDark) Color(0xFF5C5C5C) else bg,
        charcoal = if (isDark) AppColors.OnDark else AppColors.OnLight,
        card = scheme.surface,
        panel = scheme.surface,
        hairline = scheme.onSurface.copy(alpha = 0.12f),
        accent = AppColors.Calorie,
        secondaryAccent = AppColors.CalorieEnd,
        onAccent = AppColors.OnCalorie,
        mutedText = scheme.onSurfaceVariant,
        isDark = isDark
    )
}

/** For things that share one line: their text stops growing here instead of being cut off. */
@Composable
internal fun OneLineTextSize(content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(density.density, minOf(density.fontScale, 1.3f)),
        content = content
    )
}

/** A Material text field with the app's flat, neutral fill instead of an outline or a line below. */
@Composable
internal fun workoutFieldColors(): TextFieldColors {
    val fill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    return TextFieldDefaults.colors(
        focusedContainerColor = fill,
        unfocusedContainerColor = fill,
        disabledContainerColor = fill,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        focusedLabelColor = AppColors.Calorie,
        cursorColor = AppColors.Calorie
    )
}

internal val WorkoutFieldShape = RoundedCornerShape(AppLayout.FieldCorner)
