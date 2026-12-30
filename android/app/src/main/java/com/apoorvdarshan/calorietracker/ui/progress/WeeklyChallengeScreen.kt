package com.apoorvdarshan.calorietracker.ui.progress

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import com.apoorvdarshan.calorietracker.ui.components.FudGlassPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.FudGlassSurface
import com.apoorvdarshan.calorietracker.ui.components.GlassAlertDialog
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavDockedControlPadding
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.launch

@Composable
internal fun WeeklyChallengeScreen(container: AppContainer, topInset: Dp = 0.dp) {
    val vm: WeeklyChallengeViewModel = viewModel(factory = WeeklyChallengeViewModel.Factory(container))
    val ui by vm.ui.collectAsStateWithLifecycle()
    val groupsVm: ChallengeGroupsViewModel = viewModel(factory = ChallengeGroupsViewModel.Factory(container))
    val groups by groupsVm.ui.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var side by rememberSaveable { mutableStateOf(ChallengeSide.PUBLIC) }

    var showJoin by remember { mutableStateOf(false) }
    var editProfile by remember { mutableStateOf<WeeklyChallengePublicProfile?>(null) }
    var showLeave by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    var reportTarget by remember { mutableStateOf<WeeklyChallengeLeaderboardRow?>(null) }
    var blockTarget by remember { mutableStateOf<WeeklyChallengeLeaderboardRow?>(null) }

    // Only the side on screen asks the server for anything.
    DisposableEffect(lifecycleOwner, side) {
        val setVisible: (Boolean) -> Unit = if (side == ChallengeSide.PUBLIC) vm::setVisible else groupsVm::setVisible
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> setVisible(true)
                Lifecycle.Event.ON_STOP -> setVisible(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            setVisible(true)
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            setVisible(false)
        }
    }

    // An invite link: the join screen with its code filled in, after signing up if needed.
    val invite by container.navigator.pendingChallengeInvite.collectAsStateWithLifecycle()
    LaunchedEffect(invite, groups.loaded) {
        val code = invite
        if (code == null || !groups.loaded) return@LaunchedEffect
        container.navigator.pendingChallengeInvite.value = null
        side = ChallengeSide.GROUPS
        vm.dismissError()
        if (!ui.pendingRemoteDeletion) groupsVm.show(ChallengeGroupDialog.Join(code))
    }
    BackHandler(enabled = side == ChallengeSide.GROUPS && groups.openGroup != null) { groupsVm.closeGroup() }

    val exerciseAccess = rememberLauncherForActivityResult(container.health.permissionRequestContract()) { granted ->
        if (granted.containsAll(container.health.exerciseImportPermissions)) {
            vm.setCountHealthWorkouts(true)
            vm.importHealthWorkouts()
        }
    }

    WeeklyChallengePage(
        ui = ui,
        actions = WeeklyChallengeActions(
            refresh = vm::refresh,
            dismissError = vm::dismissError,
            showLastWeek = vm::showLastWeek,
            selectCategory = vm::selectCategory,
            selectPage = vm::selectPage,
            retryPage = vm::retryPage,
            togglePoints = vm::togglePointsExplanation,
            countHealthWorkouts = { count ->
                scope.launch {
                    // Connected without the Exercise permission there would be nothing to count.
                    if (count && ui.inputs.healthWorkouts.isEmpty() && container.health.exerciseReadGrant() == false) {
                        exerciseAccess.launch(container.health.exerciseImportPermissions)
                    } else {
                        vm.setCountHealthWorkouts(count)
                    }
                }
            },
            turnOnWater = vm::turnOnWaterTracking,
            join = {
                vm.dismissError()
                showJoin = true
            },
            edit = {
                vm.dismissError()
                editProfile = ui.profile
            },
            leave = { showLeave = true },
            manageBlocked = { showBlocked = true },
            report = { row ->
                vm.dismissError()
                reportTarget = row
            },
            block = { row -> blockTarget = row },
            retryDeletion = vm::retryPendingDeletion,
            showOnPublicLeaderboard = vm::showOnPublicLeaderboard
        ),
        topInset = topInset,
        side = side,
        onSide = { side = it },
        groups = groups,
        groupsActions = ChallengeGroupsActions(
            refresh = groupsVm::refresh,
            dismissError = groupsVm::dismissError,
            open = groupsVm::openGroup,
            close = groupsVm::closeGroup,
            showLastWeek = groupsVm::showLastWeek,
            show = { dialog ->
                vm.dismissError()
                groupsVm.show(dialog)
            },
            invite = { shareChallengeGroup(context, it) }
        )
    )

    // Creating or joining a group without a challenge profile starts with the sign-up.
    val signsUpForGroup = groups.loaded && !groups.isJoined && groups.dialog != null
    if (showJoin || signsUpForGroup) {
        ChallengeProfileDialog(
            existing = null,
            isBusy = ui.isMutating,
            error = ui.error,
            publicByDefault = !signsUpForGroup,
            onDismiss = {
                showJoin = false
                groupsVm.dismissDialog()
            },
            onSubmit = { name, platform, handle, acceptedRules, eligibilityAccepted, publicLeaderboard ->
                vm.join(name, platform, handle, acceptedRules, eligibilityAccepted, publicLeaderboard) {
                    showJoin = false
                }
            }
        )
    }
    if (groups.isJoined) {
        ChallengeGroupDialogs(
            groups,
            ChallengeGroupDialogActions(
                dismiss = groupsVm::dismissDialog,
                edited = groupsVm::edited,
                create = groupsVm::create,
                rename = { dialog, name -> groupsVm.rename(dialog.group, name) },
                preview = groupsVm::preview,
                join = groupsVm::join,
                confirm = groupsVm::confirm,
                report = { dialog, reason, details -> groupsVm.report(dialog.member, reason, details) }
            )
        )
    }
    editProfile?.let { profile ->
        ChallengeProfileDialog(
            existing = profile,
            isBusy = ui.isMutating,
            error = ui.error,
            onDismiss = { editProfile = null },
            onSubmit = { name, platform, handle, _, _, publicLeaderboard ->
                vm.updateProfile(name, platform, handle, publicLeaderboard) { editProfile = null }
            }
        )
    }
    if (showLeave) {
        LeaveChallengeDialog(
            isBusy = ui.isMutating,
            isInGroups = groups.groups.isNotEmpty(),
            onDismiss = { showLeave = false },
            onLeave = {
                vm.leaveAndDelete()
                showLeave = false
            }
        )
    }
    reportTarget?.let { row ->
        ReportParticipantDialog(
            row = row,
            isBusy = ui.isMutating,
            error = ui.error?.messageRes(),
            onDismiss = { reportTarget = null },
            onReport = { reason, details ->
                vm.report(row, reason, details) { reportTarget = null }
            }
        )
    }
    blockTarget?.let { row ->
        BlockParticipantDialog(
            row = row,
            onDismiss = { blockTarget = null },
            onBlock = {
                vm.block(row)
                blockTarget = null
            }
        )
    }
    if (showBlocked) {
        ManageBlockedDialog(
            blocked = ui.blockedParticipants,
            onDismiss = { showBlocked = false },
            onUnblock = vm::unblock
        )
    }
    ui.reportConfirmationName?.let { name ->
        GlassAlertDialog(
            onDismissRequest = vm::dismissReportConfirmation,
            title = { Text(stringResource(R.string.challenge_report_sent_title)) },
            text = { Text(stringResource(R.string.challenge_report_sent_message, name)) },
            confirmButton = {
                TextButton(onClick = vm::dismissReportConfirmation) {
                    Text(stringResource(R.string.action_done))
                }
            }
        )
    }
}

