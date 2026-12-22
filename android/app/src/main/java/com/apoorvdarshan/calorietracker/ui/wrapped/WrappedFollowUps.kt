package com.apoorvdarshan.calorietracker.ui.wrapped

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FudAILinks
import com.apoorvdarshan.calorietracker.services.hosted.HostedPrompt
import com.apoorvdarshan.calorietracker.services.hosted.PurchaseOutcome
import com.apoorvdarshan.calorietracker.services.update.AndroidUpdateChecker
import com.apoorvdarshan.calorietracker.ui.components.MarkAsked
import com.apoorvdarshan.calorietracker.ui.components.TIP_TIERS
import com.apoorvdarshan.calorietracker.ui.components.rememberAskedBefore
import com.apoorvdarshan.calorietracker.ui.hosted.findActivity
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import com.revenuecat.purchases.models.StoreProduct
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.apoorvdarshan.calorietracker.services.hosted.OfferingsState
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedPlansRule

/**
 * The four short pop-ups after Wrapped's Close (README "After Wrapped"): follow, support, the
 * paid plans and a rating, one after another. Each is marked done when moved past ([persist]),
 * so it is never repeated; Plus and Pro is skipped for someone who has a plan or can't buy one,
 * and follow and support when another update pop-up asked before these opened.
 */
@Composable
fun WrappedFollowUps(
    container: AppContainer,
    startStep: Int,
    persist: Boolean,
    onFinished: () -> Unit,
    forcePlans: Boolean = false
) {
    // A debug showing saves nothing, so it neither reads nor sets what was asked.
    val askedBefore = (if (persist) rememberAskedBefore(container.prefs) else emptySet()) ?: return
    val scope = rememberCoroutineScope()
    var step by rememberSaveable { mutableIntStateOf(startStep) }
    var plansAvailable by remember { mutableStateOf<Boolean?>(null) }
    var waitingForPaywall by rememberSaveable { mutableStateOf(false) }
    val prompt by container.hostedUi.prompt.collectAsState()

    fun moveOn() {
        val next = WrappedFollowUp.nextStep(step + 1, askedBefore) ?: WrappedFollowUp.entries.size
        val last = next >= WrappedFollowUp.entries.size
        step = next
        if (!persist) {
            if (last) onFinished()
            return
        }
        // Saved before the host is told it is over: finishing removes this screen and cancels
        // its scope, which could lose the save and bring the last pop-up back next launch.
        scope.launch {
            withContext(NonCancellable) { container.prefs.setWrapped2026FollowUpStep(next) }
            if (last) onFinished()
        }
    }

    LaunchedEffect(step) {
        if (step == WrappedFollowUp.PLANS.ordinal) {
            when (if (forcePlans) WrappedPlansRule.Decision.OFFER else plansDecision(container)) {
                WrappedPlansRule.Decision.OFFER -> plansAvailable = true
                WrappedPlansRule.Decision.SKIP -> moveOn()
                // Couldn't check (offline): nothing more this launch, and the step stays
                // unconsumed, so the next launch asks again from here.
                WrappedPlansRule.Decision.NOT_NOW -> onFinished()
            }
        }
    }

    // "See plans" hands off to the shared paywall; the rating comes once it closes.
    LaunchedEffect(waitingForPaywall, prompt) {
        if (waitingForPaywall && prompt == null) waitingForPaywall = false
    }
    if (waitingForPaywall) return

    val followUp = WrappedFollowUp.entries.getOrNull(step)
    if (persist) MarkAsked(container.prefs, setOfNotNull(followUp?.ask))
    when (followUp) {
        WrappedFollowUp.FOLLOW -> FollowPopup(onContinue = ::moveOn)
        WrappedFollowUp.SUPPORT -> SupportPopup(container, onDone = ::moveOn)
        WrappedFollowUp.PLANS -> if (plansAvailable == true) {
            PlansPopup(
                onSeePlans = {
                    moveOn()
                    waitingForPaywall = true
                    container.hostedUi.show(HostedPrompt.Paywall)
                },
                onNotNow = ::moveOn
            )
        }
        WrappedFollowUp.RATE -> RatePopup(onDone = ::moveOn)
        null -> Unit
    }
}

