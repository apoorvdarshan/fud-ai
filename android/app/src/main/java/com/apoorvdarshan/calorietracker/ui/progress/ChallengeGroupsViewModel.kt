package com.apoorvdarshan.calorietracker.ui.progress

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeFailureKind
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeRepository
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeResult
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeStoredState
import com.apoorvdarshan.calorietracker.models.ChallengeGroup
import com.apoorvdarshan.calorietracker.models.ChallengeGroupInvite
import com.apoorvdarshan.calorietracker.models.ChallengeGroupLeaderboard
import com.apoorvdarshan.calorietracker.models.ChallengeGroupMember
import com.apoorvdarshan.calorietracker.models.ChallengeGroupName
import com.apoorvdarshan.calorietracker.models.ChallengeGroupPreview
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportReason
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportRequest
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportValidator
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeWeek
import com.apoorvdarshan.calorietracker.services.challenge.weeklyChallengeInputs
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class ChallengeGroupsError(@get:StringRes val message: Int) {
    OFFLINE(R.string.challenge_error_network),
    SESSION(R.string.challenge_group_error_session),
    BUSY(R.string.challenge_group_error_busy),
    SERVER(R.string.challenge_group_error_server),
    NAME(R.string.challenge_group_error_name),
    /** It can't be a code. */
    CODE_SHAPE(R.string.challenge_group_error_code_shape),
    CODE(R.string.challenge_group_error_code),
    FULL(R.string.challenge_group_error_full),
    TOO_MANY(R.string.challenge_group_error_too_many),
    GONE(R.string.challenge_group_error_gone),
    NOT_OWNER(R.string.challenge_group_error_not_owner),
    MEMBER_GONE(R.string.challenge_group_error_member_gone);

    companion object {
        fun of(failure: WeeklyChallengeResult.Failure): ChallengeGroupsError = when (failure.code) {
            "group_not_found" -> GONE
            "invalid_code" -> CODE
            "group_full" -> FULL
            "too_many_groups" -> TOO_MANY
            "not_group_owner" -> NOT_OWNER
            "member_not_found", "participant_not_found" -> MEMBER_GONE
            "rate_limited" -> BUSY
            else -> when (failure.kind) {
                WeeklyChallengeFailureKind.NETWORK -> OFFLINE
                WeeklyChallengeFailureKind.AUTH -> SESSION
                WeeklyChallengeFailureKind.SERVER -> SERVER
            }
        }
    }
}

/** What is asked or typed on top of the page. */
internal sealed interface ChallengeGroupDialog {
    data object Create : ChallengeGroupDialog

    /** [code] is what an invite link brought, or empty. */
    data class Join(val code: String = "") : ChallengeGroupDialog
    data class Rename(val group: ChallengeGroup) : ChallengeGroupDialog
    data class NewCode(val group: ChallengeGroup) : ChallengeGroupDialog
    data class Leave(val group: ChallengeGroup) : ChallengeGroupDialog
    data class Delete(val group: ChallengeGroup) : ChallengeGroupDialog
    data class Remove(val group: ChallengeGroup, val member: ChallengeGroupMember) : ChallengeGroupDialog
    data class Report(val member: ChallengeGroupMember) : ChallengeGroupDialog
    data class Reported(val name: String) : ChallengeGroupDialog
}

internal data class ChallengeGroupsUiState(
    val loaded: Boolean = false,
    val isJoined: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val groups: List<ChallengeGroup> = emptyList(),
    /** Whether the list was ever read, so an empty one can be told from an unknown one. */
    val hasList: Boolean = false,
    val openGroupId: String? = null,
    val showsLastWeek: Boolean = false,
    val board: ChallengeGroupLeaderboard? = null,
    val isRefreshing: Boolean = false,
    val isMutating: Boolean = false,
    val isOffline: Boolean = false,
    /** Shown on the page. */
    val error: ChallengeGroupsError? = null,
    val dialog: ChallengeGroupDialog? = null,
    /** Shown in [dialog]. */
    val dialogError: ChallengeGroupsError? = null,
    /** The group the typed code leads to, and that code. */
    val preview: Pair<String, ChallengeGroupPreview>? = null
) {
    val openGroup: ChallengeGroup? get() = groups.firstOrNull { it.groupId == openGroupId }
    val weekStart: LocalDate
        get() = WeeklyChallengeWeek.startFor(today).let { if (showsLastWeek) it.minusWeeks(1) else it }
}

