package com.apoorvdarshan.calorietracker.ui.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeFailureKind
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeRepository
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeResult
import com.apoorvdarshan.calorietracker.data.WeeklyChallengeStoredState
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboard
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeProfileRequest
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeProfileValidator
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportReason
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportRequest
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeReportValidator
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeSocialPlatform
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeWeek
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeDayScore
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeInputs
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeWeekScore
import com.apoorvdarshan.calorietracker.services.challenge.weeklyChallengeInputs
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

enum class WeeklyChallengeUiError {
    NETWORK,
    AUTH,
    SERVER,
    VALIDATION
}

data class WeeklyChallengeUiState(
    /** False until the saved challenge state has been read, so nothing flashes by first. */
    val loaded: Boolean = false,
    val today: LocalDate = LocalDate.now(),
    val showsLastWeek: Boolean = false,
    val category: WeeklyChallengeCategory = WeeklyChallengeCategory.OVERALL,
    /** What the diary says on this device; the goals and units go with it. */
    val inputs: WeeklyChallengeInputs = WeeklyChallengeInputs(),
    val thisWeek: WeeklyChallengeWeekScore = WeeklyChallengeWeekScore.empty(WeeklyChallengeWeek.startFor(today)),
    val lastWeek: WeeklyChallengeWeekScore =
        WeeklyChallengeWeekScore.empty(WeeklyChallengeWeek.startFor(today).minusWeeks(1)),
    val profile: WeeklyChallengePublicProfile? = null,
    /** The overall board, for the person's own place, whatever [category] the rankings show. */
    val overall: WeeklyChallengeLeaderboard? = null,
    /** The first page of the chosen category, and the page being looked at (the same on page 0). */
    val firstPage: WeeklyChallengeLeaderboard? = null,
    val board: WeeklyChallengeLeaderboard? = null,
    val page: Int = 0,
    val pageFailed: Boolean = false,
    val blockedParticipants: Map<String, String> = emptyMap(),
    val explainsPoints: Boolean = false,
    val lastUpdatedEpochMillis: Long? = null,
    val isRefreshing: Boolean = false,
    val isMutating: Boolean = false,
    val isOffline: Boolean = false,
    val pendingRemoteDeletion: Boolean = false,
    val error: WeeklyChallengeUiError? = null,
    val reportConfirmationName: String? = null
) {
    val isJoined: Boolean get() = profile != null && !pendingRemoteDeletion
    val weekStart: LocalDate
        get() = WeeklyChallengeWeek.startFor(today).let { if (showsLastWeek) it.minusWeeks(1) else it }

    /** The local days of the week being looked at. */
    val week: WeeklyChallengeWeekScore get() = if (showsLastWeek) lastWeek else thisWeek
    val todayScore: WeeklyChallengeDayScore? get() = thisWeek.days.firstOrNull { it.date == today }
}

class WeeklyChallengeViewModel(private val container: AppContainer) : ViewModel() {
    private val repository: WeeklyChallengeRepository = container.weeklyChallengeRepository
    private val _ui = MutableStateFlow(WeeklyChallengeUiState())
    val ui: StateFlow<WeeklyChallengeUiState> = _ui.asStateFlow()
    private val refreshMutex = Mutex()
    private var visibleRefreshJob: Job? = null
    private var screenVisible: Boolean = false
    private var stored = WeeklyChallengeStoredState()
    private var latestInputs: WeeklyChallengeInputs? = null
    private var lastQueuedAggregate: WeeklyChallengeAggregate? = null

