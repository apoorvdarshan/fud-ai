import SwiftUI

/// Read-only Daily Targets row showing estimated maintenance and the daily deficit or surplus of
/// the calorie target against it. Older profiles use local estimates until their first plan.
struct MaintenanceEstimateRow: View {
    let profile: UserProfile

    @Environment(FoodStore.self) private var foodStore: FoodStore?
    @Environment(WeightStore.self) private var weightStore: WeightStore?
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var showInfo = false
    @State private var learned: EmpiricalMaintenance?
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    var body: some View {
        let breakdown = MaintenanceBreakdown(
            maintenanceCalories: profile.planMaintenance ?? learned?.calories ?? profile.maintenanceBreakdown.maintenanceCalories,
            targetCalories: profile.effectiveCalories
        )
        let isLarge = typeSize.isAccessibilitySize
        let value = Text(energyUnit.format(kcal: breakdown.maintenanceCalories)).foregroundStyle(.secondary)
        Button {
            showInfo = true
        } label: {
            HStack(spacing: 0) {
                Label {
                    VStack(alignment: .leading, spacing: 2) {
                        // The value shares the first line only, so the grey lines get the full width.
                        HStack(spacing: 6) {
                            Text("Estimated Maintenance")
                                .lineLimit(isLarge ? nil : 1)
                                .minimumScaleFactor(0.75)
                                .foregroundStyle(.primary)
                            Image(systemName: "info.circle")
                                .foregroundStyle(.secondary)
                                .accessibilityHidden(true)
                            Spacer(minLength: 0)
                            if !isLarge { value.layoutPriority(1) }
                        }
                        if isLarge { value }
                        Group {
                            balanceText(breakdown)
                            if profile.planMaintenance == nil, let learned {
                                Text("From your food and weight logs, ±\(energyUnit.format(kcal: learned.margin))")
                                    .accessibilityIdentifier("maintenance.learned")
                            } else if let isFromLogs {
                                Text(isFromLogs ? "Based on your logs" : "Starting estimate")
                                    .accessibilityIdentifier(isFromLogs ? "maintenance.fromLogs" : "maintenance.starting")
                            }
                        }
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    }
                } icon: {
                    Image(systemName: "gauge.with.dots.needle.50percent")
                        .foregroundStyle(AppColors.calorie)
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .alert("Estimated Maintenance", isPresented: $showInfo) {
            Button("OK", role: .cancel) { }
        } message: {
            if profile.planMaintenance != nil, isFromLogs == false {
                withTiming(String(localized: "This is a starting estimate from your details, Activity Level and measured energy if it’s on. Log most days and weigh in a few times, and after about 3 weeks it comes from your own logs."))
            } else if profile.planMaintenance != nil {
                withTiming(String(localized: "Maintenance estimates what you burn in a full day. Your plan uses your profile, food and weight trends, and measured energy when enabled."))
            } else if let learned {
                withTiming(String(localized: "This is what your own logs say you burn on a typical day: your average intake over the last \(learned.windowDays) days, less what your weight change over the same days accounts for, weighed against the formula from your profile (\(energyUnit.format(kcal: Int(profile.tdee)))). It sharpens as you keep logging food and weight."))
            } else {
                formulaExplanation
            }
        }
        .task(id: refreshKey) {
            guard profile.planMaintenance == nil, let foodStore, let weightStore else { learned = nil; return }
            learned = EmpiricalMaintenance.estimate(foods: foodStore.loggedEntries, weights: weightStore.entries, profile: profile)
        }
    }

    /// Whether the figure comes from the user's logs yet. `nil` for a plan saved before that was recorded.
    private var isFromLogs: Bool? {
        profile.planMaintenance == nil ? learned != nil : profile.planMaintenanceFromLogs
    }

    /// Changes when anything the estimate is worked out from does.
    private var refreshKey: String {
        if let planned = profile.planMaintenance { return "plan-\(planned)" }
        return "\(foodStore?.loggedRevision ?? "")-\(EmpiricalMaintenance.signature(of: weightStore?.entries ?? []))-\(Int(profile.tdee))-\(profile.effectiveCalories)"
    }

    /// Where the figure comes from, then how often it moves.
    private func withTiming(_ source: String) -> Text {
        Text(verbatim: source + "\n\n" + SettingsHelp.maintenanceTiming.message)
    }

    private var formulaExplanation: Text {
        Text("Estimated maintenance is the calories you would burn on a typical day: your BMR from your profile multiplied by your activity level. Eating below it is a deficit for losing weight; eating above it is a surplus for gaining. The deficit or surplus shown is your calorie target minus this estimate. It is a formula estimate, so your real burn can differ, and goal recalculation may set your target from your logged food, weight trend or measured energy burn instead. This is not medical advice.")
    }


    private func balanceText(_ breakdown: MaintenanceBreakdown) -> Text {
        let amount = energyUnit.format(kcal: abs(breakdown.dailyDifference))
        switch breakdown.balance {
        case .deficit:
            return Text("Deficit: \(amount)/day")
        case .surplus:
            return Text("Surplus: \(amount)/day")
        case .maintenance:
            return Text("Target is close to maintenance")
        }
    }
}
