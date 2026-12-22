package com.apoorvdarshan.calorietracker.services

import com.apoorvdarshan.calorietracker.models.BarcodeLabelMemory
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.toReviewAnalysis
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis

/**
 * The barcode lookup order: Open Food Facts first, then the nutrition label the user saved for
 * that barcode (#485), then USDA FoodData Central when the user added their own key (#533).
 * Later sources are tried only when Open Food Facts has no product or no nutrition for the code.
 * Mirrors iOS BarcodeProductLookup.
 */
object BarcodeProductLookup {
    private const val PLACEHOLDER_PREFIX = "Barcode "

    /** Name for a product whose record has none, until [lookup] words it in the app's language. */
    internal fun placeholderName(barcode: String): String = PLACEHOLDER_PREFIX + barcode

    private fun FoodAnalysis.naming(fallbackName: (String) -> String): FoodAnalysis {
        val code = name.removePrefix(PLACEHOLDER_PREFIX)
        return if (code == name || !code.all(Char::isDigit)) this else copy(name = fallbackName(code))
    }

    sealed interface Outcome {
        val analysis: FoodAnalysis

        data class Product(val result: OpenFoodFactsService.LookupResult) : Outcome {
            override val analysis: FoodAnalysis get() = result.analysis
        }

        data class SavedLabel(val entry: FoodEntry) : Outcome {
            override val analysis: FoodAnalysis get() = entry.toReviewAnalysis()
        }
    }

    /**
     * Throws the Open Food Facts [OpenFoodFactsService.LookupException] when no later source has
     * the product, except that a key FoodData Central refuses is reported as a
     * [FoodDataCentralService.LookupException] so it can be fixed. Every barcode flow passes the
     * diary, so saved labels always come before USDA.
     */
    suspend fun lookup(
        barcode: String,
        usdaApiKey: String?,
        savedLabelEntries: suspend () -> List<FoodEntry>,
        openFoodFacts: suspend (String) -> OpenFoodFactsService.LookupResult = {
            OpenFoodFactsService.lookupWithImage(it)
        },
        foodDataCentral: suspend (barcode: String, apiKey: String) -> FoodAnalysis? = { code, key ->
            FoodDataCentralService.lookup(code, key)
        },
        fallbackName: (barcode: String) -> String = ::placeholderName
    ): Outcome {
        val openFoodFactsError = try {
            val product = openFoodFacts(barcode)
            return Outcome.Product(product.copy(analysis = product.analysis.naming(fallbackName)))
        } catch (error: OpenFoodFactsService.LookupException) {
            if (!BarcodeLabelMemory.allowsFallback(error.failure)) throw error
            error
        }

        BarcodeLabelMemory.latestLabelEntry(barcode, savedLabelEntries())?.let { return Outcome.SavedLabel(it) }

        val apiKey = usdaApiKey?.trim()?.takeIf { it.isNotEmpty() } ?: throw openFoodFactsError
        val usdaAnalysis = try {
            foodDataCentral(barcode, apiKey)
        } catch (error: FoodDataCentralService.LookupException) {
            if (error.failure == FoodDataCentralService.LookupFailure.INVALID_API_KEY) throw error
            null
        } ?: throw openFoodFactsError
        return Outcome.Product(OpenFoodFactsService.LookupResult(analysis = usdaAnalysis.naming(fallbackName), productImageBytes = null))
    }

    /**
     * The analysis for Add Ingredient, which shows only an error's message. A refused USDA key
     * has no message of its own, so it is rethrown with [keyRejectedMessage]; every other
     * failure passes through unchanged.
     */
    suspend fun ingredientAnalysis(keyRejectedMessage: String, lookup: suspend () -> Outcome): FoodAnalysis =
        try {
            lookup().analysis
        } catch (error: FoodDataCentralService.LookupException) {
            if (error.failure != FoodDataCentralService.LookupFailure.INVALID_API_KEY) throw error
            throw IllegalStateException(keyRejectedMessage, error)
        }
}
