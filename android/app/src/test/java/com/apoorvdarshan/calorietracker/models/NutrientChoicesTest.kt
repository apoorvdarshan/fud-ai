package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import com.apoorvdarshan.calorietracker.ui.theme.NutrientColors
import java.time.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** The Nutrients widget's picks and the colours of single nutrients, as both apps save them. */
class NutrientChoicesTest {
    @Test
    fun widgetPicksKeepTheirOrderAndStopAtEight() {
        assertEquals(
            listOf(HomeTopNutrient.SODIUM, HomeTopNutrient.PROTEIN),
            HomeTopNutrient.widgetFromStorage("sodium, unknown,protein,sodium")
        )
        val nine = HomeTopNutrient.entries.take(9)
        assertEquals(nine.take(8), HomeTopNutrient.widgetFromStorage(HomeTopNutrient.widgetToStorage(nine)))
        for (nothing in listOf(null, "", "unknown")) {
            assertEquals(
                "protein,carbs,fat,fiber,sugar,saturatedFat,sodium,cholesterol",
                HomeTopNutrient.widgetToStorage(HomeTopNutrient.widgetFromStorage(nothing))
            )
        }
    }

    @Test
    fun homeCardsStillStopAtFour() =
        assertEquals(4, HomeTopNutrient.fromStorage("protein,carbs,fat,fiber,sugar,sodium").size)

    @Test
    fun nutrientColorsLeaveOutWhatIsUnknown() {
        val colors = NutrientColors.fromStorage("protein:mint,carbs:plaid,water:blue,fat,:red,,iron: blue")
        assertEquals(2, colors.count)
        assertEquals(AppThemeColor.MINT, colors[HomeTopNutrient.PROTEIN])
        assertEquals("protein:mint,iron:blue", colors.toStorage())
        for (nothing in listOf(null, "", " ")) assertEquals(NutrientColors.None, NutrientColors.fromStorage(nothing))
    }

    @Test
    fun aNutrientWithoutItsOwnColourHasTheThemeColour() {
        val colors = NutrientColors.None.with(HomeTopNutrient.PROTEIN, AppThemeColor.LIME)
        assertEquals(AppThemeColor.LIME, colors.of(HomeTopNutrient.PROTEIN, AppThemeColor.BLUE))
        assertEquals(AppThemeColor.BLUE, colors.of(HomeTopNutrient.FAT, AppThemeColor.BLUE))
        val reset = colors.with(HomeTopNutrient.PROTEIN, null)
        assertEquals(AppThemeColor.BLUE, reset.of(HomeTopNutrient.PROTEIN, AppThemeColor.BLUE))
        assertEquals("", reset.toStorage())
    }

    @Test
    fun aSnapshotFromBeforeTheWidgetStillDecodes() {
        val old = """{"date":1797400800000,"dayStart":1797359400000,"calories":1200,
            "calorieGoal":2000,"protein":80.0,"proteinGoal":150,"carbs":100.0,"carbsGoal":220,"fat":40.0,"fatGoal":70,
            "homeNutrients":[{"id":"iron","label":"Iron","unit":"mg","value":4.0,"goal":18.0}],"themeStartHex":690687}"""
        val snapshot = Json.decodeFromString<WidgetSnapshot>(old)
        assertNull(snapshot.widgetNutrients)
        assertNull(snapshot.primaryHomeNutrient.colorStartHex)
        assertEquals(HomeTopNutrient.DefaultWidgetSelection.map { it.storageKey }, snapshot.listedNutrients.map { it.id })
        assertEquals(2_300.0, snapshot.listedNutrients.first { it.id == "sodium" }.goal, 0.0)
    }

    @Test
    fun aNewDayKeepsTheListAndItsColoursAtZero() {
        val iron = WidgetNutrient("iron", "Iron", "mg", 4.0, 18.0, colorStartHex = 1, colorEndHex = 2)
        val stale = WidgetSnapshot.empty().copy(dayStart = Instant.EPOCH, widgetNutrients = listOf(iron))
        assertEquals(listOf(iron.copy(value = 0.0)), stale.emptyForToday().listedNutrients)
        assertFalse(stale.emptyForToday().isStale)
    }

    @Test
    fun bothSettingsAreInTheBackup() {
        for (key in listOf("widgetNutrients", "nutrientColors")) assertFalse(key in CloudBackupPolicy.excludedKeys)
    }
}
