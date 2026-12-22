package com.apoorvdarshan.calorietracker.ui.hosted

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.BillingPeriod
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiConstants
import com.apoorvdarshan.calorietracker.services.hosted.HostedCatalog
import com.apoorvdarshan.calorietracker.services.hosted.HostedEntitlement
import com.apoorvdarshan.calorietracker.services.hosted.HostedPlan
import com.apoorvdarshan.calorietracker.services.hosted.HostedPrompt
import com.apoorvdarshan.calorietracker.services.hosted.OfferingsState
import com.apoorvdarshan.calorietracker.services.hosted.PaywallHeadline
import com.apoorvdarshan.calorietracker.services.hosted.PlanChange
import com.apoorvdarshan.calorietracker.services.hosted.PlanOption
import com.apoorvdarshan.calorietracker.services.hosted.PurchaseOutcome
import com.apoorvdarshan.calorietracker.services.hosted.RestoreOutcome
import com.apoorvdarshan.calorietracker.services.hosted.aiMealCount
import com.apoorvdarshan.calorietracker.services.hosted.paywallHeadline
import com.apoorvdarshan.calorietracker.services.hosted.planChange
import com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.navigation.FudAIRoutes
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.revenuecat.purchases.models.StoreProduct
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Currency
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Renders whichever Hosted AI prompt is requested app-wide. Exactly one modal at a
 * time: switching from the out-of-quota dialog to the credits sheet swaps the
 * value instead of stacking a second sheet (an iOS bug we do not port).
 */
@Composable
fun HostedUiHost(container: AppContainer) {
    val router = container.hostedUi
    val prompt by router.prompt.collectAsState()
    val entitlement by container.billing.entitlement.collectAsState()
    val route by container.navigator.currentRoute.collectAsState()
    val scope = rememberCoroutineScope()
    // The way out to an own key, see offersOwnKeyLink. Whether that key works matters only
    // to someone already on it, so it is read only for their paywall, and only where the
    // link could show at all; until it has been read, the link stays out.
    val mode by container.prefs.aiAccessMode.collectAsState(initial = null)
    val hasPlan = entitlement.isEntitled
    val onPaywall = prompt == HostedPrompt.Paywall || prompt == HostedPrompt.YearlyPlans
    val readsOwnKey = onPaywall && mode == AiAccessMode.BYOK &&
        offersOwnKeyLink(route, hasPlan, isHosted = false, ownProviderUsable = false)
    val ownProviderUsable by produceState<Boolean?>(initialValue = null, readsOwnKey) {
        value = if (readsOwnKey) container.ownProviderUsable() else null
    }
    val useOwnKey: (() -> Unit)? = if (
        offersOwnKeyLink(
            route,
            hasPlan,
            isHosted = mode == AiAccessMode.HOSTED,
            ownProviderUsable = ownProviderUsable ?: true
        )
    ) {
        {
            scope.launch { container.prefs.setAiAccessMode(AiAccessMode.BYOK) }
            router.dismiss()
            container.navigator.showSettings(VoiceSettingsSection.AI_PROVIDERS)
        }
    } else {
        null
    }
    when (prompt) {
        HostedPrompt.Paywall, HostedPrompt.YearlyPlans -> HostedPaywallSheet(
            container = container,
            onDismiss = router::dismiss,
            onOpenCredits = { router.show(HostedPrompt.Credits) },
            initialPeriod = BillingPeriod.YEARLY.takeIf { prompt == HostedPrompt.YearlyPlans },
            onUseOwnKey = useOwnKey
        )
        HostedPrompt.Credits -> HostedCreditsSheet(
            container = container,
            onDismiss = router::dismiss,
            onNeedPlan = { router.show(HostedPrompt.Paywall) }
        )
        HostedPrompt.OutOfQuota -> HostedOutOfQuotaDialog(
            onBuyOrUpgrade = {
                router.show(if (entitlement.isEntitled) HostedPrompt.Credits else HostedPrompt.Paywall)
            },
            onSwitchToByok = {
                scope.launch { container.prefs.setAiAccessMode(AiAccessMode.BYOK) }
                router.dismiss()
            },
            onClose = router::dismiss
        )
        null -> Unit
    }
}