/** What can be done on the page; does nothing by default, for previews. */
internal class WeeklyChallengeActions(
    val refresh: () -> Unit = {},
    val dismissError: () -> Unit = {},
    val showLastWeek: (Boolean) -> Unit = {},
    val selectCategory: (WeeklyChallengeCategory) -> Unit = {},
    val selectPage: (Int) -> Unit = {},
    val retryPage: () -> Unit = {},
    val togglePoints: () -> Unit = {},
    val countHealthWorkouts: (Boolean) -> Unit = {},
    val turnOnWater: () -> Unit = {},
    val join: () -> Unit = {},
    val edit: () -> Unit = {},
    val leave: () -> Unit = {},
    val manageBlocked: () -> Unit = {},
    val report: (WeeklyChallengeLeaderboardRow) -> Unit = {},
    val block: (WeeklyChallengeLeaderboardRow) -> Unit = {},
    val retryDeletion: () -> Unit = {},
    val showOnPublicLeaderboard: () -> Unit = {}
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeeklyChallengePage(
    ui: WeeklyChallengeUiState,
    actions: WeeklyChallengeActions,
    topInset: Dp = 0.dp,
    side: ChallengeSide = ChallengeSide.PUBLIC,
    onSide: (ChallengeSide) -> Unit = {},
    groups: ChallengeGroupsUiState = ChallengeGroupsUiState(),
    groupsActions: ChallengeGroupsActions = ChallengeGroupsActions()
) {
    val isPublic = side == ChallengeSide.PUBLIC
    val showsJoin = isPublic && ui.loaded && !ui.isJoined && !ui.pendingRemoteDeletion
    val openGroup = groups.openGroup.takeIf { !isPublic }
    val isRefreshing = if (isPublic) ui.isRefreshing else groups.isRefreshing
    // A group starts at its top, and the list is where it was after going back.
    val pageScroll = rememberLazyListState()
    val groupScroll = remember(openGroup?.groupId) { LazyListState() }
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = if (isPublic) actions.refresh else groupsActions.refresh,
        state = pull,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topInset)
            )
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = if (openGroup != null) groupScroll else pageScroll,
            contentPadding = PaddingValues(
                start = 16.dp,
                top = topInset + 12.dp,
                end = 16.dp,
                bottom = BottomNavScrollPadding + if (showsJoin) 60.dp else 0.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (openGroup != null) {
                challengeGroup(openGroup, groups, groupsActions)
                return@LazyColumn
            }
            if (ui.loaded) item(key = "side") { ChallengeSideSwitch(side, onSide) }
            if (!isPublic && !ui.pendingRemoteDeletion) {
                if (groups.loaded) challengeGroupList(groups, groupsActions)
                return@LazyColumn
            }
            if (ui.isJoined && isPublic) {
                item(key = "week") {
                    ChallengeWeekHeader(
                        ui.weekStart, ui.today, ui.showsLastWeek,
                        isOffline = ui.isOffline && ui.error == null, actions.showLastWeek
                    )
                }
            }
            ui.error?.let { error ->
                item(key = "error") { ChallengeErrorCard(error.messageRes(), actions.refresh, actions.dismissError) }
            }
            when {
                !ui.loaded -> Unit
                ui.pendingRemoteDeletion -> item { PendingDeletionCard(ui.isMutating, actions.retryDeletion) }
                ui.isJoined -> challenge(ui, actions)
                else -> introduction(ui)
            }
        }
        if (showsJoin) {
            FudGlassPrimaryButton(
                text = stringResource(R.string.challenge_join_action),
                onClick = actions.join,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = BottomNavDockedControlPadding + 6.dp)
                    .fillMaxWidth(),
                height = 54.dp
            )
        }
    }
}

