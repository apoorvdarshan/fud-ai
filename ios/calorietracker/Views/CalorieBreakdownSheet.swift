import SwiftUI

/// Opened from Home's calorie dial: the sums behind the numbers there, each with its source (#880).
struct CalorieBreakdownSheet: View {
    static let table = "CalorieBreakdown"

    let isToday: Bool
    let breakdown: CalorieBreakdown
    /// The day's maintenance was recorded then, not worked out afterwards.
    let isMaintenanceSaved: Bool
    let close: () -> Void

    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @State private var height: CGFloat?

    static func title(isToday: Bool) -> String {
        isToday ? String(localized: "title_today", table: table) : String(localized: "title_day", table: table)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: AppLayout.cardSpacing) {
                    Text(Self.title(isToday: isToday))
                        .font(.system(.title2, design: .rounded, weight: .bold))
                        .accessibilityAddTraits(.isHeader)
                    goalCard
                    dayCard
                    homeCard
                    note(String(localized: "estimates", table: Self.table))
                }
                .fixedSize(horizontal: false, vertical: true)
                .padding(.horizontal, AppLayout.sideMargin)
                .padding(.vertical, 8)
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
            }
            .scrollBounceBehavior(.basedOnSize)
            .background(AppColors.appBackground)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(action: close) { Text("Done").foregroundStyle(AppColors.onCalorie) }
                        .buttonStyle(.borderedProminent)
                        .accessibilityIdentifier("calorieBreakdown.done")
                }
            }
        }
        // As tall as its text, like HomeDeficitSheet.
        .presentationDetents([height.map { .height($0 + 84) } ?? .large])
    }

    // MARK: - Cards

    private var goalCard: some View {
        card(String(localized: "goal_title", table: Self.table)) {
            row(String(localized: "Maintenance"), breakdown.maintenance, source: source(breakdown.maintenanceSource))
            ForEach(breakdown.lines, id: \.step) { line in
                row(title(line), line.amount, signed: true, source: source(line.step))
            }
            total(String(localized: "Goal"), breakdown.goal)
                .accessibilityIdentifier("calorieBreakdown.goal")
            if !isToday { note(String(localized: "old_goal", table: Self.table)) }
            note(String(localized: "includes_activity", table: Self.table))
            switch breakdown.energyBurn {
            case .off: EmptyView()
            case .untilLogs: note(String(localized: "energy_burn_until_logs", defaultValue: "\("Apple Health")", table: Self.table))
            case .replacedByLogs: note(String(localized: "energy_burn_logs", table: Self.table))
            }
            if breakdown.updatesWeekly {
                note(String(localized: "weekly", defaultValue: "\(String(localized: "Adaptive Goals"))", table: Self.table))
            }
        }
    }

    private var dayCard: some View {
        card(isToday ? String(localized: "today", table: Self.table) : String(localized: "that_day", table: Self.table)) {
            if let left = breakdown.left {
                row(String(localized: "Goal"), breakdown.goal)
                eatenRow
                total(
                    left < 0 ? String(localized: "over", table: Self.table) : String(localized: "left", table: Self.table),
                    abs(left)
                )
                .accessibilityIdentifier("calorieBreakdown.left")
            } else {
                row(String(localized: "eaten", table: Self.table), breakdown.eaten)
            }
            Divider().padding(.vertical, 2)
            if let burned = breakdown.burned {
                burnedRows(burned)
            } else {
                if let workouts = breakdown.loggedWorkouts {
                    row(
                        String(localized: "workouts", table: Self.table), workouts,
                        source: String(localized: "source_workouts", table: Self.table)
                    )
                }
                note(String(localized: "not_measured", table: Self.table))
                    .accessibilityIdentifier("calorieBreakdown.notMeasured")
            }
        }
    }

    @ViewBuilder private func burnedRows(_ burned: CalorieBreakdown.Burned) -> some View {
        let measured = String(localized: "source_measured", defaultValue: "\("Apple Health")", table: Self.table)
        if let resting = burned.resting {
            row(
                String(localized: "resting", table: Self.table), resting,
                source: burned.restingFromProfile ? String(localized: "source_resting_profile", table: Self.table) : measured
            )
        }
        if let active = burned.active {
            row(String(localized: "active", table: Self.table), active, signed: burned.resting != nil, source: measured)
        }
        if let sum = burned.total {
            if burned.active == nil {
                row(String(localized: "burned", table: Self.table), sum, source: measured)
            } else {
                total(String(localized: "burned", table: Self.table), sum)
            }
        }
        if let difference = burned.difference {
            eatenRow
            balance(difference)
        }
    }

    @ViewBuilder private var homeCard: some View {
        if let maintenance = breakdown.homeMaintenance, let difference = breakdown.homeDifference {
            card(HomeDeficitText.title) {
                row(String(localized: "Maintenance"), maintenance, source: homeSource)
                eatenRow
                balance(difference)
                note(String(localized: "home_note", table: Self.table))
            }
        }
    }

    // MARK: - Words

    private var homeSource: String {
        if !isToday, isMaintenanceSaved { return String(localized: "source_saved", table: Self.table) }
        let isPlans = isToday && breakdown.maintenanceSource != .profile
        return source(isPlans ? breakdown.maintenanceSource : .current)
    }

    private func source(_ source: CalorieBreakdown.Source) -> String {
        switch source {
        case .logs: String(localized: "Based on your logs")
        case .starting: String(localized: "Starting estimate")
        case .plan: String(localized: "source_plan", table: Self.table)
        case .profile: String(localized: "source_profile", table: Self.table)
        case .current: String(localized: "source_current", table: Self.table)
        }
    }

    private func title(_ line: CalorieBreakdown.Line) -> String {
        switch line.step {
        case .change:
            line.amount < 0 ? String(localized: "lose", table: Self.table) : String(localized: "gain", table: Self.table)
        case .minimum, .maximum: String(localized: "limit", table: Self.table)
        case .rounding: String(localized: "rounding", table: Self.table)
        case .own: String(localized: "own", table: Self.table)
        }
    }

    private func source(_ step: CalorieBreakdown.Step) -> String? {
        let limits = CalorieBreakdown.goalLimits
        switch step {
        case .change: return String(localized: "source_pace", table: Self.table)
        case .minimum:
            return String(
                localized: "source_minimum", defaultValue: "\(energyUnit.format(kcal: limits.lowerBound))", table: Self.table
            )
        case .maximum:
            return String(
                localized: "source_maximum", defaultValue: "\(energyUnit.format(kcal: limits.upperBound))", table: Self.table
            )
        case .rounding: return nil
        case .own: return String(localized: "source_own", table: Self.table)
        }
    }

    // MARK: - Rows

    private func card<Content: View>(_ title: String, @ViewBuilder content: () -> Content) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            AppCardHeader(title: title)
            content()
        }
        .appCard()
    }

    private var eatenRow: some View {
        // Nothing eaten is still taken off: "− 0".
        CalorieBreakdownRow(
            title: String(localized: "eaten", table: Self.table), source: nil, value: number("−", breakdown.eaten), isTotal: false
        )
    }

    private func balance(_ difference: Int) -> some View {
        let label = difference > 0 ? String(localized: "Deficit")
            : difference < 0 ? String(localized: "Surplus") : String(localized: "Balanced")
        return total(label, abs(difference))
    }

    private func row(_ title: String, _ amount: Int, signed: Bool = false, source: String? = nil) -> some View {
        CalorieBreakdownRow(
            title: title, source: source,
            value: signed ? number(amount < 0 ? "−" : "+", abs(amount)) : amount.formatted(), isTotal: false
        )
    }

    private func total(_ title: String, _ amount: Int) -> some View {
        CalorieBreakdownRow(title: title, source: nil, value: "= \(amount.formatted()) \(energyUnit.symbol)", isTotal: true)
    }

    /// Kept together, so the sign stays in front in right-to-left languages.
    private func number(_ sign: String, _ amount: Int) -> String {
        "\u{2066}\(sign)\u{202F}\(amount.formatted())\u{2069}"
    }

    private func note(_ text: String) -> some View {
        Text(text)
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
    }
}

