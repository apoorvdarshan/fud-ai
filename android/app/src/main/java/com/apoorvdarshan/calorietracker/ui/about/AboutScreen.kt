package com.apoorvdarshan.calorietracker.ui.about

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Work
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FudAILinks
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.services.hosted.BillingManager
import com.apoorvdarshan.calorietracker.services.hosted.PurchaseOutcome
import com.apoorvdarshan.calorietracker.services.update.AndroidUpdateChecker
import com.apoorvdarshan.calorietracker.services.update.AndroidUpdateState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.TIP_TIERS
import com.apoorvdarshan.calorietracker.ui.hosted.findActivity
import com.apoorvdarshan.calorietracker.ui.settings.SettingRow
import com.apoorvdarshan.calorietracker.ui.settings.SettingsDivider
import com.apoorvdarshan.calorietracker.ui.settings.settingsGrey
import com.revenuecat.purchases.models.StoreProduct
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

enum class AboutSettingsCategory(val titleRes: Int, val icon: ImageVector) {
    APP_UPDATES(R.string.about_category_app_updates, Icons.Filled.SystemUpdate),
    SUPPORT(R.string.about_category_support, Icons.Filled.Favorite),
    HELP_FEEDBACK(R.string.about_category_help_feedback, Icons.Filled.BugReport),
    COMMUNITY(R.string.about_category_community, Icons.Filled.AlternateEmail),
    LEGAL(R.string.about_category_legal, Icons.Filled.Lock);

    val voiceSection: com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection
        get() = when (this) {
            APP_UPDATES -> com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection.APP_UPDATES
            SUPPORT -> com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection.ABOUT
            HELP_FEEDBACK -> com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection.HELP_FEEDBACK
            COMMUNITY -> com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection.COMMUNITY
            LEGAL -> com.apoorvdarshan.calorietracker.services.voice.VoiceSettingsSection.LEGAL
        }
}

@Composable
fun AboutAppHeader() {
    val context = LocalContext.current
    val currentVersion = remember(context) { AndroidUpdateChecker.currentVersion(context) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.ic_logo),
            contentDescription = null,
            modifier = Modifier.size(64.dp)
        )
        Text(
            text = stringResource(R.string.app_name),
            fontSize = 22.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        AppStatusTag(stringResource(R.string.about_version_format, currentVersion), color = AppColors.Calorie)
    }
}

