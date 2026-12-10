package com.apoorvdarshan.calorietracker.services.hosted

import com.apoorvdarshan.calorietracker.models.AIProvider

/**
 * Hosted AI (Plus/Pro) constants. Mirrors iOS `HostedAIConstants.swift`; the
 * store ids are the Google Play ones from `store/catalog/products.json`
 * (Play caps product ids at 40 chars, so they differ from the App Store ids).
 */
object HostedAiConstants {
    const val BASE_URL = "https://fud-ai.app/api/hosted-ai/v1"
    const val USER_ID_HEADER = "X-Fud-User-Id"

    /** Meal photos one hosted request may carry on the free scans (no plan). */
    const val FREE_SCAN_MAX_IMAGES = 3

    /** With Plus or Pro: the app's usual limit, the same as with the user's own key. */
    const val PLAN_MAX_IMAGES = AIProvider.DEFAULT_MEAL_PHOTO_LIMIT

    /**
     * Photos one hosted request may carry. The Worker applies the same limits to the plan it
     * verified and refuses a larger set before spending anything. Until RevenueCat has
     * answered no plan is known, so the free scans' limit applies.
     */
    fun maxImages(hasPlan: Boolean): Int = if (hasPlan) PLAN_MAX_IMAGES else FREE_SCAN_MAX_IMAGES

    /** The Worker caps each Coach tool result at 64 KiB of JSON; stay under it with room for the wrapper. */
    const val MAX_TOOL_RESULT_CHARS = 60_000

    /**
     * Hosted actions someone without a plan gets, once, for one-shot analysis (a photo or
     * a description in, an estimate out). Coach, transcription and live voice need a plan.
     * Matches the Worker's `HOSTED_AI_FREE_ACTIONS`; the Worker is what enforces it.
     */
    const val FREE_ACTIONS = 3

    /** The "day" the Worker counts free actions under. It is not a date and never rolls over. */
    const val FREE_USAGE_DAY = "free-scans"

    const val PLUS_ENTITLEMENT = "plus"
    const val PRO_ENTITLEMENT = "pro"
    const val PLUS_OFFERING = "plus"
    const val PRO_OFFERING = "pro"

    /** Consumable credit packs, in display order. Spent after the daily pool, only while a plan is active. */
    val CREDIT_PACKS: List<CreditPack> = listOf(
        CreditPack("credits_50", 50),
        CreditPack("credits_150", 150),
        CreditPack("credits_400", 400)
    )

    const val TERMS_URL = "https://fud-ai.app/terms.html"
    const val PRIVACY_URL = "https://fud-ai.app/privacy.html"
    private const val PACKAGE_NAME = "com.apoorvdarshan.calorietracker"

    /** Google Play's subscription center, deep-linked to the active subscription when known. */
    fun manageSubscriptionsUrl(subscriptionId: String?): String =
        if (subscriptionId.isNullOrBlank()) {
            "https://play.google.com/store/account/subscriptions"
        } else {
            "https://play.google.com/store/account/subscriptions?sku=$subscriptionId&package=$PACKAGE_NAME"
        }
}

data class CreditPack(val productId: String, val credits: Int)

/** How AI requests are powered. Stored as `aiAccessMode` (same key and values as iOS). */
enum class AiAccessMode(val storageValue: String) {
    BYOK("byok"),
    HOSTED("hosted");

    companion object {
        fun fromStorage(raw: String?): AiAccessMode = entries.firstOrNull { it.storageValue == raw } ?: BYOK
    }
}

enum class HostedPlan(val wireValue: String, val dailyLimit: Int) {
    NONE("none", 0),
    PLUS("plus", 30),
    PRO("pro", 60);

    companion object {
        fun fromWire(raw: String?): HostedPlan? = entries.firstOrNull { it.wireValue == raw }
    }
}

enum class BillingPeriod { MONTHLY, YEARLY }
