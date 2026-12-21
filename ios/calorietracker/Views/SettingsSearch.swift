import SwiftUI

/// Only public labels and built-in choices are indexed. Never read the user's
/// keys, server URLs, instructions, health records or conversations for search.
enum SettingsTarget: Hashable {
    case top, targets, notifications, water, fasting, logging, units
    case text, keys, downloads, advanced, instructions, fallback
    case provider, voice, behavior, minutes, launch, mascot, transfer, deletion, storage, scale, allergens
    case products, quickActions, addMenu, tabBar, nutrients, measurements, meals
}

private struct SettingsMatch: Identifiable {
    let category: ProfileSettingsCategory
    let target: SettingsTarget
    let label: String
    var id: String { "\(category.rawValue).\(target)" }
}

private struct SettingsIndex {
    private struct Entry {
        let category: ProfileSettingsCategory
        let target: SettingsTarget
        let titles: [String]
        let terms: String
    }
    private var entries: [Entry] = []

    init() {
        add(.personalInfo, ["Gender", "Birthday", "Height", "Weight", "Body Fat", "Goal Body Fat"], "profile age units kg lb")
        add(.personalInfo, ["Allergen sensitivities"], "allergies intolerances", .allergens)
        add(.personalInfo, ["Body Measurements"], "waist hips chest neck tape", .measurements)
        add(.goalsNutrition, ["Weight Goal", "Goal Weight", "Weekly Change", "Activity Level", "Adaptive Goals", "Energy Burn"], "target lose gain maintain")
        add(.goalsNutrition, ["Daily Targets", "Optional Calorie Range", "Calories", "Estimated Maintenance", "Protein", "Carbs", "Fat", "Recalculate Goals", "Calculation Methods"], "macros BMR TDEE kcal lock", .targets)
        add(.goalsNutrition, ["Other Nutrients", "Amino acids"], "fibre salt vitamins minerals", .nutrients,
            choices: OptionalNutrient.allCases.map(\.displayName))
        add(.trackingNotifications, ["Fud AI Wrapped"], "year review", table: WrappedText.table)
        add(.trackingNotifications, ["Meal Times"], "breakfast lunch dinner snacks", .meals)
        add(.trackingNotifications, ["Water Tracking", "Daily Water Goal", "Water Unit", "Quick Add Amounts"], "hydration ml oz", .water)
        add(.trackingNotifications, ["Fasting Tracking", "Default Fasting Goal"], "intermittent fast", .fasting)
        add(.trackingNotifications, ["Notifications", "Meal Reminders", "Breakfast", "Lunch", "Dinner", "Water Reminder", "Smart Notifications", "Daily Summary", "Streak Reminder", "Log Weight", "Log Body Fat", "Goal Reached", "App Updates"], "alerts fasting repeat schedule reminder", .notifications)
        add(.aiAccess, ["AI Mode", "Hosted Plan", "Subscribe or Upgrade", "Buy Credits", "Restore Purchases"], "BYOK subscription plus pro billing free scans usage")
        add(.aiProviders, ["Photos & Images", "Primary", "Backup", "Model", "Server URL", "Test Connection"],
            "vision fallback custom " + AIProvider.visionProviders.flatMap { [$0.displayName] + $0.models }.joined(separator: " "))
        add(.aiProviders, ["Text & Chat", "Primary", "Backup", "Model", "Server URL", "Test Connection"],
            "coach fallback custom " + AIProvider.textProviders.flatMap { [$0.displayName] + $0.textModels }.joined(separator: " "), .text)
        add(.aiProviders, ["API Keys"], "credentials BYOK", .keys)
        add(.aiProviders, ["On-Device Models"], "Gemma offline downloads local", .downloads)
        add(.aiProviders, ["Advanced Settings", "Request Timeout", "Gemini request timeout", "OpenRouter Reasoning Effort", "Max Response Tokens"], "", .advanced)
        add(.aiProviders, ["Custom AI Instructions"], "prompt context", .instructions)
        add(.speechToText, ["Provider", "Primary", "Language", "Model", "API Key"],
            "STT microphone dictation transcription transcript recognition " + SpeechProvider.allCases.flatMap { [$0.displayName] + $0.recordedModelChoices }.joined(separator: " "),
            choices: SpeechLanguage.allCases.map(\.displayName))
        add(.speechToText, ["Backup"], "STT fallback retry", .fallback, choices: [String(localized: "Enable STT Fallback")])
        add(.speechToText, ["On-Device Models"], "download offline local whisper parakeet qwen3 asr", .downloads)
        add(.voiceAssistant, ["Provider", "Automatic"], "live Qwen workspace ID API key " + LiveProvider.allCases.map(\.displayName).joined(separator: " "), .provider)
        add(.voiceAssistant, ["Model", "Speaking Voice", "Preview Voice", "Response Language"], LiveProvider.allCases.flatMap { $0.models + $0.voices }.joined(separator: " "), .voice,
            choices: VoiceAssistantLanguage.choices.map { VoiceAssistantLanguage.displayName(for: $0) })
        add(.voiceAssistant, ["Auto-capture Photos", "Confirm Before Saving", "Save Conversations to Coach"], "camera", .behavior)
        add(.voiceAssistant, ["Interrupt when I speak"], "barge noise", .behavior, table: "GeminiVoice")
        add(.voiceAssistant, ["Plan Minutes Left", "Credits"], "plus pro", .minutes)
        add(.voiceAssistant, ["Open It Faster", "Siri", "Control Center", "Action Button"], "shortcuts", .launch)
        add(.voiceAssistant, ["Mascot"], "character", table: "VoiceMascot")
        add(.voiceAssistant, ["Color", "Personality"], "mascot", .mascot, table: "VoiceMascot",
            choices: [String(localized: "Name"), String(localized: "Customize")])
        add(.appPreferences, ["Appearance", "Theme Color", "Hide in-app voice shortcut", "Hide barcode product photos"], "light dark mode")
        add(.appPreferences, ["Haptics"], "vibration", table: "Haptics")
        add(.appPreferences, ["AR portion mode", "Auto-detect barcodes"], "camera", table: "FudCamera")
        add(.appPreferences, ["Default to Grams", "Save to Photos"], "gallery serving", .logging)
        add(.appPreferences, ["Week Starts On", "Energy Unit", "Share Links"], "monday sunday kcal calories kilojoules", .units)
        add(.appPreferences, ["Health age", "Diet quality"], "progress", .units, table: "HealthInsights")
        add(.appPreferences, ["Quick Actions", "App Icon Shortcuts"], "back tap", .quickActions,
            choices: QuickAction.allCases.map(\.title))
        add(.appPreferences, ["+ Menu", "Home Shortcuts"], "add menu", .addMenu, choices: FoodLogMethod.addMenuCases.map(\.title))
        add(.appPreferences, ["Product Information", "USDA Reference Values", "Use USDA Values for AI Estimates", "USDA FoodData Central",
                              "Show Product Information", "Barcode", "Source", "Package", "Nutri-Score", "NOVA Group", "Eco-Score",
                              "Allergens", "May Contain", "Labels", "Categories", "Ingredient Label"], "API key food facts", .products)
        add(.appPreferences, ["Tab Bar"], "tabs navigation order", .tabBar)
        add(.workout, ["Walk & Run", "Training Split", "RPE Scale", "Rest Timer"], "running walking exercise sets strength")
        add(.healthData, ["Apple Health", "Write Water to Apple Health"], "healthkit sync permissions watch workouts")
        add(.healthData, ["Bluetooth Scale", "Find My Scale", "Supported Scales"], "weight pairing", .scale, table: "BluetoothScale")
        add(.dataManagement, ["iCloud Backup", "Back up now", "Restore now", "Delete cloud backup"], "sync")
        add(.dataManagement, ["Export Food Diary", "Import Food Diary"], "json transfer", .transfer)
        add(.dataManagement, ["Delete Food by Date", "Clear Food Log", "Delete All Data"], "reset erase", .deletion)
        add(.dataManagement, ["Storage", "Compress Photos", "Clear Cache"], "space", .storage)
        add(.appUpdates, ["Check for Updates", "App Version", "Open Source (MIT)"], "release notes what's new")
        add(.support, ["Leave a Tip", "Rate the App", "Share the App", "Star on GitHub", "Vote on Product Hunt"], "donate review")
        add(.helpFeedback, ["Report an Issue on GitHub", "Report an Issue on Discord", "Request a Feature on GitHub", "Request a Feature on Discord", "Contact Us"], "bug email support")
        add(.community, ["Join Discord", "Follow on X", "Follow on LinkedIn", "Follow on Instagram"], "social twitter")
        add(.legal, ["Privacy Policy", "Terms of Service", "Udyam Registered", "ACE Certified"], "licenses notices DUNS")
    }