internal class ChallengeGroupsViewModel(
    private val repository: WeeklyChallengeRepository,
    /** This week's totals, sent before the places are read. */
    private val totals: suspend () -> WeeklyChallengeAggregate?
) : ViewModel() {
    private val _ui = MutableStateFlow(ChallengeGroupsUiState())
    val ui: StateFlow<ChallengeGroupsUiState> = _ui.asStateFlow()
    private var stored = WeeklyChallengeStoredState()
    private var visible = false
    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            repository.state.collect { next ->
                val hasToken = withContext(Dispatchers.Default) { repository.hasBearerToken() }
                stored = next
                val wasJoined = _ui.value.isJoined
                val joined = next.profile != null && hasToken && !next.pendingRemoteDeletion
                _ui.update { it.copy(loaded = true, isJoined = joined).withSaved() }
                if (joined && !wasJoined) {
                    if (visible) refresh()
                    // Signed up on the way in from an invite link.
                    (_ui.value.dialog as? ChallengeGroupDialog.Join)?.code?.takeIf { it.isNotEmpty() }?.let(::preview)
                }
            }
        }
    }

    private fun ChallengeGroupsUiState.withSaved(): ChallengeGroupsUiState {
        if (!isJoined) return copy(groups = emptyList(), hasList = false, openGroupId = null, board = null)
        // A place from an earlier week isn't this week's.
        val current = stored.groupsWeek == WeeklyChallengeWeek.startFor(today).toString()
        val open = openGroupId?.takeIf { id -> stored.groups.any { it.groupId == id } }
        return copy(
            groups = if (current) stored.groups else stored.groups.map { it.copy(viewerRank = null) },
            hasList = stored.groupsWeek != null,
            openGroupId = open,
            board = open?.let { stored.groupBoard(it, weekStart.toString()) }
        )
    }

    /** Refreshes when the page opens. There is no polling while it is open. */
    fun setVisible(visible: Boolean) {
        val opened = visible && !this.visible
        this.visible = visible
        if (opened) refresh()
    }

    fun refresh() = refresh(keepError = false)

    private fun refresh(keepError: Boolean) {
        refreshJob?.cancel()
        _ui.update { it.copy(today = LocalDate.now(), isRefreshing = false).withSaved() }
        if (!_ui.value.isJoined) return
        refreshJob = viewModelScope.launch {
            _ui.update { it.copy(isRefreshing = true, error = if (keepError) it.error else null) }
            val week = WeeklyChallengeWeek.startFor(_ui.value.today).toString()
            var failure = repository.refreshGroups(totals(), week) as? WeeklyChallengeResult.Failure
            val open = _ui.value
            if (failure == null && open.openGroupId != null) failure = readBoard(open)
            finishRefresh(failure, keepError)
        }
    }

    /** Only the open group's leaderboard, for another group or week. */
    private fun refreshBoard() {
        refreshJob?.cancel()
        val asked = _ui.value
        if (!asked.isJoined || asked.openGroupId == null) return
        refreshJob = viewModelScope.launch {
            _ui.update { it.copy(isRefreshing = true, error = null) }
            finishRefresh(readBoard(asked), keepError = false)
        }
    }

    private suspend fun readBoard(asked: ChallengeGroupsUiState): WeeklyChallengeResult.Failure? =
        repository.refreshGroupBoard(asked.openGroupId.orEmpty(), asked.weekStart.toString())
            as? WeeklyChallengeResult.Failure

    private suspend fun finishRefresh(failure: WeeklyChallengeResult.Failure?, keepError: Boolean) {
        stored = repository.stateSnapshot()
        _ui.update {
            val offline = failure?.kind == WeeklyChallengeFailureKind.NETWORK
            it.copy(
                isRefreshing = false,
                isOffline = offline,
                error = when {
                    // The saved copy stays, with the offline note above it.
                    failure == null || (offline && it.hasList) -> if (keepError) it.error else null
                    else -> ChallengeGroupsError.of(failure)
                }
            ).withSaved()
        }
    }

    fun openGroup(groupId: String) {
        _ui.update { it.copy(openGroupId = groupId, showsLastWeek = false, error = null).withSaved() }
        refreshBoard()
    }

    fun closeGroup() {
        _ui.update { it.copy(openGroupId = null, showsLastWeek = false, error = null).withSaved() }
        refresh()
    }

    fun showLastWeek(lastWeek: Boolean) {
        if (lastWeek == _ui.value.showsLastWeek) return
        _ui.update { it.copy(showsLastWeek = lastWeek).withSaved() }
        refreshBoard()
    }

    fun dismissError() = _ui.update { it.copy(error = null) }

    fun show(dialog: ChallengeGroupDialog) {
        _ui.update { it.copy(dialog = dialog, dialogError = null, preview = null) }
        if (dialog is ChallengeGroupDialog.Join && dialog.code.isNotEmpty() && _ui.value.isJoined) preview(dialog.code)
    }

    fun dismissDialog() = _ui.update { it.copy(dialog = null, dialogError = null, preview = null) }

    /** The code or name is being changed, so what was said about the last one goes. */
    fun edited() = _ui.update { it.copy(dialogError = null, preview = null) }

    fun create(name: String) {
        val valid = ChallengeGroupName.normalized(name) ?: return refuse(ChallengeGroupsError.NAME)
        change({ repository.createGroup(valid) }) { openGroup(it.groupId) }
    }

    fun rename(group: ChallengeGroup, name: String) {
        val valid = ChallengeGroupName.normalized(name) ?: return refuse(ChallengeGroupsError.NAME)
        change({ repository.renameGroup(group.groupId, valid) })
    }

    fun preview(input: String) {
        val code = ChallengeGroupInvite.normalizedCode(input) ?: return refuse(ChallengeGroupsError.CODE_SHAPE)
        change({ repository.previewGroup(code) }, closes = false) { found ->
            _ui.update { it.copy(preview = code to found) }
        }
    }

    /** Joins the group that was just shown. Someone already in it gets it opened. */
    fun join() {
        val code = _ui.value.preview?.first ?: return
        change({ repository.joinGroup(code) }) { openGroup(it.groupId) }
    }

    /** The answer to a dialog that only asks. */
    fun confirm(dialog: ChallengeGroupDialog) = when (dialog) {
        is ChallengeGroupDialog.NewCode -> change({ repository.newGroupCode(dialog.group.groupId) })
        is ChallengeGroupDialog.Leave -> change({ repository.leaveGroup(dialog.group.groupId).orGone() })
        is ChallengeGroupDialog.Delete -> change({ repository.deleteGroup(dialog.group.groupId).orGone() })
        is ChallengeGroupDialog.Remove -> change(
            { repository.removeGroupMember(dialog.group.groupId, dialog.member.participantId) }
        ) { refreshBoard() }
        else -> Unit
    }

    fun report(member: ChallengeGroupMember, reason: WeeklyChallengeReportReason, details: String) = change({
        repository.report(
            WeeklyChallengeReportRequest(
                member.participantId, reason, WeeklyChallengeReportValidator.requestDetails(details)
            )
        )
    }) { show(ChallengeGroupDialog.Reported(member.displayName)) }

    private fun refuse(error: ChallengeGroupsError) = _ui.update { it.copy(dialogError = error) }

    /** Leaving or deleting a group that is already gone is done, not an error. */
    private fun WeeklyChallengeResult<Unit>.orGone(): WeeklyChallengeResult<Unit> =
        if (this is WeeklyChallengeResult.Failure && code == "group_not_found") WeeklyChallengeResult.Success(Unit) else this

    private fun <T> change(
        request: suspend () -> WeeklyChallengeResult<T>,
        closes: Boolean = true,
        onSuccess: (T) -> Unit = {}
    ) {
        if (_ui.value.isMutating) return
        _ui.update { it.copy(isMutating = true, dialogError = null) }
        viewModelScope.launch {
            val result = request()
            stored = repository.stateSnapshot()
            _ui.update { it.copy(isMutating = false).withSaved() }
            when (result) {
                is WeeklyChallengeResult.Success -> {
                    if (closes) dismissDialog()
                    onSuccess(result.value)
                }
                is WeeklyChallengeResult.Failure -> when (val error = ChallengeGroupsError.of(result)) {
                    // What the page shows is out of date: say so there and read it again.
                    ChallengeGroupsError.GONE, ChallengeGroupsError.NOT_OWNER, ChallengeGroupsError.MEMBER_GONE -> {
                        dismissDialog()
                        _ui.update { it.copy(error = error) }
                        refresh(keepError = true)
                    }
                    else -> refuse(
                        // The server refuses more names than the phone knows about.
                        if (result.code == "validation_error") validationError() else error
                    )
                }
            }
        }
    }

    private fun validationError(): ChallengeGroupsError = when (_ui.value.dialog) {
        is ChallengeGroupDialog.Create, is ChallengeGroupDialog.Rename -> ChallengeGroupsError.NAME
        is ChallengeGroupDialog.Join -> ChallengeGroupsError.CODE_SHAPE
        else -> ChallengeGroupsError.SERVER
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ChallengeGroupsViewModel(container.weeklyChallengeRepository) {
                withContext(Dispatchers.Default) {
                    container.weeklyChallengeInputs().first()
                        .weeks(LocalDate.now(), ZoneId.systemDefault()).first.aggregate
                }
            } as T
    }
}
