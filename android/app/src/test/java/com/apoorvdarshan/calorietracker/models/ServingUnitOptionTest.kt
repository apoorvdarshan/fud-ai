package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Serving units of the food sheets (#843). The iPhone's ServingUnitEditorTests check the same cases. */
class ServingUnitOptionTest {
    private val container = ServingUnitOption("container", 170.0, 1.0)

    @Test
    fun defaultToGramsIsOnlyForNewFoods() {
        fun opens(selected: String?, prefersGrams: Boolean, isNewFood: Boolean) =
            ServingUnitOption.openingUnitId(selected, listOf(container), prefersGrams, isNewFood)

        assertEquals("container", opens("container", prefersGrams = false, isNewFood = true))
        assertEquals("g", opens("container", prefersGrams = true, isNewFood = true))
        assertEquals("container", opens("container", prefersGrams = true, isNewFood = false))
        assertEquals("g", opens("g", prefersGrams = false, isNewFood = false))
        // Without a chosen unit the setting still decides.
        assertEquals("g", opens(null, prefersGrams = true, isNewFood = false))
        assertEquals("container", opens(null, prefersGrams = false, isNewFood = false))
    }

    @Test
    fun aTypedUnitNeedsANameAndAWeight() {
        val yogurt = ServingUnitOption.customUnit("  yogurt ", 150.0)
        assertEquals(ServingUnitOption("yogurt", 150.0, custom = true), yogurt)
        for (name in listOf("", "  ", "g", "Grams")) assertNull(name, ServingUnitOption.customUnit(name, 150.0))
        for (grams in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull("$grams", ServingUnitOption.customUnit("yogurt", grams))
        }
        assertEquals(24, ServingUnitOption.customUnit("a".repeat(60), 1.0)?.unit?.length)
    }

    @Test
    fun aTypedUnitIsKeptWhenTheFoodOpensAgain() {
        val four = listOf("cup", "slice", "bowl", "container").map { ServingUnitOption(it, 100.0) }
        val yogurt = ServingUnitOption("yogurt", 150.0, custom = true)
        val options = ServingUnitOption.adding(yogurt, four)
        assertEquals(listOf("yogurt", "cup", "slice", "bowl", "container"), options.map { it.unit })
        val reopened = ServingUnitOption.normalizedOptions(options, totalGrams = 300.0)
        assertEquals(listOf("yogurt", "cup", "slice", "bowl"), reopened.map { it.unit })
        assertEquals(yogurt.copy(quantity = 2.0), reopened.first())

        // The same name replaces the unit instead of listing it twice.
        val heavier = ServingUnitOption("Container", 180.0, custom = true)
        assertEquals(listOf(heavier), ServingUnitOption.adding(heavier, listOf(container)))
    }

    @Test
    fun changingTheUnitKeepsTheExactWeight() {
        val yogurt = ServingUnitOption("yogurt", 150.0, custom = true)
        assertEquals("0.67", ServingUnitOption.formatQuantity(100.0 / 150.0))
        assertEquals(100.0, ServingUnitOption.gramsFor("0.67", yogurt, current = 100.0)!!, 0.0)
        assertEquals(300.0, ServingUnitOption.gramsFor("2", yogurt, current = 100.0)!!, 0.0)
        assertEquals(225.0, ServingUnitOption.gramsFor("1+0.5", yogurt, current = 100.0)!!, 0.0)
        for (text in listOf("", "0", "abc")) assertNull(text, ServingUnitOption.gramsFor(text, yogurt, current = 100.0))
    }

    @Test
    fun pluralsAreEnglishAndTypedUnitsStayAsTypedElsewhere() {
        fun two(unit: String, custom: Boolean? = null, english: Boolean = true) =
            ServingUnitOption(unit, 100.0, custom = custom).displayUnit(2.0, appIsEnglish = english)

        val plurals = mapOf(
            "yogurt" to "yogurts", "piece" to "pieces", "box" to "boxes", "glass" to "glasses", "pouch" to "pouches",
            "dish" to "dishes", "berry" to "berries", "tray" to "trays", "chips" to "chips", "ml" to "ml", "fl oz" to "fl oz"
        )
        for ((unit, plural) in plurals) assertEquals(plural, two(unit, custom = true))
        assertEquals("Becher", two("Becher", custom = true, english = false))
        assertEquals("slices", two("slice", english = false))
        assertEquals("yogurt", ServingUnitOption("yogurt", 150.0).displayUnit(1.0))
    }

    @Test
    fun unitsSavedBeforeStillLoad() {
        val json = Json { ignoreUnknownKeys = true }
        assertEquals(container, json.decodeFromString<ServingUnitOption>("""{"unit":"container","gramsPerUnit":170.0,"quantity":1.0}"""))
        val yogurt = ServingUnitOption("yogurt", 150.0, custom = true)
        assertEquals(yogurt, json.decodeFromString<ServingUnitOption>(json.encodeToString(yogurt)))
    }
}
