package com.apoorvdarshan.calorietracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver

private fun lightColors(themeColor: AppThemeColor) = lightColorScheme(
    primary = themeColor.start,
    onPrimary = AppColors.OnDark,
    secondary = themeColor.start,
    onSecondary = AppColors.OnDark,
    tertiary = themeColor.start,
    onTertiary = AppColors.OnDark,
    background = AppColors.AppBackgroundLight,
    onBackground = AppColors.OnLight,
    surface = AppColors.AppCardLight,
    onSurface = AppColors.OnLight,
    surfaceVariant = AppColors.AppCardLight,
    onSurfaceVariant = AppColors.MutedLight,
    outline = AppColors.DividerLight,
    outlineVariant = AppColors.DividerLight,
    // Closer to iPhone's red than Material's brick red, and still easy to read as text.
    error = Color(0xFFD92D20)
).withoutPurple()

private fun darkColors(themeColor: AppThemeColor, gray: Boolean) = darkColorScheme(
    primary = themeColor.start,
    onPrimary = AppColors.OnDark,
    secondary = themeColor.start,
    onSecondary = AppColors.OnDark,
    tertiary = themeColor.start,
    onTertiary = AppColors.OnDark,
    background = if (gray) Color(0xFF202124) else AppColors.AppBackgroundDark,
    onBackground = AppColors.OnDark,
    surface = if (gray) Color(0xFF303136) else AppColors.AppCardDark,
    onSurface = AppColors.OnDark,
    surfaceVariant = if (gray) Color(0xFF303136) else AppColors.AppCardDark,
    onSurfaceVariant = AppColors.MutedDark,
    outline = if (gray) Color(0xFF777980) else AppColors.DividerDark,
    outlineVariant = if (gray) Color(0xFF45464C) else AppColors.DividerDark,
    // Material's dark error colour is a pale pink; deleting should look red, as on iPhone.
    error = Color(0xFFFF453A),
    onError = AppColors.OnDark,
    errorContainer = Color(0xFF4A1E1C),
    onErrorContainer = AppColors.OnDark
).withoutPurple()

/** Material's own calendars, clocks, fields and progress bars are lavender unless these colours are set too. */
private fun ColorScheme.withoutPurple(): ColorScheme {
    val field = onSurface.copy(alpha = 0.06f).compositeOver(surface)
    val soft = primary.copy(alpha = 0.16f).compositeOver(surface)
    return copy(
        primaryContainer = soft,
        onPrimaryContainer = onSurface,
        secondaryContainer = soft,
        onSecondaryContainer = onSurface,
        tertiaryContainer = soft,
        onTertiaryContainer = onSurface,
        surfaceBright = surface,
        surfaceDim = background,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = field
    )
}

@Composable
fun FudAITheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeColor: AppThemeColor = AppThemeColor.FUD_PINK,
    grayDarkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    AppColors.setThemeColor(themeColor)
    val colorScheme = if (darkTheme) darkColors(themeColor, grayDarkTheme) else lightColors(themeColor)
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
