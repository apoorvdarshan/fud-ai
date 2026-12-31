package com.apoorvdarshan.calorietracker.ui.hosted

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressReporter
import com.apoorvdarshan.calorietracker.services.ai.FoodAnalysis
import com.apoorvdarshan.calorietracker.services.hosted.*
import com.apoorvdarshan.calorietracker.testing.FudAITestState
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.home.HomeScreen
import com.apoorvdarshan.calorietracker.ui.home.HomeViewModel
import com.apoorvdarshan.calorietracker.ui.navigation.AppNavigator
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.apoorvdarshan.calorietracker.ui.theme.FudAITheme
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PackageType
import com.revenuecat.purchases.PresentedOfferingContext
import com.revenuecat.purchases.models.Period
import com.revenuecat.purchases.models.Price
import com.revenuecat.purchases.models.TestStoreProduct
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/**
 * The real Home, result sheet, diary and paywall around the last free scan. The AI answer, the
 * count the server reports and the store are stand-ins; nothing leaves the device.
 */
class LastFreeScanUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val actual get() = (context.applicationContext as FudAIApp).container
    private val prefs get() = actual.prefs
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val router = HostedUiRouter()
    private val otherDialog = mutableStateOf(false)
    private lateinit var quota: HostedQuotaStore
    private lateinit var container: AppContainer
    private lateinit var home: HomeViewModel

    @Before fun prepare() {
        FudAITestState.reset()
        runBlocking {
            prefs.setAiAccessMode(AiAccessMode.HOSTED)
            prefs.setReviewPromptedAfterFirstLog(true)
            prefs.setHideVoiceShortcut(true)
            actual.foodRepository.addEntry(
                FoodEntry(name = "Toast", calories = 200, protein = 6.0, carbs = 30.0, fat = 5.0, source = FoodSource.SNAP_FOOD)
            )
        }
        quota = HostedQuotaStore(
            object : QuotaSnapshotPersistence {
                override fun load() = HostedQuotaSnapshot.encode(freeScans(used = 2))
                override fun save(value: String) = Unit
            },
            scope
        ) { quota.snapshot.value!! }
        val billing = spyk(BillingManager(scope, quota))
        every { billing.isAvailable } returns true
        coEvery { billing.refreshCustomerInfo() } returns true
        val offerings = billing.state<OfferingsState>("_offerings")
        // As in the app, nothing has loaded the prices before the last scan starts.
        coEvery { billing.loadOfferings() } answers {
            OfferingsState.Loaded(HostedCatalog(listOf(yearly()), emptyList())).also { offerings.value = it }
        }
        billing.state<HostedEntitlement>("_entitlement").value = HostedEntitlement(loaded = true)
        val navigator = AppNavigator().apply { currentRoute.value = FudAIRoutes.HOME }
        container = spyk(actual)
        every { container.backgroundServicesEnabled } returns true
        every { container.hostedQuota } returns quota
        every { container.billing } returns billing
        every { container.hostedUi } returns router
        every { container.navigator } returns navigator
        every { container.hostedAccess } returns
            HostedAiAccess(mockk(), { billing.entitlement.value }, { quota.freeActionsRemaining })
        every { container.analyzeFoodText } returns ::lastFreeScan
        compose.setContent {
            FudAITheme {
                HomeScreen(container)
                HostedUiHost(container)
                if (otherDialog.value) FudGlassDialog(onDismissRequest = {}) { Text(OTHER) }
            }
        }
        compose.runOnIdle {
            home = ViewModelProvider(compose.activity, HomeViewModel.Factory(container))[HomeViewModel::class.java]
        }
    }

    @After fun cleanUp() = scope.cancel()

    @Test fun loggingItsFoodOpensThePlansOnceWithWhatWasLogged() {
        scan()
        assertNull(router.prompt.value)
        log()
        letHomeTakeTheFocusBack()
        waitFor(mealsLogged(2))
        compose.onNodeWithText(context.getString(R.string.hosted_free_done_body)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.hosted_use_own_key)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.hosted_paywall_title)).assertDoesNotExist()
        compose.onNode(hasText("Free scans left", substring = true)).assertDoesNotExist()
        screenshot("last-free-scan-paywall")
        compose.runOnIdle { router.dismiss() }

        // Not again, even if the account were given free scans once more.
        quota.apply(freeScans(used = 2), quota.nextRequestSequence())
        scan()
        log()
        assertNothingOpens()
    }

    @Test fun cancellingTheResultOpensNothing() {
        scan()
        compose.onNodeWithText(context.getString(R.string.action_cancel)).performClick()
        assertNothingOpens()
        assertFalse(runBlocking { prefs.lastFreeScanHandled.first() })
    }

    @Test fun somethingElseOnScreenLetsTheMomentPass() {
        scan()
        log()
        compose.runOnIdle { otherDialog.value = true }
        waitFor(OTHER)
        assertNothingOpens()
        compose.runOnIdle { otherDialog.value = false }
        assertNothingOpens()
        compose.waitUntil(5_000) { runBlocking { prefs.lastFreeScanHandled.first() } }
        // The next try opens the same plans.
        compose.runOnIdle { router.show(HostedPrompt.Paywall) }
        waitFor(mealsLogged(2))
    }

    @Test fun theRatingPromptComesAloneWhenThisIsTheFirstLoggedFood() {
        runBlocking { prefs.setReviewPromptedAfterFirstLog(false) }
        scan()
        log()
        assertNothingOpens()
    }

    @Test fun anOwnKeyKeepsThePlansAway() {
        scan()
        // What the app does by itself when an own provider is set up and the free scans end.
        runBlocking { prefs.setAiAccessMode(AiAccessMode.BYOK) }
        log()
        assertNothingOpens()
    }

    private fun scan() {
        compose.runOnIdle { home.analyzeText("two eggs") }
        waitFor(context.getString(R.string.action_log))
    }

    private fun log() {
        compose.onNodeWithText(context.getString(R.string.action_log)).performClick()
        compose.waitUntil(10_000) { home.ui.value.pendingAnalysis == null && !home.ui.value.foodSaveInProgress }
    }

    /**
     * Home counts 0.8 s on the test clock, but the closing sheet gives the focus back in real time.
     * On a slow emulator the test clock can win, so it runs slower than real time until then.
     */
    private fun letHomeTakeTheFocusBack() {
        compose.mainClock.autoAdvance = false
        repeat(200) {
            if (!compose.activity.hasWindowFocus()) {
                compose.mainClock.advanceTimeByFrame()
                Thread.sleep(50)
            }
        }
        compose.mainClock.autoAdvance = true
    }

    /** Longer than Home waits before it opens the plans. */
    private fun assertNothingOpens() {
        val end = compose.mainClock.currentTime + 2_500
        compose.waitUntil(20_000) { compose.mainClock.currentTime >= end || router.prompt.value != null }
        assertNull(router.prompt.value)
    }

    @Suppress("unused")
    private suspend fun lastFreeScan(description: String, progress: AnalysisProgressReporter): FoodAnalysis {
        quota.apply(freeScans(used = 3), quota.nextRequestSequence())
        return FoodAnalysis(name = "Eggs", calories = 150, protein = 12.0, carbs = 1.0, fat = 10.0, servingSizeGrams = 100.0)
    }

    private fun freeScans(used: Int) =
        HostedQuotaSnapshot("none", HostedAiConstants.FREE_USAGE_DAY, used, HostedAiConstants.FREE_ACTIONS, 0)

    private fun mealsLogged(count: Int) = context.resources.getQuantityString(R.plurals.hosted_free_done_title, count, count)

    private fun yearly(): PlanOption {
        val product = TestStoreProduct(
            id = "plus:yearly", name = "Plus", title = "Plus", description = "",
            price = Price("$39.99", 39_990_000, "USD"), period = Period.create("P1Y")
        )
        return PlanOption(
            HostedPlan.PLUS, BillingPeriod.YEARLY,
            Package("\$rc_annual", PackageType.ANNUAL, product, PresentedOfferingContext("plus"))
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> BillingManager.state(name: String): MutableStateFlow<T> =
        BillingManager::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this) as MutableStateFlow<T>

    private fun waitFor(text: String) =
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun screenshot(name: String) {
        compose.waitForIdle()
        val directory = File(context.getExternalFilesDir(null), "screenshots").apply { mkdirs() }
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }

    private companion object {
        const val OTHER = "Something else"
    }
}
