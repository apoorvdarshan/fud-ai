package com.apoorvdarshan.calorietracker.ui.components

import android.Manifest
import android.media.AudioManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.coach.CoachRecordingIndicator
import com.apoorvdarshan.calorietracker.ui.coach.CoachRoundButton
import com.apoorvdarshan.calorietracker.ui.coach.CoachVoiceCancelButton
import com.apoorvdarshan.calorietracker.ui.coach.CoachVoiceController
import com.apoorvdarshan.calorietracker.ui.coach.VoicePhase
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Adds spoken words to the end of a note. What is already there never changes. */
internal fun appendDictation(text: String, spoken: String): String {
    val words = spoken.trim()
    return when {
        words.isEmpty() -> text
        text.isEmpty() || text.last().isWhitespace() -> text + words
        else -> "$text $words"
    }
}

/** Speaking into a multi-line text box, with Coach's recorder. Made by [rememberNoteDictation]. */
@Stable
class NoteDictation internal constructor(
    internal val voice: CoachVoiceController,
    error: MutableState<String?>,
    internal val start: () -> Unit
) {
    /** Why the last recording gave no words, until the next one or until something is typed. */
    internal var error by error

    /** Recording, or waiting for the words. The screen's main action waits for this to end. */
    val busy: Boolean get() = voice.phase != VoicePhase.Idle
}

/**
 * Call it in the same window as the text box (inside the sheet's content): leaving that window
 * ends the recording, so the microphone never stays on behind something else.
 */
@Composable
fun rememberNoteDictation(
    container: AppContainer,
    text: String,
    onTextChange: (String) -> Unit
): NoteDictation {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val permissionDenied = stringResource(R.string.voice_mic_permission_denied)
    val currentText by rememberUpdatedState(text)
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    val error = remember { mutableStateOf<String?>(null) }

    val voice = remember {
        CoachVoiceController(context, container, scope, onError = { error.value = it }) { spoken ->
            currentOnTextChange(appendDictation(currentText, spoken))
        }
    }
    fun record() {
        scope.launch {
            // Read when it starts, so the first tap already has the chosen provider.
            val provider = container.prefs.selectedSpeechProvider.first()
            val locale = container.prefs.selectedSpeechLanguage(provider).first().nativeLocaleTag()
            if (voice.phase != VoicePhase.Idle) return@launch
            voice.provider = provider
            voice.nativeLocale = locale
            voice.begin()
            voice.lock()
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) record() else error.value = permissionDenied
    }
    DisposableEffect(voice) { onDispose { voice.cancel() } }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { if (voice.recording) voice.cancel() }
    LaunchedEffect(voice.recording) {
        // A phone call takes the microphone, on some phones without leaving the app.
        val audio = context.getSystemService(AudioManager::class.java)
        while (voice.recording) {
            if (audio.mode == AudioManager.MODE_RINGTONE || audio.mode == AudioManager.MODE_IN_CALL) voice.cancel()
            delay(300)
        }
    }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) {
        if (focused || !voice.recording) return@LaunchedEffect
        // Another window of the app opened on top: what was said so far still goes into the box.
        // Leaving the app also takes the focus away, and the pause that follows discards it.
        delay(300)
        if (voice.recording) voice.stopAndSend()
    }

    return remember {
        NoteDictation(voice, error) {
            error.value = null
            focusManager.clearFocus(force = true)
            keyboard?.hide()
            if (voice.hasMicPermission()) record() else permission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

/** The bottom row of the text box: the microphone, or the running recording with Cancel and Stop. */
@Composable
fun NoteDictationBar(dictation: NoteDictation, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val voice = dictation.voice
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Read on its own by TalkBack, not as part of the text field around it.
        Row(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            val error = dictation.error
            if (dictation.busy) {
                CoachRecordingIndicator(voice, liveOverflow = TextOverflow.StartEllipsis)
            } else if (error != null) {
                Text(
                    error,
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        }
        if (dictation.busy) CoachVoiceCancelButton(voice::cancel)
        if (voice.phase != VoicePhase.Transcribing) {
            val recording = voice.recording
            CoachRoundButton(
                icon = if (recording) Icons.Filled.Stop else Icons.Filled.Mic,
                contentDescription = stringResource(if (recording) R.string.voice_stop else R.string.coach_input_voice_a11y),
                enabled = enabled || recording,
                onClick = { if (recording) voice.stopAndSend() else dictation.start() },
                tint = if (recording) AppColors.OnCalorie else AppColors.Calorie,
                fill = if (recording) AppColors.Calorie else AppColors.Calorie.copy(alpha = 0.14f)
            )
        }
    }
}
