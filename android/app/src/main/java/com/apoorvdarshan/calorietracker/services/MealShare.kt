package com.apoorvdarshan.calorietracker.services

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodProductMetadata
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.MealIngredient
import com.apoorvdarshan.calorietracker.models.MealShareLinkStyle
import com.apoorvdarshan.calorietracker.models.ServingUnitOption
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import java.io.IOException
import java.util.Base64
import kotlin.math.roundToInt

/**
 * Encodes/decodes a logged meal into a `fudai://add-meal?d=<base64url>` deep link so it can be
 * shared (any app) and imported directly into Fud AI — including cross-platform. The payload
 * schema is byte-identical to the iOS `MealShare`, so a link produced on one platform imports
 * on the other.
 */
object MealShare {
    const val SCHEME = "fudai"
    const val HOST = "add-meal"
    /** Verified App Link host + path — tapping this opens the app directly (no browser). */
    const val WEB_HOST = "www.fud-ai.app"
    const val WEB_PATH = "/add-meal"
    private const val VERSION = 1
    private const val SHARE_USER_AGENT = "FudAI/1.0 (Android; MealShare)"

    private val shareClient by lazy {
        SecureHttpClient.builder().callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()
    }

    // MARK: Encode

    /**
     * A shareable link carrying every entry's nutrients (no image). Uses an https://fud-ai.app
     * URL so messengers (WhatsApp etc.) make it tappable — the page then opens the app via the
     * fudai://add-meal scheme. `d` is byte-identical to the scheme link, so import is unchanged.
     */
    fun link(entries: List<FoodEntry>): String {
        val meals = JSONArray()
        entries.forEach { meals.put(mealJson(it)) }
        val payload = JSONObject().put("v", VERSION).put("meals", meals)
        val b64 = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(payload.toString().toByteArray(Charsets.UTF_8))
        return "https://$WEB_HOST$WEB_PATH?d=$b64"
    }

    /**
     * The link for [style]: [MealShareLinkStyle.DIRECT] is always the self-contained link, and a
     * failed/offline/rate-limited short-link creation falls back to it too.
     */
    internal suspend fun preferredLink(
        entries: List<FoodEntry>,
        style: MealShareLinkStyle = MealShareLinkStyle.Default,
        create: suspend (String) -> String? = ::createShortLink
    ): String {
        val fallback = link(entries)
        if (style == MealShareLinkStyle.DIRECT) return fallback
        val payload = String(Base64.getUrlDecoder().decode(fallback.substringAfter("?d=")), Charsets.UTF_8)
        val pattern = Regex("https://www\\.fud-ai\\.app/m/[A-Za-z0-9_-]{22}")
        // One attempt only: the Worker rate-limits for 60s, so an immediate 429 retry
        // still fails and would burn quota / delay the share sheet for no gain.
        val short = try {
            create(payload)
        } catch (_: IOException) {
            null
        }
        return short?.takeIf { it.matches(pattern) } ?: fallback
    }

