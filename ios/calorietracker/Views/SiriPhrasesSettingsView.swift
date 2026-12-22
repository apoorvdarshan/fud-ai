import SwiftUI

// MARK: - Siri Phrases
struct SiriPhrasesSettingsView: View {
    private let groups: [SiriPhraseGroup] = [
        SiriPhraseGroup(
            title: String(localized: "Voice Assistant"),
            icon: "waveform.circle.fill",
            phrases: SiriPhraseGroup.localized([
                "Talk to Fud AI",
                "Start a voice chat in Fud AI",
            ])
        ),
        SiriPhraseGroup(
            title: String(localized: "Log Food"),
            icon: "fork.knife",
            phrases: SiriPhraseGroup.localized([
                "Log food in Fud AI",
                "Add food in Fud AI",
                "Track food in Fud AI",
            ])
        ),
        SiriPhraseGroup(
            title: String(localized: "Today's Calories"),
            icon: "chart.bar.fill",
            phrases: SiriPhraseGroup.localized([
                "Calories today in Fud AI",
                "How many calories in Fud AI",
                "Today's nutrition in Fud AI",
            ])
        ),
        SiriPhraseGroup(
            title: String(localized: "Log Weight"),
            icon: "scalemass.fill",
            phrases: SiriPhraseGroup.localized([
                "Log my weight in Fud AI",
                "Record weight in Fud AI",
            ])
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

    /// The phrases Siri listens for in the app's language. Xcode compiles each phrase set in
    /// AppShortcuts.xcstrings to one entry per phrase, keyed by the set's first phrase.
    static func localized(_ phrases: [String]) -> [String] {
        let set = (phrases.first ?? "").replacingOccurrences(of: "Fud AI", with: "${applicationName}")
        return phrases.enumerated().map { index, phrase in
            Bundle.main.localizedString(forKey: "#!SET#!_\(set)[\(index)]", value: phrase, table: "AppShortcuts")
                .replacingOccurrences(of: "${applicationName}", with: "Fud AI")
        }
    }
}
