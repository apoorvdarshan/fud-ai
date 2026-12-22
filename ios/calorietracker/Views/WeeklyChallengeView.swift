import SwiftUI

/// The Weekly Challenge inside Progress: up to 100 points a day for four habits, ranked over a week.
struct WeeklyChallengeView: View {
    @Environment(FoodStore.self) private var foodStore
    @Environment(WaterStore.self) private var waterStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(StrengthWorkoutStore.self) private var strengthWorkoutStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(WeeklyChallengeStore.self) private var store
    @Environment(\.scenePhase) private var scenePhase
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.dailyGoalKey) private var waterDailyGoal = WaterSettings.defaultDailyGoalMl
    @AppStorage(WaterSettings.unitKey) private var waterUnitRaw = WaterUnit.defaultUnit.rawValue
    @AppStorage("healthKitEnabled") private var healthKitEnabled = false

    @State private var showsLastWeek = false
    @State private var category: WeeklyChallengeCategory = .overall
    @State private var rankingPage = 0
    @State private var profileSheetMode: WeeklyChallengeProfileSheetMode?
    @State private var reportTarget: WeeklyChallengeParticipant?
    @State private var showBlockedParticipants = false
    @State private var showLeaveConfirmation = false
    @State private var showReportConfirmation = false
    /// Turned on during this visit, so the switch stays in reach to turn it off again.
    @State private var justCountedHealthWorkouts = false

    private struct RefreshIdentity: Hashable {
        let category: WeeklyChallengeCategory
        let weekStart: String
        let score: WeeklyChallengeScore
        let isJoined: Bool
        let hasPendingDeletion: Bool
    }

    private var diary: WeeklyChallengeDiary {
        WeeklyChallengeDiary(
            food: foodStore, water: waterStore, workouts: strengthWorkoutStore,
            healthWorkouts: importedHealthWorkoutStore, countsHealthWorkouts: store.countsHealthWorkouts,
            goals: WeeklyChallengeGoals(
                profile: profileStore.profile, waterTracked: waterTrackingEnabled, waterGoalMilliliters: waterDailyGoal
            ),
            now: store.now()
        )
    }

    var body: some View {
        // Worked out once per redraw: it goes through the whole diary.
        let diary = diary
        let shown = showsLastWeek ? diary.lastWeek : diary.thisWeek
        Group {
            if store.hasPendingDeletion {
                pendingDeletionView
            } else if store.isJoined {
                joinedView(diary: diary, shown: shown)
            } else {
                WeeklyChallengeIntroduction(summary: diary.thisWeek, now: store.now()) {
                    store.clearError()
                    profileSheetMode = .join
                }
            }
        }
        .background(AppColors.appBackground)
        .task(
            id: RefreshIdentity(
                category: category,
                weekStart: shown.week.key,
                score: diary.thisWeek.score,
                isJoined: store.isJoined,
                hasPendingDeletion: store.hasPendingDeletion
            )
        ) {
            await refresh()
            while !Task.isCancelled, store.isJoined {
                try? await Task.sleep(for: .seconds(60))
                guard !Task.isCancelled, store.isJoined else { return }
                await refresh()
            }
        }
        .onChange(of: category) { _, _ in rankingPage = 0 }
        .onChange(of: shown.week.key) { _, _ in rankingPage = 0 }
        .onChange(of: scenePhase) { _, phase in
            guard phase == .active else { return }
            Task { await refresh() }
        }
        .sheet(item: $profileSheetMode) { mode in
            WeeklyChallengeProfileSheet(
                mode: mode,
                profile: store.publicProfile,
                isSaving: store.isProfileMutationInProgress,
                serverErrorMessage: store.errorMessage
            ) { input, acceptedRules, eligibilityAccepted in
                switch mode {
                case .join:
                    return await store.join(
                        input: input,
                        acceptedRules: acceptedRules,
                        eligibilityAccepted: eligibilityAccepted,
                        score: self.diary.thisWeek.score,
                        category: category
                    )
                case .edit:
                    let updated = await store.updateProfile(input)
                    if updated { await refresh() }
                    return updated
                }
            }
        }
        .sheet(item: $reportTarget) { participant in
            WeeklyChallengeReportView(
                participant: participant,
                isSubmitting: store.isSubmittingReport,
                serverErrorMessage: store.errorMessage
            ) { reason, details in
                let reported = await store.report(
                    participant: participant,
                    reason: reason,
                    details: details
                )
                if reported { showReportConfirmation = true }
                return reported
            }
        }
        .sheet(isPresented: $showBlockedParticipants) {
            WeeklyChallengeBlockedParticipantsView(
                store: store,
                knownParticipants: store.knownParticipants
            )
        }
        .alert(
            WeeklyChallengeL10n.text("Leave Weekly Challenge?"),
            isPresented: $showLeaveConfirmation
        ) {
            Button(WeeklyChallengeL10n.text("Cancel"), role: .cancel) { }
            Button(
                WeeklyChallengeL10n.text("Leave & Delete Remote Data"),
                role: .destructive
            ) {
                Task { await store.leaveAndDeleteRemoteData() }
            }
        } message: {
            Text(
                WeeklyChallengeL10n.text(
                    "Your public profile, weekly scores, and challenge reports will be deleted from Fud AI. Your private food, water, and workout history stays on this device."
                )
            )
        }
        .alert(
            WeeklyChallengeL10n.text("Report Sent"),
            isPresented: $showReportConfirmation
        ) {
            Button(WeeklyChallengeL10n.text("OK"), role: .cancel) { }
        } message: {
            Text(WeeklyChallengeL10n.text("Thank you. The report was submitted for review."))
        }
        .alert(
            WeeklyChallengeL10n.text("Weekly Challenge"),
            isPresented: Binding(
                get: {
                    store.errorMessage != nil
                        && profileSheetMode == nil
                        && reportTarget == nil
                },
                set: { if !$0 { store.clearError() } }
            )
        ) {
            Button(WeeklyChallengeL10n.text("OK"), role: .cancel) {
                store.clearError()
            }
        } message: {
            Text(store.errorMessage ?? "")
        }
    }

    private func refresh() async {
        if store.hasPendingDeletion {
            await store.retryPendingDeletionIfNeeded()
        } else if store.isJoined {
            let diary = diary
            await store.refresh(
                category: category,
                weekStart: (showsLastWeek ? diary.lastWeek : diary.thisWeek).week.key,
                score: diary.thisWeek.score,
                lastWeek: diary.lastWeek.score
            )
        }
    }

    private var pendingDeletionView: some View {
        ContentUnavailableView {
            Label(
                WeeklyChallengeL10n.text("Challenge Deletion Pending"),
                systemImage: "icloud.and.arrow.up"
            )
        } description: {
            Text(
                WeeklyChallengeL10n.text(
                    "Fud AI kept only the secure deletion credential and will retry removing your remote challenge data when you are online."
                )
            )
        } actions: {
            Button(WeeklyChallengeL10n.text("Retry Deletion")) {
                Task { await store.retryPendingDeletionIfNeeded() }
            }
            .buttonStyle(.borderedProminent)
            .tint(AppColors.calorie)
        }
    }

    // MARK: - Joined

    private func joinedView(diary: WeeklyChallengeDiary, shown: WeeklyChallengeWeekSummary) -> some View {
        let now = store.now()
        let overall = store.leaderboardFor(category: .overall, weekStart: shown.week.key)
        return ScrollViewReader { proxy in
            ScrollView {
                VStack(spacing: 14) {
                    weekPicker(shown.week, now: now)
                    WeeklyChallengePlaceCard(
                        board: overall,
                        isLastWeek: showsLastWeek,
                        isLoading: store.isRefreshing,
                        blocked: store.blockedParticipantIDs
                    ) {
                        profileActions
                    }
                    WeeklyChallengeWeekCard(title: WeeklyChallengeL10n.text("Your week"), summary: shown, now: now)
                    if !showsLastWeek, let today = shown.days.last(where: { $0.date <= now }) {
                        WeeklyChallengeTodayCard(
                            day: today,
                            goals: shown.goals,
                            waterUnit: WaterUnit(rawValue: waterUnitRaw) ?? .defaultUnit,
                            onTurnOnWater: turnOnWater,
                            healthSwitch: offersHealthSwitch ? healthSwitch : nil
                        )
                    }
                    rankings(weekStart: shown.week.key)
                        .id("challengeRankings")
                    WeeklyChallengeRulesCard()
                }
                .padding(.horizontal)
                .padding(.vertical, 12)
            }
            .refreshable { await refresh() }
            .task(id: rankingPage) {
                guard rankingPage > 0 else { return }
                await loadRankingPage(weekStart: shown.week.key)
            }
            .onChange(of: rankingPage) { _, _ in
                withAnimation(.easeOut(duration: 0.2)) {
                    proxy.scrollTo("challengeRankings", anchor: .top)
                }
            }
        }
    }

    private func weekPicker(_ week: WeeklyChallengeWeek, now: Date) -> some View {
        VStack(spacing: 8) {
            Picker(WeeklyChallengeL10n.text("Weekly Challenge"), selection: $showsLastWeek) {
                Text(WeeklyChallengeL10n.text("This week")).tag(false)
                Text(WeeklyChallengeL10n.text("Last week")).tag(true)
            }
            .pickerStyle(.segmented)
            .labelsHidden()
            .accessibilityIdentifier("challenge.week")

            let dates = Text((week.start..<week.end).formatted(.interval.month(.abbreviated).day()))
                .fontWeight(.semibold)
            let ends = Text(endText(week, now: now)).foregroundStyle(.secondary)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) {
                    dates
                    Spacer(minLength: 8)
                    if store.isRefreshing {
                        ProgressView()
                            .controlSize(.small)
                            .accessibilityLabel(WeeklyChallengeL10n.text("Updating leaderboard"))
                    }
                    ends
                }
                .lineLimit(1)
                VStack(alignment: .leading, spacing: 2) {
                    dates
                    ends
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            if store.isOffline {
                Label(offlineText(weekStart: week.key), systemImage: "wifi.slash")
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .font(.system(.subheadline, design: .rounded))
        .padding(.horizontal, 2)
    }

    private func endText(_ week: WeeklyChallengeWeek, now: Date) -> String {
        if showsLastWeek { return WeeklyChallengeL10n.text("Final results") }
        let days = week.daysLeft(after: now)
        return days > 0 ? WeeklyChallengeL10n.text("Ends in \(days) days") : WeeklyChallengeL10n.text("Ends today")
    }

    private func offlineText(weekStart: String) -> String {
        guard let updated = store.lastUpdatedFor(category: category, weekStart: weekStart) else {
            return WeeklyChallengeL10n.text("Offline — showing saved results")
        }
        return WeeklyChallengeL10n.format(
            "Offline — showing saved results · Last updated %1$@",
            updated.formatted(date: .omitted, time: .shortened)
        )
    }

    @ViewBuilder
    private var profileActions: some View {
        Button(WeeklyChallengeL10n.text("Edit Public Profile"), systemImage: "person.crop.circle") {
            store.clearError()
            profileSheetMode = .edit
        }
        if store.countsHealthWorkouts {
            Toggle(WeeklyChallengeL10n.text("Count workouts from Apple Health"), systemImage: "heart", isOn: healthSwitch)
        }
        if !store.blockedParticipantIDs.isEmpty {
            Button(WeeklyChallengeL10n.text("Manage Blocked Participants"), systemImage: "hand.raised") {
                showBlockedParticipants = true
            }
        }
        Button(
            WeeklyChallengeL10n.text("Leave Challenge"),
            systemImage: "rectangle.portrait.and.arrow.right",
            role: .destructive
        ) {
            showLeaveConfirmation = true
        }
    }

    /// Offered while it is off, to people whose workouts can come from Apple Health.
    private var offersHealthSwitch: Bool {
        (healthKitEnabled || !importedHealthWorkoutStore.workouts.isEmpty)
            && (!store.countsHealthWorkouts || justCountedHealthWorkouts)
    }

    private var healthSwitch: Binding<Bool> {
        Binding(
            get: { store.countsHealthWorkouts },
            set: {
                justCountedHealthWorkouts = $0
                store.countsHealthWorkouts = $0
            }
        )
    }

    private func turnOnWater() {
        waterTrackingEnabled = true
        WidgetSnapshotWriter.publish(foods: foodStore.loggedEntries, profile: profileStore.profile)
    }

    // MARK: - Rankings

    private func rankings(weekStart: String) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(WeeklyChallengeL10n.text("Rankings"))
                .font(.system(.title3, design: .rounded, weight: .bold))
                .accessibilityAddTraits(.isHeader)
                .padding(.top, 6)
            categoryChips
            if let board = store.leaderboardFor(category: category, weekStart: weekStart) {
                WeeklyChallengeRankings(
                    board: board,
                    page: rankingPage == 0 ? board : store.leaderboardFor(
                        category: category, weekStart: weekStart, offset: rankingPage * WeeklyChallengeRankings.pageSize
                    ),
                    pageIndex: $rankingPage,
                    category: category,
                    isLastWeek: showsLastWeek,
                    blocked: store.blockedParticipantIDs,
                    viewerID: store.participantID,
                    onRetry: { Task { await loadRankingPage(weekStart: weekStart, force: true) } },
                    onReport: {
                        store.clearError()
                        reportTarget = $0
                    },
                    onBlock: { store.block($0) }
                )
            } else if store.isRefreshing {
                ProgressView()
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 40)
                    .challengeCard()
                    .accessibilityLabel(WeeklyChallengeL10n.text("Loading leaderboard"))
            } else {
                Text(WeeklyChallengeL10n.text("No leaderboard results are available yet."))
                    .font(.system(.body, design: .rounded))
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .padding(24)
                    .challengeCard()
            }
        }
    }

    private func loadRankingPage(weekStart: String, force: Bool = false) async {
        await store.loadPage(
            category: category, weekStart: weekStart,
            offset: rankingPage * WeeklyChallengeRankings.pageSize, force: force
        )
    }

    private var categoryChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach([.overall] + WeeklyChallengeCategory.habits) { option in
                    let isSelected = category == option
                    Button {
                        category = option
                    } label: {
                        Label {
                            Text(option.title)
                        } icon: {
                            Image(systemName: option.systemImage)
                                .foregroundStyle(isSelected ? AppColors.onCalorie : option.color)
                        }
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .foregroundStyle(isSelected ? AppColors.onCalorie : Color.primary)
                        .background(isSelected ? AppColors.calorie : AppColors.appCard, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                    .accessibilityIdentifier("challenge.category.\(option.rawValue)")
                }
            }
        }
        .scrollClipDisabled()
        .accessibilityLabel(WeeklyChallengeL10n.text("Challenge category"))
    }
}