/** Reads what [WrappedPlansRule] needs from billing, stopping as soon as it is decided. */
private suspend fun plansDecision(container: AppContainer): WrappedPlansRule.Decision {
    val billing = container.billing
    val available = billing.isAvailable
    val refreshed = available && billing.refreshCustomerInfo()
    val entitledBefore = refreshed && billing.entitlement.value.isEntitled
    val loaded = refreshed && !entitledBefore && billing.loadOfferings() is OfferingsState.Loaded
    return WrappedPlansRule.decide(
        billingAvailable = available,
        refreshed = refreshed,
        entitled = entitledBefore || (loaded && billing.entitlement.value.isEntitled),
        offeringsLoaded = loaded,
        hasPlans = loaded && billing.hasPurchasablePlans
    )
}

@Composable
private fun FollowPopup(onContinue: () -> Unit) {
    val context = LocalContext.current
    fun open(url: String) = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
    FollowUpScreen(
        palette = WrappedPalettes.followUp,
        emoji = "👋",
        title = stringResource(R.string.wrapped_follow_title),
        body = stringResource(R.string.wrapped_follow_body),
        primary = stringResource(R.string.action_continue),
        onPrimary = onContinue,
        secondary = null,
        onSecondary = onContinue
    ) {
        LinkRow(painterResource(R.drawable.ic_challenge_x), "X", FudAILinks.SOCIAL_HANDLE) { open(FudAILinks.X) }
        LinkRow(painterResource(R.drawable.ic_challenge_instagram), "Instagram", FudAILinks.SOCIAL_HANDLE) { open(FudAILinks.INSTAGRAM) }
        LinkRow(rememberVectorPainter(Icons.Filled.Forum), "Discord", stringResource(R.string.wrapped_follow_discord)) { open(FudAILinks.DISCORD) }
    }
}

@Composable
private fun SupportPopup(container: AppContainer, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val billing = container.billing
    var products by remember { mutableStateOf<Map<String, StoreProduct>?>(null) }
    var purchasing by remember { mutableStateOf<String?>(null) }
    var thanked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { products = billing.loadProducts(TIP_TIERS.map { it.productId }).associateBy { it.id } }
    FollowUpScreen(
        palette = WrappedPalettes.support,
        emoji = if (thanked) "💖" else "☕",
        title = stringResource(if (thanked) R.string.tip_thanks_title else R.string.wrapped_support_title),
        body = stringResource(if (thanked) R.string.tip_thanks_body else R.string.wrapped_support_body),
        primary = if (thanked) stringResource(R.string.action_continue) else null,
        onPrimary = onDone,
        secondary = if (thanked) null else stringResource(R.string.wrapped_not_now),
        onSecondary = onDone
    ) {
        if (!thanked) {
            TIP_TIERS.forEach { tier ->
                val product = products?.get(tier.productId)
                TipRow(
                    icon = ImageBitmap.imageResource(tier.icon),
                    name = stringResource(tier.nameRes),
                    price = product?.price?.formatted,
                    loading = products == null || purchasing == tier.productId,
                    unavailable = stringResource(R.string.tip_unavailable)
                ) {
                    val activity = context.findActivity()
                    if (product == null || activity == null || purchasing != null) return@TipRow
                    purchasing = tier.productId
                    scope.launch {
                        if (billing.purchaseProduct(activity, product) == PurchaseOutcome.Success) thanked = true
                        purchasing = null
                    }
                }
            }
        }
    }
}

@Composable
private fun PlansPopup(onSeePlans: () -> Unit, onNotNow: () -> Unit) {
    FollowUpScreen(
        palette = WrappedPalettes.plans,
        emoji = "✨",
        title = stringResource(R.string.wrapped_plans_title),
        body = stringResource(R.string.wrapped_plans_body),
        primary = stringResource(R.string.hosted_upsell_cta),
        onPrimary = onSeePlans,
        secondary = stringResource(R.string.wrapped_not_now),
        onSecondary = onNotNow
    ) {
        Benefit("🧠", stringResource(R.string.hosted_feature_all_title), stringResource(R.string.hosted_feature_all_body))
        Benefit("⚡", stringResource(R.string.hosted_feature_daily_title), stringResource(R.string.hosted_feature_daily_body))
        Benefit("🔒", stringResource(R.string.hosted_feature_private_title), stringResource(R.string.hosted_feature_private_body))
    }
}

