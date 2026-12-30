import SwiftUI

/// The challenge screen: the public weekly leaderboard, or the person's private groups.
struct ChallengeView: View {
    enum Side: String { case everyone = "public", groups }

    @Environment(WeeklyChallengeStore.self) private var store
    @AppStorage("challenge.side.v1") private var side = Side.everyone

    var body: some View {
        if store.hasPendingDeletion {
            WeeklyChallengeView()
        } else {
            VStack(spacing: 0) {
                Picker(WeeklyChallengeL10n.text("Weekly Challenge"), selection: $side) {
                    Text(ChallengeGroupsL10n.text("Public")).tag(Side.everyone)
                    Text(ChallengeGroupsL10n.text("Groups")).tag(Side.groups)
                }
                .pickerStyle(.segmented)
                .labelsHidden()
                .accessibilityIdentifier("challenge.side")
                .padding(.horizontal)
                .padding(.top, 8)
                .padding(.bottom, 4)

                switch side {
                case .everyone: WeeklyChallengeView()
                case .groups: ChallengeGroupsView()
                }
            }
            .background(AppColors.appBackground)
            .onChange(of: store.groups.pendingInvite, initial: true) { _, code in
                if code != nil { side = .groups }
            }
        }
    }
}

/// This week or last week, its dates, and when it ends.
struct WeeklyChallengeWeekPicker: View {
    @Binding var showsLastWeek: Bool
    /// The week on screen.
    let week: WeeklyChallengeWeek
    let now: Date
    let isLoading: Bool
    /// Set while saved results are shown.
    let offlineText: String?

    var body: some View {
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
            let ends = Text(endText).foregroundStyle(.secondary)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 8) {
                    dates
                    Spacer(minLength: 8)
                    if isLoading {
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
            if let offlineText {
                Label(offlineText, systemImage: "wifi.slash")
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .font(.system(.subheadline, design: .rounded))
        .padding(.horizontal, 2)
    }

    private var endText: String {
        if showsLastWeek { return WeeklyChallengeL10n.text("Final results") }
        let days = week.daysLeft(after: now)
        return days > 0 ? WeeklyChallengeL10n.text("Ends in \(days) days") : WeeklyChallengeL10n.text("Ends today")
    }
}