/// How points work, open on the first visit and folded from then on.
private struct WeeklyChallengeRulesCard: View {
    @AppStorage("weeklyChallenge.pointsExplained.v1") private var explained = false
    @State private var isExpanded: Bool?

    var body: some View {
        DisclosureGroup(isExpanded: Binding(get: { isExpanded ?? !explained }, set: { isExpanded = $0 })) {
            WeeklyChallengeRules()
                .padding(.top, 14)
        } label: {
            Label(WeeklyChallengeL10n.text("How points work"), systemImage: "info.circle")
                .font(.system(.headline, design: .rounded, weight: .semibold))
                .foregroundStyle(Color.primary)
        }
        .tint(AppColors.calorie)
        .padding(16)
        .challengeCard()
        .onAppear {
            isExpanded = !explained
            explained = true
        }
    }
}

/// For people who haven't joined: what it is, what they'd have already, and what others would see.
private struct WeeklyChallengeIntroduction: View {
    let summary: WeeklyChallengeWeekSummary
    let now: Date
    let onJoin: () -> Void

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                VStack(spacing: 10) {
                    Image(systemName: "trophy.fill")
                        .font(.system(size: 40, weight: .semibold))
                        .foregroundStyle(AppColors.calorie)
                        .accessibilityHidden(true)
                    Text(WeeklyChallengeL10n.text("Weekly Challenge"))
                        .font(.system(.title2, design: .rounded, weight: .bold))
                        .accessibilityAddTraits(.isHeader)
                    Text(
                        WeeklyChallengeL10n.text(
                            "Join an optional, privacy-first leaderboard based on healthy weekly habits—not body weight. You must be 18 or older."
                        )
                    )
                    .font(.system(.body, design: .rounded))
                    .foregroundStyle(.secondary)
                }
                .multilineTextAlignment(.center)
                .padding(.vertical, 8)