    private mutating func add(_ category: ProfileSettingsCategory, _ labels: [String], _ aliases: String,
                              _ target: SettingsTarget = .top, table: String? = nil, choices: [String] = []) {
        let titles = labels.map { Bundle.main.localizedString(forKey: $0, value: nil, table: table) } + choices
        let terms = ([String(localized: category.title), aliases] + titles + labels).joined(separator: " ")
        entries.append(Entry(category: category, target: target, titles: titles, terms: Self.fold(terms)))
    }

    private static func fold(_ value: String) -> String {
        value.folding(options: [.caseInsensitive, .diacriticInsensitive, .widthInsensitive], locale: .current)
            .replacingOccurrences(of: "-", with: " ")
    }

    func matches(_ query: String) -> [SettingsMatch] {
        let words = Self.fold(query).split(whereSeparator: \.isWhitespace)
        guard !words.isEmpty else { return [] }
        var results: [SettingsMatch] = []
        for category in ProfileSettingsCategory.allCases {
            let title = Self.fold(String(localized: category.title))
            let terms = words.filter { !title.contains($0) }
            if terms.isEmpty {
                results.append(SettingsMatch(category: category, target: .top, label: ""))
                continue
            }
            var seen = Set<SettingsTarget>()
            for entry in entries where entry.category == category && terms.allSatisfy(entry.terms.contains) {
                guard seen.insert(entry.target).inserted else { continue }
                let group = entry.titles[0]
                let matched = entry.titles.first { name in terms.allSatisfy(Self.fold(name).contains) } ?? group
                let isRoute = category == .aiProviders && (entry.target == .top || entry.target == .text)
                let label = isRoute && matched != group ? "\(group) · \(matched)" : matched
                results.append(SettingsMatch(category: category, target: entry.target, label: label))
            }
        }
        return results
    }
}