/**
 * Whether the paywall offers the way out to an own key: to someone without a plan, where it
 * changes something and can end in Settings. Someone already running on a key of their own
 * that is set up, who opened the paywall to look at the plans, is not offered it. Onboarding
 * leaves it out: the choice was just made there, and Settings is not on screen yet ([route]
 * is the screen behind the paywall, null before there is one).
 */
internal fun offersOwnKeyLink(
    route: String?,
    hasPlan: Boolean,
    isHosted: Boolean,
    ownProviderUsable: Boolean
): Boolean =
    !hasPlan && (isHosted || !ownProviderUsable) && route != null && route != FudAIRoutes.ONBOARDING

/** Yearly savings vs 12× monthly, only when both prices share a currency and it is at least 5%. */
fun yearlySavingsPercent(monthlyMicros: Long, monthlyCurrency: String, yearlyMicros: Long, yearlyCurrency: String): Int? {
    if (monthlyCurrency != yearlyCurrency || monthlyMicros <= 0 || yearlyMicros <= 0) return null
    val twelveMonths = monthlyMicros * 12.0
    if (yearlyMicros >= twelveMonths) return null
    return ((1 - yearlyMicros / twelveMonths) * 100).roundToInt().takeIf { it >= 5 }
}

/**
 * What a yearly price comes to per month, for the "≈" line under it: the store's own text with
 * the number replaced, so both prices carry the same currency sign. The cents go once the year
 * is a whole amount and they no longer say anything (₹6,800.00 a year is ≈ ₹567, $39.99 is ≈ $3.33).
 */
fun yearlyPricePerMonth(yearlyFormatted: String, yearlyMicros: Long, currencyCode: String, locale: Locale): String? {
    if (yearlyMicros <= 0) return null
    val number = storeNumber.find(yearlyFormatted) ?: return null
    val currency = runCatching { Currency.getInstance(currencyCode) }.getOrNull() ?: return null
    val perMonth = yearlyMicros / 12.0 / 1_000_000
    val digits = if (perMonth >= 100 && yearlyMicros % 1_000_000 == 0L) 0 else currency.defaultFractionDigits.coerceAtLeast(0)
    // The app's language may write other digits (٣) or separators than the store did.
    val symbols = DecimalFormatSymbols.getInstance(locale)
        .takeIf { number.value.first() - it.zeroDigit in 0..9 } ?: DecimalFormatSymbols.getInstance(Locale.US)
    storeCents.find(number.value)?.value?.first()?.takeIf { it != symbols.decimalSeparator }?.let {
        symbols.decimalSeparator = it
        symbols.groupingSeparator = if (it == ',') '.' else ','
    }
    val format = DecimalFormat("#,##0", symbols).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }
    return yearlyFormatted.replaceRange(number.range, format.format(perMonth))
}

/** The decimal separator of a store price and what follows it. */
private val storeCents = Regex("""[.,٫]\p{Nd}{1,2}$""")

/** The amount inside a store price: digits with whatever groups and separates them. */
private val storeNumber = Regex("""\p{Nd}(?:[\p{Nd}.,'’٫٬\s\u00A0\u202F]*\p{Nd})?""")

private data class HostedMessage(val title: String?, val body: String, val closeOnOk: Boolean)

internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

private fun Context.openUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

/** For a sheet that leaves part of the page visible: a shade off the page, so its edge shows. */
@Composable
internal fun sheetContainerColor(): Color {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) Color(0xFF141416) else Color(0xFFFAF3EE)
}

@Composable
private fun planName(plan: HostedPlan): String = when (plan) {
    HostedPlan.PLUS -> stringResource(R.string.hosted_plan_plus)
    HostedPlan.PRO -> stringResource(R.string.hosted_plan_pro)
    HostedPlan.NONE -> stringResource(R.string.hosted_plan_none)
}

