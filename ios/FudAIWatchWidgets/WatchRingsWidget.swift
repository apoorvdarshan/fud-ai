import AppIntents
import SwiftUI
import WidgetKit

struct WatchRingsIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "Fud AI Rings"

    @Parameter(title: "Show Fasting", default: true)
    var showFasting: Bool
}

private struct RingsEntry: TimelineEntry {
    let date: Date
    let progress: NutritionRingProgress

    init(date: Date, snapshot: WidgetSnapshot, showFasting: Bool) {
        self.date = date
        progress = NutritionRingProgress(snapshot: snapshot, at: date, showFasting: showFasting)
    }
}

private struct RingsProvider: AppIntentTimelineProvider {
    // The watch face picker offers presets for configurable complications.
    func recommendations() -> [AppIntentRecommendation<WatchRingsIntent>] {
        let twoRings = WatchRingsIntent()
        twoRings.showFasting = false
        return [
            .init(intent: WatchRingsIntent(), description: "Calories, Water & Fasting"),
            .init(intent: twoRings, description: "Calories & Water"),
        ]
    }

    func placeholder(in context: Context) -> RingsEntry {
        RingsEntry(date: .now, snapshot: .placeholder, showFasting: true)
    }

    func snapshot(for configuration: WatchRingsIntent, in context: Context) async -> RingsEntry {
        let snapshot = context.isPreview ? WidgetSnapshot.placeholder : WidgetSnapshot.read() ?? .empty
        return RingsEntry(date: .now, snapshot: snapshot, showFasting: configuration.showFasting)
    }

    func timeline(for configuration: WatchRingsIntent, in context: Context) async -> Timeline<RingsEntry> {
        let now = Date()
        let snapshot = WidgetSnapshot.read() ?? .empty
        let dayStart = snapshot.dayStartMinutes ?? 0
        let refresh = min(DiaryDay.widgetRefresh(after: now, startMinutes: dayStart),
                          DiaryDay.nextStart(after: now, startMinutes: dayStart))
        var dates = [now]
        if configuration.showFasting, let window = snapshot.fastingWindow, window.end > now {
            // Advance locally between phone updates, including the exact goal time.
            var next = now.addingTimeInterval(5 * 60)
            while next < min(refresh, window.end) {
                dates.append(next)
                next = next.addingTimeInterval(5 * 60)
            }
            if window.end <= refresh { dates.append(window.end) }
        }
        let entries = dates.map { RingsEntry(date: $0, snapshot: snapshot, showFasting: configuration.showFasting) }
        return Timeline(entries: entries, policy: .after(refresh))
    }
}

struct WatchRingsWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "WatchRingsWidget", intent: WatchRingsIntent.self, provider: RingsProvider()) { entry in
            NutritionRingsView(progress: entry.progress)
                .containerBackground(.clear, for: .widget)
        }
        .configurationDisplayName("Fud AI Rings")
        .description("See calories and water, plus an optional inner ring during a fast.")
        .supportedFamilies([.accessoryCircular])
    }
}

private struct NutritionRingsView: View {
    let progress: NutritionRingProgress

    var body: some View {
        GeometryReader { geometry in
            let diameter = min(geometry.size.width, geometry.size.height)
            let width = diameter * (progress.fasting == nil ? 0.15 : 0.12)
            let spacing = width + diameter * 0.03
            ZStack {
                ring("Calories", color: .red, progress: progress.calories, width: width)
                ring("Water", color: .cyan, progress: progress.water, width: width)
                    .padding(spacing)
                if let fasting = progress.fasting {
                    ring("Fasting", color: .indigo, progress: fasting, width: width)
                        .padding(2 * spacing)
                }
            }
            .widgetAccentable()
            .accessibilityElement(children: .combine)
        }
    }

    private func ring(_ label: LocalizedStringKey, color: Color, progress: Double?, width: CGFloat) -> some View {
        let circle = Circle().inset(by: width / 2)
        return ZStack {
            circle.stroke(color.opacity(0.30), lineWidth: width)
            if let progress, progress > 0 {
                circle.trim(from: 0, to: progress)
                    .stroke(color, style: StrokeStyle(lineWidth: width, lineCap: .round))
                    .rotationEffect(.degrees(-90))
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(Text(label))
        .accessibilityValue(progress.map { Text($0, format: .percent.precision(.fractionLength(0))) } ?? Text("Off"))
    }
}