struct SettingsHub: View {
    let hasUpdate: Bool
    let open: (ProfileSettingsCategory, SettingsTarget) -> Void
    @State private var query = ""
    @FocusState private var focused: Bool
    private static let index = SettingsIndex()

    var body: some View {
        List {
            HStack(spacing: 10) {
                Image(systemName: "magnifyingglass").foregroundStyle(.secondary)
                TextField("Search", text: $query)
                    .textFieldStyle(.plain)
                    .focused($focused)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.search)
                    .accessibilityIdentifier("settings.search")
                if !query.isEmpty {
                    Button { query = "" } label: {
                        Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary)
                            .frame(width: 36, height: 44)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Clear search")
                }
            }
            .frame(minHeight: 46)
            .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 0, trailing: 8))
            .listRowBackground(AppColors.appCard)
            if query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                categories(ProfileSettingsCategory.preferenceCases)
                categories(ProfileSettingsCategory.appInfoCases)
                AboutFooterSection()
            } else {
                let matches = Self.index.matches(query)
                if matches.isEmpty {
                    ContentUnavailableView.search(text: query)
                        .listRowBackground(Color.clear)
                } else {
                    Section {
                        ForEach(matches) { match in
                            Button {
                                focused = false
                                open(match.category, match.target)
                            } label: {
                                HStack {
                                    Label {
                                        VStack(alignment: .leading, spacing: 3) {
                                            if !match.label.isEmpty { Text(verbatim: match.label) }
                                            Text(match.category.title)
                                                .font(match.label.isEmpty ? .body : .subheadline)
                                                .foregroundStyle(match.label.isEmpty ? .primary : .secondary)
                                        }
                                    } icon: {
                                        Image(systemName: match.category.systemImage).foregroundStyle(AppColors.calorie)
                                    }
                                    Spacer()
                                    Image(systemName: "chevron.right").font(.caption.bold()).foregroundStyle(.tertiary)
                                }
                                .contentShape(.rect)
                            }
                            .tint(.primary)
                            .accessibilityIdentifier("settings.result.\(match.id)")
                        }
                    }.listRowBackground(AppColors.appCard)
                }
            }
            Color.clear.frame(height: 72).listRowBackground(Color.clear).listRowSeparator(.hidden)
        }
        .scrollDismissesKeyboard(.interactively)
        .scrollContentBackground(.hidden)
        .background(AppColors.appBackground)
        .toolbar(.hidden, for: .navigationBar)
    }

    private func categories(_ categories: [ProfileSettingsCategory]) -> some View {
        Section {
            ForEach(categories) { category in
                if category == .appUpdates && hasUpdate {
                    ProfileSettingsCategoryRow(category: category)
                        .badge(Text(verbatim: "●").foregroundColor(AppColors.calorie))
                        .accessibilityValue(Text("Update Available"))
                } else {
                    ProfileSettingsCategoryRow(category: category)
                }
            }
        }.listRowBackground(AppColors.appCard)
    }
}
