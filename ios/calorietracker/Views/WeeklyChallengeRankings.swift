import SwiftUI

/// The board of one category: the first three on a podium, everybody else below, 20 to a page.
struct WeeklyChallengeRankings: View {
    /// The first page, which knows the leader and how many are ranked.
    let board: WeeklyChallengeLeaderboardResponse
    /// The page on screen, nil while it can't be loaded.
    let page: WeeklyChallengeLeaderboardResponse?
    @Binding var pageIndex: Int
    let category: WeeklyChallengeCategory
    let isLastWeek: Bool
    let blocked: Set<String>
    let viewerID: String?
    let onRetry: () -> Void
    let onReport: (WeeklyChallengeParticipant) -> Void
    let onBlock: (WeeklyChallengeParticipant) -> Void

    @Environment(\.dynamicTypeSize) private var typeSize

    static let pageSize = WeeklyChallengeLeaderboardCache.pageSize

    private var total: Int { board.totalCount ?? board.rankings.count }

    /// The first three share a podium, unless one of them is blocked or the text needs the room.
    private var podium: [WeeklyChallengeParticipant] {
        guard pageIndex == 0, !typeSize.isAccessibilitySize else { return [] }
        let top = Array(rows.prefix(3))
        let expected = min(total, 3)
        return expected >= 2 && top.map(\.rank) == Array(1...expected) ? top : []
    }

    private var rows: [WeeklyChallengeParticipant] {
        (page?.rankings ?? []).filter { !blocked.contains($0.participantId) }
    }

    var body: some View {
        VStack(spacing: 0) {
            if total == 0 {
                WeeklyChallengeEmptyBoard(category: category, isLastWeek: isLastWeek)
            } else if page == nil {
                Button(WeeklyChallengeL10n.text("Retry"), action: onRetry)
                    .buttonStyle(.bordered)
                    .padding(24)
            } else {
                let podium = podium
                if !podium.isEmpty {
                    WeeklyChallengePodium(
                        top: podium, category: category, viewerID: viewerID, onReport: onReport, onBlock: onBlock
                    )
                }
                let leader = board.rankings.first?.points(in: category) ?? 0
                ForEach(rows.dropFirst(podium.count)) { participant in
                    if participant.id != rows.first?.id { Divider().padding(.leading, 16) }
                    WeeklyChallengeParticipantRow(
                        participant: participant,
                        category: category,
                        isViewer: isViewer(participant),
                        leaderPoints: leader,
                        showsMovement: !isLastWeek,
                        onReport: { onReport(participant) },
                        onBlock: { onBlock(participant) }
                    )
                }
            }
            if total > Self.pageSize { pager }
        }
        .challengeCard()
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    private func isViewer(_ participant: WeeklyChallengeParticipant) -> Bool {
        participant.isViewer || participant.participantId == viewerID
    }

    private var pager: some View {
        let pages = (total + Self.pageSize - 1) / Self.pageSize
        let first = pageIndex * Self.pageSize + 1
        return VStack(spacing: 10) {
            Divider()
            Text(verbatim: "#\(first.formatted())–#\(min(first + Self.pageSize - 1, total).formatted())")
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .foregroundStyle(.secondary)
                .padding(.top, 4)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 10) { pageButtons(pages: pages) }
                VStack(spacing: 10) { pageButtons(pages: pages) }
            }
        }
        .padding(.horizontal, 16)
        .padding(.bottom, 16)
    }

    @ViewBuilder
    private func pageButtons(pages: Int) -> some View {
        Button { pageIndex -= 1 } label: {
            Label(WeeklyChallengeL10n.text("Previous"), systemImage: "chevron.backward")
                .lineLimit(1)
                .frame(maxWidth: .infinity, minHeight: 32)
        }
        .disabled(pageIndex <= 0)
        Button { pageIndex += 1 } label: {
            HStack(spacing: 6) {
                Text(WeeklyChallengeL10n.text("Next"))
                Image(systemName: "chevron.forward")
            }
            .lineLimit(1)
            .frame(maxWidth: .infinity, minHeight: 32)
        }
        .disabled(pageIndex >= pages - 1)
    }
}

private struct WeeklyChallengeEmptyBoard: View {
    let category: WeeklyChallengeCategory
    let isLastWeek: Bool

    var body: some View {
        VStack(spacing: 10) {
            Image(systemName: category.systemImage)
                .font(.system(.largeTitle, weight: .semibold))
                .foregroundStyle(category.color)
                .accessibilityHidden(true)
            Text(
                category == .overall && !isLastWeek
                    ? WeeklyChallengeL10n.text("Nobody is on the board yet. Log a food to be the first.")
                    : WeeklyChallengeL10n.text("No leaderboard results are available yet.")
            )
            .font(.system(.body, design: .rounded))
            .foregroundStyle(.secondary)
            .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 24)
        .padding(.vertical, 32)
    }
}

