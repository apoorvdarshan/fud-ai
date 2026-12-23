package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.CanonicalFoodAllergens
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Unit tests have no assets, so they read the shared prompts from the repository. */
internal object SharedAiPrompts {
    val file: File get() = RepoFiles.find("../../ios/calorietracker/Resources/SharedAI/${AiPrompts.ASSET_NAME}")

    fun install() {
        AiPrompts.install { file.readText() }
        CoachAppData.install { File(file.parentFile, CoachAppData.ASSET_NAME).readText() }
    }
}

/** iOS's AIPromptsTests compares the same templates with the same examples. */
class AiPromptsTest {
    init {
        SharedAiPrompts.install()
    }

    @Test
    fun everyTemplateMatchesTheSharedExamples() {
        val examples = RepoFiles.find("../../shared/ai-prompts/examples.json").readText()
        val cases = Json.parseToJsonElement(examples).jsonObject.getValue("cases").jsonArray.map { it.jsonObject }
        assertEquals(
            AiPromptTemplates.parse(SharedAiPrompts.file.readText()).names,
            cases.map { it.getValue("template").jsonPrimitive.content }.toSet()
        )
        for (case in cases) {
            val name = case.getValue("template").jsonPrimitive.content
            val values = case.getValue("values").jsonObject.map { (slot, value) -> slot to value.jsonPrimitive.content }
            val expected = case.getValue("expected").jsonArray.joinToString("\n") { it.jsonPrimitive.content }
            assertEquals(name, expected, AiPrompts.text(name, *values.toTypedArray()))
        }
    }

    @Test
    fun mistakesFailInsteadOfReachingTheModel() {
        assertThrows(IllegalStateException::class.java) { AiPrompts.text("no.such.prompt") }
        assertThrows(IllegalStateException::class.java) { AiPrompts.text("food.note") }
        assertThrows(IllegalStateException::class.java) {
            AiPrompts.text("food.note", "description" to "No sauce", "extra" to "unused")
        }
    }

    @Test
    fun aReleaseBuildLeavesOutWhatIsMissing() {
        val problems = mutableListOf<String>()
        val templates = AiPromptTemplates.parse(SharedAiPrompts.file.readText())
        assertEquals("", templates.render("no.such.prompt", emptyMap()) { problems += it })
        assertTrue(templates.render("food.note", emptyMap()) { problems += it }.startsWith("Additional context"))
        assertEquals(listOf("No AI prompt named no.such.prompt", "food.note needs a value for description"), problems)
    }

    @Test
    fun foodRequestsNameTheAppLanguageBeforeTheAllergenRule() {
        val language = foodNameInstruction("pt-BR")
        assertTrue(language, language.contains("Portuguese (Brazil) (pt-BR)"))
        assertEquals("Prompt\n\n$language\n\n${CanonicalFoodAllergens.prompt}", withFoodRules("Prompt", "pt-BR"))
    }
}