/**
 * [initialPeriod] opens the sheet on that billing period instead of the subscriber's own.
 * [onUseOwnKey] is the way out under the purchase button: carry on with their own key,
 * free. Null leaves it out (see [offersOwnKeyLink]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostedPaywallSheet(
    container: AppContainer,
    onDismiss: () -> Unit,
    onOpenCredits: () -> Unit,
    initialPeriod: BillingPeriod? = null,
    onUseOwnKey: (() -> Unit)? = null
) {
    val billing = container.billing
    val entitlement by billing.entitlement.collectAsState()
    val offerings by billing.offerings.collectAsState()
    val quota by container.hostedQuota.snapshot.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Read out here: inside the sheet's own window it would skip the app's haptics setting.
    val haptics = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var period by rememberSaveable { mutableStateOf(initialPeriod) }
    var purchasing by remember { mutableStateOf(false) }
    var restoring by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<HostedMessage?>(null) }

    LaunchedEffect(Unit) {
        billing.refreshCustomerInfo()
        billing.loadOfferings()
    }

    // Pro is no longer sold. Someone who has it still sees their plan.
    val catalog = (offerings as? OfferingsState.Loaded)?.catalog
        ?.offeredTo(entitlement.plan)
        ?.takeIf { it.hasPurchasablePlans }
    // The user's pick, snapped to what the store actually offers (yearly preferred).
    val selected: PlanOption? = catalog?.let { c ->
        val periods = c.periods
        val resolvedPeriod = period?.takeIf { it in periods }
            ?: entitlement.activePeriod?.takeIf { it in periods }
            ?: BillingPeriod.YEARLY.takeIf { it in periods }
            ?: periods.first()
        c.option(HostedPlan.PLUS, resolvedPeriod) ?: c.plans.first { it.period == resolvedPeriod }
    }
    // Shown only once RevenueCat has said there is no plan, so a subscriber never sees it.
    val needsPlan = entitlement.loaded && !entitlement.isEntitled
    val freeScansLeft = remember(quota) { container.hostedQuota.freeActionsRemaining }
    val aiMeals by produceState(0, needsPlan && freeScansLeft <= 0) {
        if (needsPlan && freeScansLeft <= 0) value = aiMealCount(container.foodRepository.loggedEntries.first())
    }
    // Not while a purchase or a restore is running.
    val ownKeyLinkEnabled = !purchasing && !restoring

    val successTitle = stringResource(R.string.hosted_purchase_success_title)
    val successBody = stringResource(R.string.hosted_purchase_success_body)
    val pendingText = stringResource(R.string.hosted_purchase_pending)
    val failedText = stringResource(R.string.hosted_purchase_failed)
    val ownedText = stringResource(R.string.hosted_purchase_already_owned)
    val restoredText = stringResource(R.string.hosted_restore_success)
    val restoreNoneText = stringResource(R.string.hosted_restore_none)
    val restoreFailedText = stringResource(R.string.hosted_restore_failed)

    fun purchase(option: PlanOption) {
        val activity = context.findActivity() ?: return
        if (purchasing || restoring) return
        purchasing = true // set before launching so a double tap cannot start two purchases
        scope.launch {
            val outcome = billing.purchasePlan(activity, option)
            purchasing = false
            message = when (outcome) {
                PurchaseOutcome.Success -> {
                    container.prefs.setAiAccessMode(AiAccessMode.HOSTED)
                    HostedMessage(successTitle, successBody, closeOnOk = true)
                }
                PurchaseOutcome.Pending -> {
                    container.prefs.setPendingHostedSwitch(true)
                    HostedMessage(null, pendingText, closeOnOk = true)
                }
                PurchaseOutcome.AlreadyOwned -> HostedMessage(null, ownedText, closeOnOk = false)
                PurchaseOutcome.Failed -> HostedMessage(null, failedText, closeOnOk = false)
                PurchaseOutcome.Cancelled, PurchaseOutcome.Busy -> null
            }
        }
    }

    fun restore() {
        if (purchasing || restoring) return
        restoring = true
        scope.launch {
            val outcome = billing.restore()
            restoring = false
            message = when (outcome) {
                RestoreOutcome.Restored -> {
                    container.prefs.setAiAccessMode(AiAccessMode.HOSTED)
                    HostedMessage(null, restoredText, closeOnOk = true)
                }
                RestoreOutcome.NothingToRestore -> HostedMessage(null, restoreNoneText, closeOnOk = false)
                RestoreOutcome.Failed -> HostedMessage(null, restoreFailedText, closeOnOk = false)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        // The app's page background, opaque: nothing of the screen behind it may show.
        containerColor = MaterialTheme.colorScheme.background,
        dragHandle = null
    ) {
        PaywallLayout(
            onClose = onDismiss,
            purchase = selected?.let {
                {
                    PurchaseSection(
                        option = it,
                        change = planChange(entitlement, it.plan, it.period),
                        purchasing = purchasing,
                        restoring = restoring,
                        onPurchase = { purchase(it) }
                    )
                }
            },
            footer = {
                // Said to someone without a plan, unless the link already says it.
                if (selected != null && !entitlement.isEntitled && onUseOwnKey == null) {
                    SmallCenteredText(stringResource(R.string.hosted_optional_note))
                }
                // Also without plans to buy: that is when the way out matters most.
                onUseOwnKey?.let { OwnKeyLink(enabled = ownKeyLinkEnabled, onClick = it) }
                LegalLinks(restoring = restoring, onRestore = ::restore, onOpenUrl = context::openUrl)
            }
        ) {
            PaywallHeader(
                headline = paywallHeadline(needsPlan, freeScansLeft, offersOwnKey = onUseOwnKey != null, aiMeals),
                freeScansLeft = freeScansLeft.takeIf { needsPlan && it > 0 }
            )
            when {
                catalog != null && selected != null -> {
                    PlanOptions(
                        catalog = catalog,
                        selected = selected,
                        entitlement = entitlement,
                        enabled = !purchasing && !restoring,
                        onSelect = {
                            if (it != selected.period) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            period = it
                        }
                    )
                    IncludedFeatures()
                    if (entitlement.isEntitled) BuyCreditsRow(onClick = onOpenCredits)
                }
                offerings is OfferingsState.Failed || (offerings is OfferingsState.Loaded && catalog == null) ->
                    PlansUnavailable(onRetry = { scope.launch { billing.loadOfferings() } })
                else -> PlansLoading()
            }
        }
    }

    message?.let { current ->
        MessageDialog(current) {
            message = null
            if (current.closeOnOk) onDismiss()
        }
    }
}

/**
 * The page around the paywall: the close button always on top, [content] scrolling, [purchase]
 * (the button and what it costs) always at the bottom. The small print in [footer] sits under
 * it, or ends the scrolling part where it would leave too little room to read the plans (large
 * text, landscape).
 */
