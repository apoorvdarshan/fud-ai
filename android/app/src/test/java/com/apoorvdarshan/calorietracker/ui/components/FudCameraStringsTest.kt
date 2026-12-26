package com.apoorvdarshan.calorietracker.ui.components

import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The food camera's Photo / Barcode words in every language the app ships. */
class FudCameraStringsTest {
    private val res = RepoFiles.find("src/main/res")
    private val languageFolders = listOf(
        "values-ar", "values-az", "values-cs", "values-de", "values-es", "values-fr", "values-hi", "values-in",
        "values-it", "values-ja", "values-ko", "values-nl", "values-pl", "values-pt-rBR", "values-ro",
        "values-ru", "values-tr", "values-uk", "values-zh-rCN"
    )

    private fun strings(folder: String): Map<String, String> = buildMap {
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(res, "$folder/fud_camera.xml")).documentElement
        val children = root.getElementsByTagName("string")
        for (i in 0 until children.length) {
            val element = children.item(i) as Element
            put(element.getAttribute("name"), element.textContent)
        }
    }

    @Test
    fun englishMatchesTheWordingSharedWithIos() {
        val english = strings("values")
        assertEquals("Photo", english["fud_camera_mode_photo"])
        assertEquals("Barcode", english["fud_camera_mode_barcode"])
        assertEquals("Auto-detect barcodes", english["settings_auto_detect_barcodes"])
        assertEquals("Point the camera at a barcode", english["fud_camera_barcode_hint"])
        assertEquals("New in the camera", english["fud_camera_tip_title"])
        assertEquals("Switch to Barcode to scan a product.", english["fud_camera_tip_switch"])
        assertEquals(
            "Turn on Auto-detect barcodes in Settings to scan without switching.",
            english["fud_camera_tip_auto_detect"]
        )
        assertEquals("Got it", english["fud_camera_tip_dismiss"])
    }

    @Test
    fun everyLanguageHasEveryStringTranslated() {
        val english = strings("values")
        assertEquals(12, english.size)
        for (folder in languageFolders) {
            val translated = strings(folder)
            assertEquals(folder, english.keys, translated.keys)
            translated.forEach { (key, value) -> assertTrue("$folder $key", value.isNotBlank()) }
            assertNotEquals("$folder tip is English", english["fud_camera_tip_switch"], translated["fud_camera_tip_switch"])
        }
    }
}
