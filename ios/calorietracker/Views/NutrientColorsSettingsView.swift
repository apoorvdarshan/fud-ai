import SwiftUI

/// Opens the colors below Theme Color, and says how many nutrients have their own.
struct NutrientColorsRow: View {
    @AppStorage(NutrientColors.storageKey) private var raw = ""

    var body: some View {
        let changed = NutrientColors(storageValue: raw).count
        NavigationLink {
            NutrientColorsSettingsView()
        } label: {
            VStack(alignment: .leading, spacing: 2) {
                SettingsLabel(Text("Nutrient Colors", tableName: NutrientColors.table), systemImage: "swatchpalette.fill")
                Group {
                    if changed == 0 {
                        Text("Same as Theme Color", tableName: NutrientColors.table)
                    } else {
                        Text("\(changed) changed", tableName: NutrientColors.table)
                    }
                }
                .settingsDetail()
            }
        }
        .accessibilityIdentifier("settings.nutrientColors")
    }
}

/// A color for each nutrient, from the ones Theme Color has.
struct NutrientColorsSettingsView: View {
    @AppStorage(NutrientColors.storageKey) private var raw = ""

    private static let options: [AppThemeColor?] = [nil] + AppThemeColor.allCases

    var body: some View {
        let colors = NutrientColors(storageValue: raw)
        List {
            Section {
                rows([.protein, .carbs, .fat], colors)
            } header: {
                Text("Macros")
            } footer: {
                Text("Used on Home, in Nutrition Details and in the widgets. Calories keep the Theme Color.", tableName: NutrientColors.table)
            }
            .listRowBackground(AppColors.appCard)

            ForEach(NutrientGroup.allCases) { group in
                Section {
                    rows(HomeTopNutrient.detailed.filter { $0.foodNutrient?.group == group }, colors)
                } header: {
                    Text(group.title)
                }
                .listRowBackground(AppColors.appCard)
            }
        }
        .settingsList()
        .navigationTitle(Text("Nutrient Colors", tableName: NutrientColors.table))
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    raw = ""
                } label: {
                    Text("Reset All", tableName: NutrientColors.table)
                }
                .tint(AppColors.calorie)
                .disabled(colors.count == 0)
                .accessibilityIdentifier("nutrientColors.reset")
            }
        }
    }

    private func rows(_ nutrients: [HomeTopNutrient], _ colors: NutrientColors) -> some View {
        ForEach(nutrients) { nutrient in
            SettingsMenuRow(
                title: nutrient.foodNutrient?.displayName ?? nutrient.displayName, systemImage: nutrient.iconName,
                color: (colors[nutrient] ?? .current).color,
                selection: Binding(get: { colors[nutrient] }, set: { select($0, for: nutrient) }),
                options: Self.options,
                label: { $0?.displayName ?? String(localized: "Same as Theme Color", table: NutrientColors.table) },
                // The dot alone says it, next to a long name.
                shortLabel: { $0?.displayName ?? "" },
                image: { ($0 ?? .current).menuSwatchImage },
                identifier: "nutrientColors.\(nutrient.rawValue)"
            )
        }
    }

    private func select(_ color: AppThemeColor?, for nutrient: HomeTopNutrient) {
        var colors = NutrientColors(storageValue: raw)
        colors[nutrient] = color
        raw = colors.storageValue
    }
}
