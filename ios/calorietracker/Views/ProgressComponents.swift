import SwiftUI

private struct ProgressCardStyle: ViewModifier {
    let cornerRadius: CGFloat

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
        content
            .background(AppColors.appCard)
            .overlay {
                shape.stroke(AppColors.calorie.opacity(0.09), lineWidth: 0.75)
            }
            .compositingGroup()
            .clipShape(shape)
    }
}

extension View {
    func progressCardStyle(cornerRadius: CGFloat = 20) -> some View {
        modifier(ProgressCardStyle(cornerRadius: cornerRadius))
    }
}

// MARK: - Macro Averages Section

/// One-pass Progress nutrition aggregates for a selected time range.
/// Built off the main path so range switching stays interruptible.
struct ProgressFoodRangeStats {
    let dailyCalories: [(date: Date, calories: Int)]
    let avgProtein: Double
    let avgCarbs: Double
    let avgFat: Double
    let nutrientItems: [NutrientAverageItem]

    static let empty = ProgressFoodRangeStats(
        dailyCalories: [],
        avgProtein: 0,
        avgCarbs: 0,
        avgFat: 0,
        nutrientItems: []
    )

    /// `endDay` is the newest local day in the window (today unless the user
    /// is browsing a past period); the window covers `dayCount` days up to it.
    static func compute(
        entries: [FoodEntry],
        dayCount: Int,
        endDay: Date = .now,
        profile: UserProfile,
        optionalGoals: OptionalNutrientGoals,
        calendar: Calendar = .current
    ) -> ProgressFoodRangeStats {
        let lastDay = calendar.startOfDay(for: endDay)
        guard let rangeStart = calendar.date(byAdding: .day, value: -(dayCount - 1), to: lastDay) else {
            return .empty
        }

        var buckets: [Date: [FoodEntry]] = [:]
        for entry in entries {
            let day = calendar.startOfDay(for: entry.timestamp)
            guard day >= rangeStart, day <= lastDay else { continue }
            buckets[day, default: []].append(entry)
        }

        let nutrients = HomeTopNutrient.allCases.filter { $0 != .protein && $0 != .carbs && $0 != .fat }
        var dailyCalories: [(date: Date, calories: Int)] = []
        var totalP = 0.0, totalC = 0.0, totalF = 0.0
        var loggedDays = 0
        var nutrientTotals = Dictionary(uniqueKeysWithValues: nutrients.map { ($0, 0.0) })

        for day in buckets.keys.sorted() {
            let dayEntries = buckets[day] ?? []
            guard !dayEntries.isEmpty else { continue }

            let calories = dayEntries.reduce(0) { $0 + $1.calories }
            if calories > 0 {
                dailyCalories.append((day, calories))
            }

            totalP += dayEntries.reduce(0) { $0 + $1.protein }
            totalC += dayEntries.reduce(0) { $0 + $1.carbs }
            totalF += dayEntries.reduce(0) { $0 + $1.fat }
            loggedDays += 1

            for nutrient in nutrients {
                nutrientTotals[nutrient, default: 0] += nutrient.total(in: dayEntries)
            }
        }

        let divisor = Double(max(loggedDays, 1))
        let nutrientItems: [NutrientAverageItem] = loggedDays == 0
            ? []
            : nutrients.compactMap { nutrient in
                let average = (nutrientTotals[nutrient] ?? 0) / divisor
                let goal = Int(nutrient.goal(for: profile, optionalGoals: optionalGoals).rounded())
                if average < 0.05 && goal == 0 { return nil }
                return NutrientAverageItem(
                    id: nutrient.rawValue,
                    label: nutrient.optionalNutrient?.displayName ?? nutrient.displayName,
                    current: average,
                    goal: goal,
                    unit: nutrient.unit
                )
            }

        if loggedDays == 0 {
            return ProgressFoodRangeStats(
                dailyCalories: dailyCalories,
                avgProtein: 0,
                avgCarbs: 0,
                avgFat: 0,
                nutrientItems: []
            )
        }

        return ProgressFoodRangeStats(
            dailyCalories: dailyCalories,
            avgProtein: totalP / divisor,
            avgCarbs: totalC / divisor,
            avgFat: totalF / divisor,
            nutrientItems: nutrientItems
        )
    }
}