@Composable
private fun PaywallLayout(
    onClose: () -> Unit,
    purchase: (@Composable ColumnScope.() -> Unit)?,
    footer: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.TopCenter) {
        val roomy = maxHeight >= 600.dp && !usesLargeText()
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxHeight().widthIn(max = 560.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = PaywallMargin, end = 12.dp, top = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The artwork has its own margin; this lines it up with the text below.
                Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.offset(x = (-6).dp).size(44.dp))
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.hosted_close), tint = secondaryText())
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(scroll)
                    .padding(horizontal = PaywallMargin)
                    .padding(top = 8.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                content()
                if (!roomy) PaywallBar(content = footer)
            }
            if (roomy || purchase != null) {
                // A hairline only while something is hidden behind the bar.
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (scroll.canScrollForward) 0.12f else 0f)
                )
                PaywallBar(Modifier.padding(horizontal = PaywallMargin).padding(top = 12.dp, bottom = 4.dp)) {
                    purchase?.invoke(this)
                    if (roomy) footer()
                }
            }
        }
    }
}

@Composable
private fun PaywallBar(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

@Composable
private fun usesLargeText(): Boolean = LocalDensity.current.fontScale > 1.15f

private val PaywallMargin = 24.dp

@Composable
private fun secondaryText(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)

/** [freeScansLeft] is the count to show someone without a plan, or null to leave the line out. */
@Composable
private fun PaywallHeader(headline: PaywallHeadline, freeScansLeft: Int?) {
    val meals = (headline as? PaywallHeadline.FreeScansDone)?.meals
    val title = when {
        headline is PaywallHeadline.Plans -> stringResource(R.string.hosted_paywall_title)
        meals != null -> pluralStringResource(R.plurals.hosted_free_done_title, meals, meals)
        else -> stringResource(R.string.hosted_free_done_title_short)
    }
    val text = stringResource(
        when {
            headline is PaywallHeadline.Plans -> R.string.hosted_paywall_subtitle
            meals != null -> R.string.hosted_free_done_body
            else -> R.string.hosted_free_done_body_short
        }
    )
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            fontSize = 30.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Bold,
            // Even lines, so no word is left alone on the second one.
            style = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading),
            modifier = Modifier.semantics { heading() }
        )
        Text(text, style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading), color = secondaryText())
        if (freeScansLeft != null) {
            Text(
                stringResource(R.string.hosted_free_scans_left_format, freeScansLeft),
                style = MaterialTheme.typography.labelLarge,
                color = AppColors.Calorie
            )
        }
    }
}

