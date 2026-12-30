import SwiftUI

/// The person's place: the strongest card on the page. It always shows the overall board.
struct WeeklyChallengePlaceCard<Actions: View>: View {
    let board: WeeklyChallengeLeaderboardResponse?
    let isLastWeek: Bool
    let isLoading: Bool
    let blocked: Set<String>
    /// Set for someone who isn't on the public leaderboard: puts them on it.
    let onShowMe: (() -> Void)?
    @ViewBuilder let actions: Actions

    @Environment(\.dynamicTypeSize) private var typeSize

    private var viewer: WeeklyChallengeParticipant? { onShowMe == nil ? board?.viewer : nil }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 8) {
                VStack(alignment: .leading, spacing: 4) {
                    if let viewer {
                        place(viewer)
                    } else {
                        Text(emptyText)
                            .font(.system(.title3, design: .rounded, weight: .bold))
                            .padding(.top, 6)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                Menu { actions } label: {
                    Image(systemName: "ellipsis")
                        .font(.body.weight(.bold))
                        .foregroundStyle(AppColors.calorie)
                        .frame(width: 44, height: 44)
                        .background(AppColors.calorie.opacity(0.12), in: Circle())
                        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                }
                .accessibilityLabel(WeeklyChallengeL10n.format("More actions for %1$@", WeeklyChallengeL10n.text("Weekly Challenge")))
                .accessibilityIdentifier("challenge.menu")
            }

            if let onShowMe {
                Text(ChallengeGroupsL10n.text("Only people in your groups see your points."))
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.secondary)
                Button(ChallengeGroupsL10n.text("Show me on the public leaderboard"), action: onShowMe)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .buttonStyle(.bordered)
                    .buttonBorderShape(.capsule)
                    .tint(AppColors.calorie)
                    .disabled(isLoading)
                    .accessibilityIdentifier("challenge.showMe")
            } else if let viewer {
                facts(points: viewer.points(in: .overall))
                if !isLastWeek, let race { raceView(race, viewer: viewer) }
            } else if let total = board?.totalCount, total > 0 {
                Text(WeeklyChallengeL10n.text("\(total) people ranked"))
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(AppColors.calorie.opacity(0.1), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(AppColors.calorie.opacity(0.35), lineWidth: 1)
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("challenge.place")
    }

    private var emptyText: String {
        if onShowMe != nil { return ChallengeGroupsL10n.text("You're not on the public leaderboard") }
        if board == nil {
            return isLoading
                ? WeeklyChallengeL10n.text("Loading leaderboard")
                : WeeklyChallengeL10n.text("No leaderboard results are available yet.")
        }
        return isLastWeek
            ? WeeklyChallengeL10n.text("You weren't ranked last week.")
            : WeeklyChallengeL10n.text("Log your first food this week to get on the board.")
    }

    @ViewBuilder
    private func place(_ viewer: WeeklyChallengeParticipant) -> some View {
        let number = WeeklyChallengeL10n.format("#%1$@", viewer.rank.formatted())
        if isLastWeek {
            Text(WeeklyChallengeL10n.format("You finished %@", number))
                .font(.system(.largeTitle, design: .rounded, weight: .heavy))
                .foregroundStyle(AppColors.calorie)
        } else {
            let layout = typeSize.isAccessibilitySize
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4)) : AnyLayout(HStackLayout(spacing: 10))
            layout {
                Text(verbatim: number)
                    .font(.system(size: 58, weight: .heavy, design: .rounded))
                    .monospacedDigit()
                    .foregroundStyle(AppColors.calorie)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .contentTransition(.numericText())
                if let gained = viewer.placesGained { movement(gained) }
            }
        }
    }

    private func movement(_ gained: Int) -> some View {
        Label {
            Text(WeeklyChallengeMovement.text(gained))
        } icon: {
            Image(systemName: gained > 0 ? "arrow.up" : gained < 0 ? "arrow.down" : "equal")
        }
        .labelStyle(.titleAndIcon)
        .font(.system(.footnote, design: .rounded, weight: .semibold))
        .foregroundStyle(gained > 0 ? Color.green : Color.secondary)
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background((gained > 0 ? Color.green : Color.primary).opacity(gained > 0 ? 0.14 : 0.07), in: Capsule())
    }

    private func facts(points: Int) -> some View {
        let text = Text(WeeklyChallengeL10n.text("\(points) points"))
            .font(.system(.title3, design: .rounded, weight: .bold))
        let ranked = Text(WeeklyChallengeL10n.text("\(board?.totalCount ?? 0) people ranked"))
            .font(.system(.subheadline, design: .rounded))
            .foregroundStyle(.secondary)
        return ViewThatFits(in: .horizontal) {
            HStack(alignment: .firstTextBaseline) {
                text.lineLimit(1)
                Spacer(minLength: 12)
                ranked.lineLimit(1)
            }
            VStack(alignment: .leading, spacing: 2) {
                text
                ranked
            }
        }
    }

    /// The next place up, or the lead over the one behind.
    private enum Race {
        case chasing(WeeklyChallengeParticipant)
        case leading(WeeklyChallengeParticipant?)
    }

    private var race: Race? {
        guard let board, let viewer else { return nil }
        if viewer.rank == 1 { return .leading(board.neighbour(above: false, blocked: blocked)) }
        return board.neighbour(above: true, blocked: blocked).map(Race.chasing)
    }

    private func raceView(_ race: Race, viewer: WeeklyChallengeParticipant) -> some View {
        let own = viewer.points(in: .overall)
        let text: String
        let progress: Double
        switch race {
        case .chasing(let next):
            let target = next.points(in: .overall)
            let gap = max(target - own, 0)
            text = WeeklyChallengeL10n.text("\(gap) points behind \(next.displayName)")
            progress = target > 0 ? Double(own) / Double(target) : 1
        case .leading(let behind?):
            let gap = max(own - behind.points(in: .overall), 0)
            text = WeeklyChallengeL10n.text("You're in the lead, \(gap) points ahead of \(behind.displayName)")
            progress = 1
        case .leading(nil):
            text = WeeklyChallengeL10n.text("You're in the lead")
            progress = 1
        }
        return VStack(alignment: .leading, spacing: 8) {
            SlantedProgressBar(progress: progress, colors: AppColors.calorieGradient, height: 9, count: 20)
                .accessibilityHidden(true)
            Text(text)
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
        }
    }
}

