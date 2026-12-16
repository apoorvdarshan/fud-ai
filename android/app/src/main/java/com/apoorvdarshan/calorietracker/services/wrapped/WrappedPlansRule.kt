package com.apoorvdarshan.calorietracker.services.wrapped

/**
 * The Plus & Pro pop-up after Wrapped: offered to someone with no plan while plans are on sale.
 * A check that could not be made (a failed RevenueCat refresh or offerings load, e.g. offline)
 * says nothing about the person, so the step is left for the next launch instead of being
 * skipped for good, as on iOS.
 */
object WrappedPlansRule {
    enum class Decision {
        /** Show the pop-up. */
        OFFER,
        /** Known not to apply (has a plan, nothing on sale, no billing): move past it for good. */
        SKIP,
        /** Couldn't tell: show nothing now and keep the step for the next launch. */
        NOT_NOW
    }

    fun decide(
        billingAvailable: Boolean,
        refreshed: Boolean,
        entitled: Boolean,
        offeringsLoaded: Boolean,
        hasPlans: Boolean
    ): Decision = when {
        // No billing in this build (no store): plans can never be bought here.
        !billingAvailable -> Decision.SKIP
        !refreshed -> Decision.NOT_NOW
        entitled -> Decision.SKIP
        !offeringsLoaded -> Decision.NOT_NOW
        hasPlans -> Decision.OFFER
        else -> Decision.SKIP
    }
}
