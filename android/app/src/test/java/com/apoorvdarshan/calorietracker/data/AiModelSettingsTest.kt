package com.apoorvdarshan.calorietracker.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiBackup
import com.apoorvdarshan.calorietracker.models.ModelChoice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the single backups of older versions become lists, and which setup answers text. */
class AiModelSettingsTest {
    private val photos = AiModelGroup.PHOTOS
    private val text = AiModelGroup.TEXT
    private val groq = AiBackup("GROQ", "qwen/qwen3.8-27b")
    private val deepseek = AiBackup("DEEPSEEK", "deepseek-v4-pro")

    private fun prefs(vararg values: Pair<String, Any>): MutablePreferences = mutablePreferencesOf().apply {
        for ((key, value) in values) when (value) {
            is Boolean -> this[booleanPreferencesKey(key)] = value
            is Int -> this[intPreferencesKey(key)] = value
            else -> this[stringPreferencesKey(key)] = value as String
        }
    }

    private fun photoBackup(vararg more: Pair<String, Any>) = prefs(
        "selectedAIProvider" to "GEMINI", "selectedAIModel" to "gemini-3.5-flash-lite",
        "aiFallbackEnabled" to true, "selectedFallbackAIProvider" to "GROQ",
        "selectedFallbackAIModel" to "qwen/qwen3.8-27b", "fallbackBaseURLMigrationVersion" to 1, *more
    )

    private fun MutablePreferences.move() = apply { AiModelSettings.moveBackupsToLists(this) { true } }
    private fun MutablePreferences.backups(group: AiModelGroup) = AiModelSettings.savedBackups(this, group)
    private fun MutablePreferences.string(key: String) = this[stringPreferencesKey(key)]
    private fun MutablePreferences.models(photos: Int, vararg keys: AIProvider) = AiModelSettings.read(this) { true }
        .requestModels(photos, apiKey = { provider -> "key".takeIf { provider in keys } }, runsHere = { true })
        .map { it.provider to it.model }

    @Test
    fun thePhotoBackupMovesOnceAndTextFollowsIt() {
        val prefs = photoBackup()
        assertEquals("works before anything is saved", listOf(groq), prefs.backups(photos))
        prefs.move()
        assertNotNull(prefs.string("photoAIBackups"))
        assertNull(prefs.string("textAIBackups"))
        assertEquals(listOf(groq), prefs.backups(photos))
        assertTrue(AiModelSettings.textUsesPhotoModels(prefs))
        val both = listOf(AIProvider.GEMINI to "gemini-3.5-flash-lite", AIProvider.GROQ to groq.model)
        assertEquals("text gets the photo backups too", both, prefs.models(0, AIProvider.GEMINI, AIProvider.GROQ))
        assertEquals(both, prefs.models(3, AIProvider.GEMINI, AIProvider.GROQ))
        assertEquals("a photo limit only counts for photos", both.take(1), prefs.models(4, AIProvider.GEMINI, AIProvider.GROQ))
        assertEquals("no key", both.take(1), prefs.models(0, AIProvider.GEMINI))

        // A list the person emptied stays empty, whatever the old settings say.
        AiModelSettings.saveBackups(prefs, photos, emptyList())
        assertEquals(emptyList<AiBackup>(), prefs.move().backups(photos))
    }

    @Test
    fun aBackupThatWasOffStaysOff() {
        assertEquals(emptyList<AiBackup>(), photoBackup("aiFallbackEnabled" to false).move().backups(photos))
        assertEquals("a new install", emptyList<AiBackup>(), prefs().move().backups(photos))
    }

    @Test
    fun theServerMovesWithTheBackup() {
        val old = arrayOf(
            "aiFallbackEnabled" to true, "selectedFallbackAIProvider" to "CUSTOM_OPENAI", "selectedFallbackAIModel" to "llama",
            "customBaseURL_CUSTOM_OPENAI" to "http://main.local/v1"
        )
        // A backup from before the two addresses were split only has the shared one.
        assertEquals("http://main.local/v1", prefs(*old).move().backups(photos).single().server)
        assertEquals("http://backup.local/v1",
            prefs(*old, "fallbackCustomBaseURL_CUSTOM_OPENAI" to "http://backup.local/v1").move().backups(photos).single().server)
    }

