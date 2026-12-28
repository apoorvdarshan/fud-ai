import SwiftUI

/// The colors chosen for single nutrients in Settings → App Settings → Nutrient Colors, stored as
/// `protein:blue,carbs:mint`. A nutrient that isn't in it has the theme color.
struct NutrientColors: Equatable {
    static let storageKey = "nutrientColors"
    static let table = "NutrientSettings"

    private var chosen: [HomeTopNutrient: AppThemeColor] = [:]

    /// Leaves out nutrients and colors this version doesn't know.
    init(storageValue: String = "") {
        for pair in storageValue.split(separator: ",") {
            let parts = pair.split(separator: ":", omittingEmptySubsequences: false)
            guard parts.count == 2,
                  let nutrient = HomeTopNutrient(rawValue: String(parts[0])),
                  let color = AppThemeColor(rawValue: String(parts[1]))
            else { continue }
            chosen[nutrient] = color
        }
    }

    /// In the order of the nutrients, so the same choices always read the same.
    var storageValue: String {
        HomeTopNutrient.allCases
            .compactMap { nutrient in chosen[nutrient].map { "\(nutrient.rawValue):\($0.rawValue)" } }
            .joined(separator: ",")
    }

    var count: Int { chosen.count }

    /// Nil is the theme color.
    subscript(nutrient: HomeTopNutrient) -> AppThemeColor? {
        get { chosen[nutrient] }
        set { chosen[nutrient] = newValue }
    }

    static var stored: NutrientColors {
        NutrientColors(storageValue: UserDefaults.standard.string(forKey: storageKey) ?? "")
    }
}

/// The setting, read once and again when it changes, so a row that is drawn doesn't read it.
@Observable
final class NutrientPalette {
    static let shared = NutrientPalette()
    var colors = NutrientColors.stored
}

extension AppColors {
    /// The color of one nutrient's bar, ring or icon. Nil is a nutrient without a color of its own.
    static func nutrient(_ nutrient: HomeTopNutrient?) -> Color {
        nutrient.flatMap { NutrientPalette.shared.colors[$0] }?.color ?? calorie
    }
}