private struct CalorieBreakdownRow: View {
    let title: String
    let source: String?
    let value: String
    let isTotal: Bool

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2))
            : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 12))
        layout {
            VStack(alignment: .leading, spacing: 1) {
                Text(title).fontWeight(isTotal ? .bold : .medium)
                if let source {
                    Text(source)
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.secondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            Text(value)
                .fontWeight(isTotal ? .bold : .medium)
                .monospacedDigit()
                .foregroundStyle(isTotal ? AppColors.calorie : Color.primary)
                .layoutPriority(1)
        }
        .font(.system(.body, design: .rounded))
        .accessibilityElement(children: .combine)
    }
}

/// The small mark in the dial's empty corner. The whole dial opens the sheet; this is what
/// VoiceOver finds.
struct CalorieBreakdownMark: View {
    let title: String
    let open: () -> Void

    var body: some View {
        Image(systemName: "info.circle")
            .font(.system(.footnote, design: .rounded, weight: .medium))
            .foregroundStyle(.secondary)
            .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
            .accessibilityElement()
            .accessibilityLabel(Text(verbatim: title))
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { open() }
            .accessibilityIdentifier("home.calorieBreakdown")
    }
}

extension CalorieBreakdown.Input {
    init(
        profile: UserProfile, currentMaintenance: Int, dayMaintenance: Int, eaten: Int,
        energy: HealthDailyEnergy?, loggedWorkouts: Int?, deficitSource: HomeDeficitSource
    ) {
        self.init(
            goal: profile.effectiveCalories, isSaved: profile.customCalories != nil,
            planMaintenance: profile.planMaintenance, planFromLogs: profile.planMaintenanceFromLogs,
            profileMaintenance: profile.maintenanceBreakdown.maintenanceCalories, dailyChange: profile.calorieAdjustment,
            currentMaintenance: currentMaintenance, dayMaintenance: dayMaintenance, eaten: eaten,
            activeEnergy: energy?.activeCalories, totalEnergy: energy?.totalCalories,
            bmr: Int(profile.bmr.rounded()), loggedWorkouts: loggedWorkouts, deficitSource: deficitSource,
            adaptiveGoals: AdaptiveGoalSettings.isEnabled,
            energyBurnGoals: UserDefaults.standard.bool(forKey: EnergyBurnSettings.enabledKey)
        )
    }
}
