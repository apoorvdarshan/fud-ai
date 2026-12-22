import SwiftUI

/// The one-time offer to turn on "I work out outside Fud AI", for someone who doesn't log
/// workouts here.
struct OutsideWorkoutsIntro: View {
    let turnOn: () -> Void
    let notNow: () -> Void

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Label {
                        Text("Do you work out outside Fud AI?")
                    } icon: {
                        Image(systemName: "figure.strengthtraining.traditional")
                            .foregroundStyle(AppColors.calorie)
                    }
                    .font(.headline)
                    .accessibilityAddTraits(.isHeader)
                    // The same words as the setting's "i" button.
                    Text(SettingsHelp.trainsOutsideApp.message)
                }
            }
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Not now", action: notNow)
                        .accessibilityIdentifier("outsideWorkouts.intro.notNow")
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Turn On", action: turnOn)
                        .buttonStyle(.borderedProminent)
                        .accessibilityIdentifier("outsideWorkouts.intro.turnOn")
                }
            }
        }
        .presentationDetents([.medium, .large])
        // Only its own buttons count as having seen it.
        .interactiveDismissDisabled()
    }
}