/** Rows for one focused About category, embedded in the existing Settings layout. */
@Composable
fun AboutSettingsRows(category: AboutSettingsCategory, billing: BillingManager? = null, onUpdateChecked: (AndroidUpdateState) -> Unit = {}) {
    val ctx = LocalContext.current
    val shareText = stringResource(R.string.about_share_message)
    val shareChooser = stringResource(R.string.about_share_chooser)
    val currentVersion = remember(ctx) { AndroidUpdateChecker.currentVersion(ctx) }
    var updateState by remember { mutableStateOf<AndroidUpdateState>(AndroidUpdateState.Idle) }
    var showLiteRtNotices by remember { mutableStateOf(false) }
    var showWhisperNotices by remember { mutableStateOf(false) }
    var showSherpaNotices by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun open(url: String) =
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    /** Prefer Custom Tabs so GitHub issue forms keep `?template=` instead of the native app chooser. */
    fun openGithubIssueForm(url: String) {
        val uri = Uri.parse(url)
        runCatching {
            CustomTabsIntent.Builder().build().launchUrl(ctx, uri)
        }.onFailure {
            open(url)
        }
    }

    fun openPlayStore() = openPlayStore(ctx)

    fun refreshUpdateState() {
        scope.launch {
            updateState = AndroidUpdateState.Checking
            updateState = AndroidUpdateChecker.check(ctx, currentVersion).also(onUpdateChecked)
        }
    }

    LaunchedEffect(category, currentVersion) {
        if (category == AboutSettingsCategory.APP_UPDATES) {
            updateState = AndroidUpdateState.Checking
            updateState = AndroidUpdateChecker.check(ctx, currentVersion).also(onUpdateChecked)
        }
    }

    fun share() {
        ctx.startActivity(Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareText)
            },
            shareChooser
        ))
    }

    fun rate() {
        openPlayStore()
    }

    fun email() = ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:apoorv@fud-ai.app")))

    Column(Modifier.fillMaxWidth()) {
        when (category) {
            AboutSettingsCategory.APP_UPDATES -> {
                UpdateRow(
                    state = updateState,
                    currentVersion = currentVersion,
                    onRefresh = ::refreshUpdateState,
                    onOpenStore = ::openPlayStore
                )
                SettingsDivider()
                AboutRow(Icons.Filled.Code, stringResource(R.string.about_open_source)) {
                    open("https://github.com/apoorvdarshan/fud-ai")
                }
            }

            AboutSettingsCategory.SUPPORT -> {
                // Tips go through Google Play Billing (Play Payments policy: no
                // links to outside payment methods in an app that sells digital goods).
                if (billing != null && billing.isAvailable) {
                    TipJarRows(billing)
                    SettingsDivider()
                }
                AboutRow(Icons.Filled.Star, stringResource(R.string.about_rate), showArrow = false, onClick = ::rate)
                SettingsDivider()
                AboutRow(Icons.Filled.Share, stringResource(R.string.about_share), showArrow = false, onClick = ::share)
                SettingsDivider()
                AboutRow(Icons.Filled.Stars, stringResource(R.string.about_star_github)) {
                    open("https://github.com/apoorvdarshan/fud-ai")
                }
                SettingsDivider()
                AboutRow(Icons.Filled.ThumbUp, stringResource(R.string.about_vote_ph)) {
                    open(FudAILinks.PRODUCT_HUNT)
                }
            }

            AboutSettingsCategory.HELP_FEEDBACK -> {
                AboutRow(Icons.Filled.BugReport, stringResource(R.string.about_report_issue)) {
                    openGithubIssueForm("https://github.com/apoorvdarshan/fud-ai/issues/new?template=bug_report.yml")
                }
                SettingsDivider()
                AboutRow(Icons.Filled.Forum, stringResource(R.string.about_report_issue_discord)) {
                    open(FudAILinks.DISCORD)
                }
                SettingsDivider()
                AboutRow(Icons.Filled.Lightbulb, stringResource(R.string.about_request_feature)) {
                    openGithubIssueForm("https://github.com/apoorvdarshan/fud-ai/issues/new?template=feature_request.yml")
                }
                SettingsDivider()
                AboutRow(Icons.Filled.Forum, stringResource(R.string.about_request_feature_discord)) {
                    open(FudAILinks.DISCORD)
                }
                SettingsDivider()
                AboutRow(Icons.Filled.Email, stringResource(R.string.about_contact), onClick = ::email)
            }

            AboutSettingsCategory.COMMUNITY -> {
                AboutRow(Icons.Filled.Forum, stringResource(R.string.about_join_discord)) {
                    open(FudAILinks.DISCORD)
                }
                SettingsDivider()
                AboutRow(Icons.Filled.AlternateEmail, stringResource(R.string.about_follow_x)) {
                    open(FudAILinks.X)
                }
                SettingsDivider()
                AboutRow(Icons.Filled.Work, stringResource(R.string.about_follow_linkedin)) {
                    open("https://www.linkedin.com/company/fud-ai-app")
                }
                SettingsDivider()
                AboutRow(Icons.Filled.CameraAlt, stringResource(R.string.about_follow_instagram)) {
                    open(FudAILinks.INSTAGRAM)
                }
            }

            AboutSettingsCategory.LEGAL -> {
                AboutRow(Icons.Filled.Lock, stringResource(R.string.about_privacy)) {
                    open("https://fud-ai.app/privacy.html")
                }
                SettingsDivider()
                AboutRow(Icons.Filled.Description, stringResource(R.string.about_terms)) {
                    open("https://fud-ai.app/terms.html")
                }
                SettingsDivider()
                AboutRow(
                    Icons.Filled.Business,
                    stringResource(R.string.about_udyam),
                    subtitle = stringResource(R.string.about_udyam_desc)
                ) {
                    open("https://udyamregistration.gov.in/")
                }
                SettingsDivider()
                DunAndBradstreetRow()
                SettingsDivider()
                SettingRow(
                    stringResource(R.string.about_ace), "",
                    leadingContent = {
                        Image(
                            painter = painterResource(R.drawable.ace_cpt_mark),
                            contentDescription = null,
                            modifier = Modifier.size(24.dp).clip(RoundedCornerShape(4.dp))
                        )
                    },
                    subtitle = stringResource(R.string.about_ace_desc)
                ) {
                    open("https://credentials.acefitness.org/d23fcb24-899b-4588-be1b-93298a039289")
                }
                SettingsDivider()
                AboutRow(
                    Icons.Filled.Description,
                    stringResource(R.string.about_litert_notices)
                ) {
                    showLiteRtNotices = true
                }
                SettingsDivider()
                AboutRow(
                    Icons.Filled.Description,
                    stringResource(R.string.about_whisper_notices)
                ) {
                    showWhisperNotices = true
                }
                SettingsDivider()
                AboutRow(
                    Icons.Filled.Description,
                    stringResource(R.string.about_sherpa_notices)
                ) {
                    showSherpaNotices = true
                }
            }
        }
    }

    if (showLiteRtNotices) {
        ThirdPartyNoticesDialog(
            titleRes = R.string.about_litert_notices,
            loadErrorRes = R.string.about_litert_notices_load_error,
            assetName = LITERT_NOTICE_ASSET,
            onDismiss = { showLiteRtNotices = false }
        )
    }
    if (showWhisperNotices) {
        ThirdPartyNoticesDialog(
            titleRes = R.string.about_whisper_notices,
            loadErrorRes = R.string.about_whisper_notices_load_error,
            assetName = WHISPER_NOTICE_ASSET,
            onDismiss = { showWhisperNotices = false }
        )
    }
    if (showSherpaNotices) {
        ThirdPartyNoticesDialog(
            titleRes = R.string.about_sherpa_notices,
            loadErrorRes = R.string.about_sherpa_notices_load_error,
            assetName = SHERPA_NOTICE_ASSET,
            onDismiss = { showSherpaNotices = false }
        )
    }
}

