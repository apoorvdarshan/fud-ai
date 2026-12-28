package com.apoorvdarshan.calorietracker.services

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.apoorvdarshan.calorietracker.data.FoodRepository
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.data.ProfileRepository
import com.apoorvdarshan.calorietracker.models.DiaryDay
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WidgetNutrient
import com.apoorvdarshan.calorietracker.models.WidgetSnapshot
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WaterUnit
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import com.apoorvdarshan.calorietracker.ui.theme.NutrientColors
import com.apoorvdarshan.calorietracker.widget.WidgetRefreshScheduler
import com.apoorvdarshan.calorietracker.widget.WidgetUpdateCoordinator
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import java.time.Instant
import java.time.ZoneId

/**
 * Recomputes today's totals whenever food entries or the user profile change,
 * writes the [WidgetSnapshot] into DataStore, and asks Glance to redraw the
 * app widgets. Mirrors the iOS WidgetSnapshotWriter
 * call sites (every FoodStore change + profile-change notification + scene
 * resume).
 */
class WidgetSnapshotWriter(
    private val context: Context,
    private val prefs: PreferencesStore,
    private val foodRepository: FoodRepository,
    private val profileRepository: ProfileRepository
) {
    fun observe() = combine(
        combine(
            foodRepository.loggedEntries,
            profileRepository.profile,
            nutrientChoices()
        ) { entries, profile, choices -> CoreWidgetState(entries, profile, choices) },
        combine(
            prefs.waterTrackingEnabled,
            prefs.waterDailyGoalMl,
            prefs.waterUnit,
            prefs.waterEntries
        ) { enabled, goalMl, unit, entries ->
            WaterWidgetState(enabled, goalMl, unit, entries)
        },
        prefs.energyUnit,
        prefs.dayStartMinutes
    ) { core, water, energyUnit, dayStart -> WidgetInputs(core, water, energyUnit, dayStart) }
        .distinctUntilChanged()
        .onEach { inputs -> publish(inputs.core, inputs.water, inputs.energyUnit, inputs.dayStartMinutes) }
        .map { Unit }

    /** Part of the compared inputs, so a new pick, goal or colour reaches the widgets at once. */
    private fun nutrientChoices() = combine(
        prefs.homeTopNutrients,
        prefs.widgetNutrients,
        prefs.optionalNutrientGoals,
        prefs.appThemeColor,
        prefs.nutrientColors
    ) { home, widget, goals, theme, colors ->
        NutrientChoices(HomeTopNutrient.fromStorage(home), widget, goals, AppThemeColor.fromKey(theme), colors)
    }

    /** For the periodic widget refresh: a new day's planned food has to show without opening the app (#840). */
    suspend fun publishIfFromAnotherDay() {
        if (prefs.widgetSnapshot.first()?.isStale != true) return
        publish(
            CoreWidgetState(foodRepository.loggedEntries.first(), profileRepository.current(), nutrientChoices().first()),
            WaterWidgetState(
                prefs.waterTrackingEnabled.first(), prefs.waterDailyGoalMl.first(),
                prefs.waterUnit.first(), prefs.waterEntries.first()
            ),
            prefs.energyUnit.first(),
            prefs.dayStartMinutes.first()
        )
    }

    private suspend fun publish(
        core: CoreWidgetState,
        water: WaterWidgetState,
        energyUnit: EnergyUnit,
        dayStartMinutes: Int
    ) {
        val (entries, profile, choices) = core
        val zone = ZoneId.systemDefault()
        val today = DiaryDay.today(zone = zone, startMinutes = dayStartMinutes)
        val todaysEntries = entries.filter {
            it.timestamp.atZone(zone).toLocalDate() == today
        }
        if (profile == null) {
            prefs.clearWidgetSnapshot()
        } else {
            val theme = choices.theme
            fun widgetNutrient(nutrient: HomeTopNutrient): WidgetNutrient {
                val color = choices.colors[nutrient]
                return WidgetNutrient(
                    id = nutrient.storageKey,
                    label = context.getString(nutrient.displayNameRes),
                    unit = context.getString(nutrient.unitRes),
                    value = nutrient.current(todaysEntries),
                    goal = nutrient.goal(profile, choices.goals),
                    colorStartHex = color?.start?.rgbHex(),
                    colorEndHex = color?.end?.rgbHex()
                )
            }
            val waterTodayMl = water.entries
                .filter { it.date.atZone(zone).toLocalDate() == today }
                .sumOf { it.milliliters }
            val snapshot = WidgetSnapshot(
                date = Instant.now(),
                dayStart = today.atStartOfDay(zone).toInstant(),
                calories = todaysEntries.sumOf { it.calories },
                calorieGoal = profile.effectiveCalories,
                protein = todaysEntries.sumOf { it.protein },
                proteinGoal = profile.effectiveProtein,
                carbs = todaysEntries.sumOf { it.carbs },
                carbsGoal = profile.effectiveCarbs,
                fat = todaysEntries.sumOf { it.fat },
                fatGoal = profile.effectiveFat,
                homeNutrients = choices.home.map(::widgetNutrient),
                themeStartHex = theme.start.rgbHex(),
                themeEndHex = theme.end.rgbHex(),
                waterTrackingEnabled = water.enabled,
                waterCurrentMl = waterTodayMl,
                waterGoalMl = water.goalMl.coerceAtLeast(1),
                waterUnitRaw = water.unit.storageValue,
                energyUnitRaw = energyUnit.storageValue,
                dayStartMinutes = dayStartMinutes,
                widgetNutrients = choices.widget.map(::widgetNutrient)
            )
            prefs.setWidgetSnapshot(snapshot)
        }
        if (!WidgetUpdateCoordinator.updateAll(context)) {
            WidgetRefreshScheduler.enqueueImmediate(context, "snapshot_update_failed")
        }
    }
}

private fun Color.rgbHex(): Int = toArgb() and 0xFFFFFF

private data class CoreWidgetState(
    val entries: List<FoodEntry>,
    val profile: UserProfile?,
    val choices: NutrientChoices
)

/** Which nutrients the widgets show, their goals and their colours. */
private data class NutrientChoices(
    val home: List<HomeTopNutrient>,
    val widget: List<HomeTopNutrient>,
    val goals: OptionalNutrientGoals,
    val theme: AppThemeColor,
    val colors: NutrientColors
)

private data class WaterWidgetState(
    val enabled: Boolean,
    val goalMl: Int,
    val unit: WaterUnit,
    val entries: List<WaterEntry>
)

private data class WidgetInputs(
    val core: CoreWidgetState,
    val water: WaterWidgetState,
    val energyUnit: EnergyUnit,
    val dayStartMinutes: Int
)
