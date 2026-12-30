import SwiftUI
import WidgetKit

private enum WatchWidgetPalette {
    static let calories = Color.red
    static let protein = Color.blue
    static let carbs = Color.green
    static let fat = Color.orange
}

private extension WidgetSnapshot {
    /// The color chosen for the macro on the iPhone, or the complication's usual one.
    var proteinColor: Color { macroColor("protein") ?? WatchWidgetPalette.protein }
    var carbsColor: Color { macroColor("carbs") ?? WatchWidgetPalette.carbs }
    var fatColor: Color { macroColor("fat") ?? WatchWidgetPalette.fat }

    private func macroColor(_ id: String) -> Color? {
        macroColorHexes?[id].map(Color.init(macroHex:))
    }
}

extension Color {
    nonisolated init(macroHex hex: UInt) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255
        )
    }
}

private enum WatchWidgetFormat {
    static func macro(_ value: Double) -> String {
        if abs(value.rounded() - value) < 0.0001 {
            return "\(Int(value.rounded()))"
        }
        return String(format: "%.1f", value)
    }
}

struct WatchNutritionEntry: TimelineEntry {
    let date: Date
    let snapshot: WidgetSnapshot
}

struct WatchNutritionProvider: TimelineProvider {
    func placeholder(in context: Context) -> WatchNutritionEntry {
        WatchNutritionEntry(date: Date(), snapshot: .placeholder)
    }

    func getSnapshot(in context: Context, completion: @escaping (WatchNutritionEntry) -> Void) {
        completion(WatchNutritionEntry(date: Date(), snapshot: WidgetSnapshot.read() ?? .empty))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<WatchNutritionEntry>) -> Void) {
        let now = Date()
        let entry = WatchNutritionEntry(date: now, snapshot: WidgetSnapshot.read() ?? .empty)
        let nextRefresh = DiaryDay.widgetRefresh(after: now, startMinutes: entry.snapshot.dayStartMinutes ?? 0)
        completion(Timeline(entries: [entry], policy: .after(nextRefresh)))
    }
}

struct WatchCaloriesWidget: Widget {
    let kind = "WatchCaloriesWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: WatchNutritionProvider()) { entry in
            WatchCaloriesWidgetView(snapshot: entry.snapshot)
                .containerBackground(.clear, for: .widget)
        }
        .configurationDisplayName("Fud AI Calories")
        .description("Today's calories on your watch face.")
        .supportedFamilies([.accessoryCircular, .accessoryRectangular, .accessoryInline, .accessoryCorner])
    }
}

struct WatchProteinWidget: Widget {
    let kind = "WatchProteinWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: WatchNutritionProvider()) { entry in
            WatchProteinWidgetView(snapshot: entry.snapshot)
                .containerBackground(.clear, for: .widget)
        }
        .configurationDisplayName("Fud AI Protein")
        .description("Today's protein on your watch face.")
        .supportedFamilies([.accessoryCircular, .accessoryRectangular, .accessoryInline, .accessoryCorner])
    }
}

struct WatchMacrosWidget: Widget {
    let kind = "WatchMacrosWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: WatchNutritionProvider()) { entry in
            WatchMacrosWidgetView(snapshot: entry.snapshot)
                .containerBackground(.clear, for: .widget)
        }
        .configurationDisplayName("Fud AI Macros")
        .description("Protein, carbs, and fat on your watch face.")
        .supportedFamilies([.accessoryCircular, .accessoryRectangular, .accessoryInline])
    }
}

private struct WatchCaloriesWidgetView: View {
    let snapshot: WidgetSnapshot
    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch family {
        case .accessoryCircular:
            NutrientCircularView(
                value: "\(snapshot.displayCalories)",
                label: snapshot.energyUnitSymbol,
                progress: snapshot.calorieProgress,
                color: WatchWidgetPalette.calories,
                icon: "flame.fill"
            )
        case .accessoryRectangular:
            CaloriesRectangularView(snapshot: snapshot)
        case .accessoryInline:
            Text(verbatim: "\(snapshot.displayCalories) / \(snapshot.displayCalorieGoal) \(snapshot.energyUnitSymbol)")
        case .accessoryCorner:
            CornerValueView(
                value: "\(snapshot.displayCalories)",
                unit: snapshot.energyUnitSymbol,
                progress: snapshot.calorieProgress,
                color: WatchWidgetPalette.calories
            )
        default:
            NutrientCircularView(
                value: "\(snapshot.displayCalories)",
                label: snapshot.energyUnitSymbol,
                progress: snapshot.calorieProgress,
                color: WatchWidgetPalette.calories,
                icon: "flame.fill"
            )
        }
    }
}

