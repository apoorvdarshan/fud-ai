package com.apoorvdarshan.calorietracker.widget

import com.apoorvdarshan.calorietracker.models.WidgetNutrient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NutrientsWidgetLayoutTest {
    /** Letters half as wide as the text is high, at [scale] times the normal text size. */
    private class Letters(private val scale: Float = 1f) : WidgetText {
        override fun width(text: String, sp: Int, bold: Boolean) = text.length * sp * 0.55f * scale
        override fun height(text: String, sp: Int, bold: Boolean) = sp * 1.33f * scale
    }

    private fun lines(vararg names: String) = names.mapIndexed { index, name ->
        NutrientLine(WidgetNutrient("$index", name, "g", 1.0, 2.0), name, "120", " / 250g")
    }

    private val short = lines("Protein", "Carbs", "Fat", "Fiber", "Sugar", "Sat Fat", "Sodium", "Cholest")

    private fun plan(width: Int, height: Int, lines: List<NutrientLine> = short, text: WidgetText = Letters()) =
        NutrientsWidgetLayout.plan(width - 28f, height - 28f, lines, "Nutrients", text)

    @Test
    fun wideShowsAllEightInTwoColumnsAndTallInOneWithATitle() {
        val wide = plan(width = 340, height = 180)
        assertEquals(2 to 8, wide.columns to wide.count)
        assertFalse(wide.showsTitle)

        val tall = plan(width = 340, height = 380)
        assertEquals(1 to 8, tall.columns to tall.count)
        assertTrue(tall.showsTitle)

        val narrow = plan(width = 160, height = 180)
        assertEquals(1, narrow.columns)
        assertTrue(narrow.count in 3..7)
    }

    @Test
    fun noTextIsWiderThanItsSpaceInAnySize() {
        val long = lines("Kohlenhydrate", "Насыщенные жиры", "Pantothensäure", "Fett", "Мононенасыщенные", "Zink", "Eisen", "Jod")
        for (scale in listOf(1f, 1.3f)) for (width in 140..420 step 20) for (height in 110..420 step 20) {
            val text = Letters(scale)
            val plan = plan(width, height, long, text)
            if (plan.textSp == 11 && plan.count == 1 && plan.stacked) continue // The last resort.
            for (line in long.take(plan.count)) {
                val name = text.width(line.name, plan.nameSp(line), true)
                val amount = text.width(line.amount, plan.textSp, true) + text.width(line.rest, plan.restSp, false)
                val used = if (plan.stacked) maxOf(name, amount) else name + amount
                assertTrue("$width×$height: ${line.name}", used <= plan.cellWidthDp)
            }
        }
    }
}
