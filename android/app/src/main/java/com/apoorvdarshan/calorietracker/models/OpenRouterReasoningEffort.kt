package com.apoorvdarshan.calorietracker.models

import androidx.annotation.StringRes
import com.apoorvdarshan.calorietracker.R

enum class OpenRouterReasoningEffort(val value: String, @StringRes val labelRes: Int) {
    AUTO("auto", R.string.reasoning_effort_auto),
    NONE("none", R.string.reasoning_effort_none),
    MINIMAL("minimal", R.string.reasoning_effort_minimal),
    LOW("low", R.string.reasoning_effort_low),
    MEDIUM("medium", R.string.reasoning_effort_medium),
    HIGH("high", R.string.reasoning_effort_high),
    XHIGH("xhigh", R.string.reasoning_effort_xhigh),
    MAX("max", R.string.reasoning_effort_max);

    /** [autoEffort] is the catalog's effort for models whose own default thinks for too long. */
    fun requestOptions(
        compactRetry: Boolean,
        exclude: Boolean,
        structuredModel: String? = null,
        autoEffort: String? = null
    ): Map<String, Any>? {
        val options = mutableMapOf<String, Any>()
        if (exclude || compactRetry) options["exclude"] = true
        // Excluding reasoning only hides it from the response; it still uses output tokens.
        if (structuredModel?.let(::canDisableAnalysisReasoning) == true && (compactRetry || this == AUTO)) {
            options["effort"] = "none"
        }
        else if (compactRetry) options["effort"] = "low"
        else if (this != AUTO) options["effort"] = value
        else if (autoEffort != null) options["effort"] = autoEffort
        return options.takeIf { it.isNotEmpty() }
    }

    companion object {
        fun fromValue(value: String?) = entries.firstOrNull { it.value == value } ?: AUTO

        // OpenRouter's public catalog confirms "none" for these families. Do not
        // assume that arbitrary/mandatory reasoning models accept the override.
        private fun canDisableAnalysisReasoning(model: String): Boolean =
            model == "openrouter/free" ||
                model.substringBefore(':') in AIProvider.OPENROUTER.catalog.optionalReasoningModels
    }
}
