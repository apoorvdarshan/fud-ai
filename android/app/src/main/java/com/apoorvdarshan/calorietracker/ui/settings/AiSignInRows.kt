package com.apoorvdarshan.calorietracker.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.signin.AiSignIn
import com.apoorvdarshan.calorietracker.services.signin.AiSignInProblem
import com.apoorvdarshan.calorietracker.services.signin.AiSignInProvider
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppStatusTag
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import kotlinx.coroutines.launch

/**
 * Sign In with OpenRouter or Hugging Face, above the field for a key, or "Signed in" with a way
 * out. Shows nothing for other providers. How it went is shown by MainActivity, because Android
 * may have started the app again while the browser was open.
 */
@Composable
internal fun AiSignInRows(
    provider: AIProvider, container: AppContainer, modifier: Modifier = Modifier, isAboveKeyField: Boolean = true
) {
    val target = AiSignInProvider.of(provider) ?: return
    val signIn = container.aiSignIn
    val status by signIn.status.collectAsState()
    val revision by signIn.revision.collectAsState()
    val signedIn = remember(provider, revision) { container.keyStore.isSignedIn(provider) }
    var asksToReplace by remember(provider) { mutableStateOf(false) }
    var leftKeyPage by remember(provider) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val name = stringResource(provider.displayNameRes)
    val busy = status is AiSignIn.Status.Working

    fun open() {
        scope.launch {
            val page = signIn.begin(target) ?: return@launch
            if (!context.openTab(page)) signIn.browserMissing(target)
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (signedIn) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                AppStatusTag(stringResource(R.string.ai_sign_in_signed_in), icon = Icons.Filled.CheckCircle)
                SettingsPillButton(
                    stringResource(R.string.cloud_backup_sign_out),
                    { scope.launch { leftKeyPage = signIn.signOut(target) } },
                    Modifier.testTag("ai.sign_out.${target.path}"),
                    enabled = !busy,
                    color = MaterialTheme.colorScheme.error
                )
            }
        } else {
            AppSecondaryButton(
                stringResource(R.string.ai_sign_in_button, name),
                onClick = { if (container.keyStore.apiKey(provider).isNullOrBlank()) open() else asksToReplace = true },
                modifier = Modifier.testTag("ai.sign_in.${target.path}"),
                enabled = !busy,
                icon = ImageVector.vectorResource(target.iconRes)
            )
            Hint(target.noteRes)
            if (isAboveKeyField) Hint(R.string.ai_sign_in_or_paste)
        }
    }

    if (asksToReplace) ReplaceKeyDialog(
        R.string.ai_sign_in_replace_key_title, stringResource(R.string.ai_sign_in_replace_key_message, name),
        onDismiss = { asksToReplace = false }
    ) { open() }
    leftKeyPage?.let { page ->
        GlassAlertDialog(
            onDismissRequest = { leftKeyPage = null },
            title = { Text(stringResource(R.string.ai_sign_in_key_left_title)) },
            text = { Text(stringResource(R.string.ai_sign_in_key_left_message)) },
            confirmButton = {
                TextButton(onClick = { leftKeyPage = null; context.openTab(page) }) {
                    Text(stringResource(R.string.ai_sign_in_key_left_open))
                }
            },
            dismissButton = { TextButton(onClick = { leftKeyPage = null }) { Text(stringResource(R.string.action_done)) } }
        )
    }
}

/** Asks before a pasted key takes the place of a sign-in. */
@Composable
internal fun ReplaceSignInDialog(provider: AIProvider, onDismiss: () -> Unit, onReplace: () -> Unit) = ReplaceKeyDialog(
    R.string.ai_sign_in_replace_sign_in_title,
    stringResource(R.string.ai_sign_in_replace_sign_in_message, stringResource(provider.displayNameRes)),
    onDismiss, onReplace
)

@Composable
private fun ReplaceKeyDialog(@StringRes title: Int, message: String, onDismiss: () -> Unit, onReplace: () -> Unit) = GlassAlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(title)) },
    text = { Text(message) },
    confirmButton = {
        TextButton(onClick = { onDismiss(); onReplace() }) { Text(stringResource(R.string.ai_sign_in_replace)) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } }
)

@Composable
private fun Hint(@StringRes text: Int) = Text(stringResource(text), fontSize = 13.sp, lineHeight = 18.sp, color = settingsGrey)

private val AiSignInProvider.iconRes: Int
    get() = when (this) {
        AiSignInProvider.OPENROUTER -> R.drawable.provider_openrouter
        AiSignInProvider.HUGGING_FACE -> R.drawable.provider_huggingface
    }

private val AiSignInProvider.noteRes: Int
    get() = when (this) {
        AiSignInProvider.OPENROUTER -> R.string.ai_sign_in_note_openrouter
        AiSignInProvider.HUGGING_FACE -> R.string.ai_sign_in_note_hugging_face
    }

/** The browser the person already uses, never a web view, so their password stays out of the app. */
internal fun Context.openTab(url: String): Boolean = runCatching {
    CustomTabsIntent.Builder().setShareState(CustomTabsIntent.SHARE_STATE_OFF).build().launchUrl(this, url.toUri())
}.isSuccess

/** What to tell the person when a sign-in ended, or null while there is nothing to say. */
internal fun AiSignIn.Status.message(context: Context): String? {
    fun text(@StringRes res: Int, provider: AiSignInProvider) = context.getString(res, context.getString(provider.ai.displayNameRes))
    return when (this) {
        is AiSignIn.Status.Done -> text(R.string.ai_sign_in_done, provider)
        is AiSignIn.Status.Failed -> text(
            when (problem) {
                AiSignInProblem.CANCELLED -> R.string.ai_sign_in_cancelled
                AiSignInProblem.REFUSED -> R.string.ai_sign_in_refused
                AiSignInProblem.EXPIRED -> R.string.ai_sign_in_expired
                AiSignInProblem.OFFLINE -> R.string.ai_sign_in_offline
                AiSignInProblem.FAILED -> R.string.ai_sign_in_failed
            },
            provider
        )
        else -> null
    }
}
