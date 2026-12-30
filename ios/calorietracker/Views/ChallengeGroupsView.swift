import SwiftUI

/// The Groups side of the challenge: the person's groups, and making or joining one.
struct ChallengeGroupsView: View {
    /// What the person wants to do. Without a profile the sign-up comes first.
    private enum Step: Equatable {
        case create
        case join(code: String)
    }

    private enum Sheet: Identifiable {
        case profile(then: Step)
        case step(Step)

        var id: String {
            switch self {
            case .profile: "profile"
            case .step(.create): "create"
            case .step(.join(let code)): "join \(code)"
            }
        }
    }

    @Environment(WeeklyChallengeStore.self) private var store
    @Environment(\.scenePhase) private var scenePhase
    private var source = WeeklyChallengeDiarySource()

    @State private var sheet: Sheet?
    /// What follows when the sheet on screen has closed.
    @State private var next: Step?
    @State private var openedGroup: String?
    @State private var failure: ChallengeGroupFailure?

    private var groups: ChallengeGroupsStore { store.groups }

    var body: some View {
        ScrollView {
            VStack(spacing: 14) {
                if store.isJoined, groups.isOffline, groups.groups != nil {
                    Label(WeeklyChallengeL10n.text("Offline — showing saved results"), systemImage: "wifi.slash")
                        .font(.system(.subheadline, design: .rounded))
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                }
                if store.isJoined, groups.groups == nil {
                    loading
                } else if let list = groups.groups, !list.isEmpty {
                    let week = WeeklyChallengeWeek.containing(store.now()).key
                    ForEach(list) { group in
                        Button { openedGroup = group.id } label: {
                            ChallengeGroupCard(group: group, place: groups.place(in: group, week: week))
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("challenge.group.\(group.id)")
                    }
                    buttons
                } else {
                    introduction
                    buttons
                }
            }
            .padding(.horizontal)
            .padding(.vertical, 12)
        }
        .refreshable { await refresh() }
        .background(AppColors.appBackground)
        .task(id: store.isJoined) { await refresh() }
        .onChange(of: scenePhase) { _, phase in
            guard phase == .active else { return }
            Task { await refresh() }
        }
        .onChange(of: groups.pendingInvite, initial: true) { _, code in
            guard let code else { return }
            groups.pendingInvite = nil
            begin(.join(code: code))
        }
        .navigationDestination(item: $openedGroup) { ChallengeGroupView(groupID: $0) }
        .sheet(item: $sheet, onDismiss: continueAfterSheet) { sheet in
            switch sheet {
            case .profile(let step): signUp(then: step)
            case .step(.create):
                ChallengeGroupNameSheet(title: ChallengeGroupsL10n.text("Create a group"), name: "") { name in
                    finish(await groups.create(name: name, week: diary.thisWeek.week.key))
                }
            case .step(.join(let code)):
                ChallengeGroupJoinSheet(groups: groups, code: code) { code in
                    finish(await groups.join(code: code, week: diary.thisWeek.week.key))
                }
            }
        }
    }

    private var diary: WeeklyChallengeDiary { source.diary }

    private func refresh() async {
        guard store.isJoined else { return }
        let diary = diary
        await store.upload(thisWeek: diary.thisWeek.score, lastWeek: diary.lastWeek.score)
        failure = await groups.refresh(week: diary.thisWeek.week.key)
    }

    // MARK: - Steps

    private func begin(_ step: Step) {
        store.clearError()
        sheet = store.isJoined ? .step(step) : .profile(then: step)
    }

    private func continueAfterSheet() {
        guard let step = next else { return }
        next = nil
        begin(step)
    }

    private func signUp(then step: Step) -> some View {
        WeeklyChallengeProfileSheet(
            mode: .join,
            profile: nil,
            isSaving: store.isProfileMutationInProgress,
            serverErrorMessage: store.errorMessage,
            publicByDefault: false
        ) { input, acceptedRules, eligibilityAccepted in
            let joined = await store.join(
                input: input, acceptedRules: acceptedRules, eligibilityAccepted: eligibilityAccepted,
                score: diary.thisWeek.score, category: .overall
            )
            if joined { next = step }
            return joined
        }
    }

    /// Opens the group that was made or joined, or says why there is none.
    private func finish(_ result: Result<ChallengeGroup, ChallengeGroupFailure>) -> ChallengeGroupFailure? {
        switch result {
        case .success(let group):
            openedGroup = group.id
            return nil
        case .failure(let failure):
            return failure
        }
    }

    // MARK: - Parts

    @ViewBuilder
    private var loading: some View {
        if let message = failure?.message, !groups.isLoading {
            VStack(spacing: 14) {
                Text(message)
                    .font(.system(.body, design: .rounded))
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                Button(WeeklyChallengeL10n.text("Retry")) { Task { await refresh() } }
                    .buttonStyle(.bordered)
            }
            .frame(maxWidth: .infinity)
            .padding(24)
            .challengeCard()
        } else {
            ProgressView()
                .frame(maxWidth: .infinity)
                .padding(.vertical, 40)
        }
    }

    private var introduction: some View {
        VStack(spacing: 14) {
            VStack(spacing: 10) {
                Image(systemName: "person.3.fill")
                    .font(.system(size: 40, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
                    .accessibilityHidden(true)
                Text(ChallengeGroupsL10n.text("Private groups"))
                    .font(.system(.title2, design: .rounded, weight: .bold))
                    .accessibilityAddTraits(.isHeader)
                Text(ChallengeGroupsL10n.text("A weekly leaderboard for your friends or family. Only people with the invite code can join."))
                    .font(.system(.body, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .multilineTextAlignment(.center)
            .padding(.vertical, 8)

            VStack(alignment: .leading, spacing: 12) {
                Text(WeeklyChallengeL10n.text("What others see"))
                    .font(.system(.headline, design: .rounded, weight: .bold))
                    .accessibilityAddTraits(.isHeader)
                Text(WeeklyChallengeSharing.text)
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .fixedSize(horizontal: false, vertical: true)
            .padding(16)
            .challengeCard()
        }
    }

    private var buttons: some View {
        VStack(spacing: 10) {
            Button { begin(.create) } label: {
                Text(ChallengeGroupsL10n.text("Create a group"))
                    .foregroundStyle(AppColors.onCalorie)
                    .frame(maxWidth: .infinity, minHeight: 36)
            }
            .buttonStyle(.borderedProminent)
            .accessibilityIdentifier("challenge.groups.create")
            Button { begin(.join(code: "")) } label: {
                Text(ChallengeGroupsL10n.text("Join with a code"))
                    .frame(maxWidth: .infinity, minHeight: 36)
            }
            .buttonStyle(.bordered)
            .accessibilityIdentifier("challenge.groups.join")
        }
        .font(.system(.headline, design: .rounded))
        .buttonBorderShape(.capsule)
        .tint(AppColors.calorie)
        .padding(.top, 4)
    }
}

/// The groups on their own, for an invite link while the Progress tab is hidden.
struct ChallengeGroupsSheet: View {
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ChallengeGroupsView()
                .navigationTitle(ChallengeGroupsL10n.text("Private groups"))
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button(WeeklyChallengeL10n.text("Done")) { dismiss() }
                    }
                }
        }
    }
}

/// One group in the list: its name, how many are in it, and the person's place this week.
private struct ChallengeGroupCard: View {
    let group: ChallengeGroup
    let place: Int?
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8)) : AnyLayout(HStackLayout(spacing: 12))
        layout {
            WeeklyChallengeAvatar(name: group.name, size: 44)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: group.name)
                    .font(.system(.headline, design: .rounded, weight: .semibold))
                Text(ChallengeGroupsL10n.text("\(group.memberCount) members"))
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            if let place {
                VStack(alignment: typeSize.isAccessibilitySize ? .leading : .trailing, spacing: 0) {
                    Text(WeeklyChallengeL10n.format("#%1$@", place.formatted()))
                        .font(.system(.title2, design: .rounded, weight: .heavy))
                        .monospacedDigit()
                        .foregroundStyle(AppColors.calorie)
                    Text(WeeklyChallengeL10n.text("This week"))
                        .font(.system(.caption, design: .rounded))
                        .foregroundStyle(.secondary)
                }
            } else {
                Text(ChallengeGroupsL10n.text("No points yet"))
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            if !typeSize.isAccessibilitySize {
                Image(systemName: "chevron.forward")
                    .font(.system(.footnote, weight: .semibold))
                    .foregroundStyle(.tertiary)
                    .accessibilityHidden(true)
            }
        }
        .padding(16)
        .challengeCard()
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}
