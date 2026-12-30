import SwiftUI

enum ProfileSettingsCategory: String, CaseIterable, Identifiable, Hashable {
    case personalInfo
    case goalsNutrition
    case trackingNotifications
    case aiAccess
    case aiProviders
    case speechToText
    case voiceAssistant
    case computerLink
    case chatGPTLink
    case appPreferences
    case workout
    case healthData
    case dataManagement
    case appUpdates
    case support
    case helpFeedback
    case community
    case legal

    static let preferenceCases: [Self] = [
        .personalInfo,
        .goalsNutrition,
        .trackingNotifications,
        .aiAccess,
        .aiProviders,
        .speechToText,
        .voiceAssistant,
        .computerLink,
        .chatGPTLink,
        .appPreferences,
        .workout,
        .healthData,
        .dataManagement
    ]

    static let appInfoCases: [Self] = [
        .appUpdates,
        .support,
        .helpFeedback,
        .community,
        .legal
    ]

    var id: Self { self }

    var title: LocalizedStringResource {
        switch self {
        case .personalInfo: "Personal Info"
        case .goalsNutrition: "Goals & Nutrition"
        case .trackingNotifications: "Tracking & Notifications"
        case .aiAccess: "AI Access"
        case .aiProviders: "AI Models"
        case .speechToText: "Speech-to-Text"
        case .voiceAssistant: "Voice Assistant"
        case .computerLink: LocalizedStringResource("Connect to Computer", table: "ComputerLink")
        case .chatGPTLink: LocalizedStringResource("Connect to ChatGPT", table: "ChatGPTLink")
        case .appPreferences: "App Settings"
        case .workout: "Workout"
        case .healthData: "Health & Data"
        case .dataManagement: "Data Management"
        case .appUpdates: "App & Updates"
        case .support: "Support Fud AI"
        case .helpFeedback: "Help & Feedback"
        case .community: "Community"
        case .legal: "Legal"
        }
    }

    var systemImage: String {
        switch self {
        case .personalInfo: "person.fill"
        case .goalsNutrition: "target"
        case .trackingNotifications: "bell.fill"
        case .aiAccess: "key.horizontal.fill"
        case .aiProviders: "sparkles"
        case .speechToText: "waveform"
        case .voiceAssistant: "person.wave.2.fill"
        case .computerLink: "laptopcomputer.and.iphone"
        case .chatGPTLink: "text.bubble.fill"
        case .appPreferences: "slider.horizontal.3"
        case .workout: "dumbbell.fill"
        case .healthData: "heart.fill"
        case .dataManagement: "externaldrive.fill"
        case .appUpdates: "arrow.triangle.2.circlepath"
        case .support: "heart.fill"
        case .helpFeedback: "exclamationmark.bubble.fill"
        case .community: "person.2.fill"
        case .legal: "lock.shield.fill"
        }
    }

    /// What the page is about, in the colours the rest of the app uses for it.
    var color: Color {
        switch self {
        case .personalInfo, .healthData: AppColors.body
        case .trackingNotifications: AppColors.food
        case .workout: AppColors.energyBurn
        case .goalsNutrition, .aiAccess, .aiProviders, .speechToText, .voiceAssistant, .computerLink, .chatGPTLink, .support: AppColors.calorie
        case .appPreferences, .dataManagement, .appUpdates, .helpFeedback, .community, .legal: .secondary
        }
    }

    var aboutCategory: AboutSettingsCategory? {
        switch self {
        case .appUpdates: .appUpdates
        case .support: .support
        case .helpFeedback: .helpFeedback
        case .community: .community
        case .legal: .legal
        default: nil
        }
    }
}

struct ProfileSettingsCategoryRow: View {
    let category: ProfileSettingsCategory

    var body: some View {
        NavigationLink(value: category) {
            HStack(spacing: 12) {
                AppIconTile(category.systemImage, color: category.color, size: 32)
                Text(category.title)
                    .fontWeight(.medium)
            }
        }
        .accessibilityIdentifier("settings.category.\(category.rawValue)")
    }
}