/**
 * What is on sale: Plus, yearly first, one card per billing period. A plan someone has that is
 * not one of the cards (Pro, which is no longer sold) is a quiet row above them.
 */
@Composable
private fun PlanOptions(
    catalog: HostedCatalog,
    selected: PlanOption,
    entitlement: HostedEntitlement,
    enabled: Boolean,
    onSelect: (BillingPeriod) -> Unit
) {
    val yearly = catalog.option(selected.plan, BillingPeriod.YEARLY)
    val monthly = catalog.option(selected.plan, BillingPeriod.MONTHLY)
    val options = listOfNotNull(yearly, monthly)
    val savings = if (monthly != null && yearly != null) {
        val (perMonth, perYear) = monthly.product.price to yearly.product.price
        yearlySavingsPercent(perMonth.amountMicros, perMonth.currencyCode, perYear.amountMicros, perYear.currencyCode)
    } else null
    // Where name and price don't fit side by side in every language: large text, narrow phones, long prices.
    val stacked = usesLargeText() || LocalConfiguration.current.screenWidthDp < 380 ||
        options.any { it.product.price.formatted.length > 11 }
    fun isCurrent(option: PlanOption) = planChange(entitlement, option.plan, option.period) == PlanChange.CURRENT

    if (entitlement.isEntitled && options.none(::isCurrent)) CurrentPlanRow(entitlement.plan)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { heading() }) {
            Text(planName(selected.plan), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.hosted_plan_actions, selected.plan.dailyLimit),
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryText()
            )
        }
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { option ->
                PlanOptionCard(
                    option = option,
                    isSelected = option.period == selected.period,
                    isCurrent = isCurrent(option),
                    savings = savings.takeIf { option.period == BillingPeriod.YEARLY },
                    stacked = stacked,
                    enabled = enabled,
                    onClick = { onSelect(option.period) }
                )
            }
        }
    }
}

@Composable
private fun PlanOptionCard(
    option: PlanOption,
    isSelected: Boolean,
    isCurrent: Boolean,
    savings: Int?,
    stacked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val isYearly = option.period == BillingPeriod.YEARLY
    val price = option.product.price
    val perMonth = if (isYearly) {
        yearlyPricePerMonth(price.formatted, price.amountMicros, price.currencyCode, LocalConfiguration.current.locales[0])
    } else null
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .background(if (isSelected) AppColors.Calorie.copy(alpha = 0.08f) else Color.Transparent)
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                shape = shape
            )
            .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = if (stacked) Alignment.Top else Alignment.CenterVertically
    ) {
        Icon(
            if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (isSelected) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
            modifier = Modifier.size(24.dp)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(if (isYearly) R.string.hosted_period_yearly else R.string.hosted_period_monthly),
                    fontSize = 17.sp,
                    lineHeight = 24.sp,
                    fontWeight = FontWeight.SemiBold
                )
                when {
                    isCurrent -> PlanTag(stringResource(R.string.hosted_current_plan), quiet = true)
                    savings != null -> PlanTag(stringResource(R.string.hosted_save_percent, savings), quiet = false)
                }
            }
            if (stacked) PlanPrice(price.formatted, option.period, perMonth, stacked = true)
        }
        if (!stacked) PlanPrice(price.formatted, option.period, perMonth, stacked = false)
    }
}

