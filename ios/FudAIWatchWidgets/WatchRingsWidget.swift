import AppIntents
import SwiftUI
import WidgetKit

extension NutritionRingPreset: AppEnum {
    static let typeDisplayRepresentation = TypeDisplayRepresentation(name: "Preset")

    static var caseDisplayRepresentations: [Self: DisplayRepresentation] {
        [
            .daily: DisplayRepresentation(title: "Daily", subtitle: "Calories & Water"),
            .nutrition: DisplayRepresentation(title: "Nutrition", subtitle: "Calories, Water & Protein"),
            .fasting: DisplayRepresentation(title: "Fasting", subtitle: "Calories, Water & Fasting"),
        ]
    }
}

struct WatchRingsIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "Fud AI Rings"

    @Parameter(title: "Preset", default: .daily)
    var preset: NutritionRingPreset
}

extension NutritionRingProgress: TimelineEntry {}

private struct RingsProvider: AppIntentTimelineProvider {
    // The watch face picker offers presets for configurable complications.
    func recommendations() -> [AppIntentRecommendation<WatchRingsIntent>] {
        NutritionRingPreset.allCases.compactMap { preset in
            guard let display = NutritionRingPreset.caseDisplayRepresentations[preset] else { return nil }
            let intent = WatchRingsIntent()
            intent.preset = preset
            return AppIntentRecommendation(intent: intent, description: display.title)
        }
    }

    func placeholder(in context: Context) -> NutritionRingProgress {
        NutritionRingProgress(snapshot: .placeholder, at: .now, preset: .daily)
    }

    func snapshot(for configuration: WatchRingsIntent, in context: Context) async -> NutritionRingProgress {
        let snapshot = context.isPreview ? WidgetSnapshot.placeholder : WidgetSnapshot.read() ?? .empty
        return NutritionRingProgress(snapshot: snapshot, at: .now, preset: configuration.preset)
    }

    func timeline(for configuration: WatchRingsIntent, in context: Context) async -> Timeline<NutritionRingProgress> {
        let snapshot = WidgetSnapshot.read() ?? .empty
        let timeline = NutritionRingTimeline(snapshot: snapshot, from: .now, preset: configuration.preset)
        return Timeline(entries: timeline.entries, policy: .after(timeline.refresh))
    }
}

struct WatchRingsWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "WatchRingsWidget", intent: WatchRingsIntent.self, provider: RingsProvider()) { entry in
            NutritionRingsView(progress: entry)
                .containerBackground(.clear, for: .widget)
        }
        .configurationDisplayName("Fud AI Rings")
        .description("Track calories and water, with an optional ring for protein or fasting.")
        .supportedFamilies([.accessoryCircular])
    }
}

private struct NutritionRingsView: View {
    let progress: NutritionRingProgress

    var body: some View {
        GeometryReader { geometry in
            // At 51 points across, use a 5.5-point stroke and a 2-point gap.
            let scale = min(geometry.size.width, geometry.size.height) / 51
            let width = 5.5 * scale
            let spacing = width + 2 * scale
            ZStack {
                ring("Calories", color: .red, progress: progress.calories, width: width)
                ring("Water", color: .cyan, progress: progress.water, width: width)
                    .padding(spacing)
                switch progress.inner {
                case .protein(let protein, let hex):
                    ring("Protein", color: hex.map(Color.init(macroHex:)) ?? .green, progress: protein, width: width)
                        .padding(2 * spacing)
                case .fasting(let fasting):
                    ring("Fasting", color: .indigo, progress: fasting, width: width)
                        .padding(2 * spacing)
                case nil:
                    EmptyView()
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
