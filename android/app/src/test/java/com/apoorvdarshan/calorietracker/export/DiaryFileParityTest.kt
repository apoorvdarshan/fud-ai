package com.apoorvdarshan.calorietracker.export

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.models.FoodProductMetadata
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.LabelNutrient
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.SupplementalNutrients
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.sharedName
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.time.Instant
import java.time.ZoneId
import java.util.TimeZone
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** shared/diary-files/examples.json, for the rules in its README. */
class DiaryFileParityTest {
    private val shared = SharedExample.load("diary-files")

    @Test
    fun exportsMatchSharedExamples() {
        val foods = shared.rows("foods").map(::food)
        val water = shared.rows("water").map { WaterEntry(UUID.fromString(it[0].string), at(it[1]), it[2].int) }
        assertEquals(json("${shared["exports"]["android"]}"), json(export(foods, water, DiaryFormat.JSON)))
        val csv = export(foods, water, DiaryFormat.CSV)
        for (row in shared.rows("csvRows")) assertTrue(row.string, "\n${row.string}\n" in csv)
        val markdown = export(foods, water, DiaryFormat.MARKDOWN)
        for (row in shared.rows("markdownRows")) assertTrue(row.string, "\n${row.string}\n" in markdown)
    }

    @Test
    fun eitherAppsFileImportsAndExportsAsTheSameDiary() {
        for (app in listOf("ios", "android")) {
            val preview = DiaryImporter.parse("${shared["exports"][app]}")
            assertEquals(app, days("${shared["exports"]["android"]}"), days(export(preview.entries, preview.waterEntries, DiaryFormat.JSON)))
        }
    }

    @Test
    fun importsMatchSharedExamples() {
        for (row in shared.rows("imports")) {
            val name = row["name"].string
            val file = row["edits"].list.fold(shared["file"].string) { text, edit -> text.replace(edit[0].string, edit[1].string) }.replace('\'', '"')
            val preview = inZone(row["zone"].string) {
                try {
                    DiaryImporter.parse(file)
                } catch (_: DiaryImportException) {
                    null
                }
            }
            val expected = row["expected"].orNull
            assertEquals(name, expected != null, preview != null)
            if (expected == null || preview == null) continue
            assertEquals(name, expected["range"].list.map { it.date }, listOf(preview.startDate, preview.endDate))
            assertEquals(
                name,
                expected["entries"].list.map { listOf(it[0].string, it[1].int, it[2].string, Instant.parse(it[3].string), it[4].bool) },
                preview.entries.map { listOf(it.name, it.calories, it.mealType.sharedName, it.timestamp, it.source == FoodSource.MANUAL) },
            )
            assertEquals(name, expected["water"].orNull != null, preview.includesWater)
            assertEquals(
                name,
                expected["water"].orNull?.list.orEmpty().map { it[0].int to Instant.parse(it[1].string) },
                preview.waterEntries.map { it.milliliters to it.date },
            )
        }
    }

    @Test
    fun mergesMatchSharedExamples() {
        for (row in shared.rows("merges")) {
            val name = row["name"].string
            val existing = row["existing"].list.map { entry(it, kept = true) }
            val imported = row["imported"].list.map { entry(it, kept = false) }
            val result = DiaryImporter.applying(DiaryImportPreview(imported, row["range"][0].date, row["range"][1].date), existing, mode(row))
            val known = (existing + imported).map { it.id }
            assertEquals(
                name,
                row["expected"].list.map { val from = it[2].orNull?.string; listOf(it[0].string, it[1].string, from, from, from) },
                result.map { listOf(letter(it.id, known), it.name, it.imageFilename, it.productMetadata?.barcode, it.aiAllergens.firstOrNull()) },
            )
            assertEquals(name, result.size, result.distinctBy { it.id }.size)
        }
        for (row in shared.rows("waterMerges")) {
            val name = row["name"].string
            fun drinks(key: String) = row[key].list.map { WaterEntry(id(it[0].string), at(it[1]), it[2].int) }
            val existing = drinks("existing")
            val imported = drinks("imported")
            val preview = DiaryImportPreview(emptyList(), row["range"][0].date, row["range"][1].date, imported, row["inFile"].bool)
            val result = DiaryImporter.applyingWater(preview, existing, mode(row))
            val known = (existing + imported).map { it.id }
            assertEquals(name, row["expected"].list.map { it[0].string to it[1].int }, result.map { letter(it.id, known) to it.milliliters })
            assertEquals(name, result.size, result.distinctBy { it.id }.size)
        }
    }

    /** Exports use the device's zone; the files hold its wall-clock times, the same anywhere. */
    private fun at(time: SharedExample): Instant = time.dateTime.atZone(ZoneId.systemDefault()).toInstant()

    private fun <T> inZone(zone: String, block: () -> T): T {
        val before = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        try {
            return block()
        } finally {
            TimeZone.setDefault(before)
        }
    }