private struct WatchProteinWidgetView: View {
    let snapshot: WidgetSnapshot
    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch family {
        case .accessoryCircular:
            NutrientCircularView(
                value: WatchWidgetFormat.macro(snapshot.protein),
                label: String(localized: "prot", comment: "Short for protein, under the number in a small round watch widget."),
                progress: snapshot.proteinProgress,
                color: snapshot.proteinColor,
                icon: "bolt.fill"
            )
        case .accessoryRectangular:
            NutrientRectangularView(
                title: String(localized: "Protein"),
                value: "\(WatchWidgetFormat.macro(snapshot.protein))g",
                subtitle: String(localized: "of \(snapshot.proteinGoal)g", comment: "The daily protein goal, under the grams eaten."),
                footer: String(localized: "\(WatchWidgetFormat.macro(snapshot.proteinRemaining))g left"),
                progress: snapshot.proteinProgress,
                color: snapshot.proteinColor,
                icon: "bolt.fill"
            )
        case .accessoryInline:
            Text("\(WatchWidgetFormat.macro(snapshot.protein))g / \(snapshot.proteinGoal)g protein")
        case .accessoryCorner:
            CornerValueView(
                value: WatchWidgetFormat.macro(snapshot.protein),
                unit: "g",
                progress: snapshot.proteinProgress,
                color: snapshot.proteinColor
            )
        default:
            NutrientCircularView(
                value: WatchWidgetFormat.macro(snapshot.protein),
                label: String(localized: "prot", comment: "Short for protein, under the number in a small round watch widget."),
                progress: snapshot.proteinProgress,
                color: snapshot.proteinColor,
                icon: "bolt.fill"
            )
        }
    }
}

private struct WatchMacrosWidgetView: View {
    let snapshot: WidgetSnapshot
    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch family {
        case .accessoryCircular:
            MacrosCircularView(snapshot: snapshot)
        case .accessoryRectangular:
            MacrosRectangularView(snapshot: snapshot)
        case .accessoryInline:
            Text("P\(WatchWidgetFormat.macro(snapshot.protein)) C\(WatchWidgetFormat.macro(snapshot.carbs)) F\(WatchWidgetFormat.macro(snapshot.fat))")
        default:
            MacrosCircularView(snapshot: snapshot)
        }
    }
}

private struct CaloriesRectangularView: View {
    let snapshot: WidgetSnapshot

    var body: some View {
        NutrientRectangularView(
            title: String(localized: "Calories"),
            value: "\(snapshot.displayCalories)",
            subtitle: String(localized: "of \(snapshot.displayCalorieGoal) \(snapshot.energyUnitSymbol)", comment: "The daily calorie goal and its unit, kcal or kJ, under the calories eaten."),
            footer: "P\(WatchWidgetFormat.macro(snapshot.protein)) C\(WatchWidgetFormat.macro(snapshot.carbs)) F\(WatchWidgetFormat.macro(snapshot.fat))",
            progress: snapshot.calorieProgress,
            color: WatchWidgetPalette.calories,
            icon: "flame.fill"
        )
    }
}

private struct NutrientCircularView: View {
    let value: String
    let label: String
    let progress: Double
    let color: Color
    let icon: String

    var body: some View {
        GeometryReader { geometry in
            let scale = min(geometry.size.width, geometry.size.height) / 51
            let lineWidth = 5.5 * scale
            let ring = Circle().inset(by: lineWidth / 2)
            ZStack {
                AccessoryWidgetBackground()
                ring.stroke(.secondary.opacity(0.28), lineWidth: lineWidth)
                ring
                    .trim(from: 0, to: progress)
                    .stroke(color, style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                VStack(spacing: 0) {
                    Image(systemName: icon)
                        .font(.system(size: 9, weight: .bold))
                    Text(value)
                        .font(.system(size: 13, weight: .bold, design: .rounded))
                        .minimumScaleFactor(0.55)
                        .lineLimit(1)
                    Text(label)
                        .font(.system(size: 7, weight: .semibold, design: .rounded))
                }
                .scaleEffect(min(1, scale))
                .widgetAccentable()
            }
        }
    }
}

private struct NutrientRectangularView: View {
    let title: String
    let value: String
    let subtitle: String
    let footer: String
    let progress: Double
    let color: Color
    let icon: String

    var body: some View {
        HStack(spacing: 8) {
            ZStack {
                Circle()
                    .stroke(.secondary.opacity(0.28), lineWidth: 3)
                Circle()
                    .trim(from: 0, to: progress)
                    .stroke(color, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                Image(systemName: icon)
                    .font(.system(size: 12, weight: .bold))
            }
            .frame(width: 36, height: 36)
            .widgetAccentable()

            // Four lines overflow shorter slots and larger text sizes, like the Macros
            // complication did (#802), so drop the footer first, then the title.
            ViewThatFits(in: .vertical) {
                lines(showsTitle: true, showsFooter: true)
                lines(showsTitle: true, showsFooter: false)
                lines(showsTitle: false, showsFooter: false)
            }
        }
        // VoiceOver reads every line, whichever ones fit on screen.
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(title))
        .accessibilityValue(Text(verbatim: "\(value), \(subtitle), \(footer)"))
    }

