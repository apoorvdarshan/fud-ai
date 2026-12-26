package com.apoorvdarshan.calorietracker.ui.scale

import com.apoorvdarshan.calorietracker.services.scale.ScaleFamily
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The Bluetooth scale's words in every language, and what the app declares to use Bluetooth. */
class BluetoothScaleResourcesTest {
    private val languageFolders = listOf(
        "values-ar", "values-az", "values-cs", "values-de", "values-es", "values-fr", "values-hi", "values-in",
        "values-it", "values-ja", "values-ko", "values-nl", "values-pl", "values-pt-rBR", "values-ro",
        "values-ru", "values-tr", "values-uk", "values-zh-rCN"
    )
    private val res = RepoFiles.find("src/main/res")

    private fun strings(folder: String, file: String = "bluetooth_scale.xml"): Map<String, String> {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(res, "$folder/$file")).documentElement
        val result = LinkedHashMap<String, String>()
        val children = root.childNodes
        for (index in 0 until children.length) {
            val element = children.item(index) as? Element ?: continue
            if (element.tagName == "string") result[element.getAttribute("name")] = element.textContent
        }
        return result
    }

    private fun placeholders(text: String): List<String> = Regex("%\\d\\$[sd]").findAll(text).map { it.value }.toList()

    // -- Text --------------------------------------------------------------------------

    @Test
    fun everyLanguageTranslatesEveryStringWithTheSamePlaceholders() {
        val english = strings("values")
        assertEquals(35, english.size)
        assertTrue(english.keys.all { it.startsWith("bluetooth_scale_") })
        for (folder in languageFolders) {
            val translated = strings(folder)
            assertEquals("$folder strings", english.keys, translated.keys)
            for ((key, text) in english) {
                val value = translated.getValue(key)
                assertTrue("$folder $key is empty", value.isNotBlank())
                assertEquals("$folder $key placeholders", placeholders(text), placeholders(value))
                assertFalse("$folder $key has a stray percent sign", '%' in value.replace("%1\$s", "").replace("%2\$s", ""))
            }
            // The brand name is never translated.
            for (key in listOf("bluetooth_scale_summary", "bluetooth_scale_enable_footer", "bluetooth_scale_problem_unauthorized")) {
                assertTrue("$folder $key keeps Fud AI", "Fud AI" in translated.getValue(key))
            }
        }
        assertEquals(listOf("%1\$s"), placeholders(english.getValue("bluetooth_scale_logged")))
        assertEquals(listOf("%1\$s"), placeholders(english.getValue("bluetooth_scale_question")))
        assertEquals(listOf("%1\$s"), placeholders(english.getValue("bluetooth_scale_intro_path")))
        assertEquals(listOf("%1\$s", "%2\$s"), placeholders(english.getValue("bluetooth_scale_logged_with_body_fat")))
    }

    @Test
    fun noUnescapedApostrophesOrQuotes() {
        for (folder in listOf("values") + languageFolders) {
            val raw = File(res, "$folder/bluetooth_scale.xml").readText()
            for (match in Regex(">([^<]*)</string>").findAll(raw)) {
                val value = match.groupValues[1]
                // An unescaped apostrophe or quote breaks or silently changes Android strings.
                assertFalse("$folder: $value", Regex("(?<!\\\\)['\"]").containsMatchIn(value))
                // So does a string that starts like a reference to another resource.
                assertFalse("$folder: $value", value.startsWith("@") || value.startsWith("?"))
            }
        }
    }

    @Test
    fun theWordsBorrowedFromOtherScreensExistInEveryLanguage() {
        // Done, Log, Settings, Health & Data, Not now, Undo, Off, Open Settings.
        val borrowed = mapOf(
            "strings.xml" to listOf("action_done", "action_log", "nav_settings", "settings_section_health", "post_update_product_hunt_not_now"),
            "voice_assistant.xml" to listOf("voice_card_undo", "voice_off", "voice_action_open_settings"),
        )
        for (folder in listOf("values") + languageFolders) {
            for ((file, names) in borrowed) {
                val found = strings(folder, file)
                for (name in names) assertTrue("$folder/$file $name", found[name].orEmpty().isNotBlank())
            }
        }
    }

    @Test
    fun weightsAreShownInTheUsersUnit() {
        assertEquals("72.35 kg", BluetoothScaleText.weight(72.35, metric = true))
        assertEquals("one decimal where the scale gave no second", "72.4 kg", BluetoothScaleText.weight(72.4, metric = true))
        assertEquals("72.0 kg", BluetoothScaleText.weight(72.0, metric = true))
        assertEquals("69.2 kg", BluetoothScaleText.weight(69.2, metric = true))
        assertEquals("159.5 lbs", BluetoothScaleText.weight(72.35, metric = false))
        val names = BluetoothScaleText.supportedNames("Standard Bluetooth scale")
        assertEquals("each brand listed once", names.size, names.toSet().size)
        assertTrue("Fitdays / iComon" in names)
        assertTrue("Standard Bluetooth scale" in names)
        assertEquals(ScaleFamily.entries.mapNotNull { it.brand }.toSet().size + 1, names.size)
    }

    // -- What the app declares -----------------------------------------------------------

    private val android = "http://schemas.android.com/apk/res/android"

    private fun manifestElements(tag: String): Map<String, Element> {
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val root = factory.newDocumentBuilder().parse(RepoFiles.find("src/main/AndroidManifest.xml")).documentElement
        val result = LinkedHashMap<String, Element>()
        val children = root.childNodes
        for (index in 0 until children.length) {
            val element = children.item(index) as? Element ?: continue
            if (element.tagName == tag) result[element.getAttributeNS(android, "name")] = element
        }
        return result
    }

    @Test
    fun bluetoothIsDeclaredAsNeverUsedForLocation() {
        val permissions = manifestElements("uses-permission")
        val scan = permissions.getValue("android.permission.BLUETOOTH_SCAN")
        assertEquals("neverForLocation", scan.getAttributeNS(android, "usesPermissionFlags"))
        assertEquals("", scan.getAttributeNS(android, "maxSdkVersion"))
        assertTrue("android.permission.BLUETOOTH_CONNECT" in permissions)
        // Nothing the feature does not need.
        assertFalse("android.permission.BLUETOOTH_ADVERTISE" in permissions)
        assertFalse("android.permission.ACCESS_BACKGROUND_LOCATION" in permissions)
    }

    @Test
    fun locationIsOnlyHeldWhereOlderAndroidTiesBluetoothSearchesToIt() {
        val permissions = manifestElements("uses-permission")
        for (name in listOf(
            "android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION",
            "android.permission.BLUETOOTH", "android.permission.BLUETOOTH_ADMIN",
        )) {
            assertEquals("$name ends with Android 11", "30", permissions.getValue(name).getAttributeNS(android, "maxSdkVersion"))
        }
    }

    @Test
    fun phonesWithoutBluetoothOrLocationCanStillInstallTheApp() {
        val features = manifestElements("uses-feature")
        for (name in listOf(
            "android.hardware.bluetooth", "android.hardware.bluetooth_le",
            "android.hardware.location", "android.hardware.location.gps", "android.hardware.location.network",
        )) {
            assertEquals("$name is optional", "false", features.getValue(name).getAttributeNS(android, "required"))
        }
    }
}
