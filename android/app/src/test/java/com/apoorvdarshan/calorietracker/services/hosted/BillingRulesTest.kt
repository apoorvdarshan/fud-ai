package com.apoorvdarshan.calorietracker.services.hosted

import com.apoorvdarshan.calorietracker.ui.hosted.offersOwnKeyLink
import com.apoorvdarshan.calorietracker.ui.hosted.yearlyPricePerMonth
import com.apoorvdarshan.calorietracker.ui.hosted.yearlySavingsPercent
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.revenuecat.purchases.models.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class BillingRulesTest {
    private val plusMonthly = HostedEntitlement(HostedPlan.PLUS, "plus", "monthly", isPlayStore = true, loaded = true)

    @Test
    fun planChangeDecidesTheReplacementPath() {
        assertEquals(PlanChange.NEW, planChange(HostedEntitlement(loaded = true), HostedPlan.PLUS, BillingPeriod.MONTHLY))
        assertEquals(PlanChange.CURRENT, planChange(plusMonthly, HostedPlan.PLUS, BillingPeriod.MONTHLY))
        assertEquals(PlanChange.UPGRADE, planChange(plusMonthly, HostedPlan.PRO, BillingPeriod.YEARLY))
        assertEquals(PlanChange.SWITCH, planChange(plusMonthly, HostedPlan.PLUS, BillingPeriod.YEARLY))
        val proYearly = HostedEntitlement(HostedPlan.PRO, "pro", "yearly", isPlayStore = true, loaded = true)
        assertEquals(PlanChange.SWITCH, planChange(proYearly, HostedPlan.PLUS, BillingPeriod.YEARLY))
    }

    @Test
    fun proIsOfferedOnlyToSomeoneWhoHasIt() {
        for (active in HostedPlan.entries) assertTrue(isPlanOffered(HostedPlan.PLUS, active))
        assertFalse(isPlanOffered(HostedPlan.PRO, HostedPlan.NONE))
        assertFalse(isPlanOffered(HostedPlan.PRO, HostedPlan.PLUS))
        assertTrue(isPlanOffered(HostedPlan.PRO, HostedPlan.PRO))
    }

    @Test
    fun onlyAPaidPlusMonthlyPlanThatWillNotRenewIsEnding() {
        val plus = HostedPlan.PLUS
        assertTrue(isEndingMonthlyPlan(plus, BillingPeriod.MONTHLY, willRenew = false, isTrial = false))
        assertFalse(isEndingMonthlyPlan(plus, BillingPeriod.MONTHLY, willRenew = true, isTrial = false))
        assertFalse(isEndingMonthlyPlan(plus, BillingPeriod.YEARLY, willRenew = false, isTrial = false))
        assertFalse(isEndingMonthlyPlan(plus, BillingPeriod.MONTHLY, willRenew = false, isTrial = true))
        // A plan whose period is unknown (a promotional grant) is never called monthly.
        assertFalse(isEndingMonthlyPlan(plus, null, willRenew = false, isTrial = false))
        // The note says "Plus" and leads to the Plus plans; Pro is no longer sold.
        assertFalse(isEndingMonthlyPlan(HostedPlan.PRO, BillingPeriod.MONTHLY, willRenew = false, isTrial = false))
        assertFalse(isEndingMonthlyPlan(HostedPlan.NONE, BillingPeriod.MONTHLY, willRenew = false, isTrial = false))
        // Nothing is ending until RevenueCat says so.
        assertNull(HostedEntitlement(loaded = true).endingMonthlyPlanExpiry)
        assertNull(plusMonthly.endingMonthlyPlanExpiry)
    }

    @Test
    fun thePaywallOffersAnOwnKeyOnlyWhereItChangesSomething() {
        fun offers(
            route: String? = FudAIRoutes.HOME,
            hasPlan: Boolean = false,
            isHosted: Boolean = true,
            ownKey: Boolean = false
        ) = offersOwnKeyLink(route, hasPlan, isHosted, ownProviderUsable = ownKey)

        // On hosted without a plan: always, whether or not a key is saved yet.
        assertTrue(offers())
        assertTrue(offers(ownKey = true))
        assertTrue(offers(route = FudAIRoutes.SETTINGS))
        assertTrue(offers(route = FudAIRoutes.COACH))
        // On a key of their own that is not set up, it leads to where it can be.
        assertTrue(offers(isHosted = false, ownKey = false))
        // Someone whose own key already works came to look at the plans: it would change nothing.
        assertFalse(offers(isHosted = false, ownKey = true))
        // A subscriber is here to change plans, not to leave.
        assertFalse(offers(hasPlan = true))
        assertFalse(offers(hasPlan = true, isHosted = false))
        // In onboarding the choice was just made, and Settings is not on screen yet.
        assertFalse(offers(route = FudAIRoutes.ONBOARDING))
        assertFalse(offers(route = FudAIRoutes.ONBOARDING, isHosted = false))
        assertFalse(offers(route = null))
    }

    @Test
    fun billingPeriodComesFromPackageTypeThenStorePeriodThenId() {
        assertEquals(BillingPeriod.MONTHLY, billingPeriodOf("\$rc_monthly", null, null, "plus:monthly"))
        assertEquals(BillingPeriod.YEARLY, billingPeriodOf("\$rc_annual", null, null, "x"))
        assertEquals(BillingPeriod.YEARLY, billingPeriodOf("pro_yearly", Period.Unit.YEAR, 1, "pro:yearly"))
        assertEquals(BillingPeriod.YEARLY, billingPeriodOf("pro_yearly", Period.Unit.MONTH, 12, "pro:annual-plan"))
        assertEquals(BillingPeriod.MONTHLY, billingPeriodOf("custom", null, null, "pro:monthly"))
        assertNull(billingPeriodOf("custom", Period.Unit.WEEK, 1, "pro:weekly"))
    }

    @Test
    fun yearlySavingsMatchesTheListPrices() {
        assertEquals(35, yearlySavingsPercent(8_990_000, "USD", 69_990_000, "USD"))
        assertEquals(25, yearlySavingsPercent(19_990_000, "USD", 179_990_000, "USD"))
        assertNull(yearlySavingsPercent(8_990_000, "USD", 69_990_000, "EUR"))
        assertNull(yearlySavingsPercent(8_990_000, "USD", 107_000_000, "USD"))
    }

    @Test
    fun yearlyPricePerMonthLooksLikeTheStorePrice() {
        val german = Locale.GERMANY
        assertEquals("$3.33", yearlyPricePerMonth("$39.99", 39_990_000, "USD", Locale.US))
        // Sign, digits and separators are the store's own, whatever language the app is in.
        assertEquals("3,33 €", yearlyPricePerMonth("39,99 €", 39_990_000, "EUR", german))
        assertEquals("3,33 €", yearlyPricePerMonth("39,99 €", 39_990_000, "EUR", Locale.US))
        assertEquals("$3.33", yearlyPricePerMonth("$39.99", 39_990_000, "USD", german))
        assertEquals("Rp 54.083", yearlyPricePerMonth("Rp 649.000,00", 649_000_000_000, "IDR", Locale.US))
        assertEquals("US$3.33", yearlyPricePerMonth("US$39.99", 39_990_000, "USD", Locale.forLanguageTag("en-IN")))
        // Cents say nothing about a large whole amount, and some currencies have none.
        assertEquals("₹567", yearlyPricePerMonth("₹6,800.00", 6_800_000_000, "INR", Locale.forLanguageTag("en-IN")))
        assertEquals("¥483", yearlyPricePerMonth("¥5,800", 5_800_000_000, "JPY", Locale.JAPAN))
        assertEquals("108 Kč", yearlyPricePerMonth("1 299,00 Kč", 1_299_000_000, "CZK", german))
        // Arabic digits only next to Arabic digits.
        val egypt = Locale.forLanguageTag("ar-EG")
        assertEquals("$3.33", yearlyPricePerMonth("$39.99", 39_990_000, "USD", egypt))
        assertEquals("٣٫٣٣ US$", yearlyPricePerMonth("٣٩٫٩٩ US$", 39_990_000, "USD", egypt))
        assertNull(yearlyPricePerMonth("$0.00", 0, "USD", Locale.US))
        assertNull(yearlyPricePerMonth("–", 39_990_000, "USD", Locale.US))
        assertNull(yearlyPricePerMonth("$39.99", 39_990_000, "?", Locale.US))
    }

    @Test
    fun aiAccessModeDefaultsToByok() {
        assertEquals(AiAccessMode.BYOK, AiAccessMode.fromStorage(null))
        assertEquals(AiAccessMode.HOSTED, AiAccessMode.fromStorage("hosted"))
        assertEquals(AiAccessMode.BYOK, AiAccessMode.fromStorage("unknown"))
    }

    @Test
    fun creditPacksMatchTheWorkerCatalog() {
        // web/hosted-ai-ledger.ts and store/catalog/products.json use the same Play ids.
        assertEquals(
            listOf("credits_50" to 50, "credits_150" to 150, "credits_400" to 400),
            HostedAiConstants.CREDIT_PACKS.map { it.productId to it.credits }
        )
    }
}