/// Report and Block for someone else's row.
private struct WeeklyChallengeParticipantMenu: View {
    let participant: WeeklyChallengeParticipant
    let onReport: (WeeklyChallengeParticipant) -> Void
    let onBlock: (WeeklyChallengeParticipant) -> Void

    static let width: CGFloat = 32

    var body: some View {
        Menu {
            Button(WeeklyChallengeL10n.text("Report"), systemImage: "flag") { onReport(participant) }
            Button(WeeklyChallengeL10n.text("Block"), systemImage: "hand.raised", role: .destructive) { onBlock(participant) }
        } label: {
            Image(systemName: "ellipsis")
                .font(.system(.subheadline, weight: .semibold))
                .foregroundStyle(Color.secondary)
                .frame(width: Self.width, height: 44)
                .contentShape(Rectangle())
        }
    }
}

/// "@handle · Instagram", which opens the profile. Only the handle where there is little room.
private struct WeeklyChallengeProfileLink: View {
    let participant: WeeklyChallengeParticipant
    var namesPlatform = true

    var body: some View {
        if let platform = participant.socialPlatform, let handle = participant.socialHandle,
           let url = platform.profileURL(handle: handle) {
            Link(destination: url) {
                Text(verbatim: namesPlatform ? WeeklyChallengeL10n.format("@%1$@ · %2$@", handle, platform.title) : "@\(handle)")
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(AppColors.calorie)
                    .multilineTextAlignment(namesPlatform ? .leading : .center)
            }
        }
    }
}

/// One sentence for VoiceOver per person, with what the row's link and menu do as actions.
private struct WeeklyChallengeSpokenParticipant: ViewModifier {
    let participant: WeeklyChallengeParticipant
    let category: WeeklyChallengeCategory
    let isViewer: Bool
    /// Places gained since yesterday, 0 when there is nothing to say.
    let gained: Int
    let onReport: () -> Void
    let onBlock: () -> Void

    @Environment(\.openURL) private var openURL

    func body(content: Content) -> some View {
        content
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(sentence)
            .accessibilityValue(sources)
            .accessibilityActions {
                if let platform = participant.socialPlatform, let handle = participant.socialHandle,
                   let url = platform.profileURL(handle: handle) {
                    Button(WeeklyChallengeL10n.format("Open @%1$@ on %2$@", handle, platform.title)) { openURL(url) }
                }
                if !isViewer {
                    Button(WeeklyChallengeL10n.text("Report"), action: onReport)
                    Button(WeeklyChallengeL10n.text("Block"), action: onBlock)
                }
            }
    }

    private var sentence: String {
        var parts = [WeeklyChallengeL10n.format("#%1$@", participant.rank.formatted()), participant.displayName]
        if isViewer { parts.append(WeeklyChallengeL10n.text("You")) }
        parts.append(WeeklyChallengeL10n.text("\(participant.points(in: category)) points"))
        if gained != 0 { parts.append(WeeklyChallengeMovement.text(gained)) }
        return parts.joined(separator: ", ")
    }

    /// What the four colours of the bar show.
    private var sources: String {
        guard category == .overall, let points = participant.points else { return "" }
        return WeeklyChallengeCategory.habits.map { "\($0.title) \(points[$0].formatted())" }.joined(separator: ", ")
    }
}

struct WeeklyChallengeYouTag: View {
    var text = WeeklyChallengeL10n.text("You")

    var body: some View {
        Text(text)
            .font(.system(.caption2, design: .rounded, weight: .bold))
            .foregroundStyle(AppColors.calorie)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(AppColors.calorie.opacity(0.16), in: Capsule())
            .fixedSize()
    }
}

private struct WeeklyChallengePodium: View {
    let top: [WeeklyChallengeParticipant]
    let category: WeeklyChallengeCategory
    let viewerID: String?
    let onReport: (WeeklyChallengeParticipant) -> Void
    let onBlock: (WeeklyChallengeParticipant) -> Void

    var body: some View {
        HStack(alignment: .bottom, spacing: 8) {
            column(top[1], height: 74, avatar: 52)
            column(top[0], height: 104, avatar: 66)
            if top.count > 2 {
                column(top[2], height: 56, avatar: 52)
            } else {
                Color.clear.frame(maxWidth: .infinity, maxHeight: 1)
            }
        }
        .padding(.horizontal, 12)
        .padding(.top, 20)
    }