    private func lines(showsTitle: Bool, showsFooter: Bool) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            if showsTitle {
                Text(title)
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            Text(value)
                .font(.system(.headline, design: .rounded, weight: .bold))
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .widgetAccentable()
            Text(subtitle)
                .font(.caption2)
                .foregroundStyle(.secondary)
                .lineLimit(1)
            if showsFooter {
                Text(footer)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.7)
            }
        }
    }
}

private struct CornerValueView: View {
    let value: String
    let unit: String
    let progress: Double
    let color: Color

    var body: some View {
        ZStack {
            Circle()
                .trim(from: 0, to: progress)
                .stroke(color, style: StrokeStyle(lineWidth: 3, lineCap: .round))
                .rotationEffect(.degrees(-90))
                .widgetAccentable()
            VStack(spacing: 0) {
                Text(value)
                    .font(.system(size: 12, weight: .bold, design: .rounded))
                    .minimumScaleFactor(0.55)
                    .lineLimit(1)
                Text(unit)
                    .font(.system(size: 7, weight: .semibold, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        }
    }
}

private struct MacrosCircularView: View {
    let snapshot: WidgetSnapshot

    var body: some View {
        ZStack {
            AccessoryWidgetBackground()
            VStack(spacing: 2) {
                MacroMiniLine(label: "P", value: snapshot.protein, progress: snapshot.proteinProgress, color: snapshot.proteinColor)
                MacroMiniLine(label: "C", value: snapshot.carbs, progress: snapshot.carbsProgress, color: snapshot.carbsColor)
                MacroMiniLine(label: "F", value: snapshot.fat, progress: snapshot.fatProgress, color: snapshot.fatColor)
            }
            .padding(.horizontal, 7)
        }
    }
}

private struct MacrosRectangularView: View {
    let snapshot: WidgetSnapshot

    var body: some View {
        // A heading and three rows don't fit every rectangular slot: the Modular face on
        // a 46 mm Series 10 cut off the fat row (#802). Drop the heading first, then
        // shrink the rows, so all three macros always show in full.
        ViewThatFits(in: .vertical) {
            rows(showsHeading: true, compact: false)
            rows(showsHeading: false, compact: false)
            rows(showsHeading: false, compact: true)
        }
        // VoiceOver keeps the heading even when the rows alone are shown.
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text("Macros"))
        .accessibilityValue(Text(verbatim: [
            "P \(WatchWidgetFormat.macro(snapshot.protein))/\(snapshot.proteinGoal)",
            "C \(WatchWidgetFormat.macro(snapshot.carbs))/\(snapshot.carbsGoal)",
            "F \(WatchWidgetFormat.macro(snapshot.fat))/\(snapshot.fatGoal)",
        ].joined(separator: ", ")))
    }

    private func rows(showsHeading: Bool, compact: Bool) -> some View {
        VStack(alignment: .leading, spacing: compact ? 1 : 3) {
            if showsHeading {
                Text("Macros")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(.secondary)
            }
            MacroBar(label: "P", value: snapshot.protein, goal: snapshot.proteinGoal, progress: snapshot.proteinProgress, color: snapshot.proteinColor, compact: compact)
            MacroBar(label: "C", value: snapshot.carbs, goal: snapshot.carbsGoal, progress: snapshot.carbsProgress, color: snapshot.carbsColor, compact: compact)
            MacroBar(label: "F", value: snapshot.fat, goal: snapshot.fatGoal, progress: snapshot.fatProgress, color: snapshot.fatColor, compact: compact)
        }
    }
}

private struct MacroMiniLine: View {
    let label: String
    let value: Double
    let progress: Double
    let color: Color

    var body: some View {
        HStack(spacing: 2) {
            Text(label)
                .font(.system(size: 8, weight: .bold, design: .rounded))
                .frame(width: 8, alignment: .leading)
            SlantedProgressBar(progress: progress, colors: [color], height: 4, count: 6, gap: 1.5, glows: false, track: color.opacity(0.28))
                .widgetAccentable()
            Text(WatchWidgetFormat.macro(value))
                .font(.system(size: 8, weight: .semibold, design: .rounded))
                .minimumScaleFactor(0.6)
                .frame(width: 16, alignment: .trailing)
        }
    }
}

private struct MacroBar: View {
    let label: String
    let value: Double
    let goal: Int
    let progress: Double
    let color: Color
    /// A fixed small size for when Dynamic Type rows don't fit the slot at all.
    var compact = false

    var body: some View {
        HStack(spacing: 4) {
            Text(label)
                .font(compact ? .system(size: 11, weight: .bold) : .caption2.weight(.bold))
                .frame(width: 10, alignment: .leading)
            SlantedProgressBar(progress: progress, colors: [color], height: compact ? 4 : 5, count: 8, gap: 1.5, glows: false, track: color.opacity(0.24))
                .widgetAccentable()
            Text("\(WatchWidgetFormat.macro(value))/\(goal)")
                .font(compact ? .system(size: 11).monospacedDigit() : .caption2.monospacedDigit())
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.65)
                .frame(width: 48, alignment: .trailing)
        }
    }
}
