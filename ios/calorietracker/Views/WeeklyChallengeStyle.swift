import SwiftUI

extension WeeklyChallengeCategory {
    /// The four habits, in the order the page lists them.
    static let habits: [Self] = [.consistency, .nutrition, .activity, .hydration]

    /// The same four colours on Android.
    var color: Color {
        switch self {
        case .overall, .nutrition: AppColors.calorie
        case .consistency: .green
        case .activity: .orange
        case .hydration: .blue
        }
    }

    /// How a day earns the habit's points, in one sentence.
    var explanation: String {
        switch self {
        case .overall: ""
        case .consistency: WeeklyChallengeL10n.text("Any food logged that day.")
        case .nutrition: WeeklyChallengeL10n.text("Up to 25 for calories: full points within 5% of your goal, fewer the further away. Up to 15 for protein, full at your goal.")
        case .activity: WeeklyChallengeL10n.text("A workout in Fud AI, or one from Apple Health if you turn that on.")
        case .hydration: WeeklyChallengeL10n.text("Full points at your water goal, part of them on the way there.")
        }
    }
}

enum WeeklyChallengeSharing {
    static var text: String {
        WeeklyChallengeL10n.text("Your name and link, your place, your points, and how many days you logged food, met your goals and worked out. Never what you ate, your weight or your Health records.")
    }
}

extension View {
    func challengeCard() -> some View {
        frame(maxWidth: .infinity, alignment: .leading)
            .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }
}

/// "65 / 100": points earned of the points there are.
struct WeeklyChallengePointsOf: View {
    let points: Int
    let maximum: Int

    var body: some View {
        Text(verbatim: "\(points.formatted()) / \(maximum.formatted())")
            .monospacedDigit()
            .accessibilityLabel(Self.spoken(points, of: maximum))
    }

    static func spoken(_ points: Int, of maximum: Int) -> String {
        WeeklyChallengeL10n.format("%1$@ of %2$@", points.formatted(), maximum.formatted())
    }
}

/// The app's slanted bar in the four habit colours, showing where the points come from.
struct WeeklyChallengePointsBar: View {
    let points: WeeklyChallengePoints
    let maximum: Int
    var height: CGFloat = 5
    var count = 24

    var body: some View {
        let segments = SlantedSegments(count: count, gap: 2)
        segments
            .fill(Color.primary.opacity(0.09))
            .overlay {
                GeometryReader { proxy in
                    HStack(spacing: 0) {
                        ForEach(WeeklyChallengeCategory.habits) { habit in
                            habit.color
                                .frame(width: proxy.size.width * CGFloat(points[habit]) / CGFloat(max(maximum, 1)))
                        }
                    }
                }
                .mask { segments }
            }
            .frame(height: height)
            .accessibilityHidden(true)
    }
}

struct WeeklyChallengeHabitIcon: View {
    let habit: WeeklyChallengeCategory
    @ScaledMetric(relativeTo: .subheadline) private var size = 36

    var body: some View {
        Image(systemName: habit.systemImage)
            .font(.system(.subheadline, weight: .semibold))
            .foregroundStyle(habit.color)
            .frame(width: size, height: size)
            .background(habit.color.opacity(0.14), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
            .accessibilityHidden(true)
    }
}

/// Initials on a colour of their own.
struct WeeklyChallengeAvatar: View {
    let name: String
    var size: CGFloat = 36
    /// The medal colour around the first three.
    var ring: Color?

    private static let colors: [Color] = [
        Color(red: 0.86, green: 0.31, blue: 0.42),
        Color(red: 0.29, green: 0.48, blue: 0.88),
        Color(red: 0.14, green: 0.56, blue: 0.45),
        Color(red: 0.78, green: 0.48, blue: 0.04),
        Color(red: 0.55, green: 0.37, blue: 0.91),
        Color(red: 0.08, green: 0.53, blue: 0.63),
    ]

    /// The first letters of the first and the last word.
    static func initials(_ name: String) -> String {
        let letters = name.split(whereSeparator: \.isWhitespace).compactMap(\.first)
        guard let first = letters.first else { return "?" }
        return (letters.count > 1 ? "\(first)\(letters[letters.count - 1])" : String(first)).uppercased()
    }

    private var color: Color {
        let hash = name.unicodeScalars.reduce(UInt(0)) { $0 &* 31 &+ UInt($1.value) }
        return Self.colors[Int(hash % UInt(Self.colors.count))]
    }