/** The billed amount is the most prominent price (Play subscriptions policy). */
@Composable
private fun PlanPrice(formatted: String, period: BillingPeriod, perMonth: String?, stacked: Boolean) {
    val perMonthUnit = stringResource(R.string.hosted_per_month)
    val unit = if (period == BillingPeriod.MONTHLY) perMonthUnit else stringResource(R.string.hosted_per_year)
    val unitStyle = MaterialTheme.typography.bodyMedium.copy(color = secondaryText())
    Column(horizontalAlignment = if (stacked) Alignment.Start else Alignment.End) {
        Text(
            buildAnnotatedString {
                append(formatted)
                if (stacked) withStyle(unitStyle.toSpanStyle()) { append(" $unit") }
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        if (!stacked) Text(unit, style = unitStyle)
        perMonth?.let { Text("≈ $it $perMonthUnit", style = MaterialTheme.typography.bodySmall, color = secondaryText()) }
    }
}

@Composable
private fun PlanTag(text: String, quiet: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = if (quiet) secondaryText() else Color.White,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (quiet) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f) else AppColors.Calorie)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** The plan someone has when it isn't one of the cards. Nothing to choose, so it is not a card to tap. */
@Composable
private fun CurrentPlanRow(plan: HostedPlan) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(planName(plan), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.hosted_plan_actions, plan.dailyLimit),
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryText()
            )
        }
        PlanTag(stringResource(R.string.hosted_current_plan), quiet = true)
    }
}

@Composable
private fun IncludedFeatures() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.hosted_included_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() }
        )
        PaywallCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FeatureRow(R.string.hosted_feature_all_title, R.string.hosted_feature_all_body)
                FeatureRow(R.string.hosted_feature_daily_title, R.string.hosted_feature_daily_body)
                FeatureRow(R.string.hosted_feature_private_title, R.string.hosted_feature_private_body)
            }
        }
    }
}

@Composable
private fun PaywallCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), shape)
    ) { content() }
}

@Composable
private fun FeatureRow(titleRes: Int, bodyRes: Int) {
    Row(Modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Filled.Check, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(bodyRes), style = MaterialTheme.typography.bodyMedium, color = secondaryText())
        }
    }
}

/** Credits are only spendable while a plan is active, so only a subscriber sees this. */
@Composable
private fun BuyCreditsRow(onClick: () -> Unit) {
    PaywallCard {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.hosted_buy_credits), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.hosted_credits_subtitle), style = MaterialTheme.typography.bodyMedium, color = secondaryText())
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = secondaryText())
        }
    }
}

@Composable
private fun PlansLoading() {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = AppColors.Calorie)
        Text(stringResource(R.string.hosted_plans_loading), color = secondaryText())
    }
}

@Composable
private fun PlansUnavailable(onRetry: () -> Unit) {
    PaywallCard {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.hosted_plans_unavailable_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.hosted_plans_unavailable_body),
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryText()
            )
            QuietButton(stringResource(R.string.hosted_try_again), onRetry, Modifier.align(Alignment.End))
        }
    }
}

/** A plain accent text button with a full touch target. */
@Composable
private fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = AppColors.Calorie.copy(alpha = if (enabled) 1f else 0.4f),
            textAlign = TextAlign.Center
        )
    }
}

