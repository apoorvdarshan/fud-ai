package com.apoorvdarshan.calorietracker.ui.progress

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeSocialPlatform
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import java.text.DateFormat
import java.util.Date

/** Everybody with points: the chosen category's top three on the podium, then the list, page by page. */
@Composable
internal fun ChallengeRankingsCard(ui: WeeklyChallengeUiState, actions: WeeklyChallengeActions) {
    val top = remember { BringIntoViewRequester() }
    // Another page starts at its top; a board that is only shown doesn't move the screen.
    var shownPage by remember(ui.category, ui.weekStart) { mutableIntStateOf(ui.page) }
    LaunchedEffect(ui.page) {
        if (shownPage != ui.page) {
            shownPage = ui.page
            top.bringIntoView()
        }
    }
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 0.dp) {
        Column(Modifier.padding(vertical = 18.dp)) {
            ChallengeCardTitle(
                stringResource(R.string.challenge_leaderboard_title),
                Modifier.padding(horizontal = 18.dp).bringIntoViewRequester(top)
            )
            CategoryChips(ui.category, actions.selectCategory)
            Column(Modifier.padding(horizontal = 8.dp)) { Board(ui, actions) }
        }
    }
}

@Composable
private fun Board(ui: WeeklyChallengeUiState, actions: WeeklyChallengeActions) {
    val board = ui.board
    val rows = board?.rankings.orEmpty()
        .distinctBy { it.participantId }
        .filterNot { it.participantId in ui.blockedParticipants }
        .sortedWith(compareBy({ it.rank ?: Int.MAX_VALUE }, { it.participantId }))
    val pages = ((ui.firstPage?.totalCount ?: board?.totalCount ?: rows.size) + WEEKLY_CHALLENGE_PAGE_SIZE - 1) /
        WEEKLY_CHALLENGE_PAGE_SIZE
    when {
        rows.isNotEmpty() -> {
            val leader = ui.firstPage?.rankings?.firstOrNull()?.score ?: rows.first().score
            val podium = if (ui.page == 0 && !usesLargeText) rows.filter { it.rank in 1..3 } else emptyList()
            // Two make a podium; with a blocked first or second place it is a plain list.
            val hasPodium = podium.size >= 2 && podium[0].rank == 1 && podium[1].rank == 2
            if (hasPodium) Podium(podium, actions)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                (if (hasPodium) rows - podium.toSet() else rows).forEach { row ->
                    key(row.participantId) {
                        RankingRow(row, ui.category, { actions.report(row) }, { actions.block(row) }, leader)
                    }
                }
            }
        }
        board != null && ui.page == 0 -> EmptyBoard(
            // "Log a food" is only right for the board of a week that is still running.
            if (ui.showsLastWeek || ui.category != WeeklyChallengeCategory.OVERALL) R.string.challenge_leaderboard_empty
            else R.string.challenge_board_empty
        )
        ui.isRefreshing || (ui.page > 0 && board == null && !ui.pageFailed) -> Box(
            Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center
        ) { CircularProgressIndicator(color = AppColors.Calorie) }
        board == null -> Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
            TextButton(onClick = if (ui.page > 0) actions.retryPage else actions.refresh) {
                Text(stringResource(R.string.action_retry), color = AppColors.Calorie)
            }
        }
    }
    if (pages > 1 || ui.page > 0) Pages(ui.page, pages, ui.firstPage?.totalCount, actions.selectPage)
    ui.lastUpdatedEpochMillis?.let { updated ->
        val locale = LocalConfiguration.current.locales[0]
        val time = remember(updated, locale) {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale).format(Date(updated))
        }
        Text(
            text = stringResource(R.string.challenge_last_updated, time),
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 14.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EmptyBoard(text: Int) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Filled.EmojiEvents, contentDescription = null, Modifier.size(40.dp), tint = AppColors.Calorie)
        Text(
            stringResource(text),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CategoryChips(selected: WeeklyChallengeCategory, onSelect: (WeeklyChallengeCategory) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CategoryChip(
            Icons.Filled.EmojiEvents, stringResource(R.string.challenge_category_overall),
            selected == WeeklyChallengeCategory.OVERALL
        ) { onSelect(WeeklyChallengeCategory.OVERALL) }
        ChallengeHabit.entries.forEach { habit ->
            CategoryChip(habit.icon, stringResource(habit.label), selected == habit.category) { onSelect(habit.category) }
        }
    }
}