    private fun json(text: String): JsonElement = JsonParser.parseString(text)

    /** Each day without its sums: those of an imported file are of its rounded amounts. */
    private fun days(file: String): List<JsonElement> = json(file).asJsonObject["days"].asJsonArray.onEach {
        it.asJsonObject.remove("totals")
        it.asJsonObject.remove("remaining")
    }.toList()

    private fun export(foods: List<FoodEntry>, water: List<WaterEntry>, format: DiaryFormat): String {
        val goals = shared["goals"]
        val profile = UserProfile(
            customCalories = goals["calories"].int, customProtein = goals["protein_g"].int, customCarbs = goals["carbs_g"].int, customFat = goals["fat_g"].int,
        )
        val weights = shared.rows("weights").map { WeightEntry(UUID.fromString(it[0].string), at(it[1]), it[2].double) }
        val file = DiaryExporter.build(foods, shared["range"][0].date, shared["range"][1].date, format, profile, { it.name }, water, weightEntries = weights)
        return checkNotNull(file).second
    }

    private fun food(row: SharedExample): FoodEntry {
        fun nutrient(key: String) = row["nutrients"].optional(key)?.double
        val traces = FoodNutrient.traces.mapNotNull { nutrient -> nutrient(nutrient.exportKey)?.let { nutrient.storageKey to it } }
        val label = row.optional("label")?.list.orEmpty().map { LabelNutrient(it[0].string, it[2].string).storageKey to it[1].double }
        val estimated = row.optional("estimated")?.strings.orEmpty()
            .map { key -> SupplementalNutrients.estimatedKey(FoodNutrient.entries.first { it.jsonKey == key }) to 1.0 }
        return FoodEntry(
            id = UUID.fromString(row["id"].string), name = row["name"].string, calories = row["kcal"].int,
            protein = row["protein"].double, carbs = row["carbs"].double, fat = row["fat"].double,
            timestamp = at(row["at"]), source = if (row["manual"].bool) FoodSource.MANUAL else FoodSource.SNAP_FOOD, mealType = meal(row["meal"]),
            sugar = nutrient("sugar_g"), addedSugar = nutrient("added_sugar_g"), fiber = nutrient("fiber_g"),
            saturatedFat = nutrient("saturated_fat_g"), monounsaturatedFat = nutrient("monounsaturated_fat_g"),
            polyunsaturatedFat = nutrient("polyunsaturated_fat_g"), cholesterol = nutrient("cholesterol_mg"), caffeine = nutrient("caffeine_mg"),
            supplementalNutrients = row["supplemental"].fields.mapValues { it.value.double } + traces + label + estimated,
            sodium = nutrient("sodium_mg"), potassium = nutrient("potassium_mg"), transFat = nutrient("trans_fat_g"), calcium = nutrient("calcium_mg"),
            iron = nutrient("iron_mg"), magnesium = nutrient("magnesium_mg"), zinc = nutrient("zinc_mg"), vitaminA = nutrient("vitamin_a_mcg"),
            vitaminC = nutrient("vitamin_c_mg"), vitaminD = nutrient("vitamin_d_mcg"), vitaminB12 = nutrient("vitamin_b12_mcg"),
            vitaminE = nutrient("vitamin_e_mg"), vitaminK = nutrient("vitamin_k_mcg"), folate = nutrient("folate_mcg"), omega3 = nutrient("omega3_g"),
            servingSizeGrams = row["grams"].orNull?.double, customNote = row["note"].orNull?.string,
            ingredients = row["ingredients"].list.map {
                MealIngredient(it[0].string, grams = it[1].double, calories = it[2].int, protein = it[3].double, carbs = it[4].double, fat = it[5].double)
            },
        )
    }

    private fun meal(name: SharedExample) = MealType.entries.first { it.sharedName == name.string }

    private fun mode(row: SharedExample) = if (row["mode"].string == "add") DiaryImportMode.ADD_AS_NEW else DiaryImportMode.REPLACE_DATE_RANGE

    /** A merge row. [kept] gives it what a file never holds, named after the entry. */
    private fun entry(row: SharedExample, kept: Boolean): FoodEntry {
        val letter = row[0].string
        return FoodEntry(
            id = id(letter), name = row[1].string, calories = 100, protein = 1.0, carbs = 1.0, fat = 1.0, timestamp = at(row[2]),
            imageFilename = letter.takeIf { kept }, source = FoodSource.TEXT_INPUT, mealType = meal(row[3]),
            productMetadata = if (kept) FoodProductMetadata(barcode = letter) else null, aiAllergens = if (kept) listOf(letter) else emptyList(),
        )
    }

    private fun id(letter: String): UUID = UUID.fromString("0000000$letter-0000-4000-8000-000000000000")

    private fun letter(id: UUID, known: List<UUID>): String = if (id in known) id.toString().substring(7, 8).uppercase() else "new"
}
