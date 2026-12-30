import SwiftUI

/// One private group: its invite, its weekly leaderboard, and what its owner and members can do.
struct ChallengeGroupView: View {
    /// What asks first.
    private enum Question {
        case newCode, leave, delete
        case remove(ChallengeGroupMember)
    }

    let groupID: String

    @Environment(WeeklyChallengeStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    private var source = WeeklyChallengeDiarySource()

    @State private var showsLastWeek = false
    @State private var question: Question?
    @State private var isRenaming = false
    @State private var reported: ChallengeGroupMember?
    @State private var showsReportSent = false
    @State private var message: String?
    @State private var isWorking = false
    /// Left or deleted here, so the page closes instead of saying the group is gone.
    @State private var isDone = false

    init(groupID: String) { self.groupID = groupID }

    private var groups: ChallengeGroupsStore { store.groups }

    var body: some View {
        Group {
            if let group = groups.group(groupID) {
                content(group)
            } else if !isDone {
                ContentUnavailableView {
                    Label(ChallengeGroupsL10n.text("Private groups"), systemImage: "person.3")
                } description: {
                    Text((store.isJoined ? ChallengeGroupFailure.groupNotFound : .signedOut).message ?? "")
                }
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(AppColors.appBackground)
        .toolbar(.visible, for: .navigationBar)
        .navigationBarTitleDisplayMode(.inline)
    }

    private func content(_ group: ChallengeGroup) -> some View {
        let now = store.now()
        let current = WeeklyChallengeWeek.containing(now)
        let week = showsLastWeek ? current.previous() : current
        return ScrollView {
            VStack(spacing: 14) {
                inviteCard(group)
                WeeklyChallengeWeekPicker(
                    showsLastWeek: $showsLastWeek, week: week, now: now, isLoading: groups.isLoading,
                    offlineText: groups.isOffline ? WeeklyChallengeL10n.text("Offline — showing saved results") : nil
                )
                leaderboard(group, weekStart: week.key)
            }
            .padding(.horizontal)
            .padding(.vertical, 12)
        }
        .refreshable { await refresh() }
        .task(id: showsLastWeek) { await refresh() }
        .onChange(of: scenePhase) { _, phase in
            guard phase == .active else { return }
            Task { await refresh() }
        }
        .navigationTitle(Text(verbatim: group.name))
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu { actions(group) } label: { Image(systemName: "ellipsis.circle") }
                    .accessibilityLabel(WeeklyChallengeL10n.format("More actions for %1$@", group.name))
                    .accessibilityIdentifier("challenge.group.menu")
                    .disabled(isWorking)
            }
        }
        .sheet(isPresented: $isRenaming) {
            ChallengeGroupNameSheet(title: ChallengeGroupsL10n.text("Rename group"), name: group.name) {
                await groups.rename(groupID, to: $0)
            }
        }
        .sheet(item: $reported) { member in
            WeeklyChallengeReportView(
                participant: member.participant, isSubmitting: store.isSubmittingReport, serverErrorMessage: store.errorMessage
            ) { reason, details in
                let sent = await store.report(participant: member.participant, reason: reason, details: details)
                showsReportSent = sent
                return sent
            }
        }
        .alert(WeeklyChallengeL10n.text("Report Sent"), isPresented: $showsReportSent) {
            Button(WeeklyChallengeL10n.text("OK"), role: .cancel) { }
        } message: {
            Text(WeeklyChallengeL10n.text("Thank you. The report was submitted for review."))
        }
        .alert(
            question.map(title) ?? "", isPresented: Binding(get: { question != nil }, set: { if !$0 { question = nil } }),
            presenting: question
        ) { question in
            Button(WeeklyChallengeL10n.text("Cancel"), role: .cancel) { }
            Button(button(for: question), role: .destructive) { answer(question) }
        } message: { question in
            Text(explanation(of: question, group: group))
        }
        .alert(
            Text(verbatim: group.name),
            isPresented: Binding(get: { message != nil }, set: { if !$0 { message = nil } }), presenting: message
        ) { _ in
            Button(WeeklyChallengeL10n.text("OK"), role: .cancel) { }
        } message: {
            Text($0)
        }
    }

    private func refresh() async {
        let diary = source.diary
        await store.upload(thisWeek: diary.thisWeek.score, lastWeek: diary.lastWeek.score)
        let weekStart = (showsLastWeek ? diary.lastWeek : diary.thisWeek).week.key
        let failure = await groups.loadBoard(groupID, weekStart: weekStart)
        // Without a connection the page says so by itself.
        if let failure, ![.offline, .groupNotFound, .signedOut].contains(failure) { message = failure.message }
    }

    // MARK: - Invite

    private func inviteCard(_ group: ChallengeGroup) -> some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 12) {
                code(group)
                Spacer(minLength: 8)
                invite(group)
            }
            VStack(alignment: .leading, spacing: 12) {
                code(group)
                invite(group)
            }
        }
        .padding(16)
        .challengeCard()
    }

    private func code(_ group: ChallengeGroup) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(ChallengeGroupsL10n.text("Invite code"))
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
            Text(verbatim: ChallengeGroupCode.display(group.code))
                .font(.system(.title3, design: .monospaced, weight: .bold))
                .environment(\.layoutDirection, .leftToRight)
                .textSelection(.enabled)
                .speechSpellsOutCharacters()
        }
        .fixedSize()
    }

    private func invite(_ group: ChallengeGroup) -> some View {
        ShareLink(item: ChallengeGroupCode.inviteText(group)) {
            Label(ChallengeGroupsL10n.text("Invite"), systemImage: "square.and.arrow.up")
                .font(.system(.headline, design: .rounded))
                .foregroundStyle(AppColors.onCalorie)
        }
        .buttonStyle(.borderedProminent)
        .buttonBorderShape(.capsule)
        .tint(AppColors.calorie)
        .fixedSize()
        .accessibilityIdentifier("challenge.group.invite")
    }

    // MARK: - Leaderboard

    @ViewBuilder
    private func leaderboard(_ group: ChallengeGroup, weekStart: String) -> some View {
        if let board = groups.board(groupID, weekStart: weekStart) {
            let leader = board.members.first?.totalPoints ?? 0
            VStack(spacing: 0) {
                ForEach(board.members) { member in
                    if member.id != board.members.first?.id { Divider().padding(.leading, 16) }
                    ChallengeGroupMemberRow(
                        member: member, leaderPoints: leader,
                        onReport: {
                            store.clearError()
                            reported = member
                        },
                        onRemove: group.isOwner ? { question = .remove(member) } : nil
                    )
                }
            }
            .challengeCard()
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .disabled(isWorking)
        } else {
            Group {
                if groups.isLoading {
                    ProgressView().accessibilityLabel(WeeklyChallengeL10n.text("Loading leaderboard"))
                } else {
                    Text(WeeklyChallengeL10n.text("No leaderboard results are available yet."))
                        .font(.system(.body, design: .rounded))
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
            }
            .frame(maxWidth: .infinity)
            .padding(32)
            .challengeCard()
        }
    }

    // MARK: - Actions

    @ViewBuilder
    private func actions(_ group: ChallengeGroup) -> some View {
        if group.isOwner {
            Button(ChallengeGroupsL10n.text("Rename group"), systemImage: "pencil") { isRenaming = true }
            Button(ChallengeGroupsL10n.text("New invite code"), systemImage: "arrow.triangle.2.circlepath") { question = .newCode }
            Divider()
        }
        Button(
            ChallengeGroupsL10n.text("Leave group"), systemImage: "rectangle.portrait.and.arrow.right", role: .destructive
        ) { question = .leave }
        if group.isOwner {
            Button(ChallengeGroupsL10n.text("Delete group"), systemImage: "trash", role: .destructive) { question = .delete }
        }
    }

    private func title(_ question: Question) -> String {
        switch question {
        case .newCode: ChallengeGroupsL10n.text("Get a new invite code?")
        case .leave: ChallengeGroupsL10n.text("Leave this group?")
        case .delete: ChallengeGroupsL10n.text("Delete this group?")
        case .remove(let member): ChallengeGroupsL10n.text("Remove \(member.displayName) from the group?")
        }
    }

    private func button(for question: Question) -> String {
        switch question {
        case .newCode: ChallengeGroupsL10n.text("New invite code")
        case .leave: ChallengeGroupsL10n.text("Leave group")
        case .delete: ChallengeGroupsL10n.text("Delete group")
        case .remove: ChallengeGroupsL10n.text("Remove from group")
        }
    }

    private func explanation(of question: Question, group: ChallengeGroup) -> String {
        switch question {
        case .newCode:
            ChallengeGroupsL10n.text("The old code and link stop working. People already in the group stay.")
        case .leave where group.memberCount <= 1:
            ChallengeGroupsL10n.text("You're the only one in this group, so it will be deleted.")
        case .leave where group.isOwner:
            ChallengeGroupsL10n.text("The member who joined first will own the group. You can join again with the code.")
        case .leave:
            ChallengeGroupsL10n.text("You can join again with the code.")
        case .delete:
            ChallengeGroupsL10n.text("It will be gone for everyone in it. This can't be undone.")
        case .remove:
            ChallengeGroupsL10n.text("They can join again with the code. To stop that, get a new invite code.")
        }
    }

    private func answer(_ question: Question) {
        isWorking = true
        Task {
            defer { isWorking = false }
            let failure: ChallengeGroupFailure?
            switch question {
            case .newCode: failure = await groups.replaceCode(groupID)
            case .remove(let member): failure = await groups.remove(member, from: groupID)
            case .leave, .delete:
                isDone = true
                failure = if case .leave = question { await groups.leave(groupID) } else { await groups.delete(groupID) }
                if failure == nil { dismiss() } else { isDone = false }
            }
            if let failure {
                message = failure.message
                // Someone else changed the group: show it as it is now.
                if failure == .notOwner { await groups.loadBoard(groupID, weekStart: source.diary.thisWeek.week.key) }
            } else if case .remove = question {
                // The places of everyone below move up.
                await refresh()
            }
        }
    }
}

