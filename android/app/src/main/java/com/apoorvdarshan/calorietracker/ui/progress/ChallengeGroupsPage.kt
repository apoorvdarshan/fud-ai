package com.apoorvdarshan.calorietracker.ui.progress

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ChallengeGroup
import com.apoorvdarshan.calorietracker.models.ChallengeGroupInvite
import com.apoorvdarshan.calorietracker.models.ChallengeGroupMember
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextButton
import com.apoorvdarshan.calorietracker.ui.components.GlassDropdownMenu
import com.apoorvdarshan.calorietracker.ui.components.GlassSegmentedControl
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/** The two sides of the challenge page. */
internal enum class ChallengeSide { PUBLIC, GROUPS }

/** What can be done with groups; does nothing by default, for previews. */
internal class ChallengeGroupsActions(
    val refresh: () -> Unit = {},
    val dismissError: () -> Unit = {},
    val open: (String) -> Unit = {},
    val close: () -> Unit = {},
    val showLastWeek: (Boolean) -> Unit = {},
    val show: (ChallengeGroupDialog) -> Unit = {},
    val invite: (ChallengeGroup) -> Unit = {}
)

@Composable
internal fun ChallengeSideSwitch(side: ChallengeSide, onSelect: (ChallengeSide) -> Unit) = GlassSegmentedControl(
    options = ChallengeSide.entries,
    selected = side,
    label = {
        stringResource(
            if (it == ChallengeSide.PUBLIC) R.string.challenge_group_side_public else R.string.challenge_group_side_groups
        )
    },
    onSelect = onSelect
)

