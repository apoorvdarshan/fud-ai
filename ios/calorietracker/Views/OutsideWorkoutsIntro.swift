import SwiftUI

/// The one-time offer to turn on "I work out outside Fud AI", for someone who doesn't log
/// workouts here.
struct OutsideWorkoutsIntro: View {
    let turnOn: () -> Void
    let notNow: () -> Void
    @State private var textHeight: CGFloat?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 12) {
                            AppIconTile("figure.strengthtraining.traditional", color: AppColors.energyBurn)
                            Text("Do you work out outside Fud AI?")
                                .font(.system(.headline, design: .rounded, weight: .bold))
                        }
                        .accessibilityElement(children: .combine)
                        .accessibilityAddTraits(.isHeader)
                        // The same words as the setting's "i" button.
                        Text(SettingsHelp.trainsOutsideApp.message)
                            .font(.system(.subheadline, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                    .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { textHeight = $0 }
                    .listRowInsets(EdgeInsets(top: 20, leading: 20, bottom: 20, trailing: 20))
                }
                .listRowBackground(AppColors.appCard)
            }
            .contentMargins(.top, 8, for: .scrollContent)
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Not now", action: notNow)
                        .accessibilityIdentifier("outsideWorkouts.intro.notNow")
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(action: turnOn) { Text("Turn On").foregroundStyle(AppColors.onCalorie) }
                        .buttonStyle(.borderedProminent)
                        .accessibilityIdentifier("outsideWorkouts.intro.turnOn")
                }
            }
        }
        // As tall as its text: 40 for the card's padding, the rest for the bar and the margins.
        // Large text makes the sheet grow up to the screen, then scroll.
        .presentationDetents([textHeight.map { .height($0 + 135) } ?? .medium])
        // Only its own buttons count as having seen it.
        .interactiveDismissDisabled()
    }
}