@Composable
private fun CategoryChip(icon: ImageVector, label: String, on: Boolean, onSelect: () -> Unit) {
    val foreground = if (on) Color.White else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (on) AppColors.Calorie else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .clickable(onClick = onSelect)
            .semantics {
                role = Role.Tab
                this.selected = on
            }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = foreground)
        Text(label, color = foreground, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Pages(page: Int, pages: Int, total: Int?, onSelect: (Int) -> Unit) {
    val first = page * WEEKLY_CHALLENGE_PAGE_SIZE + 1
    val last = (first + WEEKLY_CHALLENGE_PAGE_SIZE - 1).let { if (total == null) it else minOf(it, total) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (last >= first) {
            Text(
                text = "${stringResource(R.string.challenge_rank_format, first)}–${stringResource(R.string.challenge_rank_format, last)}",
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onSelect(page - 1) },
                enabled = page > 0,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.challenge_page_previous), textAlign = TextAlign.Center) }
            Button(
                onClick = { onSelect(page + 1) },
                enabled = page < pages - 1,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
            ) { Text(stringResource(R.string.challenge_page_next), textAlign = TextAlign.Center) }
        }
    }
}

// Podium

@Composable
private fun Podium(rows: List<WeeklyChallengeLeaderboardRow>, actions: WeeklyChallengeActions) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        PodiumPlace(rows[1], pedestal = 78.dp, avatar = 52.dp, actions)
        PodiumPlace(rows[0], pedestal = 112.dp, avatar = 64.dp, actions)
        val third = rows.getOrNull(2)
        if (third != null) PodiumPlace(third, pedestal = 58.dp, avatar = 52.dp, actions) else Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun RowScope.PodiumPlace(
    row: WeeklyChallengeLeaderboardRow,
    pedestal: Dp,
    avatar: Dp,
    actions: WeeklyChallengeActions
) {
    val (medal, onMedal) = medalColors(row.rank)
    val sentence = rowSentence(row, movement = false)
    Column(Modifier.weight(1f).padding(horizontal = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            Avatar(row.displayName, avatar, Modifier.clearAndSetSemantics {}.border(3.dp, medal, CircleShape).padding(3.dp))
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .clearAndSetSemantics {}
                    .offset(y = 9.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(medal),
                contentAlignment = Alignment.Center
            ) {
                Text(row.rank.toString(), fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, color = onMedal)
            }
            if (!row.isViewer) {
                ParticipantMenu(
                    row, { actions.report(row) }, { actions.block(row) },
                    Modifier.align(Alignment.TopEnd).offset(x = 10.dp), size = 32.dp
                )
            }
        }
        Column(
            Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = sentence },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = row.displayName,
                modifier = Modifier.padding(top = 13.dp),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (row.isViewer) YouChip(Modifier.padding(top = 3.dp))
        }
        SocialHandle(row, MaterialTheme.typography.labelSmall, maxLines = 1)
        Box(
            Modifier
                .clearAndSetSemantics {} // The name above already says the place and the points.
                .padding(top = 8.dp)
                .fillMaxWidth()
                .height(pedestal)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(medal),
            contentAlignment = Alignment.TopCenter
        ) {
            Text(
                text = challengePointsStyled(row.score, 24.sp),
                modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp),
                style = MaterialTheme.typography.labelMedium.copy(lineHeight = 26.sp),
                color = onMedal,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

/** Gold, silver, bronze and the text on them. */
private fun medalColors(place: Int?): Pair<Color, Color> = when (place) {
    1 -> Color(0xFFFFC107) to Color(0xFF3A2A00)
    2 -> Color(0xFFD7D7D7) to Color(0xFF2C2C2C)
    3 -> Color(0xFFE0A15A) to Color(0xFF3A2208)
    else -> Color.Transparent to Color.Unspecified
}

// Rows

/**
 * [leaderScore] is what a full bar stands for. In a private group nobody is blocked, the owner is
 * marked, and [onRemove] is there for the owner.
 */
@Composable
internal fun RankingRow(
    row: WeeklyChallengeLeaderboardRow,
    category: WeeklyChallengeCategory,
    onReport: () -> Unit,
    onBlock: (() -> Unit)?,
    leaderScore: Int = row.score,
    isOwner: Boolean = false,
    onRemove: (() -> Unit)? = null
) {
    val sentence = rowSentence(row, movement = category == WeeklyChallengeCategory.OVERALL, isOwner)
    val gained = row.placesGained.takeIf { category == WeeklyChallengeCategory.OVERALL }
    val look = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(16.dp))
        .background(if (row.isViewer) AppColors.Calorie.copy(alpha = 0.12f) else Color.Transparent)
        .semantics(mergeDescendants = true) { contentDescription = sentence }
    val name: @Composable (Modifier, Int) -> Unit = { modifier, lines ->
        Text(
            text = row.displayName,
            modifier = modifier,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis
        )
    }
    val score: @Composable () -> Unit = {
        Text(challengePointsStyled(row.score, 18.sp), style = MaterialTheme.typography.bodySmall)
    }
    if (usesLargeText) {
        Column(look.padding(horizontal = 10.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Place(row.rank)
                Avatar(row.displayName, 36.dp)
                if (gained != null) Movement(gained)
                Spacer(Modifier.weight(1f))
                if (!row.isViewer) ParticipantMenu(row, onReport, onBlock, onRemove = onRemove)
            }
            name(Modifier, Int.MAX_VALUE)
            if (row.isViewer) YouChip()
            if (isOwner) OwnerLabel()
            SocialHandle(row, MaterialTheme.typography.bodyMedium)
            score()
            PointsBar(row, category, leaderScore)
        }
    } else {
        Row(
            look.padding(start = 6.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Place(row.rank)
            Spacer(Modifier.size(6.dp))
            Avatar(row.displayName, 38.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    name(Modifier.weight(1f, fill = false), 2)
                    if (row.isViewer) YouChip()
                }
                if (isOwner) OwnerLabel()
                SocialHandle(row, MaterialTheme.typography.bodySmall, maxLines = 1)
                PointsBar(row, category, leaderScore, Modifier.padding(top = 3.dp))
            }
            Column(horizontalAlignment = Alignment.End) {
                score()
                if (gained != null) Movement(gained)
            }
            if (row.isViewer) Spacer(Modifier.size(38.dp)) else ParticipantMenu(row, onReport, onBlock, size = 38.dp, onRemove = onRemove)
        }
    }
}

/** One sentence for a screen reader: "#4, Anna, 312 points, Up 2 since yesterday". */
@Composable
private fun rowSentence(row: WeeklyChallengeLeaderboardRow, movement: Boolean, isOwner: Boolean = false): String = listOfNotNull(
    row.rank?.let { stringResource(R.string.challenge_rank_format, it) },
    row.displayName,
    if (row.isViewer) stringResource(R.string.challenge_you) else null,
    if (isOwner) stringResource(R.string.challenge_group_owner) else null,
    challengePoints(row.score),
    row.placesGained.takeIf { movement }?.let {
        when {
            it > 0 -> stringResource(R.string.challenge_rank_up, it)
            it < 0 -> stringResource(R.string.challenge_rank_down, -it)
            else -> stringResource(R.string.challenge_rank_same)
        }
    }
).joinToString(", ")

@Composable
private fun Place(rank: Int?) {
    val (medal, onMedal) = medalColors(rank)
    Box(
        Modifier.heightIn(min = 30.dp).widthIn(min = 30.dp).clip(CircleShape).background(medal),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = rank?.let { String.format(LocalConfiguration.current.locales[0], "%d", it) } ?: "–",
            style = MaterialTheme.typography.titleMedium,
            color = if (rank in 1..3) onMedal else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun Movement(gained: Int) {
    if (gained == 0) return
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        MovementIcon(if (gained > 0) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward, gained)
        Text(
            text = String.format(LocalConfiguration.current.locales[0], "%d", kotlin.math.abs(gained)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Overall: which habits the points come from. A category: just how close to the leader. */
@Composable
private fun PointsBar(
    row: WeeklyChallengeLeaderboardRow,
    category: WeeklyChallengeCategory,
    leaderScore: Int,
    modifier: Modifier = Modifier
) {
    val points = row.points.takeIf { category == WeeklyChallengeCategory.OVERALL }
    val parts = when {
        points != null -> ChallengeHabit.entries.map { it.color to points.of(it.category) }
        else -> {
            val habit = ChallengeHabit.entries.firstOrNull { it.category == category }
            listOf((habit?.color ?: AppColors.Calorie) to row.score)
        }
    }.filter { it.second > 0 }
    val rest = (leaderScore - parts.sumOf { it.second }).coerceAtLeast(0)
    Row(
        modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        horizontalArrangement = Arrangement.spacedBy(1.5.dp)
    ) {
        parts.forEach { (color, value) -> Box(Modifier.weight(value.toFloat()).fillMaxHeight().background(color)) }
        if (rest > 0) Spacer(Modifier.weight(rest.toFloat()))
    }
}

private val avatarColors = listOf(
    Color(0xFFE85D75), Color(0xFF5B8DEF), Color(0xFF3CB89A), Color(0xFFF0A202), Color(0xFF9B6BFF), Color(0xFF2BB0C9)
)

@Composable
private fun Avatar(name: String, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(CircleShape).background(avatarColors[name.hashCode().mod(avatarColors.size)]),
        contentAlignment = Alignment.Center
    ) {
        // Follows the circle, not the text size.
        val textSize = with(androidx.compose.ui.platform.LocalDensity.current) { (size * 0.38f).toSp() }
        Text(challengeInitials(name), color = Color.White, fontSize = textSize, lineHeight = textSize, fontWeight = FontWeight.Bold)
    }
}

/** "Theo K." is TK, "Marisol" is M. */
internal fun challengeInitials(name: String): String {
    val letters = name.split(' ').mapNotNull { word -> word.firstOrNull(Char::isLetterOrDigit)?.uppercaseChar() }
    return when (letters.size) {
        0 -> "?"
        1 -> letters.first().toString()
        else -> "${letters.first()}${letters.last()}"
    }
}

@Composable
private fun YouChip(modifier: Modifier = Modifier) {
    Text(
        text = stringResource(R.string.challenge_you),
        modifier = modifier
            .clip(CircleShape)
            .background(AppColors.Calorie.copy(alpha = 0.16f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = AppColors.Calorie,
        maxLines = 1
    )
}

@Composable
private fun OwnerLabel() = Text(
    text = stringResource(R.string.challenge_group_owner),
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
private fun SocialHandle(
    row: WeeklyChallengeLeaderboardRow,
    style: androidx.compose.ui.text.TextStyle,
    maxLines: Int = Int.MAX_VALUE
) {
    val platform = row.socialPlatform ?: return
    val handle = row.socialHandle?.takeIf { it.isNotBlank() } ?: return
    val uriHandler = LocalUriHandler.current
    val description = stringResource(R.string.challenge_open_social, handle, stringResource(platform.labelRes()))
    val url = when (platform) {
        WeeklyChallengeSocialPlatform.X -> "https://x.com/$handle"
        WeeklyChallengeSocialPlatform.INSTAGRAM -> "https://www.instagram.com/$handle/"
    }
    Row(
        modifier = Modifier
            .clickable(role = Role.Button) { uriHandler.openUri(url) }
            .semantics { contentDescription = description }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(
                if (platform == WeeklyChallengeSocialPlatform.X) R.drawable.ic_challenge_x
                else R.drawable.ic_challenge_instagram
            ),
            contentDescription = null,
            tint = AppColors.Calorie,
            modifier = Modifier.size(12.dp)
        )
        Text(
            text = "@$handle",
            style = style.copy(textDirection = TextDirection.Ltr),
            color = AppColors.Calorie,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ParticipantMenu(
    row: WeeklyChallengeLeaderboardRow,
    onReport: () -> Unit,
    onBlock: (() -> Unit)?,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    onRemove: (() -> Unit)? = null
) {
    var open by remember(row.participantId) { mutableStateOf(false) }
    val description = stringResource(R.string.challenge_more_actions, row.displayName)
    fun choose(action: () -> Unit) {
        open = false
        action()
    }
    Box(modifier) {
        IconButton(
            onClick = { open = true },
            modifier = Modifier.size(size).semantics { contentDescription = description }
        ) {
            Icon(
                Icons.Filled.MoreVert, contentDescription = null,
                Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.challenge_report_action)) }, onClick = { choose(onReport) }
            )
            if (onBlock != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.challenge_block_action)) }, onClick = { choose(onBlock) }
                )
            }
            if (onRemove != null) {
                DropdownMenuItem(
                    text = {
                        Text(stringResource(R.string.challenge_group_remove), color = MaterialTheme.colorScheme.error)
                    },
                    onClick = { choose(onRemove) }
                )
            }
        }
    }
}