private fun LazyListScope.challenge(ui: WeeklyChallengeUiState, actions: WeeklyChallengeActions) {
    item(key = "place") { ChallengePlaceCard(ui, actions) }
    item(key = "days") { ChallengeWeekCard(stringResource(R.string.challenge_your_week), ui.week.days, ui.today) }
    if (!ui.showsLastWeek) item(key = "today") { ChallengeTodayCard(ui, actions) }
    item(key = "rankings") { ChallengeRankingsCard(ui, actions) }
    item(key = "points") {
        ChallengePointsCard(
            open = ui.explainsPoints,
            onToggle = actions.togglePoints,
            healthWorkouts = actions.countHealthWorkouts.takeIf { ui.inputs.countHealthWorkouts }
        )
    }
}

private fun LazyListScope.introduction(ui: WeeklyChallengeUiState) {
    item(key = "pitch") {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Filled.EmojiEvents, contentDescription = null, Modifier.size(52.dp), tint = AppColors.Calorie)
            Text(
                text = stringResource(R.string.challenge_intro_title),
                style = MaterialTheme.typography.displaySmall,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.challenge_intro_body),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
    item(key = "days") {
        ChallengeWeekCard(stringResource(R.string.challenge_points_so_far), ui.thisWeek.days, ui.today)
    }
    item(key = "points") { ChallengePointsCard(open = true, onToggle = null) }
    item(key = "shared") { ChallengeSharedCard() }
}

@Composable
internal fun ChallengeSharedCard() {
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 22.dp, padding = 18.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChallengeCardTitle(stringResource(R.string.challenge_what_others_see))
            Text(
                text = stringResource(R.string.challenge_what_others_see_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PendingDeletionCard(isBusy: Boolean, onRetry: () -> Unit) {
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, padding = 18.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.challenge_pending_delete_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = stringResource(R.string.challenge_pending_delete_message),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onRetry, enabled = !isBusy) {
                Text(stringResource(R.string.challenge_retry_deletion))
            }
        }
    }
}

@Composable
internal fun ChallengeErrorCard(
    @StringRes message: Int,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    FudGlassSurface(modifier = Modifier.fillMaxWidth(), cornerRadius = 18.dp, padding = 14.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(message),
                color = MaterialTheme.colorScheme.error
            )
            Row {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
            }
        }
    }
}