    private func column(_ participant: WeeklyChallengeParticipant, height: CGFloat, avatar: CGFloat) -> some View {
        let isViewer = participant.isViewer || participant.participantId == viewerID
        let medal = WeeklyChallengeMedal.fill(participant.rank)
        return VStack(spacing: 8) {
            VStack(spacing: 6) {
                WeeklyChallengeAvatar(name: participant.displayName, size: avatar, ring: medal)
                    .overlay(alignment: .bottom) {
                        Text(verbatim: participant.rank.formatted())
                            .font(.system(size: 13, weight: .heavy, design: .rounded))
                            .foregroundStyle(WeeklyChallengeMedal.text(participant.rank))
                            .frame(width: 24, height: 24)
                            .background(medal, in: Circle())
                            .overlay { Circle().strokeBorder(AppColors.appCard, lineWidth: 2) }
                            .offset(y: 12)
                    }
                    .padding(.bottom, 10)
                    .frame(maxWidth: .infinity)
                    .overlay(alignment: .topTrailing) {
                        if !isViewer {
                            WeeklyChallengeParticipantMenu(participant: participant, onReport: onReport, onBlock: onBlock)
                                .offset(y: -10)
                        }
                    }
                Text(participant.displayName)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .lineLimit(2)
                    .minimumScaleFactor(0.8)
                    .multilineTextAlignment(.center)
                if isViewer { WeeklyChallengeYouTag() }
                WeeklyChallengeProfileLink(participant: participant, namesPlatform: false)
                    .lineLimit(1)
            }
            Text(verbatim: participant.points(in: category).formatted())
                .font(.system(participant.rank == 1 ? .largeTitle : .title2, design: .rounded, weight: .heavy))
                .monospacedDigit()
                .minimumScaleFactor(0.6)
                .lineLimit(1)
                .foregroundStyle(WeeklyChallengeMedal.text(participant.rank))
                .padding(.top, 10)
                .frame(maxWidth: .infinity)
                .frame(height: height, alignment: .top)
                .background(medal, in: UnevenRoundedRectangle(topLeadingRadius: 16, topTrailingRadius: 16))
        }
        .frame(maxWidth: .infinity, alignment: .bottom)
        .modifier(WeeklyChallengeSpokenParticipant(
            participant: participant, category: category, isViewer: isViewer, gained: 0,
            onReport: { onReport(participant) }, onBlock: { onBlock(participant) }
        ))
    }
}

struct WeeklyChallengeParticipantRow: View {
    let participant: WeeklyChallengeParticipant
    let category: WeeklyChallengeCategory
    let isViewer: Bool
    /// The first place's points, which fill the bar.
    var leaderPoints = 700
    var showsMovement = true
    let onReport: () -> Void
    let onBlock: () -> Void

    @Environment(\.dynamicTypeSize) private var typeSize

    private var points: Int { participant.points(in: category) }
    private var gained: Int { showsMovement && category == .overall ? participant.placesGained ?? 0 : 0 }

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
            bar
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.leading, 16)
        .padding(.trailing, 6)
        .padding(.vertical, 10)
        .background(isViewer ? AppColors.calorie.opacity(0.12) : .clear)
        .modifier(WeeklyChallengeSpokenParticipant(
            participant: participant, category: category, isViewer: isViewer, gained: gained,
            onReport: onReport, onBlock: onBlock
        ))
    }

    private var place: some View {
        HStack(spacing: 10) {
            Text(verbatim: participant.rank.formatted())
                .font(.system(.headline, design: .rounded, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(isViewer ? AppColors.calorie : Color.secondary)
                .frame(minWidth: 24)
            WeeklyChallengeAvatar(name: participant.displayName)
        }
        .fixedSize()
    }

    private var identity: some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                Text(participant.displayName)
                    .font(.system(.body, design: .rounded, weight: .semibold))
                if isViewer { WeeklyChallengeYouTag() }
            }
            WeeklyChallengeProfileLink(participant: participant)
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private var score: some View {
        HStack(spacing: 8) {
            if gained != 0 {
                HStack(spacing: 2) {
                    Image(systemName: gained > 0 ? "arrowtriangle.up.fill" : "arrowtriangle.down.fill")
                        .imageScale(.small)
                    Text(verbatim: abs(gained).formatted())
                }
                .font(.system(.caption, design: .rounded, weight: .bold))
                .foregroundStyle(gained > 0 ? Color.green : Color.secondary)
            }
            Text(verbatim: points.formatted())
                .font(.system(.title3, design: .rounded, weight: .bold))
                .monospacedDigit()
            if isViewer {
                // Keeps the points of all rows under each other.
                Color.clear.frame(width: WeeklyChallengeParticipantMenu.width, height: 1)
            } else {
                WeeklyChallengeParticipantMenu(
                    participant: participant, onReport: { _ in onReport() }, onBlock: { _ in onBlock() }
                )
            }
        }
        .fixedSize()
    }

    @ViewBuilder
    private var bar: some View {
        let maximum = max(leaderPoints, points, 1)
        Group {
            if category == .overall {
                WeeklyChallengePointsBar(points: participant.points ?? WeeklyChallengePoints(), maximum: maximum)
            } else {
                SlantedProgressBar(
                    progress: Double(points) / Double(maximum), colors: [category.color],
                    height: 5, count: 24, gap: 2, glows: false, track: Color.primary.opacity(0.09)
                )
            }
        }
        .padding(.trailing, 10)
    }
}
