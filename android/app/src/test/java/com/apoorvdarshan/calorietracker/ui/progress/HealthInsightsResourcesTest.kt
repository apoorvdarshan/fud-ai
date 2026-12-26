package com.apoorvdarshan.calorietracker.ui.progress

import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The health insights table in every language: same keys, same placeholders, and the wording rules. */
class HealthInsightsResourcesTest {
    private val folders = listOf(
        "values-ar", "values-az", "values-cs", "values-de", "values-es", "values-fr", "values-hi", "values-in",
        "values-it", "values-ja", "values-ko", "values-nl", "values-pl", "values-pt-rBR", "values-ro",
        "values-ru", "values-tr", "values-uk", "values-zh-rCN"
    )
    private val res = RepoFiles.find("src/main/res")

    private fun table(folder: String): Map<String, String> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "$folder/health_insights.xml")).documentElement
        val out = LinkedHashMap<String, String>()
        val children = root.childNodes
        for (i in 0 until children.length) {
            val element = children.item(i) as? Element ?: continue
            when (element.tagName) {
                "string" -> out[element.getAttribute("name")] = element.textContent
                "plurals" -> out[element.getAttribute("name")] = element.getElementsByTagName("item").let { items ->
                    (0 until items.length).joinToString("|") { items.item(it).textContent }
                }
            }
        }
        return out
    }

    private fun placeholders(text: String) = Regex("%\\d\\$[sd]").findAll(text).map { it.value }.toSet()

    @Test
    fun everyLanguageHasEveryStringWithItsPlaceholders() {
        val english = table("values")
        assertTrue(english.keys.all { it.startsWith("health_insights_") })
        for (folder in folders) {
            val translated = table(folder)
            assertEquals("$folder keys", english.keys, translated.keys)
            for ((key, text) in english) {
                val value = translated.getValue(key)
                assertTrue("$folder $key is empty", value.isNotBlank())
                assertEquals("$folder $key placeholders", placeholders(text), placeholders(value))
                if (!key.endsWith("_age_title") && !key.endsWith("settings_age") && text.length > 12) {
                    assertFalse("$folder $key is an English copy", value == text && "Omega" !in text && "BMI" !in text)
                }
            }
        }
    }

    @Test
    fun englishMakesNoHealthClaims() {
        val banned = Regex("\\b(healthy|unhealthy|disease|lifespan|life expectancy|risk|die|death|mortality)\\b", RegexOption.IGNORE_CASE)
        // "Healthy Eating Index" is the name of a scoring standard the sheet cites, not a claim.
        for ((key, text) in table("values")) {
            assertFalse("$key: $text", banned.containsMatchIn(text.replace("Healthy Eating Index", "")))
        }
    }
}