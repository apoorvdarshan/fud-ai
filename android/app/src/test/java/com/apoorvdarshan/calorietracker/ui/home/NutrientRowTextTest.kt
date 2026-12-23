package com.apoorvdarshan.calorietracker.ui.home

import com.apoorvdarshan.calorietracker.models.NutrientAmount
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class NutrientRowTextTest {
    private val before = Locale.getDefault()

    @Before
    fun useEnglish() = Locale.setDefault(Locale.US)

    @After
    fun restoreLanguage() = Locale.setDefault(before)

    @Test
    fun wholeAmountsHaveNoDecimals() {
        val amounts = listOf(2.0, 21.0, 0.0, 164.0, 2.5, 0.08, 1055.0)
        assertEquals(listOf("2", "21", "0", "164", "2.5", "0.08", "1,055"), amounts.map { rowText(it, unlocked = false) })
        // A field has no thousands separator: typed back, "1,055" would be read as 1.055.
        assertEquals(listOf("2", "21", "0", "164", "2.5", "0.08", "1055"), amounts.map { rowText(it, unlocked = true) })
    }

    @Test
    fun aFieldReadsBackWhatItShows() {
        listOf(Locale.US, Locale.GERMANY, Locale.forLanguageTag("ar-EG")).forEach { locale ->
            Locale.setDefault(locale)
            listOf(0.0, 2.0, 2.5, 0.125, 1055.0).forEach {
                assertEquals(locale.toString(), it, NutrientAmount.parse(rowText(it, unlocked = true))!!, 0.0)
            }
        }
    }

    @Test
    fun unknownIsADashAndAnEmptyField() {
        assertEquals("—", rowText(null, unlocked = false))
        assertEquals("", rowText(null, unlocked = true))
    }
}