    var body: some View {
        Text(verbatim: Self.initials(name))
            .font(.system(size: size * 0.38, weight: .bold, design: .rounded))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(color, in: Circle())
            .overlay {
                if let ring { Circle().strokeBorder(ring, lineWidth: 3).padding(-4) }
            }
            .accessibilityHidden(true)
    }
}

enum WeeklyChallengeMedal {
    static func fill(_ place: Int) -> Color {
        switch place {
        case 1: Color(red: 1, green: 0.76, blue: 0.03)
        case 2: Color(red: 0.80, green: 0.82, blue: 0.85)
        default: Color(red: 0.88, green: 0.63, blue: 0.35)
        }
    }

    static func text(_ place: Int) -> Color {
        switch place {
        case 1: Color(red: 0.23, green: 0.16, blue: 0)
        case 2: Color(red: 0.17, green: 0.17, blue: 0.17)
        default: Color(red: 0.23, green: 0.13, blue: 0.03)
        }
    }
}

/// Monday to Sunday as slim columns, each filled to that day's points out of 100.
struct WeeklyChallengeWeekColumns: View {
    let summary: WeeklyChallengeWeekSummary
    let now: Date
    @ScaledMetric(relativeTo: .footnote) private var height = 72

    var body: some View {
        let calendar = Calendar.current
        HStack(alignment: .bottom, spacing: 6) {
            ForEach(summary.days) { day in
                let points = day.points(goals: summary.goals).total
                let isToday = calendar.isDate(day.date, inSameDayAs: now)
                let isAhead = day.date > now
                VStack(spacing: 6) {
                    Text(verbatim: points.formatted())
                        .font(.system(.footnote, design: .rounded, weight: isToday ? .bold : .semibold))
                        .monospacedDigit()
                        .foregroundStyle(isToday ? AppColors.calorie : Color.primary)
                        .opacity(isAhead ? 0 : 1)
                    Capsule()
                        .fill(Color.primary.opacity(isAhead ? 0.05 : 0.09))
                        .overlay(alignment: .bottom) {
                            Rectangle()
                                .fill(AppColors.calorie.opacity(isToday ? 1 : 0.5))
                                .frame(height: height * CGFloat(min(points, 100)) / 100)
                        }
                        .clipShape(Capsule())
                        .frame(width: 22, height: height)
                    Text(day.date.formatted(.dateTime.weekday(.narrow)))
                        .font(.system(.footnote, design: .rounded, weight: isToday ? .bold : .medium))
                        .foregroundStyle(isToday ? AppColors.calorie : Color.secondary)
                }
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .frame(maxWidth: .infinity)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(day.date.formatted(.dateTime.weekday(.wide)))
                .accessibilityValue(WeeklyChallengeL10n.text("\(points) points"))
                .accessibilityHidden(isAhead)
            }
        }
        // Seven columns can't grow with the largest sizes.
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
    }
}

/// The four habits with what they are worth, then how equal totals are ranked.
struct WeeklyChallengeRules: View {
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            ForEach(WeeklyChallengeCategory.habits) { habit in
                HStack(alignment: .top, spacing: 12) {
                    if !typeSize.isAccessibilitySize { WeeklyChallengeHabitIcon(habit: habit) }
                    VStack(alignment: .leading, spacing: 3) {
                        ViewThatFits(in: .horizontal) {
                            HStack(alignment: .firstTextBaseline) {
                                title(habit).lineLimit(1)
                                Spacer(minLength: 8)
                                worth(habit).lineLimit(1)
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                title(habit)
                                worth(habit)
                            }
                        }
                        Text(habit.explanation)
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                }
                .accessibilityElement(children: .combine)
            }
            Divider()
            Text(WeeklyChallengeL10n.text("Up to 100 points a day, 700 a week. Today's points change as you log. If two people are level, more days with food logged wins, then whoever got there first."))
                .font(.system(.footnote, design: .rounded))
                .foregroundStyle(.secondary)
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func title(_ habit: WeeklyChallengeCategory) -> some View {
        Text(habit.title).font(.system(.subheadline, design: .rounded, weight: .semibold))
    }

    private func worth(_ habit: WeeklyChallengeCategory) -> some View {
        Text(WeeklyChallengeL10n.text("\(WeeklyChallengePoints.fullDay[habit]) points"))
            .font(.system(.subheadline, design: .rounded, weight: .bold))
            .foregroundStyle(habit.color)
    }
}