struct ProgressNutritionLoadingCard: View {
    var body: some View {
        HStack(spacing: 12) {
            ProgressView()
                .tint(AppColors.calorie)
            Text(LocalizedDisplayText.text("Loading nutrition…", polish: "Ładowanie wartości odżywczych…"))
                .font(.system(.subheadline, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
            Spacer(minLength: 0)
        }
        .padding()
        .progressCardStyle()
        .accessibilityElement(children: .combine)
        .accessibilityLabel(LocalizedDisplayText.text("Loading nutrition…", polish: "Ładowanie wartości odżywczych…"))
    }
}

struct MacroAveragesSection: View {
    let avgProtein: Double
    let avgCarbs: Double
    let avgFat: Double
    let proteinGoal: Int
    let carbsGoal: Int
    let fatGoal: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Macro Averages")
                .font(.system(.headline, design: .rounded, weight: .semibold))

            MacroProgressRow(label: "Protein", current: avgProtein, goal: proteinGoal, unit: "g", color: AppColors.protein, gradientColors: AppColors.proteinGradient)
            MacroProgressRow(label: "Carbs", current: avgCarbs, goal: carbsGoal, unit: "g", color: AppColors.carbs, gradientColors: AppColors.carbsGradient)
            MacroProgressRow(label: "Fat", current: avgFat, goal: fatGoal, unit: "g", color: AppColors.fat, gradientColors: AppColors.fatGradient)
        }
        .padding()
        .progressCardStyle()
    }
}

struct NutrientAverageItem: Identifiable {
    let id: String
    let label: String
    let current: Double
    let goal: Int
    let unit: String
}

struct NutrientAveragesSection: View {
    let items: [NutrientAverageItem]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Nutrient Averages")
                .font(.system(.headline, design: .rounded, weight: .semibold))

            ForEach(items) { item in
                MacroProgressRow(
                    label: item.label,
                    current: item.current,
                    goal: item.goal,
                    unit: item.unit,
                    color: AppColors.calorie,
                    gradientColors: AppColors.calorieGradient,
                    localizeLabel: false
                )
            }
        }
        .padding()
        .progressCardStyle()
    }
}

struct MacroProgressRow: View {
    let label: String
    let current: Double
    let goal: Int
    var unit: String = "g"
    let color: Color
    let gradientColors: [Color]
    var localizeLabel: Bool = true

    private var progress: Double {
        goal > 0 ? min(current / Double(goal), 1.0) : 0
    }

    private var valueText: String {
        let amount = "\(MacroValueFormatter.string(current))\(unit)"
        if goal > 0 {
            return "\(amount) / \(goal)\(unit)"
        }
        return amount
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Text(localizeLabel ? LocalizedDisplayText.text(label) : label)
                    .font(.system(.subheadline, design: .rounded, weight: .medium))
                Spacer()
                Text(valueText)
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.secondary)
            }

            SlantedProgressBar(progress: progress, colors: gradientColors, height: 8, count: 16)
        }
    }
}

// MARK: - Stats Section

struct StatsSection: View {
    let streak: Int
    let daysOnTarget: Int
    let totalEntries: Int
    let bestStreak: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Streaks & Stats")
                .font(.system(.headline, design: .rounded, weight: .semibold))

            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 12) {
                StatTile(icon: "flame.fill", label: "Current Streak", value: String(localized: "\(streak) days"), color: AppColors.calorie)
                StatTile(icon: "trophy.fill", label: "Best Streak", value: String(localized: "\(bestStreak) days"), color: AppColors.carbs)
                StatTile(icon: "target", label: "Days on Target", value: "\(daysOnTarget)", color: AppColors.protein)
                StatTile(icon: "fork.knife", label: "Total Entries", value: "\(totalEntries)", color: AppColors.fat)
            }
        }
        .padding()
        .background(AppColors.appCard)
        .clipShape(RoundedRectangle(cornerRadius: 16))
    }
}

struct StatTile: View {
    let icon: String
    let label: String
    let value: String
    let color: Color

    var body: some View {
        VStack(spacing: 6) {
            Image(systemName: icon)
                .font(.title2)
                .foregroundStyle(color)

            Text(value)
                .font(.system(.title3, design: .rounded, weight: .bold))

            Text(LocalizedDisplayText.text(label))
                .font(.system(.caption, design: .rounded))
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 12)
        .background(color.opacity(0.08))
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

struct StatBadge: View {
    let label: String
    let value: String

    var body: some View {
        VStack(spacing: 2) {
            Text(value)
                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                .lineLimit(1)
                .minimumScaleFactor(0.7)
            Text(LocalizedDisplayText.text(label))
                .font(.system(.caption2, design: .rounded))
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.75)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 4)
        .padding(.vertical, 8)
        .background(
            AppColors.calorie.opacity(0.055),
            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
        )
    }
}

// MARK: - Helpers

func emptyState(_ message: String) -> some View {
    Text(message)
        .font(.system(.subheadline, design: .rounded))
        .foregroundStyle(.secondary)
        .frame(maxWidth: .infinity, minHeight: 80)
}