@Composable
private fun ThirdPartyNoticesDialog(
    @StringRes titleRes: Int,
    @StringRes loadErrorRes: Int,
    assetName: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var chunks by remember(context, assetName, loadErrorRes) {
        mutableStateOf<List<String>?>(null)
    }
    LaunchedEffect(context, assetName, loadErrorRes) {
        chunks = withContext(Dispatchers.IO) {
            readNoticeChunks(context, assetName, loadErrorRes)
        }
    }
    FudGlassDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.fillMaxHeight(0.9f)
    ) {
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        // The largest bundled notice is ~1.9 MB. Lazy 8 KiB chunks keep opening and scrolling
        // cheap, while SelectionContainer lets users select/copy every displayed section.
        val visibleChunks = chunks
        if (visibleChunks == null) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = AppColors.Calorie)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                items(visibleChunks) { chunk ->
                    SelectionContainer {
                        Text(
                            text = chunk,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                        )
                    }
                }
            }
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_done),
            onPrimary = onDismiss
        )
    }
}

private fun readNoticeChunks(
    context: Context,
    assetName: String,
    @StringRes loadErrorRes: Int
): List<String> = runCatching {
    context.assets.open(assetName).bufferedReader().use { reader ->
        buildList {
            val chunk = StringBuilder(NOTICE_CHUNK_CHARACTERS)
            reader.forEachLine { line ->
                if (chunk.isNotEmpty() &&
                    chunk.length + line.length + 1 > NOTICE_CHUNK_CHARACTERS
                ) {
                    add(chunk.toString())
                    chunk.clear()
                }
                chunk.appendLine(line)
            }
            if (chunk.isNotEmpty()) add(chunk.toString())
        }
    }
}.getOrElse {
    listOf(context.getString(loadErrorRes))
}

private const val LITERT_NOTICE_ASSET = "THIRD_PARTY_NOTICES_LiteRTLM_v0.16.0.txt"
private const val WHISPER_NOTICE_ASSET = "THIRD_PARTY_NOTICES_WhisperBase.txt"
private const val SHERPA_NOTICE_ASSET = "THIRD_PARTY_NOTICES_SherpaONNX.txt"
private const val NOTICE_CHUNK_CHARACTERS = 8 * 1024

@Composable
fun AboutFooter() {
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            stringResource(R.string.about_made_by),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = settingsGrey
        )
        Text(
            stringResource(R.string.about_with_care),
            fontSize = 12.sp,
            color = settingsGrey
        )
    }
}

private fun openPlayStore(context: Context) = AndroidUpdateChecker.openPlayStore(context)

