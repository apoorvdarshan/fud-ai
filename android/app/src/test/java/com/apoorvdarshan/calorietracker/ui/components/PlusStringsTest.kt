package com.apoorvdarshan.calorietracker.ui.components

import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The free scans, the Plus introduction and the note about yearly, in English and all 19 app languages. */
class PlusStringsTest {
    private val folders = listOf(
        "values", "values-ar", "values-az", "values-cs", "values-de", "values-es", "values-fr", "values-hi", "values-in",
        "values-it", "values-ja", "values-ko", "values-nl", "values-pl", "values-pt-rBR", "values-ro",
        "values-ru", "values-tr", "values-uk", "values-zh-rCN"
    )
    private val res = RepoFiles.find("src/main/res")
    private val pro = Regex("""\bPro\b""")

    private fun strings(folder: String, file: String): Map<String, String> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "$folder/$file")).documentElement
        val result = LinkedHashMap<String, String>()
        val children = root.childNodes
        for (index in 0 until children.length) {
            val element = children.item(index) as? Element ?: continue
            if (element.tagName == "string") result[element.getAttribute("name")] = element.textContent
        }
        return result
    }

    @Test
    fun everyLanguageHasTheIntroductionAndTheYearlyNote() {
        val names = setOf(
            "plus_intro_title", "plus_intro_body", "plus_intro_try_free", "plus_intro_see_plans",
            "renewal_offer_title", "renewal_offer_body", "renewal_offer_see_yearly"
        )
        for (folder in folders) {
            val translated = strings(folder, "plus_intro.xml")
            assertEquals("$folder strings", names, translated.keys)
            for ((name, value) in translated) {
                assertTrue("$folder $name is empty", value.isNotBlank())
                // Shown as they are, without formatting.
                assertFalse("$folder $name has a percent sign", '%' in value)
            }
            // The product names are never translated, and Pro is not on offer.
            assertTrue("$folder keeps Fud AI", "Fud AI" in translated.getValue("plus_intro_title"))
            for (name in listOf("plus_intro_body", "plus_intro_see_plans", "renewal_offer_title", "renewal_offer_body")) {
                assertTrue("$folder $name keeps Plus", "Plus" in translated.getValue(name))
            }
            assertFalse("$folder offers Pro", translated.values.any { pro.containsMatchIn(it) })
        }
    }

    @Test
    fun everyLanguageCountsTheFreeScans() {
        for (folder in folders) {
            val hosted = strings(folder, "hosted_ai.xml")
            assertTrue("$folder label", hosted.getValue("hosted_free_scans_left_label").isNotBlank())
            // The way out on the paywall, and where the introduction says a hosted scan goes.
            val ownKey = hosted.getValue("hosted_use_own_key")
            assertTrue("$folder $ownKey", ownKey.isNotBlank() && '%' !in ownKey && !pro.containsMatchIn(ownKey))
            assertTrue("$folder keeps Fud AI", "Fud AI" in hosted.getValue("onboarding_ai_hosted_notice_analysis_body"))
            val format = hosted.getValue("hosted_free_scans_left_format")
            assertTrue("$folder $format", "%1\$d" in format && '%' !in format.replace("%1\$d", ""))
            // The texts that used to ask for a subscription first.
            for (name in listOf("hosted_error_subscription_required", "onboarding_ai_hosted_subtitle", "onboarding_ai_hosted_inactive")) {
                val value = hosted.getValue(name)
                assertTrue("$folder $name keeps a product name", "Plus" in value || "Fud AI" in value)
                assertFalse("$folder $name still offers Pro: $value", pro.containsMatchIn(value))
            }
        }
    }

    @Test
    fun onboardingLeadsWithStartFreeInEveryLanguage() {
        for (folder in folders) {
            val onboarding = strings(folder, "strings.xml")
            assertFalse("$folder card", pro.containsMatchIn(onboarding.getValue("onboarding_ai_hosted_card_title")))
            val subtitle = onboarding.getValue("onboarding_ai_hosted_card_subtitle")
            assertTrue("$folder $subtitle", "Plus" in subtitle && '3' in subtitle && !pro.containsMatchIn(subtitle))
            // "Recommended" moved to the Start Free card; the own-key card says "Free".
            val recommended = onboarding.getValue("onboarding_ai_hosted_badge")
            val free = onboarding.getValue("onboarding_ai_byok_badge")
            assertTrue("$folder badges", recommended.isNotBlank() && free.isNotBlank())
            assertNotEquals("$folder badges", recommended, free)
        }
        assertEquals("Start Free", strings("values", "strings.xml").getValue("onboarding_ai_hosted_card_title"))
        assertEquals("Recommended", strings("values", "strings.xml").getValue("onboarding_ai_hosted_badge"))
        assertEquals("Free", strings("values", "strings.xml").getValue("onboarding_ai_byok_badge"))
    }

    @Test
    fun noUnescapedApostrophesOrQuotes() {
        val rewritten = listOf(
            "hosted_free_scans_left_label", "hosted_free_scans_left_format", "hosted_error_subscription_required",
            "hosted_use_own_key",
            "onboarding_ai_hosted_subtitle", "onboarding_ai_hosted_inactive", "onboarding_ai_hosted_card_title",
            "onboarding_ai_hosted_card_subtitle", "onboarding_ai_hosted_badge", "onboarding_ai_byok_badge"
        )
        val added = Regex("""name="(?:${rewritten.joinToString("|")})">([^<]*)</string>""")
        for (folder in folders) {
            val values = Regex(">([^<]*)</string>").findAll(File(res, "$folder/plus_intro.xml").readText()).map { it.groupValues[1] } +
                listOf("hosted_ai.xml", "strings.xml").flatMap { file ->
                    added.findAll(File(res, "$folder/$file").readText()).map { it.groupValues[1] }
                }
            for (value in values) {
                // An unescaped apostrophe or quote breaks or silently changes Android strings.
                assertFalse("$folder: $value", Regex("(?<!\\\\)['\"]").containsMatchIn(value))
                // So does a string that starts like a reference to another resource.
                assertFalse("$folder: $value", value.startsWith("@") || value.startsWith("?"))
            }
        }
    }
}
