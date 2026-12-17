import SwiftUI

enum ProfileSettingsCategory: String, CaseIterable, Identifiable, Hashable {
    case personalInfo
    case goalsNutrition
    case trackingNotifications
    case aiAccess
    case aiProviders
    case speechToText
    case voiceAssistant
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
        case .aiProviders: "AI Providers & Fallbacks"
        case .speechToText: "Speech-to-Text"
        case .voiceAssistant: "Voice Assistant"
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
        case .personalInfo: "person.crop.circle"
        case .goalsNutrition: "target"
        case .trackingNotifications: "bell"
        case .aiAccess: "key.horizontal"
        case .aiProviders: "sparkles"
        case .speechToText: "waveform"
        case .voiceAssistant: "waveform.circle"
        case .appPreferences: "slider.horizontal.3"
        case .workout: "dumbbell"
        case .healthData: "heart"
        case .dataManagement: "externaldrive"
        case .appUpdates: "arrow.triangle.2.circlepath.circle.fill"
        case .support: "heart.fill"
        case .helpFeedback: "exclamationmark.bubble.fill"
        case .community: "person.3.fill"
        case .legal: "lock.shield.fill"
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
            Label {
                Text(category.title)
                    .font(.system(.body, design: .rounded, weight: .medium))
            } icon: {
                Image(systemName: category.systemImage)
                    .foregroundStyle(AppColors.calorie)
                    .frame(width: 24)
            }
        }
        .accessibilityIdentifier("settings.category.\(category.rawValue)")
    }
}
