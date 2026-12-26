package com.apoorvdarshan.calorietracker.ui.settings

import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The repeating water reminder's words (#815) in every language. */
class WaterReminderStringsTest {
    private val res = RepoFiles.find("src/main/res")
    private val languageFolders = listOf(
        "values-ar", "values-az", "values-cs", "values-de", "values-es", "values-fr", "values-hi", "values-in",
        "values-it", "values-ja", "values-ko", "values-nl", "values-pl", "values-pt-rBR", "values-ro",
        "values-ru", "values-tr", "values-uk", "values-zh-rCN"
    )

    private fun root(folder: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "$folder/water_reminders.xml")).documentElement

    private fun strings(folder: String): Map<String, String> = buildMap {
        val children = root(folder).getElementsByTagName("string")
        for (i in 0 until children.length) {
            val element = children.item(i) as Element
            put(element.getAttribute("name"), element.textContent)
        }
    }

    private fun plural(folder: String): Map<String, String> = buildMap {
        val items = root(folder).getElementsByTagName("item")
        for (i in 0 until items.length) {
            val item = items.item(i) as Element
            put(item.getAttribute("quantity"), item.textContent)
        }
    }

    private fun placeholders(text: String) = Regex("%\\d\\$[sd]").findAll(text).map { it.value }.toSet()

    @Test
    fun everyLanguageHasEveryStringTranslatedWithTheSamePlaceholders() {
        val english = strings("values")
        assertEquals(9, english.size)
        assertTrue(english.keys.all { it.startsWith("water_reminders_") })
        for (folder in languageFolders) {
            val translated = strings(folder)
            assertEquals(folder, english.keys, translated.keys)
            for ((key, text) in english) {
                val value = translated.getValue(key)
                assertTrue("$folder $key", value.isNotBlank())
                assertEquals("$folder $key", placeholders(text), placeholders(value))
            }
            // Real translations: the menu choices are not left in English.
            assertFalse("$folder repeat is English", translated.getValue("water_reminders_every_hour") == "Every hour")
        }
    }

    @Test
    fun theSummaryHasTheRightPluralFormsInEveryLanguage() {
        val expected = mapOf(
            "values" to setOf("one", "other"),
            "values-ar" to setOf("zero", "one", "two", "few", "many", "other"),
            "values-cs" to setOf("one", "few", "many", "other"),
            "values-pl" to setOf("one", "few", "many", "other"),
            "values-ru" to setOf("one", "few", "many", "other"),
            "values-uk" to setOf("one", "few", "many", "other"),
            "values-ro" to setOf("one", "few", "other"),
            "values-es" to setOf("one", "many", "other"),
            "values-fr" to setOf("one", "many", "other"),
            "values-it" to setOf("one", "many", "other"),
            "values-pt-rBR" to setOf("one", "many", "other"),
            "values-in" to setOf("other"),
            "values-ja" to setOf("other"),
            "values-ko" to setOf("other"),
            "values-zh-rCN" to setOf("other"),
        )
        for (folder in listOf("values") + languageFolders) {
            val forms = plural(folder)
            assertEquals(folder, expected[folder] ?: setOf("one", "other"), forms.keys)
            for ((quantity, text) in forms) {
                assertEquals("$folder $quantity", setOf("%1\$d", "%2\$s", "%3\$s"), placeholders(text))
            }
        }
    }

    @Test
    fun noUnescapedApostrophesOrQuotes() {
        for (folder in listOf("values") + languageFolders) {
            val raw = File(res, "$folder/water_reminders.xml").readText()
            for (match in Regex(">([^<]*)</(string|item)>").findAll(raw)) {
                assertFalse("$folder: ${match.groupValues[1]}", Regex("(?<!\\\\)['\"]").containsMatchIn(match.groupValues[1]))
            }
        }
    }

    @Test
    fun eachRepeatChoiceHasItsOwnName() {
        assertEquals(R.string.water_reminders_once_a_day, waterReminderRepeatLabel(0))
        assertEquals(R.string.water_reminders_every_hour, waterReminderRepeatLabel(1))
        assertEquals(R.string.water_reminders_every_2_hours, waterReminderRepeatLabel(2))
        assertEquals(R.string.water_reminders_every_3_hours, waterReminderRepeatLabel(3))
        assertEquals(R.string.water_reminders_every_4_hours, waterReminderRepeatLabel(4))
        assertEquals(R.string.water_reminders_once_a_day, waterReminderRepeatLabel(9))
    }
}