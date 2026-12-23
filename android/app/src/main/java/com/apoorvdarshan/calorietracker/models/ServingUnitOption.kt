package com.apoorvdarshan.calorietracker.models

import kotlinx.serialization.Serializable
import java.text.DecimalFormatSymbols
import java.util.Locale

@Serializable
data class ServingUnitOption(
    val unit: String,
    val gramsPerUnit: Double,
    val quantity: Double? = null,
    /** True for a unit the user typed (#843). The AI and the food databases name theirs in English. */
    val custom: Boolean? = null
) {
    val id: String get() = normalizedUnit

    val normalizedUnit: String
        get() = unit.trim().lowercase(Locale.US)

    val isGramUnit: Boolean
        get() = normalizedUnit in setOf("g", "gram", "grams")

    val isValid: Boolean
        get() = normalizedUnit.isNotEmpty() && gramsPerUnit > 0

    fun quantityFor(totalGrams: Double): Double {
        quantity?.takeIf { it > 0 }?.let { return it }
        return if (gramsPerUnit > 0) totalGrams / gramsPerUnit else totalGrams
    }

    /**
     * The unit for [quantity], with an English plural. A unit the user typed stays as typed when
     * the app isn't in English, because "2 Bechers" is wrong.
     */
    fun displayUnit(quantity: Double?, appIsEnglish: Boolean = Locale.getDefault().language == "en"): String {
        if (quantity == null || kotlin.math.abs(quantity - 1.0) <= 0.0001) return unit
        if (custom == true && !appIsEnglish) return unit
        val name = normalizedUnit
        return when {
            name in setOf("g", "gram", "grams", "kg", "mg", "ml", "l", "oz", "fl oz", "tbsp", "tsp") -> unit
            listOf("ss", "x", "ch", "sh").any(name::endsWith) -> "${unit}es"
            name.endsWith("s") -> unit
            name.endsWith("y") && listOf("ay", "ey", "oy", "uy").none(name::endsWith) -> "${unit.dropLast(1)}ies"
            else -> "${unit}s"
        }
    }

    companion object {
        const val MAX_NAME_LENGTH = 24

        val grams = ServingUnitOption(unit = "g", gramsPerUnit = 1.0)

        /** A unit the user typed, or null when the name or weight can't be one. Grams are always there. */
        fun customUnit(name: String, grams: Double): ServingUnitOption? =
            ServingUnitOption(unit = name.trim().take(MAX_NAME_LENGTH), gramsPerUnit = grams, custom = true)
                .takeIf { it.isValid && !it.isGramUnit && grams.isFinite() }

        /** [options] with [unit] first, so it survives the four that are kept. It replaces one of the same name. */
        fun adding(unit: ServingUnitOption, options: List<ServingUnitOption>): List<ServingUnitOption> =
            listOf(unit) + options.filter { it.id != unit.id }

        /**
         * The unit a food opens with. "Default to Grams" is for new foods: one that was logged or
         * saved before keeps its unit (#843).
         */
        fun openingUnitId(
            selected: String?,
            options: List<ServingUnitOption>,
            prefersGrams: Boolean,
            isNewFood: Boolean
        ): String = initialUnitId(
            preferredUnit = selected.takeUnless { prefersGrams && isNewFood },
            options = options,
            defaultToGrams = prefersGrams
        )

        /**
         * The weight of a typed amount; null when it isn't one. Text that only shows [current]
         * rounded ("0.67" of a 150 g unit is 100 g) keeps the exact weight.
         */
        fun gramsFor(typed: String, unit: ServingUnitOption, current: Double): Double? {
            val quantity = ServingAmountExpression.evaluate(typed)?.takeIf { it > 0 } ?: return null
            if (unit.gramsPerUnit > 0 && typed == formatQuantity(current / unit.gramsPerUnit)) return current
            return quantity * unit.gramsPerUnit
        }

        /**
         * Internal unit for a system-health restore whose nutrition totals are
         * known but whose original food mass is not. Its numeric basis is a
         * serving count, never a gram measurement.
         */
        fun loggedServing(quantity: Double = 1.0) =
            ServingUnitOption(unit = "serving", gramsPerUnit = 1.0, quantity = quantity)

        fun normalizedOptions(options: List<ServingUnitOption>, totalGrams: Double): List<ServingUnitOption> {
            val seen = mutableSetOf<String>()
            val normalized = mutableListOf<ServingUnitOption>()
            for (raw in options) {
                val option = if (raw.quantity == null && raw.gramsPerUnit > 0) {
                    raw.copy(quantity = totalGrams / raw.gramsPerUnit)
                } else {
                    raw
                }
                if (!option.isValid || option.isGramUnit || option.id in seen) continue
                seen.add(option.id)
                normalized.add(option)
            }
            return normalized.take(4)
        }

        fun pickerOptions(options: List<ServingUnitOption>): List<ServingUnitOption> {
            val seen = mutableSetOf(grams.id)
            val nonGram = options.filter { option ->
                option.isValid && !option.isGramUnit && seen.add(option.id)
            }
            return listOf(grams) + nonGram
        }

        fun optionMatching(id: String, options: List<ServingUnitOption>): ServingUnitOption =
            pickerOptions(options).firstOrNull { it.id == id } ?: grams

        fun initialUnitId(
            preferredUnit: String?,
            options: List<ServingUnitOption>,
            defaultToGrams: Boolean = false
        ): String {
            val pickerOptions = pickerOptions(options)
            val preferredId = preferredUnit?.trim()?.lowercase(Locale.US)
            if (preferredId != null && pickerOptions.any { it.id == preferredId }) return preferredId
            if (defaultToGrams) return grams.id
            return options.firstOrNull()?.id ?: grams.id
        }

        fun initialQuantityText(
            totalGrams: Double,
            selectedUnitId: String,
            selectedQuantity: Double?,
            options: List<ServingUnitOption>
        ): String {
            val option = optionMatching(selectedUnitId, options)
            if (selectedQuantity != null && selectedQuantity > 0 && !option.isGramUnit) {
                return formatQuantity(selectedQuantity)
            }
            val quantity = if (option.gramsPerUnit > 0) totalGrams / option.gramsPerUnit else totalGrams
            return formatQuantity(quantity)
        }

        fun formatQuantity(value: Double): String {
            if (value == value.toInt().toDouble()) return value.toInt().toString()
            val formatted = if (kotlin.math.abs(value) < 10) {
                String.format(Locale.US, "%.2f", value)
            } else {
                String.format(Locale.US, "%.1f", value)
            }
            return formatted.trimEnd('0').trimEnd('.')
        }

        fun parseQuantity(value: String, locale: Locale = Locale.getDefault()): Double? {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) return null
            trimmed.toDoubleOrNull()?.let { return it }

            if (trimmed.contains(',') && !trimmed.contains('.')) {
                trimmed.replace(',', '.').toDoubleOrNull()?.let { return it }
            }

            val symbols = DecimalFormatSymbols.getInstance(locale)
            val decimal = symbols.decimalSeparator
            if (decimal == '.' || !trimmed.contains(decimal)) return null

            var normalized = trimmed
            val grouping = symbols.groupingSeparator
            if (grouping != decimal) {
                normalized = normalized.replace(grouping.toString(), "")
            }
            normalized = normalized.replace(decimal, '.')
            return normalized.toDoubleOrNull()
        }
    }
}