/** The button and, always with it, what is charged and when. */
@Composable
private fun PurchaseSection(
    option: PlanOption,
    change: PlanChange,
    purchasing: Boolean,
    restoring: Boolean,
    onPurchase: () -> Unit
) {
    val perUnit = stringResource(if (option.period == BillingPeriod.MONTHLY) R.string.hosted_per_month else R.string.hosted_per_year)
    val title = when (change) {
        PlanChange.NEW -> stringResource(R.string.hosted_cta_subscribe, planName(option.plan))
        PlanChange.UPGRADE -> stringResource(R.string.hosted_cta_upgrade)
        PlanChange.SWITCH -> stringResource(R.string.hosted_cta_switch)
        PlanChange.CURRENT -> stringResource(R.string.hosted_cta_current)
    }
    PurchaseButton(
        title = title,
        busy = purchasing,
        enabled = change != PlanChange.CURRENT && !purchasing && !restoring,
        onClick = onPurchase
    )
    Spacer(Modifier.height(2.dp))
    when (change) {
        PlanChange.UPGRADE -> SmallCenteredText(stringResource(R.string.hosted_upgrade_note))
        PlanChange.SWITCH -> SmallCenteredText(stringResource(R.string.hosted_switch_note))
        else -> Unit
    }
    SmallCenteredText(stringResource(R.string.hosted_disclosure, option.product.price.formatted, perUnit))
}

