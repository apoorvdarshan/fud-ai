import SwiftUI
import UIKit

// MARK: - Workouts theme bridge
// The Workouts exercise library is ported from Delts (github.com/apoorvdarshan/delts).
// Delts styles its views through a small set of `delts*` palette tokens and view
// modifiers; this file re-implements that exact surface on top of Fud AI's theme
// (AppColors + the user-selectable AppThemeColor accent), so the ported views render
// with Fud AI's default look while keeping their code byte-for-byte close to Delts.

extension Color {
    /// Screen background — Fud AI's warm cream in light, near-black in dark.
    static var workoutBackground: Color { AppColors.appBackground }

    /// Behind an exercise picture. The figures wear black, so dark mode needs a lighter grey.
    static var workoutVisual: Color {
        Color(uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark ? UIColor(white: 0.36, alpha: 1) : UIColor(AppColors.appBackground)
        })
    }

    /// Dividers.
    static var workoutHairline: Color { Color.primary.opacity(0.12) }

    /// Primary accent — the user's Fud AI theme color (default Fud Pink).
    static var workoutAccent: Color { AppColors.calorie }

    /// Strong text.
    static var workoutCharcoal: Color { Color.primary }

    /// Muted/supporting text.
    static var workoutMutedText: Color { Color.secondary }

    /// Text/icons rendered on top of the accent color.
    static var workoutOnAccent: Color { AppColors.onCalorie }
}

struct WorkoutBackground: View {
    var body: some View {
        Color.workoutBackground
            .ignoresSafeArea()
    }
}

extension View {
    func workoutScreen() -> some View {
        background(WorkoutBackground())
            .scrollContentBackground(.hidden)
    }

    func workoutPressable() -> some View {
        buttonStyle(WorkoutPressableButtonStyle())
    }
}

struct WorkoutPressableButtonStyle: ButtonStyle {
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        let isPressed = configuration.isPressed && isEnabled

        configuration.label
            .scaleEffect(isPressed ? 0.975 : 1)
            .opacity(isEnabled ? (isPressed ? 0.90 : 1) : 0.55)
            .animation(.easeOut(duration: 0.14), value: isPressed)
    }
}