@Composable
internal fun UpdateRow(
    state: AndroidUpdateState,
    currentVersion: String,
    onRefresh: () -> Unit,
    onOpenStore: () -> Unit
) {
    when (state) {
        AndroidUpdateState.Checking -> SettingRow(
            stringResource(R.string.about_update_checking), "", Icons.Filled.Sync, busy = true, onClick = {}
        )
        is AndroidUpdateState.Available -> SettingRow(
            stringResource(R.string.about_update_available), "",
            leadingContent = {
                Icon(Icons.Filled.SystemUpdate, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.align(Alignment.TopEnd).size(8.dp).clip(CircleShape).background(AppColors.Calorie))
                }
            },
            subtitle = stringResource(
                R.string.about_update_details_format,
                state.current,
                state.latestBuild?.let { stringResource(R.string.about_update_build, it) } ?: state.latest
            ),
            trailing = {
                Text(
                    stringResource(R.string.about_update_action),
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.OnCalorie,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(AppColors.Calorie)
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            },
            onClick = onOpenStore
        )
        is AndroidUpdateState.Failed -> SettingRow(
            stringResource(R.string.about_check_updates), "", Icons.Filled.Sync,
            subtitle = stringResource(R.string.about_version_format, state.current),
            showArrow = false,
            onClick = onRefresh
        )
        is AndroidUpdateState.UpToDate -> SettingRow(
            stringResource(R.string.about_app_version), state.current, Icons.Filled.CheckCircle,
            showArrow = false,
            onClick = onRefresh
        )
        AndroidUpdateState.Idle -> SettingRow(
            stringResource(R.string.about_check_updates), "", Icons.Filled.Sync,
            subtitle = stringResource(R.string.about_version_format, currentVersion),
            showArrow = false,
            onClick = onRefresh
        )
    }
}

@Composable
private fun DunAndBradstreetRow() {
    val locale = LocalConfiguration.current.locales[0]
    val date = remember(locale) {
        LocalDate.of(2026, 10, 28).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale))
    }
    SelectionContainer {
        SettingRow(
            stringResource(R.string.about_duns), "311099925", Icons.Filled.Business,
            modifier = Modifier.testTag("about.legal.duns"),
            subtitle = "Dun & Bradstreet\n" + stringResource(R.string.about_duns_issued, date),
            onClick = null
        )
    }
}

@Composable
private fun AboutRow(
    icon: ImageVector,
    label: String,
    subtitle: String? = null,
    showArrow: Boolean = true,
    onClick: () -> Unit
) = SettingRow(label, "", icon, subtitle = subtitle, showArrow = showArrow, onClick = onClick)

/** iOS tip jar parity: four consumable Play products with PixelLab pixel-art icons. */
@Composable
internal fun TipJarRows(billing: BillingManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var products by remember { mutableStateOf<Map<String, StoreProduct>?>(null) }
    var purchasingId by remember { mutableStateOf<String?>(null) }
    var thanked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        products = billing.loadProducts(TIP_TIERS.map { it.productId }).associateBy { it.id }
    }

    Text(
        stringResource(R.string.tip_jar_title),
        fontSize = 17.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(start = AppLayout.CardPadding, top = 12.dp, bottom = 4.dp).semantics { heading() }
    )
    TIP_TIERS.forEachIndexed { index, tier ->
        if (index > 0) SettingsDivider()
        val product = products?.get(tier.productId)
        SettingRow(
            stringResource(tier.nameRes), "",
            leadingContent = {
                // Pixel art: nearest-neighbour scaling keeps the pixels crisp.
                Image(
                    bitmap = ImageBitmap.imageResource(tier.icon),
                    contentDescription = null,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.size(24.dp)
                )
            },
            busy = purchasingId == tier.productId || products == null,
            trailing = {
                if (product != null) {
                    Text(product.price.formatted, color = AppColors.Calorie, fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(
                        Icons.Filled.CloudOff,
                        contentDescription = stringResource(R.string.tip_unavailable),
                        tint = settingsGrey,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        ) {
            val activity = context.findActivity()
            if (product == null || activity == null || purchasingId != null) return@SettingRow
            purchasingId = tier.productId
            scope.launch {
                if (billing.purchaseProduct(activity, product) == PurchaseOutcome.Success) thanked = true
                purchasingId = null
            }
        }
    }

    if (thanked) {
        FudGlassDialog(onDismissRequest = { thanked = false }) {
            Text(stringResource(R.string.tip_thanks_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.tip_thanks_body), style = MaterialTheme.typography.bodyMedium)
            FudGlassDialogActions(primaryText = stringResource(R.string.action_done), onPrimary = { thanked = false })
        }
    }
}
