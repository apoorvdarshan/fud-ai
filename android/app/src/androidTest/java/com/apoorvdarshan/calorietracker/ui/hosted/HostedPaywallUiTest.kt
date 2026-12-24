package com.apoorvdarshan.calorietracker.ui.hosted

import android.graphics.Bitmap
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.android.billingclient.api.ProductDetails
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.fudaiDataStore
import com.apoorvdarshan.calorietracker.services.hosted.*
import com.apoorvdarshan.calorietracker.testing.FudAITestState
import com.apoorvdarshan.calorietracker.ui.components.HostedUpdateInviteHost
import com.apoorvdarshan.calorietracker.ui.navigation.AppNavigator
import com.apoorvdarshan.calorietracker.ui.onboarding.FinalPlansOffer
import com.apoorvdarshan.calorietracker.ui.onboarding.OnboardingViewModel
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PackageType
import com.revenuecat.purchases.PresentedOfferingContext
import com.revenuecat.purchases.models.*
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

private const val PURCHASE = "hostedPaywall.purchase"

/**
 * Actual production popup, router, paywall and preference persistence. Only billing I/O and
 * unrelated background services are replaced. There is no free trial, so the plans are what
 * Play returns without one. No purchase, network call or personal device is involved.
 */
class HostedPaywallUiTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val actual get() = (context.applicationContext as FudAIApp).container
    private val prefs get() = actual.prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val viewModels = ViewModelStore()
    private lateinit var entitlement: MutableStateFlow<HostedEntitlement>
    private lateinit var offerings: MutableStateFlow<OfferingsState>
    private val generation = mutableStateOf(0)
    private val completedPromptChecks = AtomicInteger()
    private lateinit var billing: BillingManager
    private lateinit var container: AppContainer
    private lateinit var router: HostedUiRouter

    @Before fun prepare() {
        FudAITestState.reset()
        runBlocking {
            // Existing upgraded user: onboarding was completed before this campaign.
            prefs.setHasSeenHostedUpsellPrompt(false)
        }
        router = HostedUiRouter()
        billing = spyk(BillingManager(scope, mockk()))
        every { billing.isAvailable } returns true
        // Seed the actual backing flows, rather than mocking their public getters:
        // Kotlin reads backing fields directly inside BillingManager's computed properties.
        entitlement = billingState("_entitlement")
        offerings = billingState("_offerings")
        entitlement.value = HostedEntitlement(loaded = true)
        coEvery { billing.refreshCustomerInfo() } returns true
        coEvery { billing.loadOfferings() } answers { offerings.value }
        coEvery { billing.loadProducts(any()) } returns emptyList()
        container = mockk()
        every { container.prefs } returns prefs
        // Onboarding picks its first units from the phone's region.
        every { container.appContext } returns instrumentation.targetContext.applicationContext
        every { container.billing } returns billing
        every { container.hostedUi } returns router
        // The paywall shows the free scans that are left; nothing is fetched for it.
        every { container.hostedQuota } returns actual.hostedQuota
        // No screen is up in these tests, so the paywall offers no way out to Settings.
        every { container.navigator } returns AppNavigator()
        every { container.keyStore } returns actual.keyStore
        // Onboarding also offers the provider sign-ins and, in debug builds, the weight study.
        every { container.aiSignIn } returns actual.aiSignIn
        every { container.weightStudy } returns actual.weightStudy
        every { container.voiceAssistant.isActive } returns false
        catalog()
    }

    @After fun cleanUp() {
        instrumentation.runOnMainSync { viewModels.clear() }
        scope.cancel()
    }

    @Test fun existingNeverSubscribedUserGetsPaidPlansInviteAndActualStoreTerms() {
        render()
        waitFor(R.string.hosted_upsell_cta)
        compose.onNodeWithText(text(R.string.hosted_upsell_title)).assertIsDisplayed()
        screenshot("existing-user-hosted-plans-popup")
        compose.onNodeWithText(text(R.string.hosted_upsell_cta)).performClick()
        assertYearlyPaywall()
        screenshot("existing-user-plus-paywall")
        // Pro is no longer sold: only someone who has it still sees its card.
        compose.onNodeWithText(text(R.string.hosted_plan_pro)).assertDoesNotExist()
        assertTrue(runBlocking { prefs.hasSeenHostedUpsellPrompt.first() })
    }

    @Test fun newUserStartingFreeIsOfferedThePlansOnlyAsOnboardingEnds() {
        runBlocking { prefs.clearAll() }
        render()
        // The production actions behind onboarding's Start Free card and its last button
        // use the same router.
        lateinit var vm: OnboardingViewModel
        instrumentation.runOnMainSync {
            vm = OnboardingViewModel(container)
            viewModels.put("onboarding", vm)
            vm.selectHostedSetup()
        }
        compose.waitForIdle()
        // Starting free needs no plan, so nothing is offered yet.
        assertNull(router.prompt.value)
        instrumentation.runOnMainSync { vm.finish {} }
        assertYearlyPaywall()
        compose.onNodeWithText(text(R.string.hosted_upsell_cta)).assertDoesNotExist()
        screenshot("new-user-paywall")
        // Closing the plans, bought or not, lets onboarding go on into the app.
        compose.runOnIdle { router.dismiss() }
        compose.waitUntil(5_000) { vm.ui.value.finalPlans == FinalPlansOffer.CLOSED }
    }

    @Test fun freshOnboardingCompletionDoesNotShowAnExistingUserPopup() {
        runBlocking {
            prefs.clearAll()
            prefs.setOnboardingCompleted(true)
            prefs.setHasSeenProductHuntLaunchPrompt(true)
        }
        render()
        settlePrompt()
        assertNoInvite()
        assertTrue(runBlocking { prefs.hasSeenHostedUpsellPrompt.first() })
        // Fresh users can still get the offer by opening the paywall themselves.
        compose.runOnIdle { router.show(HostedPrompt.Paywall) }
        assertYearlyPaywall()
    }

    @Test fun plansUnavailableAtFirstLaunchKeepThePopupForTheNextLaunch() {
        offerings.value = OfferingsState.Failed
        render()
        settlePrompt()
        coVerify(exactly = 1) { billing.loadOfferings() }
        assertNoInvite()
        assertFalse(runBlocking { prefs.hasSeenHostedUpsellPrompt.first() })
        catalog()
        relaunchPrompt()
        waitFor(R.string.hosted_upsell_cta)
        compose.onNodeWithText(text(R.string.hosted_upsell_title)).assertIsDisplayed()
    }

    @Test fun failedBillingRefreshDoesNotConsumeThePopup() {
        coEvery { billing.refreshCustomerInfo() } returns false
        render()
        settlePrompt()
        coVerify(exactly = 1) { billing.refreshCustomerInfo() }
        coVerify(exactly = 0) { billing.loadOfferings() }
        assertNoInvite()
        assertFalse(runBlocking { prefs.hasSeenHostedUpsellPrompt.first() })
        coEvery { billing.refreshCustomerInfo() } returns true
        relaunchPrompt()
        waitFor(R.string.hosted_upsell_cta)
    }

    @Test fun dismissedPopupDoesNotRepeatOnNextLaunch() {
        render()
        waitFor(R.string.hosted_upsell_cta)
        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        relaunchPrompt()
        settlePrompt()
        assertNoInvite()
        assertTrue(runBlocking { prefs.hasSeenHostedUpsellPrompt.first() })
    }

    @Test fun activeSubscriberGetsNoPopupAndCannotBuyTheSamePlanAgain() {
        entitlement.value = HostedEntitlement(
            plan = HostedPlan.PLUS, subscriptionId = "plus", basePlanId = "yearly",
            isPlayStore = true, loaded = true
        )
        render()
        settlePrompt()
        assertNoInvite()
        compose.runOnIdle { router.show(HostedPrompt.Paywall) }
        // Plus is the only plan on sale, and yearly is the one they have.
        waitForPurchaseButton(text(R.string.hosted_cta_current))
        compose.onNodeWithTag(PURCHASE).assertIsNotEnabled()
        compose.onNodeWithText(text(R.string.hosted_current_plan)).assertIsSelected()
        compose.onNodeWithText(text(R.string.hosted_plan_pro)).assertDoesNotExist()
    }

    @Test fun closingThePastTrialCampaignDoesNotSuppressTheInvite() {
        runBlocking {
            context.fudaiDataStore.edit {
                it[booleanPreferencesKey("hasSeenHostedUpsellPrompt.yearly-trial-2026-11")] = true
            }
        }
        render()
        waitFor(R.string.hosted_upsell_cta)
        compose.onNodeWithText(text(R.string.hosted_upsell_title)).assertIsDisplayed()
    }

    @Test fun choosingAPeriodChangesWhatIsCharged() {
        // Avoid the separate invite while testing period selection in the open paywall.
        runBlocking { prefs.setHasSeenHostedUpsellPrompt(true) }
        render()
        compose.runOnIdle { router.show(HostedPrompt.Paywall) }
        assertYearlyPaywall()
        compose.onNodeWithText(text(R.string.hosted_period_monthly)).performClick()
        assertSubscribes("₹899.00", R.string.hosted_per_month)
        compose.onNodeWithText(text(R.string.hosted_period_yearly)).performClick()
        assertYearlyPaywall()
    }

    @Test fun bothPeriodsShowTheirPricesWithYearlyChosen() {
        runBlocking { prefs.setHasSeenHostedUpsellPrompt(true) }
        render()
        compose.runOnIdle { router.show(HostedPrompt.Paywall) }
        assertYearlyPaywall()
        // One node per card: what is read out together is what belongs together.
        compose.onNodeWithText(text(R.string.hosted_period_yearly)).assertIsSelected()
            .assert(hasText("₹6,800.00")).assert(hasText(text(R.string.hosted_per_year)))
            .assert(hasText("≈ ₹567 ${text(R.string.hosted_per_month)}"))
            .assert(hasText(context.getString(R.string.hosted_save_percent, 37)))
        compose.onNodeWithText(text(R.string.hosted_period_monthly)).assertIsNotSelected()
            .assert(hasText("₹899.00")).assert(hasText(text(R.string.hosted_per_month)))
    }

    @Test fun someoneOnProSeesItAsARowAndCanSwitchToPlus() {
        runBlocking { prefs.setHasSeenHostedUpsellPrompt(true) }
        entitlement.value = HostedEntitlement(
            plan = HostedPlan.PRO, subscriptionId = "pro", basePlanId = "yearly",
            isPlayStore = true, loaded = true
        )
        render()
        compose.runOnIdle { router.show(HostedPrompt.Paywall) }
        waitForPurchaseButton(text(R.string.hosted_cta_switch))
        compose.onNodeWithTag(PURCHASE).assertIsEnabled()
        compose.onNodeWithText(text(R.string.hosted_plan_pro)).assertIsDisplayed()
            .assert(hasText(text(R.string.hosted_current_plan))).assertHasNoClickAction()
        compose.onNodeWithText(text(R.string.hosted_period_yearly)).assertIsSelected().assert(hasText("₹6,800.00"))
        screenshot("pro-subscriber-paywall")
    }

    @Test fun expiredSubscriberWithHostedStillSelectedGetsThePaidPlansInviteOnce() {
        runBlocking { prefs.setAiAccessMode(AiAccessMode.HOSTED) }
        entitlement.value = HostedEntitlement(loaded = true)
        render()
        waitFor(R.string.hosted_upsell_cta)
        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        assertEquals(AiAccessMode.HOSTED, runBlocking { prefs.aiAccessMode.first() })
        assertTrue(runBlocking { prefs.hasSeenHostedUpsellPrompt.first() })
        relaunchPrompt()
        settlePrompt()
        assertNoInvite()
    }

    @Test fun directUpgradeSkipsUnseenLegacyPopupsAndShowsOnlyTheHostedInvite() {
        runBlocking {
            prefs.setHasSeenWhatsNewLiveVoice(false)
            prefs.setHasSeenMeetDeveloperPrompt(false)
            prefs.setHasSeenProductHuntLaunchPrompt(false)
        }
        render()
        waitFor(R.string.hosted_upsell_cta)
        compose.onNodeWithText(text(R.string.hosted_upsell_title)).assertIsDisplayed()
        compose.onNodeWithText(text(R.string.whats_new_next)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.action_cancel)).performClick()
        assertNoInvite()
        compose.onNodeWithText(text(R.string.post_update_meet_dev_title)).assertDoesNotExist()
        compose.onNodeWithText(text(R.string.post_update_product_hunt_title)).assertDoesNotExist()
        assertTrue(runBlocking { prefs.hasSeenHostedUpsellPrompt.first() })
    }

    private fun render() {
        compose.setContent {
            MaterialTheme {
                key(generation.value) {
                    HostedUpdateInviteHost(container, enabled = true, onEligibilityChecked = {
                        completedPromptChecks.incrementAndGet()
                    })
                }
                HostedUiHost(container)
            }
        }
    }

    private fun relaunchPrompt() {
        compose.runOnIdle {
            completedPromptChecks.set(0)
            generation.value++
        }
    }

    private fun settlePrompt() {
        compose.waitForIdle()
        // The production prompt waits 2.5 seconds before reading persisted state.
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
        compose.waitUntil(5_000) { completedPromptChecks.get() > 0 }
        compose.waitForIdle()
    }

    private fun assertNoInvite() {
        compose.onNodeWithText(text(R.string.hosted_upsell_cta)).assertDoesNotExist()
    }

    private fun assertYearlyPaywall() = assertSubscribes("₹6,800.00", R.string.hosted_per_year)

    /** The button and, right with it, what is charged. */
    private fun assertSubscribes(price: String, perUnit: Int) {
        val charged = context.getString(R.string.hosted_disclosure, price, text(perUnit))
        waitForText(charged)
        waitForPurchaseButton(context.getString(R.string.hosted_cta_subscribe, "Plus"))
        compose.onNodeWithTag(PURCHASE).assertIsDisplayed()
        compose.onNodeWithText(charged).assertIsDisplayed()
    }

    private fun text(id: Int) = context.getString(id)

    @Suppress("UNCHECKED_CAST")
    private fun <T> billingState(name: String): MutableStateFlow<T> =
        BillingManager::class.java.getDeclaredField(name).apply { isAccessible = true }.get(billing) as MutableStateFlow<T>

    private fun waitForPurchaseButton(title: String) {
        compose.waitUntil(10_000) {
            compose.onAllNodes(hasTestTag(PURCHASE) and hasText(title)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitFor(id: Int) = waitForText(text(id))
    private fun waitForText(value: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(value).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val directory = File(context.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private fun catalog() {
        offerings.value = OfferingsState.Loaded(HostedCatalog(
            plans = listOf(
                option(HostedPlan.PLUS, BillingPeriod.YEARLY, "₹6,800.00", 6_800_000_000),
                option(HostedPlan.PRO, BillingPeriod.YEARLY, "₹17,100.00", 17_100_000_000),
                option(HostedPlan.PLUS, BillingPeriod.MONTHLY, "₹899.00", 899_000_000),
                option(HostedPlan.PRO, BillingPeriod.MONTHLY, "₹1,999.00", 1_999_000_000)
            ), creditPacks = emptyList()
        ))
    }

    private fun option(plan: HostedPlan, period: BillingPeriod, formatted: String, micros: Long): PlanOption {
        val id = if (plan == HostedPlan.PLUS) "plus" else "pro"
        val baseId = if (period == BillingPeriod.YEARLY) "yearly" else "monthly"
        val price = Price(formatted, micros, "INR")
        val billingPeriod = Period.create(if (period == BillingPeriod.YEARLY) "P1Y" else "P1M")
        val paid = PricingPhase(billingPeriod, RecurrenceMode.INFINITE_RECURRING, null, price)
        val details = mockk<ProductDetails>()
        val base = GoogleSubscriptionOption(id, baseId, null, listOf(paid), emptyList(), details, "test-base")
        val options = SubscriptionOptions(listOf(base))
        val product = mockk<StoreProduct> {
            every { this@mockk.price } returns price
            every { this@mockk.period } returns billingPeriod
            every { this@mockk.id } returns "$id:$baseId"
            every { defaultOption } returns options.defaultOffer
        }
        return PlanOption(plan, period, Package(
            if (period == BillingPeriod.YEARLY) "\$rc_annual" else "\$rc_monthly",
            if (period == BillingPeriod.YEARLY) PackageType.ANNUAL else PackageType.MONTHLY,
            product, PresentedOfferingContext(id)
        ))
    }
}