extension ChallengeGroupMember {
    /// The same person for the report form of the public leaderboard.
    var participant: WeeklyChallengeParticipant {
        WeeklyChallengeParticipant(
            rank: rank ?? 0, participantId: participantId, displayName: displayName, socialPlatform: nil, socialHandle: nil,
            score: totalPoints, overallPoints: 0, activityDays: 0, nutritionDays: 0, consistencyDays: 0, hydrationDays: 0,
            activityKcal: 0, updatedAt: nil, isViewer: isViewer, points: points, totalPoints: totalPoints
        )
    }
}

/// A member's place, name and points, like a row of the public leaderboard.
struct ChallengeGroupMemberRow: View {
    let member: ChallengeGroupMember
    /// The first place's points, which fill the bar.
    let leaderPoints: Int
    let onReport: () -> Void
    /// Only for the owner.
    let onRemove: (() -> Void)?

    @Environment(\.dynamicTypeSize) private var typeSize
    private static let menuWidth: CGFloat = 32

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            ViewThatFits(in: .horizontal) {
                if !typeSize.isAccessibilitySize {
                    HStack(spacing: 10) {
                        place
                        identity.frame(minWidth: 90, idealWidth: 90, maxWidth: .infinity, alignment: .leading)
                        score
                    }
                }
                VStack(alignment: .leading, spacing: 8) {
                    place
                    identity
                    score
                }
            }
            WeeklyChallengePointsBar(points: member.points, maximum: max(leaderPoints, member.totalPoints, 1))
                .padding(.trailing, 10)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.leading, 16)
        .padding(.trailing, 6)
        .padding(.vertical, 10)
        .background(member.isViewer ? AppColors.calorie.opacity(0.12) : .clear)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(sentence)
        .accessibilityValue(
            WeeklyChallengeCategory.habits.map { "\($0.title) \(member.points[$0].formatted())" }.joined(separator: ", ")
        )
        .accessibilityActions { if !member.isViewer { actions } }
    }

    private var sentence: String {
        var parts = [member.displayName]
        if let rank = member.rank { parts.insert(WeeklyChallengeL10n.format("#%1$@", rank.formatted()), at: 0) }
        if member.isViewer { parts.append(WeeklyChallengeL10n.text("You")) }
        if member.isOwner { parts.append(ChallengeGroupsL10n.text("Owner")) }
        parts.append(member.rank == nil ? ChallengeGroupsL10n.text("No points yet") : WeeklyChallengeL10n.text("\(member.totalPoints) points"))
        return parts.joined(separator: ", ")
    }

    private var place: some View {
        HStack(spacing: 10) {
            Text(verbatim: member.rank?.formatted() ?? "–")
                .font(.system(.headline, design: .rounded, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(member.isViewer ? AppColors.calorie : Color.secondary)
                .frame(minWidth: 24)
            WeeklyChallengeAvatar(
                name: member.displayName, ring: member.rank.flatMap { $0 <= 3 ? WeeklyChallengeMedal.fill($0) : nil }
            )
        }
        .fixedSize()
    }

    private var identity: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(verbatim: member.displayName)
                .font(.system(.body, design: .rounded, weight: .semibold))
            if member.isViewer || member.isOwner {
                HStack(spacing: 4) {
                    if member.isViewer { WeeklyChallengeYouTag() }
                    if member.isOwner { WeeklyChallengeYouTag(text: ChallengeGroupsL10n.text("Owner")) }
                }
            }
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private var score: some View {
        HStack(spacing: 8) {
            Text(verbatim: member.totalPoints.formatted())
                .font(.system(.title3, design: .rounded, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(member.rank == nil ? Color.secondary : Color.primary)
            if member.isViewer {
                // Keeps the points of all rows under each other.
                Color.clear.frame(width: Self.menuWidth, height: 1)
            } else {
                Menu { actions } label: {
                    Image(systemName: "ellipsis")
                        .font(.system(.subheadline, weight: .semibold))
                        .foregroundStyle(Color.secondary)
                        .frame(width: Self.menuWidth, height: 44)
                        .contentShape(Rectangle())
                }
            }
        }
        .fixedSize()
    }

    @ViewBuilder
    private var actions: some View {
        Button(WeeklyChallengeL10n.text("Report"), systemImage: "flag", action: onReport)
        if let onRemove {
            Button(
                ChallengeGroupsL10n.text("Remove from group"), systemImage: "person.badge.minus", role: .destructive, action: onRemove
            )
        }
    }
}
