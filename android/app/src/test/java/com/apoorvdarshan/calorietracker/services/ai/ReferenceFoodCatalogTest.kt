package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.referenceFoodKeptFrom
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * USDA reference values for AI estimates (#762). The bundled catalog and the shared examples
 * are the same files iOS and `scripts/build_reference_foods.py` are checked against.
 */
class ReferenceFoodCatalogTest {
    init {
        SharedAiPrompts.install()
    }

    private val catalogText = repoFile("ios/calorietracker/Resources/ReferenceFoods/reference_foods.tsv").readText()
    private val catalog = ReferenceFoodCatalog.parse(catalogText)!!
    private val examples = Json.parseToJsonElement(
        repoFile("shared/reference-foods/examples.json").readText()
    ).jsonObject

    private fun repoFile(path: String): File =
        generateSequence(File("").absoluteFile) { it.parentFile }.map { it.resolve(path) }.first { it.isFile }

    private fun cases(list: String): List<JsonObject> {
        val cases = examples.getValue(list).jsonArray.map { it.jsonObject }
        assertTrue("$list has no examples", cases.isNotEmpty())
        return cases
    }

    private fun text(value: JsonElement?): String? = (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull

    private fun number(value: JsonElement?): Double? = (value as? JsonPrimitive)?.takeUnless { it is JsonNull }?.doubleOrNull

    @Test
    fun bundledCatalogKeepsEveryFoodAndTellsZeroFromNoValue() {
        assertEquals(7448, catalog.foods.size)
        val biscuits = catalog.foods.single { it.fdcId == 167512 }
        assertEquals("Pillsbury Golden Layer Buttermilk Biscuits, Artificial Flavor, refrigerated dough", biscuits.description)
        assertEquals(307.0, biscuits.kcal, TOLERANCE)
        assertEquals(5.88, biscuits.protein, TOLERANCE)
        assertEquals(13.24, biscuits.fat, TOLERANCE)
        assertEquals(41.18, biscuits.carbs, TOLERANCE)
        // "0" is a real value; an empty cell means USDA lists none.
        assertEquals(0.0, biscuits.nutrient("cholesterol")!!, TOLERANCE)
        assertNull(biscuits.nutrient("monounsaturated_fat"))
        assertNull(biscuits.nutrient("choline"))
        assertNull(biscuits.nutrient("sodium"))
    }

    @Test
    fun aFileThatIsNotTheCatalogIsRefused() {
        assertNull(ReferenceFoodCatalog.parse(""))
        assertNull(ReferenceFoodCatalog.parse("fdc_id\tdescription\tkcal\n1\tRice\t130\n"))
        val lines = catalogText.split('\n')
        assertNull(ReferenceFoodCatalog.parse(lines[0] + "\n" + lines[1].substringBeforeLast('\t') + "\n"))
        assertNull(ReferenceFoodCatalog.parse(lines[0] + "\n"))
    }

    @Test
    fun tokensMatchTheSharedExamples() {
        for (case in cases("tokens")) {
            val input = text(case["text"])!!
            assertEquals(input, case.getValue("tokens").jsonArray.map { text(it)!! }, ReferenceFoodCatalog.tokens(input))
        }
    }

    @Test
    fun matchesMatchTheSharedExamples() {
        for (case in cases("matches")) {
            val query = text(case["query"])!!
            val food = catalog.match(query)
            assertEquals(query, case.getValue("fdcId").jsonPrimitive.intOrNull, food?.fdcId)
            assertEquals(query, text(case["description"]), food?.description)
        }
    }

    @Test
    fun energyDensityCheckMatchesTheSharedExamples() {
        for (case in cases("density")) {
            val ai = number(case["ai"])!!
            val reference = number(case["reference"])!!
            assertEquals(
                "ai $ai, reference $reference",
                case.getValue("plausible").jsonPrimitive.booleanOrNull,
                ReferenceFoodCatalog.densityIsPlausible(ai, reference)
            )
        }
    }

    @Test
    fun parsedResponsesMatchTheSharedExamples() {
        for (case in cases("responses")) {
            val name = text(case["name"])!!
            val expected = case.getValue("expected").jsonObject
            val analysis = FoodJsonParser.parseFoodResponse(case.getValue("response").toString(), catalog).analysis

            assertEquals(name, number(expected["calories"])!!, analysis.calories.toDouble(), TOLERANCE)
            assertEquals(name, number(expected["protein"])!!, analysis.protein, TOLERANCE)
            assertEquals(name, number(expected["carbs"])!!, analysis.carbs, TOLERANCE)
            assertEquals(name, number(expected["fat"])!!, analysis.fat, TOLERANCE)
            assertEquals(name, text(expected["referenceFood"]), analysis.referenceFood)

            val ingredients = expected.getValue("ingredients").jsonArray.map { it.jsonObject }
            assertEquals(name, ingredients.size, analysis.ingredients.size)
            ingredients.zip(analysis.ingredients).forEachIndexed { index, (wanted, ingredient) ->
                val where = "$name, ingredient $index"
                assertEquals(where, number(wanted["calories"])!!, ingredient.calories.toDouble(), TOLERANCE)
                assertEquals(where, number(wanted["protein"])!!, ingredient.protein, TOLERANCE)
                assertEquals(where, number(wanted["carbs"])!!, ingredient.carbs, TOLERANCE)
                assertEquals(where, number(wanted["fat"])!!, ingredient.fat, TOLERANCE)
                assertEquals(where, text(wanted["referenceFood"]), ingredient.referenceFood)
            }

            val nutrients = expected.getValue("nutrients").jsonObject
            assertEquals(name, ReferenceFoodCatalog.NUTRIENT_COLUMNS.toSet(), nutrients.keys)
            for ((column, wanted) in nutrients) {
                val actual = nutrientValue(analysis, column)
                val value = number(wanted)
                if (value == null) assertNull("$name, $column", actual)
                else assertEquals("$name, $column", value, actual!!, TOLERANCE)
            }
            // Sodium and added sugar always stay the model's own estimate.
            val response = case.getValue("response").jsonObject
            assertEquals(name, number(response["sodium"]), analysis.sodium)
            assertEquals(name, number(response["added_sugar"]), analysis.addedSugar)
        }
    }

    private fun nutrientValue(analysis: FoodAnalysis, column: String): Double? = when (column) {
        "fiber" -> analysis.fiber
        "sugar" -> analysis.sugar
        "saturated_fat" -> analysis.saturatedFat
        "monounsaturated_fat" -> analysis.monounsaturatedFat
        "polyunsaturated_fat" -> analysis.polyunsaturatedFat
        "trans_fat" -> analysis.transFat
        "cholesterol" -> analysis.cholesterol
        "caffeine" -> analysis.caffeine
        "potassium" -> analysis.potassium
        "calcium" -> analysis.calcium
        "iron" -> analysis.iron
        "magnesium" -> analysis.magnesium
        "zinc" -> analysis.zinc
        "vitamin_a" -> analysis.vitaminA
        "vitamin_c" -> analysis.vitaminC
        "vitamin_d" -> analysis.vitaminD
        "vitamin_b12" -> analysis.vitaminB12
        "vitamin_e" -> analysis.vitaminE
        "vitamin_k" -> analysis.vitaminK
        "folate" -> analysis.folate
        "omega_3" -> analysis.omega3
        "thiamin", "riboflavin", "niacin", "choline", "phosphorus", "selenium", "copper", "manganese" ->
            analysis.supplementalNutrients[column]
        "pantothenic_acid" -> analysis.supplementalNutrients["pantothenicAcid"]
        "vitamin_b6" -> analysis.supplementalNutrients["vitaminB6"]
        else -> error("Unknown nutrient column $column")
    }

    @Test
    fun supplementalNutrientsAreReplacedOnlyWhenEveryFoodListsThem() {
        fun response(second: String) =
            """{"name":"Plate","calories":410,"protein":25.0,"carbs":53.0,"fat":12.0,"serving_size_grams":280.0,"creatine":0.4,"leucine":1.8,"ingredients":[{"name":"Brown rice","grams":180.0,"calories":215,"protein":4.5,"carbs":45.0,"fat":1.6,"usda":"Rice, brown, long-grain, cooked"},{"name":"Second","grams":100.0,"calories":195,"protein":20.0,"carbs":8.0,"fat":11.0,"usda":"$second"}],"unit_options":[]}"""

        // USDA lists no choline for tempeh.
        val matched = FoodJsonParser.parseFoodResponse(response("Tempeh"), catalog).analysis.supplementalNutrients
        assertEquals(0.436, matched["vitaminB6"]!!, TOLERANCE)
        assertEquals(0.962, matched["pantothenicAcid"]!!, TOLERANCE)
        assertNull(matched["choline"])
        assertEquals(0.4, matched["creatine"]!!, TOLERANCE)
        assertEquals(1.8, matched["leucine"]!!, TOLERANCE)

        // One food without a USDA name leaves all of them the model's.
        val partly = FoodJsonParser.parseFoodResponse(response(""), catalog).analysis.supplementalNutrients
        assertEquals(mapOf("creatine" to 0.4, "leucine" to 1.8), partly)

        // The model's own value goes when USDA has one, and stays when it does not.
        val foods = listOf("Rice, brown, long-grain, cooked" to 180.0, "Tempeh" to 100.0)
        val totals = catalog.nutrients(foods.map { (name, grams) -> ReferencePortion(catalog.match(name)!!, grams) })
        val model = FoodJsonParser.parseFood(response("Tempeh"))
            .copy(supplementalNutrients = mapOf("choline" to 61.5, "vitaminB6" to 9.0, "biotin" to 4.0, "creatine" to 0.4))
        val applied = model.withReferenceSupplementalNutrients(totals).supplementalNutrients
        assertEquals(0.436, applied["vitaminB6"]!!, TOLERANCE)
        assertEquals(61.5, applied["choline"]!!, TOLERANCE)
        assertEquals(4.0, applied["biotin"]!!, TOLERANCE)
        assertEquals(0.4, applied["creatine"]!!, TOLERANCE)
        assertEquals(model, model.withReferenceSupplementalNutrients(emptyMap()))
    }

    /** The same response as the model would give with the setting off: no "usda" keys at all. */
    private fun withoutUsdaNames(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.filterKeys { it != "usda" }.mapValues { withoutUsdaNames(it.value) })
        is JsonArray -> JsonArray(element.map(::withoutUsdaNames))
        else -> element
    }

    @Test
    fun settingOffLeavesThePromptAndTheParsedResultUnchanged() {
        val base = "Analyze this food image."
        assertEquals(base, ReferenceFoodSettings.prompt(base, enabled = false))
        assertEquals("$base\n\n${ReferenceFoodSettings.prompt}", ReferenceFoodSettings.prompt(base, enabled = true))
        assertTrue(ReferenceFoodSettings.prompt.startsWith("Also include a \"usda\" string for the whole food and for each listed ingredient"))
        assertTrue(ReferenceFoodSettings.prompt.endsWith("When you list ingredients, use \"\" for the whole food."))

        var replaced = 0
        for (case in cases("responses")) {
            val name = text(case["name"])!!
            val response = case.getValue("response").jsonObject
            // No catalog is what the service passes while the setting is off.
            val off = FoodJsonParser.parseFoodResponse(response.toString()).analysis
            assertEquals(name, FoodJsonParser.parseFoodResponse(withoutUsdaNames(response).toString()).analysis, off)
            assertNull(name, off.referenceFood)
            assertTrue(name, off.ingredients.all { it.referenceFood == null })
            for (column in ReferenceFoodCatalog.NUTRIENT_COLUMNS) {
                assertEquals("$name, $column", number(response[column]), nutrientValue(off, column))
            }
            val listed = response.getValue("ingredients").jsonArray
            if (listed.isEmpty()) {
                assertEquals(name, number(response["calories"])!!, off.calories.toDouble(), TOLERANCE)
                assertEquals(name, number(response["protein"])!!, off.protein, TOLERANCE)
            } else {
                assertEquals(name, listed.sumOf { number(it.jsonObject["protein"])!! }, off.protein, TOLERANCE)
            }
            if (FoodJsonParser.parseFoodResponse(response.toString(), catalog).analysis != off) replaced++
        }
        assertTrue("the examples never replace anything", replaced > 0)
    }

    @Test
    fun ingredientValidationStillUsesTheModelsNumbersAndUnreliableWeightsAreNotMatched() {
        // The list covers under half of the meal calories, so it is dropped before any match,
        // and a meal that listed ingredients is never treated as a single food.
        val dropped = FoodJsonParser.parseFoodResponse(
            """{"name":"Plate","calories":900,"protein":30.0,"carbs":90.0,"fat":40.0,"serving_size_grams":118.0,"usda":"Bananas, raw","ingredients":[{"name":"Banana","grams":118.0,"calories":105,"protein":1.3,"carbs":27.0,"fat":0.4,"usda":"Bananas, raw"}],"unit_options":[]}""",
            catalog
        ).analysis
        assertTrue(dropped.ingredients.isEmpty())
        assertNull(dropped.referenceFood)
        assertEquals(900, dropped.calories)

        // The banana has no weight of its own: the app estimates one from the calories, and
        // an estimated weight is never matched.
        val repaired = FoodJsonParser.parseFoodResponse(
            """{"name":"Snack","calories":221,"protein":5.5,"carbs":31.3,"fat":10.4,"serving_size_grams":138.0,"ingredients":[{"name":"Banana","grams":0,"calories":105,"protein":1.3,"carbs":27.0,"fat":0.4,"usda":"Bananas, raw"},{"name":"Almonds","grams":20.0,"calories":116,"protein":4.2,"carbs":4.3,"fat":10.0,"usda":"Nuts, almonds"}],"unit_options":[],"fiber":5.0}""",
            catalog
        ).analysis
        assertEquals(listOf(null, "Nuts, almonds"), repaired.ingredients.map { it.referenceFood })
        assertEquals(105, repaired.ingredients[0].calories)
        assertEquals(118.0, repaired.ingredients[0].grams, TOLERANCE)
        // Not everything matched, so the other nutrients stay the model's.
        assertEquals(5.0, repaired.fiber!!, TOLERANCE)

        // A name that is not text, and a food with no listed weight, change nothing.
        val notText = FoodJsonParser.parseFoodResponse(
            """{"name":"Banana","calories":100,"protein":1.0,"carbs":26.0,"fat":0.3,"serving_size_grams":118.0,"usda":173944,"ingredients":[],"unit_options":[]}""",
            catalog
        ).analysis
        assertNull(notText.referenceFood)
        assertEquals(100, notText.calories)
    }

    @Test
    fun matchedIngredientKeepsItsMarkThroughScalingAndStoredDataWithoutTheFieldStillLoads() {
        val json = Json { ignoreUnknownKeys = true }
        val old = json.decodeFromString<MealIngredient>(
            """{"name":"Rice","grams":200.0,"calories":260,"protein":5.4,"carbs":56.3,"fat":0.6}"""
        )
        assertNull(old.referenceFood)
        val marked = old.copy(referenceFood = "Rice, white, long-grain, regular, enriched, cooked")
        assertEquals(marked.referenceFood, marked.scaled(1.5).referenceFood)
        assertEquals(marked, json.decodeFromString<MealIngredient>(json.encodeToString(MealIngredient.serializer(), marked)))
        assertTrue(json.encodeToString(MealIngredient.serializer(), marked).contains("\"referenceFood\":\"Rice, white"))
    }

    @Test
    fun editorKeepsTheMarkOnlyWhenNothingButTheWeightChanged() {
        val reference = "Rice, white, long-grain, regular, enriched, cooked"
        val original = MealIngredient("White rice", 200.0, 260, 5.4, 56.3, 0.6, referenceFood = reference)

        // Unchanged, and the weight alone changed (the editor rounds what it shows).
        assertEquals(reference, original.copy().referenceFoodKeptFrom(original))
        assertEquals(reference, original.copy(grams = 150.0, calories = 195, protein = 4.1, carbs = 42.2, fat = 0.5).referenceFoodKeptFrom(original))
        assertEquals(reference, original.copy(grams = 300.0, calories = 390, protein = 8.1, carbs = 84.45, fat = 0.9).referenceFoodKeptFrom(original))
        // One calorie and a tenth of a gram are still rounding.
        assertEquals(reference, original.copy(calories = 261, protein = 5.5).referenceFoodKeptFrom(original))

        // A new name or a value typed by hand removes it.
        assertNull(original.copy(name = "Brown rice").referenceFoodKeptFrom(original))
        assertNull(original.copy(calories = 262).referenceFoodKeptFrom(original))
        assertNull(original.copy(protein = 5.6).referenceFoodKeptFrom(original))
        assertNull(original.copy(carbs = 56.0).referenceFoodKeptFrom(original))
        assertNull(original.copy(fat = 1.0).referenceFoodKeptFrom(original))
        // A new weight with the old values is a hand edit too.
        assertNull(original.copy(grams = 150.0).referenceFoodKeptFrom(original))

        // Nothing to keep, and no weight to scale from.
        assertNull(original.copy(referenceFood = null).let { it.referenceFoodKeptFrom(it) })
        assertNull(original.copy(grams = 0.0).let { it.referenceFoodKeptFrom(it) })
    }

    @Test
    fun aCatalogThatCannotBeReadBehavesLikeTheSettingBeingOff() = runBlocking {
        val missing = ReferenceFoodCatalogLoader { throw java.io.FileNotFoundException("reference_foods.tsv") }
        assertFalse(missing.isUnavailable)
        assertNull(missing.catalog())
        assertTrue(missing.isUnavailable)

        var reads = 0
        val bundled = ReferenceFoodCatalogLoader {
            reads++
            catalogText
        }
        assertNotNull(bundled.catalog())
        assertNotNull(bundled.catalog())
        assertFalse(bundled.isUnavailable)
        assertEquals(1, reads)
    }

    private companion object {
        const val TOLERANCE = 0.000001
    }
}