    init {
        viewModelScope.launch {
            repository.retryPendingRemoteDeletion()
            repository.clearStaleSessionIfNeeded()
        }
        viewModelScope.launch {
            repository.state.collect { next ->
                val hasToken = withContext(Dispatchers.Default) { repository.hasBearerToken() }
                stored = next
                val before = _ui.value
                val joined = next.profile != null && hasToken && !next.pendingRemoteDeletion
                _ui.update {
                    it.copy(
                        loaded = true,
                        profile = if (joined) next.profile else null,
                        blockedParticipants = next.blockedParticipants,
                        // Open on the first visit; later it opens with a tap.
                        explainsPoints = if (joined && !before.isJoined) !next.pointsExplained else it.explainsPoints,
                        pendingRemoteDeletion = next.pendingRemoteDeletion
                    ).withSavedBoards()
                }
                if (joined && !next.pointsExplained) repository.setPointsExplained()
                if (screenVisible && joined && !before.isJoined) {
                    viewModelScope.launch { refreshInternal(showSpinner = true) }
                }
            }
        }
        viewModelScope.launch {
            container.weeklyChallengeInputs().collect { inputs ->
                latestInputs = inputs
                if (recompute() && _ui.value.isJoined) {
                    // While the page is open, the new points and the place they bring show at once.
                    if (screenVisible) refreshInternal(showSpinner = false) else queueLatest()
                }
            }
        }
    }

    fun setVisible(visible: Boolean) {
        screenVisible = visible
        if (!visible) {
            visibleRefreshJob?.cancel()
            visibleRefreshJob = null
            return
        }
        if (visibleRefreshJob?.isActive == true) return
        visibleRefreshJob = viewModelScope.launch {
            refreshInternal(showSpinner = true)
            while (isActive) {
                delay(VISIBLE_REFRESH_INTERVAL_MS)
                refreshInternal(showSpinner = false)
            }
        }
    }

    fun showLastWeek(lastWeek: Boolean) {
        if (lastWeek == _ui.value.showsLastWeek) return
        showBoard { it.copy(showsLastWeek = lastWeek) }
    }

    fun selectCategory(category: WeeklyChallengeCategory) {
        if (category == _ui.value.category) return
        showBoard { it.copy(category = category) }
    }

    /** Shows what is saved of another board at once, then asks for it. */
    private fun showBoard(change: (WeeklyChallengeUiState) -> WeeklyChallengeUiState) {
        _ui.update {
            change(it).copy(page = 0, pageFailed = false, error = null, isOffline = false).withSavedBoards()
        }
        viewModelScope.launch { refreshInternal(showSpinner = true) }
    }

    fun selectPage(page: Int) {
        _ui.update { it.copy(page = page.coerceAtLeast(0), pageFailed = false).withSavedBoards() }
        if (page > 0) viewModelScope.launch { loadPage(force = false) }
    }

    fun retryPage() {
        _ui.update { it.copy(pageFailed = false) }
        viewModelScope.launch { loadPage(force = true) }
    }

    private suspend fun loadPage(force: Boolean) {
        val asked = _ui.value
        if (!asked.isJoined || asked.page == 0) return
        val result = repository.leaderboardPage(
            asked.category, asked.weekStart.toString(), asked.page * WEEKLY_CHALLENGE_PAGE_SIZE, force
        )
        _ui.update {
            val still = it.page == asked.page && it.category == asked.category && it.weekStart == asked.weekStart
            if (!still) it else it.copy(pageFailed = result is WeeklyChallengeResult.Failure).withSavedBoards()
        }
    }

    private fun WeeklyChallengeUiState.withSavedBoards(): WeeklyChallengeUiState {
        val week = weekStart.toString()
        // `stored` moves on right after a refresh saved its boards.
        fun saved(category: WeeklyChallengeCategory, page: Int) =
            if (isJoined) stored.cached(category, week, page * WEEKLY_CHALLENGE_PAGE_SIZE) else null
        return copy(
            overall = saved(WeeklyChallengeCategory.OVERALL, 0),
            firstPage = saved(category, 0),
            board = saved(category, page),
            lastUpdatedEpochMillis = if (isJoined) stored.refreshedAt(category, week) else null
        )
    }

    fun togglePointsExplanation() = _ui.update { it.copy(explainsPoints = !it.explainsPoints) }

    fun setCountHealthWorkouts(count: Boolean) {
        viewModelScope.launch { repository.setCountHealthWorkouts(count) }
    }

    /** After Exercise access was granted: brings the workouts in, so they count straight away. */
    fun importHealthWorkouts() {
        viewModelScope.launch { container.syncHealthConnectReads() }
    }

    fun turnOnWaterTracking() {
        viewModelScope.launch { container.prefs.setWaterTrackingEnabled(true) }
    }

    fun refresh() {
        viewModelScope.launch { refreshInternal(showSpinner = true) }
    }