enum WeeklyChallengeMovement {
    static func text(_ gained: Int) -> String {
        if gained > 0 { return WeeklyChallengeL10n.text("Up \(gained) since yesterday") }
        if gained < 0 { return WeeklyChallengeL10n.text("Down \(-gained) since yesterday") }
        return WeeklyChallengeL10n.text("Same place as yesterday")
    }
}

/// The week's seven days, for people on the board and as a look ahead for those who aren't.
struct WeeklyChallengeWeekCard: View {
    let title: String
    let summary: WeeklyChallengeWeekSummary
    let now: Date

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            WeeklyChallengeCardHeader(title: title, points: summary.points.total, maximum: 700)
            WeeklyChallengeWeekColumns(summary: summary, now: now)
        }
        .padding(16)
        .challengeCard()
    }
}

struct WeeklyChallengeCardHeader: View {
    let title: String
    let points: Int
    let maximum: Int

    var body: some View {
        let name = Text(title).font(.system(.headline, design: .rounded, weight: .bold))
        let sum = WeeklyChallengePointsOf(points: points, maximum: maximum)
            .font(.system(.headline, design: .rounded, weight: .bold))
            .foregroundStyle(AppColors.calorie)
        ViewThatFits(in: .horizontal) {
            HStack(alignment: .firstTextBaseline) {
                name.lineLimit(1)
                Spacer(minLength: 12)
                sum.lineLimit(1)
            }
            VStack(alignment: .leading, spacing: 2) {
                name
                sum
            }
        }
    }
}

