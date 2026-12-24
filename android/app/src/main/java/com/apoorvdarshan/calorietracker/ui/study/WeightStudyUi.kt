package com.apoorvdarshan.calorietracker.ui.study

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.services.study.WeightStudy
import com.apoorvdarshan.calorietracker.services.study.WeightStudyStore
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.onboarding.OnboardingCard
import com.apoorvdarshan.calorietracker.ui.onboarding.OnboardingChoiceCard
import com.apoorvdarshan.calorietracker.ui.onboarding.OnboardingFooter
import com.apoorvdarshan.calorietracker.ui.onboarding.OnboardingPage
import com.apoorvdarshan.calorietracker.ui.onboarding.OnboardingQuietButton
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.launch
import java.text.NumberFormat

private const val PRIVACY_URL = "https://fud-ai.app/privacy.html"

/** What is shared, what never is, and how to stop. The pop-up and onboarding both show this. */
@Composable
internal fun WeightStudyFacts() = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Fact(Icons.Outlined.IosShare, stringResource(R.string.weight_study_share_title), stringResource(R.string.weight_study_share_text))
    Fact(Icons.Outlined.Lock, stringResource(R.string.weight_study_never_title), stringResource(R.string.weight_study_never_text))
    Fact(Icons.Outlined.PanTool, stringResource(R.string.weight_study_stop_title), stringResource(R.string.weight_study_stop_text))
}

@Composable
private fun Fact(icon: ImageVector, title: String, text: String) = Row(Modifier.semantics(mergeDescendants = true) {}) {
    Icon(icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(24.dp))
    Spacer(Modifier.width(14.dp))
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Text(text, fontSize = 15.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
    }
}

/** "People sharing now: 640", live from the server. Hidden until there is a number to show. */
@Composable
internal fun WeightStudyPeople(state: WeightStudyStore.State, modifier: Modifier = Modifier) {
    val people = state.people ?: return
    if (people == 0 && WeightStudy.IS_OPEN) return
    val number = NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(people)
    Row(modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Group, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.weight_study_people, number),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** Above the button on every page that asks: age, agreement and the privacy policy. */
@Composable
internal fun WeightStudyAgreement(failed: Boolean) {
    val uriHandler = LocalUriHandler.current
    val grey = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (failed) Small(stringResource(R.string.weight_study_failed), MaterialTheme.colorScheme.error)
        Small(stringResource(R.string.weight_study_agree), grey)
        TextButton(onClick = { uriHandler.openUri(PRIVACY_URL) }) {
            Text(stringResource(R.string.about_privacy), fontSize = 13.sp, color = AppColors.Calorie)
        }
        // Debug builds only: the release build shows none of this while the study is closed.
        if (!WeightStudy.IS_OPEN) Small("Preview: nothing is sent.", grey)
    }
}

@Composable
private fun Small(text: String, color: androidx.compose.ui.graphics.Color) =
    Text(text, fontSize = 13.sp, lineHeight = 18.sp, color = color, textAlign = TextAlign.Center)

/** The pop-up for people who already use Fud AI, and what the switch in Settings opens. */
@Composable
internal fun WeightStudyDialog(store: WeightStudyStore, profile: UserProfile, onFinish: () -> Unit) {
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    var includesPast by rememberSaveable { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(store) { store.refreshPeople() }
    // Only its own buttons count as an answer.
    FudGlassDialog(onDismissRequest = {}) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconTile(Icons.Outlined.MonitorWeight, color = AppMeaning.Body)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.weight_study_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Text(
                stringResource(R.string.weight_study_intro),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
            )
            WeightStudyPeople(state)
            WeightStudyFacts()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OnboardingChoiceCard(
                    Icons.Outlined.History, stringResource(R.string.weight_study_past), selected = includesPast,
                    onClick = { includesPast = true }, compact = true
                )
                OnboardingChoiceCard(
                    Icons.Outlined.CalendarToday, stringResource(R.string.weight_study_today), selected = !includesPast,
                    onClick = { includesPast = false }, compact = true
                )
            }
            WeightStudyAgreement(failed)
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.weight_study_button),
            onPrimary = {
                busy = true
                failed = false
                scope.launch {
                    val joined = store.start(includesPast, profile)
                    busy = false
                    if (joined) onFinish() else failed = true
                }
            },
            modifier = Modifier.testTag("weightStudy.actions"),
            dismissText = stringResource(R.string.post_update_product_hunt_not_now),
            onDismiss = { if (!busy) onFinish() },
            primaryEnabled = !busy
        )
    }
}

/** The same question for new people. There are no past logs to choose about yet. */
@Composable
internal fun WeightStudyStep(store: WeightStudyStore, profile: () -> UserProfile, onAnswered: () -> Unit) {
    val state by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    OnboardingPage(
        title = stringResource(R.string.weight_study_title),
        subtitle = stringResource(R.string.weight_study_intro),
        footer = {
            OnboardingFooter(
                text = stringResource(R.string.weight_study_button),
                enabled = !busy,
                onClick = {
                    busy = true
                    failed = false
                    scope.launch {
                        val joined = store.start(includesPast = true, profile = profile())
                        busy = false
                        if (joined) onAnswered() else failed = true
                    }
                },
                accessory = { WeightStudyAgreement(failed) }
            ) {
                OnboardingQuietButton(stringResource(R.string.post_update_product_hunt_not_now), onClick = { if (!busy) onAnswered() })
            }
        }
    ) {
        WeightStudyPeople(state)
        OnboardingCard { WeightStudyFacts() }
    }
}
