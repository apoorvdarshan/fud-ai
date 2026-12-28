import WidgetKit
import SwiftUI

/// The nutrients picked in Nutrition Details → Nutrients Widget, as a list.
struct NutrientsWidget: Widget {
    let kind: String = "NutrientsWidget"

    var body: some WidgetConfiguration {
        StaticConfiguration(kind: kind, provider: CalorieProvider()) { entry in
            NutrientsWidgetView(snapshot: entry.snapshot)
                .containerBackground(WidgetPalette.background, for: .widget)
        }
        .configurationDisplayName("Nutrients")
        .description("Up to 8 nutrients of your choice, as a list.")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

private struct NutrientsWidgetView: View {
    let snapshot: WidgetSnapshot
    @Environment(\.widgetFamily) private var family

    var body: some View {
        if family == .systemLarge {
            LargeNutrientsView(snapshot: snapshot)
        } else {
            MediumNutrientsView(snapshot: snapshot)
        }
    }
}

/// Two columns, read from left to right like the cards on Home.
struct MediumNutrientsView: View {
    let snapshot: WidgetSnapshot

    var body: some View {
        let nutrients = snapshot.displayedWidgetNutrients
        // Up to 4 have room for larger numbers.
        let isShort = nutrients.count <= 4
        VStack(spacing: 0) {
            ForEach(Array(stride(from: 0, to: nutrients.count, by: 2)), id: \.self) { start in
                HStack(alignment: .top, spacing: 16) {
                    ForEach(nutrients[start..<min(start + 2, nutrients.count)]) { nutrient in
                        NutrientLoadingBar(
                            nutrient: nutrient, colors: snapshot.colors(of: nutrient),
                            barHeight: isShort ? 7 : 4, valueSize: isShort ? 16 : 13, labelSize: isShort ? 13 : 11,
                            hidesMissingGoal: true
                        )
                        .accessibilityElement(children: .combine)
                    }
                    if start + 1 >= nutrients.count, nutrients.count > 1 {
                        Color.clear.frame(maxWidth: .infinity, maxHeight: 0)
                    }
                }
                .frame(maxHeight: .infinity)
            }
        }
    }
}

struct LargeNutrientsView: View {
    let snapshot: WidgetSnapshot

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("Nutrients")
                .font(.system(.caption, design: .rounded, weight: .semibold))
                .foregroundStyle(.secondary)

            ForEach(snapshot.displayedWidgetNutrients) { nutrient in
                NutrientLoadingBar(
                    nutrient: nutrient, colors: snapshot.colors(of: nutrient),
                    barHeight: 5, valueSize: 15, labelSize: 13, segments: 24, hidesMissingGoal: true
                )
                .accessibilityElement(children: .combine)
                .frame(maxHeight: .infinity)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}
