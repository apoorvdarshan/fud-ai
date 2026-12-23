package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.LabelNutrient
import com.apoorvdarshan.calorietracker.models.SupplementalNutrients
import java.util.Locale
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Reads `other_nutrients` in the AI's answer: what a label prints and the app has no field for.
 * The rules are in `shared/nutrients/README.md`.
 */
object LabelNutrients {
    private val whitespace = Regex("""\s+""")
    private val parentheses = Regex("""\([^)]*\)""")
    private val notPlain = Regex("[^a-z0-9]")

    /** The names, as [plainName] writes them, of everything a food has a field for. */
    private val knownNames: Set<String> = setOf(
        // Energy and macros.
        "energy", "energykcal", "energykj", "calories", "calorie", "kcal", "kj", "kilojoules", "caloriesfromfat",
        "protein", "proteins", "totalprotein", "carbs", "carb", "carbohydrate", "carbohydrates", "totalcarbohydrate",
        "totalcarbohydrates", "totalcarbs", "netcarbs", "netcarbohydrates", "fat", "fats", "totalfat", "totalfats",
        "salt", "saltequivalent", "sodiumchloride",
        // Details.
        "sugar", "sugars", "totalsugar", "totalsugars", "ofwhichsugars", "addedsugar", "addedsugars",
        "includesaddedsugars", "fiber", "fibre", "fibers", "fibres", "dietaryfiber", "dietaryfibre", "totalfiber",
        "totalfibre", "totaldietaryfiber", "totaldietaryfibre", "saturatedfat", "saturatedfats", "saturates",
        "saturated", "saturatedfattyacids", "ofwhichsaturates", "monounsaturatedfat", "monounsaturatedfats",
        "monounsaturates", "monounsaturated", "monounsaturatedfattyacids", "polyunsaturatedfat",
        "polyunsaturatedfats", "polyunsaturates", "polyunsaturated", "polyunsaturatedfattyacids", "transfat",
        "transfats", "trans", "transfattyacids", "cholesterol", "caffeine", "omega3", "omega3s", "omega3fat",
        "omega3fats", "omega3fattyacid", "omega3fattyacids", "totalomega3", "totalomega3s",
        "totalomega3fattyacids",
        // Vitamins.
        "vitamina", "vita", "retinol", "retinolequivalent", "retinolequivalents",
        "vitaminb1", "vitb1", "b1", "thiamin", "thiamine", "thiaminhydrochloride", "thiaminmononitrate",
        "vitaminb2", "vitb2", "b2", "riboflavin", "riboflavine",
        "vitaminb3", "vitb3", "b3", "niacin", "niacinamide", "nicotinamide", "nicotinicacid", "niacinequivalent",
        "niacinequivalents",
        "vitaminb5", "vitb5", "b5", "pantothenicacid", "pantothenate", "calciumpantothenate",
        "vitaminb6", "vitb6", "b6", "pyridoxine", "pyridoxin", "pyridoxinehydrochloride",
        "vitaminb7", "vitb7", "b7", "vitaminb8", "vitb8", "b8", "vitaminh", "biotin",
        "vitaminb9", "vitb9", "b9", "folate", "folates", "totalfolate", "folicacid", "folacin",
        "dietaryfolateequivalents",
        "vitaminb12", "vitb12", "b12", "cobalamin", "cyanocobalamin", "methylcobalamin",
        "vitaminc", "vitc", "ascorbicacid", "vitamind", "vitd", "vitamind2", "vitamind3", "cholecalciferol",
        "ergocalciferol", "vitamine", "vite", "alphatocopherol", "tocopherol", "vitamink", "vitk", "vitamink1",
        "phylloquinone", "choline",
        // Minerals.
        "sodium", "potassium", "calcium", "iron", "magnesium", "zinc", "phosphorus", "phosphorous", "selenium",
        "copper", "manganese", "iodine", "iodide",
        // Supplements. Amino acids aren't here: the app only estimates them when that is switched on.
        "creatine", "creatinemonohydrate", "betaalanine", "lcitrulline", "citrulline", "citrullinemalate",
        "lcitrullinemalate", "lcarnitine", "carnitine", "larginine", "arginine", "taurine", "ltaurine", "betaine",
        "betaineanhydrous", "hmb"
    )

    /** True when [name] is a nutrient the app already keeps in a field of its own. */
    fun isKnown(name: String): Boolean = plainName(name) in knownNames

    private fun plainName(name: String): String =
        name.replace(parentheses, "").lowercase(Locale.ROOT).replace(notPlain, "")

    /** [parse] on the answer's list under [key]; empty when there is none. */
    fun parse(text: String, key: String): Map<String, Double> = parse(
        runCatching { (Json.parseToJsonElement(text) as? JsonObject)?.get(key) }.getOrNull()
    )

    /** The `label.` amounts times [factor], in the order printed. */
    fun parse(list: JsonElement?, factor: Double = 1.0): Map<String, Double> {
        val seen = mutableSetOf<String>()
        return (list as? JsonArray).orEmpty().asSequence()
            .mapNotNull { element ->
                val item = element as? JsonObject ?: return@mapNotNull null
                val name = text(item["name"])?.replace(whitespace, " ")?.trim().orEmpty()
                val unit = unit(text(item["unit"]).orEmpty()) ?: return@mapNotNull null
                val amount = number(item["amount"])?.takeIf { it > 0 } ?: return@mapNotNull null
                if (name.length !in 1..LabelNutrient.MAX_NAME_LENGTH || isKnown(name)) return@mapNotNull null
                if (!seen.add(name.lowercase(Locale.ROOT))) return@mapNotNull null
                val key = LabelNutrient(name, unit).storageKey
                key to SupplementalNutrients.rounded(key, amount * factor)
            }
            .take(LabelNutrient.MAX_COUNT)
            .toMap()
    }

    private fun unit(printed: String): String? = when (val plain = printed.trim().lowercase(Locale.ROOT)) {
        // The micro sign and the Greek letter mu look the same.
        "\u00b5g", "\u03bcg", "ug" -> "mcg"
        else -> LabelNutrient.UNITS.firstOrNull { it.lowercase(Locale.ROOT) == plain }
    }

    private fun text(value: JsonElement?): String? = (value as? JsonPrimitive)?.takeIf { it.isString }?.content

    /** A JSON number, or text that is one. */
    internal fun number(value: JsonElement?): Double? = (value as? JsonPrimitive)
        ?.takeUnless { it is JsonNull }?.content?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }
}