    private suspend fun createShortLink(payload: String): String? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("https://$WEB_HOST/api/meal-shares")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .header("User-Agent", SHARE_USER_AGENT)
            .build()
        shareClient.newCall(request).execute().use { response ->
            if (response.code != 201) return@withContext null
            try { JSONObject(response.body?.string().orEmpty()).optString("url").takeIf { it.isNotEmpty() } }
            catch (_: org.json.JSONException) { null }
        }
    }

    /** Fire the system share sheet with a readable summary + the fudai://add-meal link. */
    suspend fun share(context: Context, entries: List<FoodEntry>, style: MealShareLinkStyle) {
        if (entries.isEmpty()) return
        val shareLink = preferredLink(entries, style)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText(entries, shareLink, context.getString(R.string.meal_share_open_in_app)))
        }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.cd_share_meal)))
    }

    /** Human-readable summary plus the import link — the text put on the share sheet. */
    fun shareText(
        entries: List<FoodEntry>,
        shareLink: String = link(entries),
        openText: String = "Open in Fud AI to add:"
    ): String {
        val lines = entries.map { e ->
            val macros = "${e.protein.roundToInt()}P · ${e.carbs.roundToInt()}C · ${e.fat.roundToInt()}F"
            val prefix = e.emoji?.let { "$it " } ?: ""
            "$prefix${e.name} — ${e.calories} kcal · $macros"
        }.toMutableList()
        lines.add("")
        lines.add(openText)
        lines.add(shareLink)
        return lines.joinToString("\n")
    }

    private fun mealJson(e: FoodEntry): JSONObject {
        val d = JSONObject()
            .put("name", e.name)
            .put("calories", e.calories)
            .put("protein", e.protein)
            .put("carbs", e.carbs)
            .put("fat", e.fat)
            .put("mealType", e.mealType.name.lowercase())
        e.emoji?.let { d.put("emoji", it) }
        fun put(key: String, v: Double?) { if (v != null) d.put(key, v) }
        put("sugar", e.sugar); put("addedSugar", e.addedSugar); put("fiber", e.fiber)
        put("saturatedFat", e.saturatedFat); put("monounsaturatedFat", e.monounsaturatedFat)
        put("polyunsaturatedFat", e.polyunsaturatedFat); put("cholesterol", e.cholesterol)
        put("caffeine", e.caffeine); put("sodium", e.sodium); put("potassium", e.potassium); put("transFat", e.transFat)
        if (e.supplementalNutrients.isNotEmpty()) {
            d.put("supplementalNutrients", JSONObject(e.supplementalNutrients))
        }
        put("calcium", e.calcium); put("iron", e.iron); put("magnesium", e.magnesium); put("zinc", e.zinc)
        put("vitaminA", e.vitaminA); put("vitaminC", e.vitaminC); put("vitaminD", e.vitaminD)
        put("vitaminB12", e.vitaminB12); put("vitaminE", e.vitaminE); put("vitaminK", e.vitaminK)
        put("folate", e.folate); put("omega3", e.omega3)
        put("servingSizeGrams", e.servingSizeGrams)
        if (e.servingUnitOptions.isNotEmpty()) {
            d.put("servingUnitOptions", JSONArray().apply {
                e.servingUnitOptions.forEach { option ->
                    put(JSONObject()
                        .put("unit", option.unit)
                        .put("gramsPerUnit", option.gramsPerUnit)
                        // An explicit receiver: a bare put() here is the meal-level helper above.
                        .also { json ->
                            option.quantity?.let { json.put("quantity", it) }
                            if (option.custom == true) json.put("custom", true)
                        })
                }
            })
        }
        e.selectedServingUnit?.let { d.put("selectedServingUnit", it) }
        put("selectedServingQuantity", e.selectedServingQuantity)
        e.customNote?.let { d.put("customNote", it) }
        if (e.progressiveMeal) d.put("progressiveMeal", true)
        if (e.ingredients.isNotEmpty()) {
            d.put("ingredients", JSONArray().apply {
                e.ingredients.forEach { ingredient ->
                    put(JSONObject()
                        .put("name", ingredient.name)
                        .put("grams", ingredient.grams)
                        .put("calories", ingredient.calories)
                        .put("protein", ingredient.protein)
                        .put("carbs", ingredient.carbs)
                        .put("fat", ingredient.fat)
                        .also { json -> ingredient.emoji?.let { json.put("emoji", it) } })
                }
            })
        }
        e.productMetadata?.let { d.put("productMetadata", productJson(it)) }
        return d
    }

    /** Barcode product details (#533), with the same keys as iOS. */
    private fun productJson(p: FoodProductMetadata): JSONObject = JSONObject().put("barcode", p.barcode).apply {
        p.packageQuantity?.let { put("packageQuantity", it) }
        p.ingredientsText?.let { put("ingredientsText", it) }
        if (p.allergens.isNotEmpty()) put("allergens", JSONArray(p.allergens))
        if (p.traces.isNotEmpty()) put("traces", JSONArray(p.traces))
        p.nutriScore?.let { put("nutriScore", it) }
        p.novaGroup?.let { put("novaGroup", it) }
        p.ecoScore?.let { put("ecoScore", it) }
        if (p.labels.isNotEmpty()) put("labels", JSONArray(p.labels))
        if (p.categories.isNotEmpty()) put("categories", JSONArray(p.categories))
        p.imageUrl?.let { put("imageUrl", it) }
        p.dataSource?.let { put("dataSource", it) }
    }

    // MARK: Decode

    /** True for both the custom scheme and the https App Link that carry a shared meal. */
    fun handles(uri: Uri): Boolean {
        if (uri.scheme == SCHEME && uri.host == HOST) return true
        return uri.scheme == "https" &&
            (uri.host == WEB_HOST || uri.host == "fud-ai.app") &&
            uri.path == WEB_PATH
    }

    /**
     * Parse a shared-meal link (custom scheme or https App Link) back into fresh [FoodEntry]
     * values (new ids, logged now).
     */
    fun meals(uri: Uri): List<FoodEntry>? {
        if (!handles(uri)) return null
        val encoded = uri.getQueryParameter("d") ?: return null
        val json = runCatching {
            val bytes = Base64.getUrlDecoder().decode(encoded)
            JSONObject(String(bytes, Charsets.UTF_8))
        }.getOrNull() ?: return null
        val mealsArr = json.optJSONArray("meals") ?: return null
        val entries = (0 until mealsArr.length()).mapNotNull { i ->
            mealsArr.optJSONObject(i)?.let(::entryFrom)
        }
        return entries.ifEmpty { null }
    }

    private fun entryFrom(d: JSONObject): FoodEntry? {
        val name = d.optString("name").takeIf { it.isNotEmpty() } ?: return null
        if (!d.has("calories")) return null
        fun dbl(k: String): Double? = if (d.has(k) && !d.isNull(k)) d.optDouble(k) else null
        val meal = runCatching { MealType.valueOf(d.optString("mealType").uppercase()) }
            .getOrDefault(MealType.currentMeal)
        val ingredients = d.optJSONArray("ingredients")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val itemName = item.optString("name").trim()
                val grams = dblFrom(item, "grams") ?: return@mapNotNull null
                if (itemName.isEmpty() || grams <= 0) return@mapNotNull null
                MealIngredient(
                    name = itemName,
                    grams = grams,
                    calories = item.optInt("calories"),
                    protein = dblFrom(item, "protein") ?: 0.0,
                    carbs = dblFrom(item, "carbs") ?: 0.0,
                    fat = dblFrom(item, "fat") ?: 0.0,
                    emoji = textFrom(item, "emoji")
                )
            }
        }.orEmpty()
        val servingUnitOptions = d.optJSONArray("servingUnitOptions")?.let { array ->
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val unit = item.optString("unit").trim()
                    val gramsPerUnit = dblFrom(item, "gramsPerUnit") ?: continue
                    if (unit.isEmpty() || gramsPerUnit <= 0.0) continue
                    add(
                        ServingUnitOption(
                            unit = unit,
                            gramsPerUnit = gramsPerUnit,
                            quantity = dblFrom(item, "quantity"),
                            custom = true.takeIf { item.optBoolean("custom") }
                        )
                    )
                }
            }
        }.orEmpty()
        return FoodEntry(
            name = name,
            calories = d.optInt("calories"),
            protein = d.optDouble("protein", 0.0),
            carbs = d.optDouble("carbs", 0.0),
            fat = d.optDouble("fat", 0.0),
            emoji = if (d.has("emoji")) d.optString("emoji") else null,
            source = FoodSource.MANUAL,
            mealType = meal,
            sugar = dbl("sugar"), addedSugar = dbl("addedSugar"), fiber = dbl("fiber"),
            saturatedFat = dbl("saturatedFat"), monounsaturatedFat = dbl("monounsaturatedFat"),
            polyunsaturatedFat = dbl("polyunsaturatedFat"), cholesterol = dbl("cholesterol"),
            caffeine = dbl("caffeine"), sodium = dbl("sodium"), potassium = dbl("potassium"), transFat = dbl("transFat"),
            supplementalNutrients = d.optJSONObject("supplementalNutrients")?.let { nutrients ->
                nutrients.keys().asSequence().mapNotNull { key ->
                    dblFrom(nutrients, key)?.let { key to it }
                }.toMap()
            }.orEmpty(),
            calcium = dbl("calcium"), iron = dbl("iron"), magnesium = dbl("magnesium"), zinc = dbl("zinc"),
            vitaminA = dbl("vitaminA"), vitaminC = dbl("vitaminC"), vitaminD = dbl("vitaminD"),
            vitaminB12 = dbl("vitaminB12"), vitaminE = dbl("vitaminE"), vitaminK = dbl("vitaminK"),
            folate = dbl("folate"), omega3 = dbl("omega3"),
            servingSizeGrams = dbl("servingSizeGrams"),
            servingUnitOptions = servingUnitOptions,
            selectedServingUnit = if (d.has("selectedServingUnit")) d.optString("selectedServingUnit") else null,
            selectedServingQuantity = dbl("selectedServingQuantity"),
            customNote = if (d.has("customNote")) d.optString("customNote") else null,
            progressiveMeal = d.optBoolean("progressiveMeal", false),
            ingredients = ingredients,
            productMetadata = d.optJSONObject("productMetadata")?.let(::productFrom)
        )
    }

    private fun productFrom(p: JSONObject): FoodProductMetadata {
        fun list(key: String): List<String> = p.optJSONArray(key)?.let { array ->
            (0 until array.length()).mapNotNull { index -> array.optString(index).takeIf { it.isNotEmpty() } }
        }.orEmpty()
        return FoodProductMetadata(
            barcode = textFrom(p, "barcode").orEmpty(),
            packageQuantity = textFrom(p, "packageQuantity"),
            ingredientsText = textFrom(p, "ingredientsText"),
            allergens = list("allergens"),
            traces = list("traces"),
            nutriScore = textFrom(p, "nutriScore"),
            novaGroup = if (p.has("novaGroup") && !p.isNull("novaGroup")) p.optInt("novaGroup") else null,
            ecoScore = textFrom(p, "ecoScore"),
            labels = list("labels"),
            categories = list("categories"),
            imageUrl = textFrom(p, "imageUrl"),
            dataSource = textFrom(p, "dataSource")
        )
    }

    private fun textFrom(json: JSONObject, key: String): String? =
        if (json.has(key) && !json.isNull(key)) json.optString(key).takeIf { it.isNotEmpty() } else null

    private fun dblFrom(json: JSONObject, key: String): Double? =
        if (json.has(key) && !json.isNull(key)) json.optDouble(key) else null
}
