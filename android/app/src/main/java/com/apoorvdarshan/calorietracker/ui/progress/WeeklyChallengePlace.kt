package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeWeek
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import com.apoorvdarshan.calorietracker.ui.components.GlassSegmentedControl
import com.apoorvdarshan.calorietracker.ui.components.SlantedSegmentBar
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** This week or last week, its dates, and how long there is left. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChallengeWeekHeader(
    weekStart: LocalDate,
    today: LocalDate,
    showsLastWeek: Boolean,
    isOffline: Boolean,
    onSelect: (lastWeek: Boolean) -> Unit
) {
    val end = WeeklyChallengeWeek.endFor(weekStart)
    val daysLeft = ChronoUnit.DAYS.between(today, end).toInt()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        GlassSegmentedControl(
            options = listOf(false, true),
            selected = showsLastWeek,
            label = { stringResource(if (it) R.string.challenge_last_week else R.string.challenge_weekly_breakdown) },
            onSelect = onSelect
        )
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = formatProgressPeriod(LocalContext.current, weekStart, end, today),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(end = 12.dp)
            )
            Text(
                text = when {
                    showsLastWeek -> stringResource(R.string.challenge_final_results)
                    daysLeft <= 0 -> stringResource(R.string.challenge_ends_today)
                    else -> pluralStringResource(R.plurals.challenge_ends_in_days, daysLeft, daysLeft)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (isOffline) ChallengeOfflineNote()
    }
}

@Composable
internal fun ChallengeOfflineNote() = Text(
    text = stringResource(R.string.challenge_offline_status),
    modifier = Modifier.padding(horizontal = 4.dp),
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.error
)

/** The person's own place, points, and how far the next place is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChallengePlaceCard(ui: WeeklyChallengeUiState, actions: WeeklyChallengeActions) {
    val board = ui.overall
    val viewer = board?.viewer ?: board?.rankings?.firstOrNull { it.isViewer }
    val rank = viewer?.rank
    val place = rank?.let { stringResource(R.string.challenge_rank_format, it) }
    val points = viewer?.score ?: ui.week.points.total
    val isPublic = ui.profile?.publicLeaderboard != false
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 24.dp, padding = 0.dp) {
        Box(Modifier.fillMaxWidth().background(AppColors.Calorie.copy(alpha = 0.09f))) {
            Column(
                Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (place != null) {
                        Text(
                            text = if (ui.showsLastWeek) stringResource(R.string.challenge_finished_rank, place) else place,
                            modifier = Modifier.padding(end = 44.dp),
                            fontSize = if (ui.showsLastWeek) 30.sp else 60.sp,
                            lineHeight = if (ui.showsLastWeek) 38.sp else 64.sp,
                            fontWeight = FontWeight.Bold,
                            color = AppColors.Calorie
                        )
                    }
                    if (place != null || points > 0 || !isPublic) {
                        FlowRow(
                            modifier = if (place == null) Modifier.padding(end = 44.dp) else Modifier,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = challengePointsStyled(points, 24.sp),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.alignByBaseline()
                            )
                            board?.totalCount?.takeIf { it > 0 }?.let { ranked ->
                                Text(
                                    text = pluralStringResource(R.plurals.challenge_people_ranked, ranked, ranked),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.alignByBaseline()
                                )
                            }
                        }
                    } else if (!ui.showsLastWeek || board != null) {
                        Text(
                            text = stringResource(
                                if (ui.showsLastWeek) R.string.challenge_not_ranked_last_week
                                else R.string.challenge_log_first_food
                            ),
                            modifier = Modifier.padding(end = 44.dp, top = 8.dp),
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                    if (!ui.showsLastWeek) viewer?.placesGained?.let { MovementLabel(it) }
                }
                if (viewer != null && rank != null && !ui.showsLastWeek) {
                    val next = if (rank == 1) board?.behind else board?.ahead
                    // Someone blocked is never named.
                    if (next == null || next.participantId !in ui.blockedParticipants) NextPlace(viewer, rank, next)
                }
                if (!isPublic) {
                    Column {
                        Text(
                            text = stringResource(R.string.challenge_group_not_public_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.challenge_group_not_public_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = actions.showOnPublicLeaderboard, enabled = !ui.isMutating,
                            // Lined up with the text above it.
                            contentPadding = PaddingValues(vertical = 8.dp)
                        ) {
                            Text(stringResource(R.string.challenge_group_show_public), color = AppColors.Calorie)
                        }
                    }
                }
            }
            PlaceMenu(ui, actions, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
    }
}

@Composable
private fun NextPlace(viewer: WeeklyChallengeLeaderboardRow, rank: Int, next: WeeklyChallengeLeaderboardRow?) {
    val gap = if (next == null) 0 else abs(next.score - viewer.score)
    val text = when {
        rank == 1 && next == null -> stringResource(R.string.challenge_in_the_lead)
        next == null -> return
        rank == 1 -> pluralStringResource(R.plurals.challenge_points_ahead, gap, gap, next.displayName)
        else -> pluralStringResource(R.plurals.challenge_points_behind, gap, gap, next.displayName)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium)
        SlantedSegmentBar(
            progress = if (rank == 1 || next == null || next.score <= 0) 1f else viewer.score / next.score.toFloat(),
            colors = AppColors.CalorieGradientColors,
            height = 12.dp,
            count = 14
        )
    }
}

@Composable
private fun MovementLabel(gained: Int) {
    val (icon, text) = when {
        gained > 0 -> Icons.Filled.ArrowUpward to stringResource(R.string.challenge_rank_up, gained)
        gained < 0 -> Icons.Filled.ArrowDownward to stringResource(R.string.challenge_rank_down, -gained)
        else -> Icons.Filled.DragHandle to stringResource(R.string.challenge_rank_same)
    }
    Row(
        modifier = Modifier
            .padding(top = 4.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MovementIcon(icon, gained)
        Text(text, style = MaterialTheme.typography.labelMedium)
    }
}

/** Green when places were gained; losing some is said calmly, without red. */
@Composable
internal fun MovementIcon(icon: ImageVector, gained: Int) = Icon(
    icon,
    contentDescription = null,
    modifier = Modifier.size(14.dp),
    tint = if (gained > 0) ChallengeHabit.FOOD.color else MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun PlaceMenu(ui: WeeklyChallengeUiState, actions: WeeklyChallengeActions, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val description = stringResource(R.string.challenge_more_actions, ui.profile?.displayName.orEmpty())
    fun choose(action: () -> Unit) {
        open = false
        action()
    }
    Box(modifier) {
        IconButton(
            onClick = { open = true },
            enabled = !ui.isMutating,
            modifier = Modifier.semantics { contentDescription = description }
        ) {
            Icon(Icons.Filled.MoreHoriz, contentDescription = null)
        }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.challenge_edit_profile)) },
                onClick = { choose(actions.edit) }
            )
            if (ui.blockedParticipants.isNotEmpty()) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.challenge_manage_blocked)) },
                    onClick = { choose(actions.manageBlocked) }
                )
            }
            DropdownMenuItem(
                text = {
                    Text(stringResource(R.string.challenge_leave_action), color = MaterialTheme.colorScheme.error)
                },
                onClick = { choose(actions.leave) }
            )
        }
    }
}