/// What today is worth so far, habit by habit, and what can still be done.
struct WeeklyChallengeTodayCard: View {
    let day: WeeklyChallengeDay
    let goals: WeeklyChallengeGoals
    let waterUnit: WaterUnit
    let onTurnOnWater: () -> Void
    /// "Count workouts from Apple Health", while it is offered.
    let healthSwitch: Binding<Bool>?

    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let points = day.points(goals: goals)
        VStack(alignment: .leading, spacing: 14) {
            WeeklyChallengeCardHeader(title: WeeklyChallengeL10n.text("Today"), points: points.total, maximum: 100)
            WeeklyChallengePointsBar(points: points, maximum: 100, height: 9, count: 20)
            ForEach(WeeklyChallengeCategory.habits) { habit in
                row(habit, points: points[habit])
                if habit == .hydration, goals.waterMilliliters == 0 {
                    Button(WeeklyChallengeL10n.text("Turn On"), action: onTurnOnWater)
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .buttonStyle(.bordered)
                        .buttonBorderShape(.capsule)
                        .tint(habit.color)
                        .padding(.leading, typeSize.isAccessibilitySize ? 0 : 48)
                        .padding(.top, -6)
                        .accessibilityIdentifier("challenge.water.turnOn")
                }
                if habit == .activity, let healthSwitch {
                    Toggle(isOn: healthSwitch) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(WeeklyChallengeL10n.text("Count workouts from Apple Health"))
                                .font(.system(.subheadline, design: .rounded))
                            Text(WeeklyChallengeL10n.text("Only whether you worked out that day is counted."))
                                .font(.system(.caption, design: .rounded))
                                .foregroundStyle(.secondary)
                        }
                    }
                    .tint(AppColors.calorie)
                    .padding(.leading, typeSize.isAccessibilitySize ? 0 : 48)
                    .accessibilityIdentifier("challenge.countHealthWorkouts")
                }
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .padding(16)
        .challengeCard()
    }

    private func row(_ habit: WeeklyChallengeCategory, points: Int) -> some View {
        let maximum = WeeklyChallengePoints.fullDay[habit]
        let isFull = points == maximum
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4)) : AnyLayout(HStackLayout(spacing: 12))
        return layout {
            WeeklyChallengeHabitIcon(habit: habit)
                .dynamicTypeSize(...DynamicTypeSize.accessibility1)
            VStack(alignment: .leading, spacing: 2) {
                Text(habit.title)
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                // Calories and protein share a line where they fit, else each has its own.
                ViewThatFits(in: .horizontal) {
                    Text(details(habit).joined(separator: " · ")).lineLimit(1)
                    VStack(alignment: .leading, spacing: 2) {
                        ForEach(details(habit), id: \.self) { Text($0) }
                    }
                }
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            HStack(spacing: 6) {
                WeeklyChallengePointsOf(points: points, maximum: maximum)
                    .font(.system(.subheadline, design: .rounded, weight: .bold))
                    .foregroundStyle(isFull ? Color.primary : Color.secondary)
                    .fixedSize()
                Image(systemName: isFull ? "checkmark.circle.fill" : "circle")
                    .font(.system(.body, weight: .semibold))
                    .foregroundStyle(isFull ? AnyShapeStyle(habit.color) : AnyShapeStyle(.quaternary))
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(([habit.title] + details(habit)).joined(separator: ", "))
        .accessibilityValue(WeeklyChallengePointsOf.spoken(points, of: maximum))
    }

    private func details(_ habit: WeeklyChallengeCategory) -> [String] {
        switch habit {
        case .overall:
            return []
        case .consistency:
            return [
                day.foodsLogged > 0
                    ? WeeklyChallengeL10n.text("\(day.foodsLogged) foods") : WeeklyChallengeL10n.text("Nothing logged yet"),
            ]
        case .nutrition:
            let calories = WeeklyChallengeL10n.format(
                "%1$@ of %2$@", energyUnit.number(kcal: day.calories), energyUnit.format(kcal: goals.calories)
            )
            let protein = WeeklyChallengeL10n.format(
                "%1$@ of %2$@ g protein", day.proteinGrams.formatted(), goals.protein.formatted()
            )
            return [calories, protein]
        case .activity:
            // Not the "Done" button's text: languages say a finished workout differently.
            return [day.workedOut ? WeeklyChallengeL10n.text("challenge.workout.done") : WeeklyChallengeL10n.text("Not yet")]
        case .hydration:
            guard goals.waterMilliliters > 0 else { return [WeeklyChallengeL10n.text("Water tracking is off")] }
            return [Self.water(day.waterMilliliters, of: goals.waterMilliliters, unit: waterUnit)]
        }
    }

    /// "1.2 of 2 L", or "40.6 of 67.6 fl oz".
    static func water(_ milliliters: Int, of goal: Int, unit: WaterUnit) -> String {
        switch unit {
        case .milliliters:
            let number = FloatingPointFormatStyle<Double>.number.precision(.fractionLength(0...2))
            return WeeklyChallengeL10n.format(
                "%1$@ of %2$@",
                (Double(milliliters) / 1_000).formatted(number),
                Measurement(value: Double(goal) / 1_000, unit: UnitVolume.liters)
                    .formatted(.measurement(width: .abbreviated, usage: .asProvided, numberFormatStyle: number))
            )
        case .fluidOunces:
            return WeeklyChallengeL10n.format(
                "%1$@ of %2$@", unit.displayValue(forMilliliters: milliliters), unit.formatted(milliliters: goal)
            )
        }
    }
}
