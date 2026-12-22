package com.apoorvdarshan.calorietracker.debug

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.apoorvdarshan.calorietracker.FudAIApp
import com.apoorvdarshan.calorietracker.data.FoodRepository
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.services.hosted.BillingManager
import com.apoorvdarshan.calorietracker.services.hosted.BillingPeriod
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import com.apoorvdarshan.calorietracker.services.hosted.HostedCatalog
import com.apoorvdarshan.calorietracker.services.hosted.HostedEntitlement
import com.apoorvdarshan.calorietracker.services.hosted.HostedPlan
import com.apoorvdarshan.calorietracker.services.hosted.HostedQuotaSnapshot
import com.apoorvdarshan.calorietracker.services.hosted.HostedQuotaStore
import com.apoorvdarshan.calorietracker.services.hosted.OfferingsState
import com.apoorvdarshan.calorietracker.services.hosted.PlanOption
import com.apoorvdarshan.calorietracker.ui.hosted.CreditsContent
import com.apoorvdarshan.calorietracker.ui.hosted.HostedPaywallSheet
import com.apoorvdarshan.calorietracker.ui.hosted.sheetContainerColor
import com.apoorvdarshan.calorietracker.ui.theme.FudAITheme
import com.revenuecat.purchases.Package
import com.revenuecat.purchases.PackageType
import com.revenuecat.purchases.PresentedOfferingContext
import com.revenuecat.purchases.models.Period
import com.revenuecat.purchases.models.Price
import com.revenuecat.purchases.models.TestStoreProduct
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.math.roundToLong

/**
 * ADB-only: the real paywall with sample prices, for looking at the layout where Google Play
 * billing has none (an emulator). Compiled into the debug APK only, absent from release builds.
 *
 *   adb shell am start -n com.apoorvdarshan.calorietracker.debug/com.apoorvdarshan.calorietracker.debug.PaywallPreviewActivity --es state new
 *
 * state: new, freeDone (free scans used up, 12 meals logged), freeDoneShort (the same, nothing
 * logged), long (long prices), loading, unavailable, plus, plusmonthly, pro, credits (the
 * credit packs sheet)
 */
@OptIn(ExperimentalMaterial3Api::class)
class PaywallPreviewActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val state = intent.getStringExtra("state") ?: "new"
        val container = (application as FudAIApp).container
        val offerings = billingState<OfferingsState>(container.billing, "_offerings")
        val entitlement = billingState<HostedEntitlement>(container.billing, "_entitlement")
        val freeScansUsed = if (state.startsWith("freeDone")) HostedAiConstants.FREE_ACTIONS else 0
        privateField(HostedQuotaStore::class.java, "_snapshot").set(
            container.hostedQuota,
            MutableStateFlow(
                HostedQuotaSnapshot("none", HostedAiConstants.FREE_USAGE_DAY, freeScansUsed, HostedAiConstants.FREE_ACTIONS, 0)
            )
        )
        privateField(FoodRepository::class.java, "loggedEntries")
            .set(container.foodRepository, flowOf(if (state == "freeDone") sampleMeals(12) else emptyList()))
        val wantedOfferings = when (state) {
            "loading" -> OfferingsState.Loading
            "unavailable" -> OfferingsState.Failed
            "long" -> OfferingsState.Loaded(sampleCatalog("IDR", "Rp 649.000,00" to 649_000, "Rp 149.000,00" to 149_000))
            else -> OfferingsState.Loaded(sampleCatalog())
        }
        val wantedEntitlement = when (state) {
            "plus" -> HostedEntitlement(HostedPlan.PLUS, "plus", "yearly", isPlayStore = true, loaded = true)
            "plusmonthly" -> HostedEntitlement(HostedPlan.PLUS, "plus", "monthly", isPlayStore = true, loaded = true)
            "pro" -> HostedEntitlement(HostedPlan.PRO, "pro", "yearly", isPlayStore = true, loaded = true)
            else -> HostedEntitlement(loaded = true)
        }
        setContent {
            FudAITheme {
                // Without a store the paywall's own loading ends in "unavailable"; put the samples back.
                LaunchedEffect(Unit) { offerings.collect { if (it != wantedOfferings) offerings.value = wantedOfferings } }
                LaunchedEffect(Unit) { entitlement.collect { if (it != wantedEntitlement) entitlement.value = wantedEntitlement } }
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (state == "credits") {
                        ModalBottomSheet(
                            onDismissRequest = ::finish,
                            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                            containerColor = sheetContainerColor()
                        ) {
                            CreditsContent(
                                prices = mapOf("credits_50" to "$1.99", "credits_150" to "$4.99", "credits_400" to "$9.99"),
                                purchasingId = null,
                                onBuy = {},
                                onDone = ::finish
                            )
                        }
                    } else {
                        HostedPaywallSheet(
                            container = container,
                            onDismiss = ::finish,
                            onOpenCredits = {},
                            onUseOwnKey = if (wantedEntitlement.isEntitled) null else ({})
                        )
                    }
                }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> billingState(billing: BillingManager, name: String): MutableStateFlow<T> =
        privateField(BillingManager::class.java, name).get(billing) as MutableStateFlow<T>

    private fun privateField(owner: Class<*>, name: String) = owner.getDeclaredField(name).apply { isAccessible = true }

    private fun sampleMeals(count: Int) = List(count) {
        FoodEntry(
            name = "Sample", calories = 400, protein = 20.0, carbs = 40.0, fat = 15.0,
            source = FoodSource.SNAP_FOOD, mealType = MealType.LUNCH
        )
    }

    private fun sampleCatalog(
        currency: String = "USD",
        yearly: Pair<String, Number> = "$39.99" to 39.99,
        monthly: Pair<String, Number> = "$8.99" to 8.99
    ) = HostedCatalog(
        plans = listOf(
            sampleOption(HostedPlan.PLUS, BillingPeriod.YEARLY, yearly, currency),
            sampleOption(HostedPlan.PLUS, BillingPeriod.MONTHLY, monthly, currency),
            sampleOption(HostedPlan.PRO, BillingPeriod.YEARLY, "$179.99" to 179.99, currency),
            sampleOption(HostedPlan.PRO, BillingPeriod.MONTHLY, "$19.99" to 19.99, currency)
        ),
        creditPacks = emptyList()
    )

    private fun sampleOption(plan: HostedPlan, period: BillingPeriod, price: Pair<String, Number>, currency: String): PlanOption {
        val yearly = period == BillingPeriod.YEARLY
        val product = TestStoreProduct(
            id = "${plan.wireValue}:${if (yearly) "yearly" else "monthly"}",
            name = plan.wireValue,
            title = plan.wireValue,
            description = "",
            price = Price(price.first, (price.second.toDouble() * 1_000_000).roundToLong(), currency),
            period = Period.create(if (yearly) "P1Y" else "P1M"),
            freeTrialPeriod = null,
            introPrice = null
        )
        val type = if (yearly) PackageType.ANNUAL else PackageType.MONTHLY
        return PlanOption(plan, period, Package(type.identifier!!, type, product, PresentedOfferingContext(plan.wireValue)))
    }
}
