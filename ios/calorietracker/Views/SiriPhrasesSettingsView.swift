import SwiftUI

// MARK: - Siri Phrases
struct SiriPhrasesSettingsView: View {
    private let groups: [SiriPhraseGroup] = [
        // Localized like the phrase Siri listens for (AppShortcuts.xcstrings).
        SiriPhraseGroup(
            title: String(localized: "Voice Assistant"),
            icon: "waveform.circle.fill",
            phrases: [
                String(localized: "Talk to Fud AI"),
                String(localized: "Start a voice chat in Fud AI"),
            ]
        ),
        SiriPhraseGroup(
            title: "Log Food",
            icon: "fork.knife",
            phrases: [
                "Log food in Fud AI",
                "Add food in Fud AI",
                "Track food in Fud AI",
            ]
        ),
        SiriPhraseGroup(
            title: "Today's Calories",
            icon: "chart.bar.fill",
            phrases: [
                "Calories today in Fud AI",
                "How many calories in Fud AI",
                "Today's nutrition in Fud AI",
            ]
        ),
        SiriPhraseGroup(
            title: "Log Weight",
            icon: "scalemass.fill",
            phrases: [
                "Log my weight in Fud AI",
                "Record weight in Fud AI",
            ]
        ),
        SiriPhraseGroup(
            title: DiaryShortcutPhrases.logWaterTitle,
            icon: DiaryShortcutPhrases.logWaterIcon,
            phrases: DiaryShortcutPhrases.logWater
        ),
    ]

    var body: some View {
        List {
            Section {
                Label {
                    Text("Say these phrases to Siri to use Fud AI hands-free.")
                        .foregroundStyle(.secondary)
                } icon: {
                    Image(systemName: "waveform.circle.fill")
                        .foregroundStyle(AppColors.calorie)
                }
            }
            .listRowBackground(AppColors.appCard)

            ForEach(groups) { group in
                Section(group.title) {
                    ForEach(group.phrases, id: \.self) { phrase in
                        Text("Hey Siri, \(phrase)")
                            .foregroundStyle(.primary)
                    }
                }
                .listRowBackground(AppColors.appCard)
            }
        }
        .scrollContentBackground(.hidden)
        .background(AppColors.appBackground)
        .navigationTitle("Siri Phrases")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct SiriPhraseGroup: Identifiable {
    let title: String
    let icon: String
    let phrases: [String]

    var id: String { title }
}
