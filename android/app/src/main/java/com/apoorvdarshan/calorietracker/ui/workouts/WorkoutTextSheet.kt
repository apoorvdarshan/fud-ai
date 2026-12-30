package com.apoorvdarshan.calorietracker.ui.workouts

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.TextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.ui.components.AppSecondaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.GlassSegmentedControl
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WorkoutTextException
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.components.stacksForLargeText
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import com.apoorvdarshan.calorietracker.models.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WorkoutTextSheet(
    container: AppContainer,
    library: List<ExerciseItem>,
    selectedDate: LocalDate,
    unit: WorkoutWeightUnit,
    bodyWeightKg: Double,
    rpeScale: WorkoutRpeScale,
    onAdded: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    initialDescription: String = "",
    analyzeOnOpen: Boolean = false,
    onStartOver: (() -> Unit)? = null,
    analyzeWorkout: suspend (String) -> WorkoutTextDraft = {
        container.foodAnalysis.analyzeWorkout(it, selectedDate, unit, library)
    },
    saveWorkout: suspend (WorkoutTextDraft) -> Unit = { container.workoutRepository.addTextWorkout(it, library) }
) {
    var description by rememberSaveable { mutableStateOf(initialDescription) }
    var draftJson by rememberSaveable { mutableStateOf<String?>(null) }
    val draft = remember(draftJson) { draftJson?.let { Json.decodeFromString<WorkoutTextDraft>(it) } }
    var followUpsJson by rememberSaveable { mutableStateOf("[]") }
    val followUps = remember(followUpsJson) { Json.decodeFromString<List<WorkoutFollowUp>>(followUpsJson) }
    var question by rememberSaveable { mutableStateOf<String?>(null) }
    var options by rememberSaveable { mutableStateOf(listOf<String>()) }
    var reply by rememberSaveable { mutableStateOf("") }
    var voiceReply by rememberSaveable { mutableStateOf(false) }
    var requestGeneration by remember { mutableIntStateOf(0) }
    var requestJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val heightUnit by container.prefs.heightUnit.collectAsState(initial = "cm")
    val metricDistance = heightUnit != "ftin"
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val resources = LocalResources.current
    val labels = LocalExerciseLabels.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var started by rememberSaveable { mutableStateOf(false) }
    val dismiss = { if (!saving) onDismiss() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { !saving })

    fun update(value: WorkoutTextDraft) { draftJson = Json.encodeToString(value); error = null; question = null }

    fun analyze(request: String = WorkoutConversation(description.trim(), followUps).requestDescription()) {
        keyboard?.hide()
        busy = true; error = null
        requestGeneration++
        val generation = requestGeneration
        requestJob = scope.launch {
            try {
                val result = analyzeWorkout(request)
                if (generation == requestGeneration) update(result)
            } catch (e: CancellationException) { throw e }
            catch (e: WorkoutClarification) {
                if (generation == requestGeneration) {
                    question = e.questionRes?.let { resources.getString(it, labels.name(e.exerciseId.orEmpty(), e.exerciseName)) } ?: e.message
                    options = e.options; reply = ""
                }
            }
            catch (e: Exception) {
                if (generation == requestGeneration) error = e.userText(context) ?: resources.getString(R.string.workout_text_prepare_failed)
            }
            finally { if (generation == requestGeneration) busy = false }
        }
    }
    fun answer(text: String) {
        val currentQuestion = question ?: return
        try {
            val conversation = WorkoutConversation(description, followUps).answering(currentQuestion, text)
            followUpsJson = Json.encodeToString(conversation.turns)
            question = null; options = emptyList(); reply = ""
            analyze(conversation.requestDescription())
        } catch (e: Exception) { error = e.userText(context) }
    }
    fun startOver() {
        requestGeneration++
        requestJob?.cancel()
        description = ""; followUpsJson = "[]"; question = null; options = emptyList()
        reply = ""; draftJson = null; error = null; busy = false; voiceReply = false
        onStartOver?.invoke()
    }
    LaunchedEffect(Unit) {
        if (analyzeOnOpen && !started && draft == null) { started = true; analyze() }
    }

    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = AppLayout.SideMargin).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppSectionTitle(stringResource(R.string.workout_text_title))
            if (draft == null && (question != null || followUps.isNotEmpty())) {
                Text(description, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                followUps.forEach { Text(labels.term(it.answer), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (question != null) {
                    Text(question.orEmpty(), fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
                    options.chunked(2).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { option ->
                                AppSecondaryButton(labels.term(option), onClick = { answer(option) }, enabled = !busy, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    TextField(shape = WorkoutFieldShape, colors = workoutFieldColors(), value = reply, onValueChange = { reply = it.take(500) },
                        label = { Text(stringResource(R.string.workout_text_answer)) }, enabled = !busy, modifier = Modifier.fillMaxWidth())
                    AppPrimaryButton(stringResource(R.string.action_continue), onClick = { answer(reply) }, enabled = !busy && reply.isNotBlank())
                    AppSecondaryButton(stringResource(R.string.workout_text_voice_reply), onClick = { voiceReply = true }, enabled = !busy, icon = Icons.Filled.Mic)
                } else {
                    AppPrimaryButton(
                        stringResource(if (busy) R.string.workout_text_preparing else if (error != null) R.string.workout_text_retry else R.string.workout_text_preview),
                        onClick = { analyze() },
                        enabled = !busy
                    )
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            } else if (draft == null) {
                Text(stringResource(R.string.workout_text_intro), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, lineHeight = 21.sp)
                TextField(shape = WorkoutFieldShape, colors = workoutFieldColors(), value = description, onValueChange = { description = it.take(4000); error = null; followUpsJson = "[]"; question = null },
                    enabled = !busy, modifier = Modifier.fillMaxWidth(), minLines = 2,
                    label = { Text(stringResource(R.string.workout_text_description)) },
                    placeholder = { Text(stringResource(R.string.workout_text_example)) })
                AppPrimaryButton(
                    stringResource(if (busy) R.string.workout_text_preparing else if (error != null) R.string.workout_text_retry else R.string.workout_text_preview),
                    onClick = { analyze() },
                    enabled = description.isNotBlank() && !busy
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            } else {
                Text(stringResource(R.string.workout_text_review), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                TextField(shape = WorkoutFieldShape, colors = workoutFieldColors(), value = draft.date, onValueChange = { update(draft.copy(date = it)) },
                    enabled = !saving, label = { Text(stringResource(R.string.workout_text_date)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                draft.exercises.forEach { exercise ->
                    key(exercise.id) {
                        fun edit(value: WorkoutTextExercise) = update(draft.copy(exercises = draft.exercises.map {
                            if (it.id == value.id) value else it
                        }))
                        AppCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(labels.name(exercise.exerciseId.orEmpty(), exercise.name), fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight.Bold)
                            if (exercise.exerciseId == null) Text(stringResource(R.string.workout_text_custom),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            if (exercise.minutes.isNotBlank() || exercise.sets.isEmpty()) {
                                TextField(shape = WorkoutFieldShape, colors = workoutFieldColors(), value = exercise.minutes, onValueChange = { edit(exercise.copy(minutes = it)) },
                                    label = { Text(stringResource(R.string.workout_text_minutes)) }, enabled = !saving, singleLine = true, modifier = Modifier.fillMaxWidth(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            }
                            CardioDistance.sport(exercise.exerciseId.orEmpty())?.let { sport ->
                                CardioDraftDistance(
                                    sport, exercise.distanceMeters, exercise.minutes, metricDistance,
                                    enabled = !saving, onDistance = { edit(exercise.copy(distanceMeters = it)) }
                                )
                            }
                            if (exercise.minutes.isNotBlank()) {
                                Text(stringResource(R.string.workout_text_effort), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                GlassSegmentedControl(
                                    options = listOf("light", "moderate", "vigorous"),
                                    selected = exercise.intensity,
                                    label = {
                                        stringResource(
                                            when (it) {
                                                "light" -> R.string.workout_text_light
                                                "vigorous" -> R.string.workout_text_vigorous
                                                else -> R.string.workout_text_moderate
                                            }
                                        )
                                    },
                                    onSelect = { edit(exercise.copy(intensity = it)) },
                                    enabled = !saving
                                )
                            }
                            if (exercise.sets.isNotEmpty()) {
                                GlassSegmentedControl(
                                    options = listOf("kg", "lbs"),
                                    selected = exercise.unit,
                                    label = { it },
                                    onSelect = { edit(exercise.copy(unit = it)) },
                                    enabled = !saving
                                )
                                Column {
                                    WorkoutSetHeadings(WorkoutWeightUnit.fromStorage(exercise.unit), showsRest = false)
                                    exercise.sets.forEachIndexed { index, set ->
                                        key(set.id) {
                                            fun editSet(change: (WorkoutTextSet) -> WorkoutTextSet) =
                                                edit(exercise.copy(sets = exercise.sets.map { if (it.id == set.id) change(it) else it }))
                                            val weightLabel = stringResource(R.string.workout_text_set_weight, index + 1, exercise.unit)
                                            val repsLabel = stringResource(R.string.workout_text_reps)
                                            val rpeLabel = stringResource(R.string.workout_text_rpe)
                                            // As in the diary, large numbers get the whole width and the set's name goes above them.
                                            if (stacksForLargeText) Text(
                                                stringResource(R.string.workout_set_number, index + 1),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(top = 4.dp)
                                            )
                                            Row(
                                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(SetSpacing)
                                            ) {
                                                if (!stacksForLargeText) WorkoutSetName(index)
                                                WorkoutSetField(set.weight, { value -> editSet { it.copy(weight = value) } }, exercise.unit,
                                                    KeyboardType.Decimal, Modifier.weight(1f).semantics { contentDescription = weightLabel }, enabled = !saving)
                                                WorkoutSetField(set.reps, { value -> editSet { it.copy(reps = value) } }, repsLabel,
                                                    KeyboardType.Number, Modifier.weight(1f).semantics { contentDescription = repsLabel }, enabled = !saving)
                                                WorkoutSetField(set.rpe, { value -> editSet { it.copy(rpe = value) } }, "RPE",
                                                    KeyboardType.Decimal, Modifier.weight(1f).semantics { contentDescription = rpeLabel }, enabled = !saving)
                                            }
                                        }
                                    }
                                }
                            }
                            TextButton(onClick = { update(draft.copy(exercises = draft.exercises.filterNot { it.id == exercise.id })) },
                                enabled = !saving, modifier = Modifier.offset(x = (-12).dp)) {
                                Text(stringResource(R.string.workout_text_remove), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                val estimate = remember(draft, bodyWeightKg, unit, rpeScale) {
                    runCatching { WorkoutBurnEstimator.estimate(draft.planned(library), bodyWeightKg, unit, rpeScale) }.getOrNull()
                }
                val energyUnit = LocalEnergyUnit.current
                estimate?.let {
                    AppCard(padding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                        AppRow(
                            title = stringResource(
                                energyUnit.pick(R.string.workout_text_estimate, R.string.workout_text_estimate_kj),
                                energyUnit.displayValue(it.calories)
                            ),
                            icon = Icons.Filled.LocalFireDepartment,
                            color = AppMeaning.EnergyBurn
                        )
                    }
                }
                Text(stringResource(R.string.workout_text_calories_note), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                AppPrimaryButton(
                    stringResource(if (saving) R.string.workout_text_adding else R.string.workout_text_add),
                    onClick = {
                        saving = true; error = null
                        scope.launch {
                            try {
                                draft.planned(library)
                                saveWorkout(draft)
                                onAdded(LocalDate.parse(draft.date))
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { error = e.userText(context) ?: resources.getString(R.string.workout_text_save_failed) }
                            finally { saving = false }
                        }
                    },
                    enabled = !saving && draft.exercises.isNotEmpty()
                )
                AppSecondaryButton(
                    stringResource(R.string.workout_text_edit),
                    onClick = { draftJson = null; error = null; followUpsJson = "[]"; question = null },
                    enabled = !saving
                )
            }
            TextButton(onClick = { startOver() }, enabled = !saving, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text(stringResource(R.string.workout_text_start_over), color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    if (voiceReply) com.apoorvdarshan.calorietracker.ui.home.VoiceInputSheet(
        container = container, onDismiss = { voiceReply = false },
        onSubmit = { voiceReply = false; answer(it) }
    )
}

/** Translated text for errors the app words itself; anything else keeps its own message. */
private fun Exception.userText(context: Context): String? = when (this) {
    is WorkoutTextException -> context.getString(messageRes)
    is AiError -> userMessage(context)
    else -> localizedMessage
}