/** Flat accent button; 40% when it can't be used, full strength while the purchase runs. */
@Composable
private fun PurchaseButton(title: String, busy: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Calorie.copy(alpha = if (enabled || busy) 1f else 0.4f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag("hostedPaywall.purchase")
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
        } else {
            Text(title, color = Color.White, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

/** The free way on for someone without a plan: their own AI key. */
@Composable
private fun OwnKeyLink(enabled: Boolean, onClick: () -> Unit) {
    QuietButton(
        stringResource(R.string.hosted_use_own_key),
        onClick,
        Modifier.fillMaxWidth().testTag("hostedPaywall.useOwnKey"),
        enabled
    )
}

@Composable
private fun SmallCenteredText(text: String) {
    Text(
        text,
        // Even lines, so no single word is left on the last one.
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp, lineBreak = LineBreak.Heading),
        color = secondaryText(),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/** No dots between the links: where they need a second line, one would be left hanging. */
@Composable
private fun LegalLinks(restoring: Boolean, onRestore: () -> Unit, onOpenUrl: (String) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        if (restoring) {
            CircularProgressIndicator(Modifier.padding(horizontal = 24.dp).size(14.dp), strokeWidth = 2.dp, color = AppColors.Calorie)
        } else {
            LinkText(stringResource(R.string.hosted_restore), onRestore)
        }
        LinkText(stringResource(R.string.hosted_terms)) { onOpenUrl(HostedAiConstants.TERMS_URL) }
        LinkText(stringResource(R.string.hosted_privacy)) { onOpenUrl(HostedAiConstants.PRIVACY_URL) }
    }
}

@Composable
private fun LinkText(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = secondaryText())
    }
}

@Composable
private fun MessageDialog(message: HostedMessage, onOk: () -> Unit) {
    FudGlassDialog(onDismissRequest = onOk) {
        message.title?.let { Text(it, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        Text(message.body, style = MaterialTheme.typography.bodyMedium)
        FudGlassDialogActions(primaryText = stringResource(R.string.action_ok), onPrimary = onOk)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HostedCreditsSheet(
    container: AppContainer,
    onDismiss: () -> Unit,
    onNeedPlan: () -> Unit
) {
    val billing = container.billing
    val entitlement by billing.entitlement.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var products by remember { mutableStateOf<Map<String, StoreProduct>?>(null) }
    var purchasingId by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<HostedMessage?>(null) }

    // Credits are only spendable while a plan is active, so they are only sold then.
    LaunchedEffect(entitlement.loaded, entitlement.isEntitled) {
        if (entitlement.loaded && !entitlement.isEntitled) onNeedPlan()
    }
    LaunchedEffect(Unit) {
        products = billing.loadProducts(HostedAiConstants.CREDIT_PACKS.map { it.productId }).associateBy { it.id }
    }

    val addedText = stringResource(R.string.hosted_credits_added)
    val creditsPendingText = stringResource(R.string.hosted_credits_pending)
    val pendingText = stringResource(R.string.hosted_purchase_pending)
    val failedText = stringResource(R.string.hosted_purchase_failed)

    fun buy(product: StoreProduct) {
        val activity = context.findActivity() ?: return
        if (purchasingId != null) return
        purchasingId = product.id
        scope.launch {
            val before = container.hostedQuota.snapshot.value?.creditBank ?: 0
            val outcome = billing.purchaseProduct(activity, product)
            message = when (outcome) {
                PurchaseOutcome.Success -> {
                    // The Worker grants credits from RevenueCat; confirm before saying so.
                    val after = container.hostedQuota.refresh(force = true).getOrNull()?.creditBank
                    HostedMessage(null, if (after != null && after > before) addedText else creditsPendingText, closeOnOk = true)
                }
                PurchaseOutcome.Pending -> HostedMessage(null, pendingText, closeOnOk = true)
                PurchaseOutcome.Failed, PurchaseOutcome.AlreadyOwned -> HostedMessage(null, failedText, closeOnOk = false)
                PurchaseOutcome.Cancelled, PurchaseOutcome.Busy -> null
            }
            purchasingId = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = sheetContainerColor()
    ) {
        CreditsContent(
            prices = products?.mapValues { it.value.price.formatted },
            purchasingId = purchasingId,
            onBuy = { id -> products?.get(id)?.let(::buy) },
            onDone = onDismiss
        )
    }

    message?.let { current ->
        MessageDialog(current) {
            message = null
            if (current.closeOnOk) onDismiss()
        }
    }
}

/** [prices] by product id: null while they load, empty when the store has none. */
@Composable
internal fun CreditsContent(
    prices: Map<String, String>?,
    purchasingId: String?,
    onBuy: (String) -> Unit,
    onDone: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = PaywallMargin)
            .padding(bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.hosted_credits_title),
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            Text(stringResource(R.string.hosted_credits_subtitle), style = MaterialTheme.typography.bodyMedium, color = secondaryText())
        }
        when {
            prices == null -> PlansLoading()
            prices.isEmpty() -> Text(stringResource(R.string.hosted_credits_unavailable))
            else -> PaywallCard {
                Column {
                    val packs = HostedAiConstants.CREDIT_PACKS.filter { it.productId in prices }
                    packs.forEachIndexed { index, pack ->
                        if (index > 0) {
                            HorizontalDivider(
                                Modifier.padding(start = 16.dp),
                                thickness = 0.75.dp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
                            )
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = purchasingId == null, role = Role.Button) { onBuy(pack.productId) }
                                .heightIn(min = 56.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(R.string.hosted_credits_amount, pack.credits),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.titleMedium
                            )
                            if (purchasingId == pack.productId) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = AppColors.Calorie)
                            } else {
                                Text(
                                    prices.getValue(pack.productId),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = AppColors.Calorie
                                )
                            }
                        }
                    }
                }
            }
        }
        QuietButton(stringResource(R.string.action_done), onDone, Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
fun HostedOutOfQuotaDialog(onBuyOrUpgrade: () -> Unit, onSwitchToByok: () -> Unit, onClose: () -> Unit) {
    FudGlassDialog(onDismissRequest = onClose) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.HourglassEmpty, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(36.dp))
        }
        Text(
            stringResource(R.string.hosted_out_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            stringResource(R.string.hosted_out_body),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        FudGlassPrimaryButton(text = stringResource(R.string.hosted_out_buy), onClick = onBuyOrUpgrade)
        FudGlassTextButton(text = stringResource(R.string.hosted_out_byok), onClick = onSwitchToByok, modifier = Modifier.fillMaxWidth())
        FudGlassTextButton(
            text = stringResource(R.string.hosted_close),
            onClick = onClose,
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)
        )
    }
}