    /** Text used the photo primary but had a backup of its own: nothing may answer differently. */
    @Test
    fun aTextBackupOfItsOwnBecomesAnOwnSetup() {
        val prefs = photoBackup(
            "textAIFallbackEnabled" to true, "selectedTextFallbackAIProvider" to "DEEPSEEK",
            "selectedTextFallbackAIModel" to deepseek.model
        )
        val expected = listOf(AIProvider.GEMINI to "gemini-3.5-flash-lite", AIProvider.DEEPSEEK to deepseek.model)
        val keys = arrayOf(AIProvider.GEMINI, AIProvider.GROQ, AIProvider.DEEPSEEK)
        assertEquals("also right after restoring an old backup", expected, prefs.models(0, *keys))
        prefs.move()
        assertEquals(expected, prefs.models(0, *keys))
        assertFalse(AiModelSettings.textUsesPhotoModels(prefs))
        assertEquals(listOf(deepseek), prefs.backups(text))
        assertEquals("GEMINI", prefs.string("selectedTextAIProvider"))
        assertEquals("gemini-3.5-flash-lite", prefs.string("selectedTextAIModel"))
        assertEquals(listOf(groq), prefs.backups(photos))
    }

    @Test
    fun anOwnTextSetupStaysAsItWas() {
        val prefs = photoBackup(
            "separateTextProviderEnabled" to true, "selectedTextAIProvider" to "DEEPSEEK", "selectedTextAIModel" to deepseek.model
        ).move()
        assertFalse(AiModelSettings.textUsesPhotoModels(prefs))
        assertEquals(emptyList<AiBackup>(), prefs.backups(text))
        assertEquals(listOf(AIProvider.DEEPSEEK to deepseek.model), prefs.models(0, AIProvider.DEEPSEEK, AIProvider.GROQ))
    }

    @Test
    fun anOwnSetupStartsAsACopyAndComesBack() {
        val prefs = photoBackup().move()
        AiModelSettings.setTextUsesPhotoModels(prefs, false)
        assertEquals("gemini-3.5-flash-lite", prefs.string("selectedTextAIModel"))
        assertEquals(listOf(groq), prefs.backups(text))

        AiModelSettings.saveBackups(prefs, text, emptyList())
        AiModelSettings.savePrimary(prefs, text, ModelChoice(AIProvider.GEMINI, "gemini-3.8-flash"), "")
        AiModelSettings.setTextUsesPhotoModels(prefs, true)
        assertTrue(AiModelSettings.textUsesPhotoModels(prefs))
        assertEquals(AIProvider.GEMINI to "gemini-3.5-flash-lite", prefs.models(0, AIProvider.GEMINI).first())
        AiModelSettings.setTextUsesPhotoModels(prefs, false)
        assertEquals("the earlier choice comes back", listOf(AIProvider.GEMINI to "gemini-3.8-flash"), prefs.models(0, AIProvider.GEMINI, AIProvider.GROQ))
    }

    @Test
    fun aProviderFromANewerVersionStaysInTheList() {
        val prefs = prefs()
        val future = AiBackup("FUTURE_AI", "x")
        AiModelSettings.saveBackups(prefs, photos, listOf(future, groq))
        prefs.move()
        assertEquals(listOf(future, groq), prefs.backups(photos))
        assertEquals(listOf(groq), AiModelSettings.read(prefs) { true }.shownBackups(photos))
        AiModelSettings.saveShownBackups(prefs, photos, emptyList())
        assertEquals(listOf(future), prefs.backups(photos))
    }

    @Test
    fun aModelThatIsntOnThisPhoneLeavesTheList() {
        val prefs = prefs()
        val gemma = AIProvider.entries.first { it.localModelId != null }
        AiModelSettings.saveBackups(prefs, photos, listOf(AiBackup(gemma.name, gemma.defaultModel), groq))
        assertEquals(2, prefs.move().backups(photos).size)
        AiModelSettings.moveBackupsToLists(prefs) { false }
        assertEquals(listOf(groq), prefs.backups(photos))
    }

    @Test
    fun aNewerListReplacesRemovedModelsAndLeavesOfferedOnesAlone() {
        val prefs = photoBackup("aiModelRegistryMigrationVersion" to 6)
        prefs.move()
        fun migrate(revision: Int, removed: String) = PreferencesStore.applyAIModelReplacements(prefs, revision) { _, model, _ ->
            "new-model".takeIf { model == removed }
        }
        migrate(7, groq.model)
        assertEquals("new-model", prefs.backups(photos).single().model)
        assertEquals("gemini-3.5-flash-lite", prefs.string("selectedAIModel"))
        migrate(7, "gemini-3.5-flash-lite")
        assertEquals("once per revision", "gemini-3.5-flash-lite", prefs.string("selectedAIModel"))
        migrate(8, "gemini-3.5-flash-lite")
        assertEquals("new-model", prefs.string("selectedAIModel"))
    }
}