@Composable
private fun RatePopup(onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    FollowUpScreen(
        palette = WrappedPalettes.rate,
        emoji = "⭐",
        title = stringResource(R.string.wrapped_rate_title),
        body = stringResource(R.string.wrapped_rate_body),
        primary = stringResource(R.string.wrapped_rate_cta),
        onPrimary = {
            val activity = context.findActivity()
            scope.launch {
                // Play's in-app review where it can run, else the Play listing.
                val reviewed = activity != null && runCatching {
                    val manager = ReviewManagerFactory.create(activity)
                    manager.launchReview(activity, manager.requestReview())
                }.isSuccess
                if (!reviewed) runCatching { AndroidUpdateChecker.openPlayStore(context) }
                onDone()
            }
        },
        secondary = stringResource(R.string.wrapped_not_now),
        onSecondary = onDone
    ) {
        BasicText("⭐⭐⭐⭐⭐", style = TextStyle(fontSize = 34.sp, textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth())
    }
}

/** Same look as Wrapped, simpler: moving gradient, mascot, a few lines and the buttons. */
@Composable
private fun FollowUpScreen(
    palette: WrappedPalette,
    emoji: String,
    title: String,
    body: String,
    primary: String?,
    onPrimary: () -> Unit,
    secondary: String?,
    onSecondary: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val animate = !rememberAnimationsDisabled()
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        FullScreenDialogWindow()
        MarkWrappedOnScreen()
        // Back moves past the pop-up the way its own button does.
        BackHandler { if (secondary != null) onSecondary() else onPrimary() }
        Box(Modifier.fillMaxSize().background(palette.base)) {
            WrappedBackdrop(palette, animate)
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 26.dp, vertical = 18.dp)
            ) {
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(12.dp))
                    Box(contentAlignment = Alignment.BottomEnd) {
                        BouncingMascot(animate, 132.dp)
                        Reveal(1, animate) {
                            Box(Modifier.size(52.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                                BasicText(emoji, style = TextStyle(fontSize = 28.sp))
                            }
                        }
                    }
                    Reveal(1, animate) {
                        FitText(title, TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 36.sp), maxLines = 2)
                    }
                    Reveal(2, animate) {
                        FitText(body, TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp), color = Color.White.copy(alpha = 0.82f), maxLines = 5)
                    }
                    Reveal(3, animate, Modifier.fillMaxWidth()) {
                        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (primary != null) StoryButton(text = primary, filled = true, modifier = Modifier.fillMaxWidth(), onClick = onPrimary)
                    if (secondary != null) {
                        BasicText(
                            secondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(50))
                                .clickable(role = Role.Button, onClick = onSecondary)
                                .padding(vertical = 14.dp),
                            style = TextStyle(color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkRow(icon: Painter, name: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glassTile(20.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BasicText(name, style = TextStyle(color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp))
            BasicText(detail, style = TextStyle(color = Color.White.copy(alpha = 0.75f), fontWeight = FontWeight.SemiBold, fontSize = 14.sp), maxLines = 1)
        }
        BasicText("→", style = TextStyle(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp))
    }
}

@Composable
private fun TipRow(icon: ImageBitmap, name: String, price: String?, loading: Boolean, unavailable: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glassTile(20.dp)
            .clickable(enabled = price != null && !loading, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(bitmap = icon, contentDescription = null, filterQuality = FilterQuality.None, modifier = Modifier.size(32.dp))
        Spacer(Modifier.width(14.dp))
        BasicText(name, modifier = Modifier.weight(1f), style = TextStyle(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp), maxLines = 2)
        when {
            loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Color.White)
            price != null -> BasicText(
                price,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 12.dp, vertical = 6.dp),
                style = TextStyle(color = Color(0xFF1A0A08), fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            )
            else -> Icon(Icons.Rounded.CloudOff, contentDescription = unavailable, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun Benefit(emoji: String, title: String, body: String) {
    Row(Modifier.fillMaxWidth().glassTile(20.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(emoji, style = TextStyle(fontSize = 26.sp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            BasicText(title, style = TextStyle(color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp))
            BasicText(body, style = TextStyle(color = Color.White.copy(alpha = 0.78f), fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp))
        }
    }
}