/** The person's groups, with a way to start or join one. */
internal fun LazyListScope.challengeGroupList(ui: ChallengeGroupsUiState, actions: ChallengeGroupsActions) {
    groupsError(ui, actions)
    if (ui.isOffline && ui.error == null) item(key = "groups-offline") { ChallengeOfflineNote() }
    when {
        ui.groups.isNotEmpty() -> item(key = "groups") {
            FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 0.dp) {
                Column {
                    ui.groups.forEachIndexed { index, group ->
                        key(group.groupId) {
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 18.dp))
                            GroupRow(group) { actions.open(group.groupId) }
                        }
                    }
                }
            }
        }
        // Not known yet; an empty list says so below.
        ui.isJoined && !ui.hasList && ui.isRefreshing -> item(key = "groups-loading") { Loading() }
        else -> item(key = "groups-empty") {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Groups, contentDescription = null, Modifier.size(52.dp), tint = AppColors.Calorie)
                Text(
                    text = stringResource(R.string.challenge_group_intro_title),
                    style = MaterialTheme.typography.headlineSmall,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.challenge_group_intro_body),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
    if (ui.groups.isEmpty() && (ui.hasList || !ui.isJoined)) item(key = "groups-shared") { ChallengeSharedCard() }
    item(key = "groups-add") {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            FudGlassPrimaryButton(
                text = stringResource(R.string.challenge_group_create),
                onClick = { actions.show(ChallengeGroupDialog.Create) }
            )
            FudGlassTextButton(
                text = stringResource(R.string.challenge_group_join),
                onClick = { actions.show(ChallengeGroupDialog.Join()) },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun GroupRow(group: ChallengeGroup, onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 64.dp)
            .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                text = listOfNotNull(
                    memberCount(group.memberCount),
                    stringResource(R.string.challenge_group_no_points).takeIf { group.viewerRank == null }
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (group.viewerRank != null) {
            Text(
                text = stringResource(R.string.challenge_rank_format, group.viewerRank),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = AppColors.Calorie
            )
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun memberCount(count: Int): String = pluralStringResource(R.plurals.challenge_group_members, count, count)

/** One group: its week, everyone in it, and the invite. */
internal fun LazyListScope.challengeGroup(
    group: ChallengeGroup,
    ui: ChallengeGroupsUiState,
    actions: ChallengeGroupsActions
) {
    item(key = "group-title") { GroupTitle(group, enabled = !ui.isMutating, actions) }
    item(key = "group-invite") { InviteCard(group) { actions.invite(group) } }
    item(key = "group-week") {
        ChallengeWeekHeader(
            ui.weekStart, ui.today, ui.showsLastWeek, isOffline = ui.isOffline && ui.error == null, actions.showLastWeek
        )
    }
    groupsError(ui, actions)
    item(key = "group-members") {
        FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 0.dp) {
            Column(Modifier.padding(vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChallengeCardTitle(
                    stringResource(R.string.challenge_leaderboard_title), Modifier.padding(horizontal = 18.dp)
                )
                Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    val members = ui.board?.members
                    when {
                        members != null -> Members(group, members, actions)
                        ui.isRefreshing -> Loading()
                        else -> Box(Modifier.fillMaxWidth().padding(vertical = 20.dp), contentAlignment = Alignment.Center) {
                            TextButton(onClick = actions.refresh) {
                                Text(stringResource(R.string.action_retry), color = AppColors.Calorie)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Members(group: ChallengeGroup, members: List<ChallengeGroupMember>, actions: ChallengeGroupsActions) {
    val leader = members.maxOfOrNull { it.totalPoints } ?: 0
    members.forEach { member ->
        key(member.participantId) {
            RankingRow(
                row = member.row(),
                category = WeeklyChallengeCategory.OVERALL,
                onReport = { actions.show(ChallengeGroupDialog.Report(member)) },
                onBlock = null,
                leaderScore = leader,
                isOwner = member.isOwner,
                onRemove = if (group.isOwner) {
                    { actions.show(ChallengeGroupDialog.Remove(group, member)) }
                } else null
            )
        }
    }
}

@Composable
private fun GroupTitle(group: ChallengeGroup, enabled: Boolean, actions: ChallengeGroupsActions) {
    var open by remember(group.groupId) { mutableStateOf(false) }
    fun choose(dialog: ChallengeGroupDialog) {
        open = false
        actions.show(dialog)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = actions.close) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(
                text = group.name,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = memberCount(group.memberCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box {
            IconButton(onClick = { open = true }, enabled = enabled) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = stringResource(R.string.challenge_more_actions, group.name)
                )
            }
            GlassDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (group.isOwner) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.challenge_group_rename)) },
                        onClick = { choose(ChallengeGroupDialog.Rename(group)) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.challenge_group_new_code)) },
                        onClick = { choose(ChallengeGroupDialog.NewCode(group)) }
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(stringResource(R.string.challenge_group_leave), color = MaterialTheme.colorScheme.error)
                    },
                    onClick = { choose(ChallengeGroupDialog.Leave(group)) }
                )
                if (group.isOwner) {
                    DropdownMenuItem(
                        text = {
                            Text(stringResource(R.string.challenge_group_delete), color = MaterialTheme.colorScheme.error)
                        },
                        onClick = { choose(ChallengeGroupDialog.Delete(group)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun InviteCard(group: ChallengeGroup, onInvite: () -> Unit) {
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 18.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.challenge_group_code),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SelectionContainer {
                    Text(
                        text = ChallengeGroupInvite.shown(group.code),
                        style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Ltr),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            FudGlassPrimaryButton(text = stringResource(R.string.challenge_group_invite), onClick = onInvite)
        }
    }
}

private fun LazyListScope.groupsError(ui: ChallengeGroupsUiState, actions: ChallengeGroupsActions) {
    ui.error?.let { error ->
        item(key = "groups-error") { ChallengeErrorCard(error.message, actions.refresh, actions.dismissError) }
    }
}

@Composable
private fun Loading() = Box(
    Modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center
) { CircularProgressIndicator(color = AppColors.Calorie) }

/** The share sheet, with the link and the code in the text. */
internal fun shareChallengeGroup(context: Context, group: ChallengeGroup) {
    val text = context.getString(
        R.string.challenge_group_invite_text,
        group.name, ChallengeGroupInvite.link(group.code), ChallengeGroupInvite.shown(group.code)
    )
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, context.getString(R.string.challenge_group_invite)))
}
