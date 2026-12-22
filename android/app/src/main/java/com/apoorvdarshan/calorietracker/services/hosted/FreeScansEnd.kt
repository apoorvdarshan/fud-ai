package com.apoorvdarshan.calorietracker.services.hosted

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource

/** What the top of the paywall says. */
sealed interface PaywallHeadline {
    data object Plans : PaywallHeadline

    /** The free scans are used up. [meals] is how many meals were logged with AI, null when too few to mention. */
    data class FreeScansDone(val meals: Int?) : PaywallHeadline
}

/**
 * @param needsPlan RevenueCat has answered that there is no plan.
 * @param offersOwnKey the paywall shows the way out to an own key, which the text mentions.
 * @param aiMeals [aiMealCount] of the diary.
 */
fun paywallHeadline(needsPlan: Boolean, freeScansLeft: Int, offersOwnKey: Boolean, aiMeals: Int): PaywallHeadline =
    if (needsPlan && freeScansLeft <= 0 && offersOwnKey) PaywallHeadline.FreeScansDone(aiMeals.takeIf { it >= 2 })
    else PaywallHeadline.Plans

/** Meals logged with AI, from a photo or a description. */
fun aiMealCount(entries: List<FoodEntry>): Int = entries.count {
    when (it.source) {
        FoodSource.SNAP_FOOD, FoodSource.NUTRITION_LABEL, FoodSource.TEXT_INPUT -> true
        FoodSource.BARCODE, FoodSource.MANUAL -> false
    }
}

/**
 * Whether a scan used the last free one: there were [before] when it started (null when nothing
 * was scanned) and there are [now]. Someone who ran out earlier starts at 0, so never again.
 */
fun usedLastFreeScan(before: Int?, now: Int): Boolean = before != null && before > 0 && now <= 0

/**
 * Whether the paywall opens by itself, once, after the food of that scan is logged.
 *
 * @param needsPlan [hostedNeedsPlan]: false on an own key, with a plan, and before RevenueCat has answered.
 * @param hasPrices the plans are loaded; it is never opened to a spinner.
 * @param ratingAsked logging this food also asks for a rating, and only one of them may show.
 */
fun opensPaywallAfterLastFreeScan(
    before: Int?,
    now: Int,
    needsPlan: Boolean,
    hasPrices: Boolean,
    ratingAsked: Boolean,
    alreadyDone: Boolean
): Boolean = usedLastFreeScan(before, now) && needsPlan && hasPrices && !ratingAsked && !alreadyDone
