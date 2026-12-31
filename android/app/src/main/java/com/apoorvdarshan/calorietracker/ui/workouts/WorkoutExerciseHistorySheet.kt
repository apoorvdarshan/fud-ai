package com.apoorvdarshan.calorietracker.ui.workouts

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppEmptyState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppRow
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.models.ExerciseLiftDay
import com.apoorvdarshan.calorietracker.models.ExerciseLiftHistory
import com.apoorvdarshan.calorietracker.models.GymExerciseStats
import com.apoorvdarshan.calorietracker.models.GymStats
import com.apoorvdarshan.calorietracker.models.WorkoutDate
import com.apoorvdarshan.calorietracker.models.WorkoutPersistedState
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import com.apoorvdarshan.calorietracker.ui.util.shortWeekdayMediumDateFormatter

data class WorkoutExerciseHistoryRequest(
    val itemId: String,
    val name: String
)

private class ExerciseHistory(val stats: GymExerciseStats?, val lifts: List<ExerciseLiftDay>)

/** An exercise over time: its chart and records from everything logged, and its lifts [before] a day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutExerciseHistorySheet(
    request: WorkoutExerciseHistoryRequest,
    selectedDate: LocalDate,
    before: LocalDate,
    weightUnit: WorkoutWeightUnit,
    workouts: WorkoutPersistedState,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val resources = LocalResources.current
    val context = LocalContext.current
    val history by produceState<ExerciseHistory?>(null, request, workouts, before) {
        value = withContext(Dispatchers.Default) {
            val days = GymStats.days(workouts, GymStats.cardioIds(workouts, ExerciseRepository.get(context).cardioIds))
            ExerciseHistory(
                GymStats.exercise(days, request.itemId, request.name),
                ExerciseLiftHistory.history(workouts, request.itemId, request.name, WorkoutDate.key(before))
            )
        }
    }
    // Opened with its content: a sheet that starts with only the title can stay that short.
    val loaded = history ?: return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppLayout.SideMargin)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                LocalExerciseLabels.current.name(request.itemId, request.name),
                fontSize = 20.sp,
                lineHeight = 26.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth().semantics { heading() }
            )
            LazyColumn {
                loaded.stats?.let { stats -> exerciseStatsCards(stats, weightUnit) }
                if (loaded.lifts.isEmpty()) item(key = "empty") {
                    AppCard {
                        AppEmptyState(icon = Icons.Filled.History, title = stringResource(R.string.workout_history_empty))
                    }
                } else item(key = "history.title") {
                    ExerciseListTitle(stringResource(R.string.workout_history))
                }
                itemsIndexed(loaded.lifts, key = { _, day -> day.dateKey }) { index, day ->
                    AppRow(
                        title = dayTitle(resources, day.dateKey, selectedDate),
                        // Isolated, so "85 kg × 9" keeps its order on right-to-left screens.
                        subtitle = "\u2068${ExerciseLiftHistory.formatSummary(day.sets, weightUnit, resources::repsText)}\u2069",
                        modifier = Modifier
                            .exerciseListCard(index, loaded.lifts.size, lineInset = 16.dp)
                            .padding(horizontal = 16.dp)
                    )
                }
            }
        }
    }
}

private fun dayTitle(resources: Resources, dateKey: String, selectedDate: LocalDate): String {
    val date = WorkoutDate.parse(dateKey) ?: return dateKey
    val today = LocalDate.now()
    return when {
        date == today -> resources.getString(R.string.widget_today)
        date == today.minusDays(1) -> resources.getString(R.string.workout_day_yesterday)
        date == selectedDate -> resources.getString(R.string.workout_day_selected)
        else -> date.format(shortWeekdayMediumDateFormatter())
    }
}

/** "12 reps" for a set logged without a weight. */
internal fun Resources.repsText(reps: String): String =
    reps.toIntOrNull()?.let { getQuantityString(R.plurals.workout_reps_count, it, it) } ?: reps