    fun join(
        displayName: String,
        platform: WeeklyChallengeSocialPlatform?,
        handle: String,
        acceptedRules: Boolean,
        eligibilityAccepted: Boolean,
        publicLeaderboard: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val request = WeeklyChallengeProfileValidator.createRequest(
            displayName = displayName,
            platform = platform,
            handle = handle,
            acceptedRules = acceptedRules,
            eligibilityAccepted = eligibilityAccepted,
            publicLeaderboard = publicLeaderboard
        ) ?: run {
            _ui.update { it.copy(error = WeeklyChallengeUiError.VALIDATION) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isMutating = true, error = null) }
            when (val result = repository.createProfile(request, _ui.value.thisWeek.aggregate)) {
                is WeeklyChallengeResult.Success -> {
                    _ui.update { it.copy(isMutating = false, profile = result.value) }
                    onSuccess()
                    if (screenVisible) refreshInternal(showSpinner = true)
                }
                is WeeklyChallengeResult.Failure -> {
                    _ui.update { it.copy(isMutating = false, error = result.toUiError()) }
                }
            }
        }
    }

    fun updateProfile(
        displayName: String,
        platform: WeeklyChallengeSocialPlatform?,
        handle: String,
        publicLeaderboard: Boolean,
        onSuccess: () -> Unit = {}
    ) {
        val request: WeeklyChallengeProfileRequest = WeeklyChallengeProfileValidator.request(
            displayName,
            platform,
            handle,
            publicLeaderboard
        ) ?: run {
            _ui.update { it.copy(error = WeeklyChallengeUiError.VALIDATION) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isMutating = true, error = null) }
            when (val result = repository.updateProfile(request)) {
                is WeeklyChallengeResult.Success -> {
                    _ui.update { it.copy(isMutating = false, profile = result.value) }
                    onSuccess()
                    refreshInternal(showSpinner = true)
                }
                is WeeklyChallengeResult.Failure ->
                    _ui.update { it.copy(isMutating = false, error = result.toUiError()) }
            }
        }
    }

    /** From the note someone sees who isn't on the public leaderboard. */
    fun showOnPublicLeaderboard() {
        val profile = _ui.value.profile ?: return
        updateProfile(
            profile.displayName, profile.socialPlatform, profile.socialHandle.orEmpty(), publicLeaderboard = true
        )
    }

    fun leaveAndDelete() {
        viewModelScope.launch {
            _ui.update { it.copy(isMutating = true, error = null) }
            when (val result = repository.leaveAndDelete()) {
                is WeeklyChallengeResult.Success ->
                    _ui.update { it.copy(isMutating = false, profile = null).withSavedBoards() }
                is WeeklyChallengeResult.Failure ->
                    _ui.update { it.copy(isMutating = false, error = result.toUiError()) }
            }
        }
    }

    fun retryPendingDeletion() {
        viewModelScope.launch {
            _ui.update { it.copy(isMutating = true, error = null) }
            when (val result = repository.retryPendingRemoteDeletion()) {
                is WeeklyChallengeResult.Success ->
                    _ui.update {
                        it.copy(
                            isMutating = false,
                            pendingRemoteDeletion = false,
                            isOffline = false
                        )
                    }
                is WeeklyChallengeResult.Failure ->
                    _ui.update {
                        it.copy(
                            isMutating = false,
                            isOffline = result.kind == WeeklyChallengeFailureKind.NETWORK,
                            error = result.toUiError()
                        )
                    }
            }
        }
    }

    fun report(
        row: WeeklyChallengeLeaderboardRow,
        reason: WeeklyChallengeReportReason,
        details: String,
        onSuccess: () -> Unit = {}
    ) {
        if (row.isViewer) return
        if (!WeeklyChallengeReportValidator.validDetails(details)) {
            _ui.update { it.copy(error = WeeklyChallengeUiError.VALIDATION) }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(isMutating = true, error = null) }
            val request = WeeklyChallengeReportRequest(
                reportedParticipantId = row.participantId,
                reason = reason,
                details = WeeklyChallengeReportValidator.requestDetails(details)
            )
            when (val result = repository.report(request)) {
                is WeeklyChallengeResult.Success -> {
                    _ui.update {
                        it.copy(isMutating = false, reportConfirmationName = row.displayName)
                    }
                    onSuccess()
                }
                is WeeklyChallengeResult.Failure ->
                    _ui.update { it.copy(isMutating = false, error = result.toUiError()) }
            }
        }
    }

    fun block(row: WeeklyChallengeLeaderboardRow) {
        if (row.isViewer) return
        _ui.update {
            it.copy(blockedParticipants = it.blockedParticipants + (row.participantId to row.displayName))
        }
        viewModelScope.launch { repository.block(row.participantId, row.displayName) }
    }

    fun unblock(participantId: String) {
        _ui.update { it.copy(blockedParticipants = it.blockedParticipants - participantId) }
        viewModelScope.launch {
            repository.unblock(participantId)
            refreshInternal(showSpinner = false)
        }
    }

    fun dismissError() {
        _ui.update { it.copy(error = null) }
    }

    fun dismissReportConfirmation() {
        _ui.update { it.copy(reportConfirmationName = null) }
    }

    /** Works the two weeks out again; true when this week's totals haven't been queued yet. */
    private suspend fun recompute(): Boolean {
        val inputs = latestInputs ?: return false
        val today = LocalDate.now()
        val (thisWeek, lastWeek) = withContext(Dispatchers.Default) { inputs.weeks(today, ZoneId.systemDefault()) }
        _ui.update {
            it.copy(today = today, inputs = inputs, thisWeek = thisWeek, lastWeek = lastWeek).withSavedBoards()
        }
        return thisWeek.aggregate != lastQueuedAggregate
    }

    private suspend fun queueLatest() {
        val aggregate = _ui.value.thisWeek.aggregate
        lastQueuedAggregate = aggregate
        repository.queueLatestAggregate(aggregate)
    }

    private suspend fun refreshInternal(showSpinner: Boolean) {
        refreshMutex.withLock {
            recompute()
            val current = _ui.value
            if (!current.isJoined) return
            if (showSpinner) _ui.update { it.copy(isRefreshing = true, error = null) }
            val aggregate = current.thisWeek.aggregate.takeIf { latestInputs != null }
            aggregate?.let { lastQueuedAggregate = it }
            val week = current.weekStart.toString()
            // The overall board always, for the person's own place at the top.
            var result = repository.refresh(WeeklyChallengeCategory.OVERALL, week, aggregate)
            if (result is WeeklyChallengeResult.Success && current.category != WeeklyChallengeCategory.OVERALL) {
                result = repository.refresh(current.category, week, aggregate = null)
            }
            if (result is WeeklyChallengeResult.Success) stored = repository.stateSnapshot()
            _ui.update {
                when (val outcome = result) {
                    is WeeklyChallengeResult.Success ->
                        it.copy(isRefreshing = false, isOffline = false, error = null).withSavedBoards()
                    is WeeklyChallengeResult.Failure -> it.copy(
                        isRefreshing = false,
                        isOffline = outcome.kind == WeeklyChallengeFailureKind.NETWORK,
                        error = if (showSpinner) outcome.toUiError() else it.error
                    )
                }
            }
        }
        if (_ui.value.page > 0) loadPage(force = false)
    }

    private fun WeeklyChallengeResult.Failure.toUiError(): WeeklyChallengeUiError = when (kind) {
        WeeklyChallengeFailureKind.NETWORK -> WeeklyChallengeUiError.NETWORK
        WeeklyChallengeFailureKind.AUTH -> WeeklyChallengeUiError.AUTH
        WeeklyChallengeFailureKind.SERVER -> if (code == "validation_error") {
            WeeklyChallengeUiError.VALIDATION
        } else {
            WeeklyChallengeUiError.SERVER
        }
    }

    override fun onCleared() {
        visibleRefreshJob?.cancel()
        super.onCleared()
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            WeeklyChallengeViewModel(container) as T
    }

    private companion object {
        const val VISIBLE_REFRESH_INTERVAL_MS = 60_000L
    }
}

/** Places on one page of the rankings, as the server sends them. */
internal const val WEEKLY_CHALLENGE_PAGE_SIZE = 20