                WeeklyChallengeWeekCard(
                    title: WeeklyChallengeL10n.text("Your points so far this week"), summary: summary, now: now
                )

                section(WeeklyChallengeL10n.text("How points work")) { WeeklyChallengeRules() }

                section(WeeklyChallengeL10n.text("What others see")) {
                    Text(WeeklyChallengeSharing.text)
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.secondary)
                    Text(
                        WeeklyChallengeL10n.text(
                            "Leaderboard results are visible only to people who join. You can leave and delete your remote challenge data at any time."
                        )
                    )
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
                }
            }
            .padding(.horizontal)
            .padding(.vertical, 12)
        }
        .safeAreaInset(edge: .bottom) {
            Button(action: onJoin) {
                Text(WeeklyChallengeL10n.text("Join Weekly Challenge"))
                    .font(.system(.headline, design: .rounded))
                    .foregroundStyle(AppColors.onCalorie)
                    .frame(maxWidth: .infinity, minHeight: 36)
            }
            .buttonStyle(.borderedProminent)
            .buttonBorderShape(.capsule)
            .tint(AppColors.calorie)
            .accessibilityHint(
                WeeklyChallengeL10n.text("Opens the optional public profile and consent form.")
            )
            .padding(.horizontal)
            .padding(.vertical, 10)
            .background(AppColors.appBackground.ignoresSafeArea())
        }
    }

    private func section(_ title: String, @ViewBuilder content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title)
                .font(.system(.headline, design: .rounded, weight: .bold))
                .accessibilityAddTraits(.isHeader)
            content()
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(16)
        .challengeCard()
    }
}
