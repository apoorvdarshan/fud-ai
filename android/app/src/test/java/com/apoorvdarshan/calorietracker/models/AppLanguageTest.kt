package com.apoorvdarshan.calorietracker.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AppLanguageTest {
    @Test
    fun supportedTagsMatchShippedLocales() {
        assertEquals(
            listOf(
                "en", "ar", "az", "cs", "de", "es", "fr", "hi", "id", "it",
                "ja", "ko", "nl", "pl", "pt-BR", "ro", "ru", "tr", "uk", "zh-CN"
            ),
            AppLanguage.supportedTags
        )
    }

    @Test
    fun displayNameUsesNativeLocale() {
        assertEquals("Deutsch", AppLanguage.displayName("de"))
        assertEquals("日本語", AppLanguage.displayName("ja"))
        assertTrue(AppLanguage.displayName("pt-BR").contains("Portugu", ignoreCase = true))
    }

    @Test
    fun matchSupportedAcceptsExactAndLanguageOnlyTags() {
        assertNull(AppLanguage.matchSupported(null))
        assertNull(AppLanguage.matchSupported(""))
        assertEquals("de", AppLanguage.matchSupported("de"))
        assertEquals("pt-BR", AppLanguage.matchSupported("pt-BR"))
        assertEquals("zh-CN", AppLanguage.matchSupported("zh-CN"))
        assertEquals("en", AppLanguage.matchSupported("en-US"))
        assertEquals("tr", AppLanguage.matchSupported("tr-TR"))
    }

    @Test
    fun indonesianIsFoundUnderItsOldAndNewCode() {
        for (tag in listOf("id", "id-ID", "in", "in-ID")) assertEquals(tag, "id", AppLanguage.matchSupported(tag))
        assertEquals("id", AppLanguage.shownTag(null, listOf("id-ID")))
        assertEquals("id", Locale.forLanguageTag("id-ID").isoLanguage)
        assertEquals("de", Locale.GERMANY.isoLanguage)
        // Before Android 15, Locale gives the old code. The test JVM only does so when asked at startup.
        assertEquals("id", Locale("in", "ID").isoLanguage)
    }
}
