import SwiftUI

/// What the "i" buttons in Settings say. Shares its words with the Android app's settings_help.xml.
enum SettingsHelp: CaseIterable {
    case bodyFat, goalBodyFat, activityLevel, trainsOutsideApp, weeklyChange, goalWeight
    case adaptiveGoals, energyBurn, maintenanceTiming, dailyTargets, hideVoice
    case hideBarcodePhoto, haptics, autoBarcodes, defaultGrams, energyUnit
    case weekStart, waterTracking, fastingTracking, notifications, waterReminder
    case photoModels, textModels, requestTimeout, geminiTimeout, maxTokens
    case speechToText, speechBackup, trainingSplit, exportDiary, importDiary
    case arPortion, mealReminders, streak, dailySummary, logWeight
    case logBodyFat

    static let table = "SettingsHelp"

    var message: String {
        switch self {
        case .bodyFat:
            String(localized: "Your body fat percentage. When it’s set, Fud AI estimates your resting calories from your lean mass, not just your height, weight, age and sex.", table: Self.table)
        case .goalBodyFat:
            String(localized: "The body fat percentage you’re working toward. Progress and Coach use it. It doesn’t change your calories.", table: Self.table)
        case .activityLevel:
            String(localized: "How active you are in a normal week, workouts included. It sets the first estimate of what you burn. Once you’ve logged enough food and weight, your own logs take over.", table: Self.table)
        case .trainsOutsideApp:
            String(localized: "For gym, swimming, boxing or any training you don’t log in Fud AI. AI goals and Coach then know that you train, and Workouts shows only the exercise list. It doesn’t add calories, so pick an Activity Level that includes your training. Your saved workouts are kept.", table: Self.table)
        case .weeklyChange:
            String(localized: "How fast you want to lose or gain weight. A faster pace needs a bigger calorie deficit or surplus every day, so it’s harder to keep up. After changing it, tap Recalculate Goals.", table: Self.table)
        case .goalWeight:
            String(localized: "The weight you want to reach. Fud AI uses it to forecast when you’ll get there, and updates the date when you log food or weigh in.", table: Self.table)
        case .adaptiveGoals:
            String(localized: "About once a week, when you open the app, AI updates your maintenance, calories, macros and other nutrients from your recent food and weight logs. If AI isn’t available, formulas do it instead. Nutrient goals you set yourself are kept. Turning this off brings back your previous plan. This is not medical advice.", table: Self.table)
        case .energyBurn:
            String(localized: "Uses the calories your devices measured over the last 14 days, instead of a formula, to work out what you burn in a day. Once you’ve logged enough food and weight, your own logs are used instead. Needs Apple Health and at least 3 recent days of data. Turning it on or off recalculates your goals.", table: Self.table)
        case .maintenanceTiming:
            String(localized: "This number moves slowly, so one big meal or one weigh-in barely changes it. With Adaptive Goals on, it updates about once a week.", table: Self.table)
        case .dailyTargets:
            String(localized: "What to aim for each day. Tap a target to set your own number. It stays locked until you reset it, and the other targets adjust to fit. While Adaptive Goals is on, Fud AI sets them for you.", table: Self.table)
        case .hideVoice:
            String(localized: "Hides the voice assistant button on Home and Workouts. You can still open the assistant with the shortcuts listed in its own settings.", table: Self.table)
        case .hideBarcodePhoto:
            String(localized: "Foods you scan by barcode are saved without the product’s photo. The nutrition stays the same.", table: Self.table)
        case .haptics:
            String(localized: "Small vibrations when you tap or change something in Fud AI. Other apps aren’t affected.", table: Self.table)
        case .autoBarcodes:
            String(localized: "In Photo mode, the camera also looks for barcodes, so you can scan a product without switching to Barcode. The Photo / Barcode switch is hidden while this is on.", table: Self.table)
        case .defaultGrams:
            String(localized: "New foods open with grams selected, even if the AI found cups, slices or servings. You can still change the unit for each food.", table: Self.table)
        case .energyUnit:
            String(localized: "Shows energy in calories or kilojoules. Only the display changes; your logs and goals stay the same. 1 kcal is about 4.2 kJ.", table: Self.table)
        case .weekStart:
            String(localized: "The first day of the week in your diary and in weekly charts and summaries.", table: Self.table)
        case .waterTracking:
            String(localized: "Adds water to Home and the + menu, with a daily goal. Turning it off hides water but keeps what you’ve logged.", table: Self.table)
        case .fastingTracking:
            String(localized: "Adds a fasting timer to Home and the + menu. Food can’t be logged during a fast. Turning this off ends a running fast and keeps your past ones.", table: Self.table)
        case .notifications:
            String(localized: "The main switch for reminders. Turn it on, then choose the ones you want below.", table: Self.table)
        case .waterReminder:
            String(localized: "Reminds you to drink water once a day, or every few hours between the times you choose.", table: Self.table)
        case .photoModels:
            String(localized: "The AI model that reads your food photos and nutrition labels. When it fails or hits its limit, your backups are tried in order.", table: Self.table)
        case .textModels:
            String(localized: "The AI model for typed food, Coach, voice transcripts and Adaptive Goals. Use the same models as for photos, or choose others.", table: Self.table)
        case .requestTimeout:
            String(localized: "How long to wait for Ollama or your own server before giving up, from 30 to 600 seconds. Raise it if a slow server often fails.", table: Self.table)
        case .geminiTimeout:
            String(localized: "How long to wait for Gemini when you use your own key. Raise it if large photos often fail.", table: Self.table)
        case .maxTokens:
            String(localized: "The longest answer the AI can write. Raise it if answers get cut off. Longer answers can cost more with your own key.", table: Self.table)
        case .speechToText:
            String(localized: "Turns what you say into text, which your Text & Chat model then reads. If you’ve already saved a key for this provider, it’s used here too unless you add a separate one.", table: Self.table)
        case .speechBackup:
            String(localized: "Used when the main speech provider fails. Your phone’s built-in speech recognition recovers on its own, so it needs no backup.", table: Self.table)
        case .trainingSplit:
            String(localized: "How you divide your training, such as push, pull and legs. It sets the groups you pick exercises from. Past workouts stay the same.", table: Self.table)
        case .exportDiary:
            String(localized: "Saves your food diary as a file to keep or share. Choose JSON if you want to import it again later.", table: Self.table)
        case .importDiary:
            String(localized: "Reads a JSON file exported from Fud AI. You see what’s in it first, then choose to add it to your diary or replace the same dates.", table: Self.table)
        case .arPortion:
            String(localized: "In Photo mode, the camera uses AR to measure the size of your meal, which helps the AI judge the portion. You can also turn it on or off in the camera.", table: Self.table)
        case .mealReminders:
            String(localized: "Reminds you to log each meal at the time you set. These come every day, even if you’ve already logged the meal.", table: Self.table)
        case .streak:
            String(localized: "Reminds you at this time if you haven’t logged any food today, so you don’t lose your streak.", table: Self.table)
        case .dailySummary:
            String(localized: "Shows what you’ve eaten today and how much of your goal is left.", table: Self.table)
        case .logWeight:
            String(localized: "Reminds you to weigh in. It’s skipped on days you’ve already logged your weight.", table: Self.table)
        case .logBodyFat:
            String(localized: "Reminds you to log your body fat. It’s skipped on days you’ve already logged it.", table: Self.table)
        }
    }
}

/// The "i" beside a setting's name. Tapping it says what the setting does.
struct SettingsHelpButton: View {
    let title: String
    let help: SettingsHelp
    var tint: Color = .secondary

    @State private var isShown = false

    var body: some View {
        Button {
            isShown = true
        } label: {
            Image(systemName: "info.circle")
                .foregroundStyle(tint)
                // A bigger target than the glyph, without making the row taller.
                .contentShape(Rectangle().inset(by: -10))
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(Text("About \(title)", tableName: SettingsHelp.table))
        .alert(title, isPresented: $isShown) {
            Button("OK", role: .cancel) { }
        } message: {
            Text(help.message)
        }
    }
}

/// A setting's name with its "i", then the switch or menu that changes it.
///
/// The control sits beside the name rather than around it, so VoiceOver can reach the "i".
struct SettingsHelpRow<Control: View>: View {
    let title: String
    let systemImage: String?
    let color: Color
    let help: SettingsHelp
    let readsNameAloud: Bool
    let control: Control
    @Environment(\.dynamicTypeSize) private var typeSize

    /// Switches and menus take the title as their own label, so the visible name is skipped by VoiceOver.
    /// Pass `readsNameAloud` for a control that doesn't.
    init(
        _ title: String, systemImage: String? = nil, color: Color = AppColors.calorie, help: SettingsHelp,
        readsNameAloud: Bool = false,
        @ViewBuilder control: (String) -> Control
    ) {
        self.title = title
        self.systemImage = systemImage
        self.color = color
        self.help = help
        self.readsNameAloud = readsNameAloud
        self.control = control(title)
    }

    var body: some View {
        let isLarge = typeSize.isAccessibilitySize
        let layout = isLarge ? AnyLayout(VStackLayout(alignment: .leading)) : AnyLayout(HStackLayout())
        layout {
            // The "i" stays outside the label, which would otherwise merge the two for VoiceOver.
            HStack(spacing: 8) {
                name
                    .accessibilityHidden(!readsNameAloud)
                SettingsHelpButton(title: title, help: help)
            }
            if !isLarge { Spacer() }
            control
                .labelsHidden()
                .frame(maxWidth: isLarge ? .infinity : nil, alignment: .trailing)
        }
    }

    @ViewBuilder private var name: some View {
        if let systemImage {
            SettingsLabel(Text(title), systemImage: systemImage, color: color)
        } else {
            Text(title)
        }
    }
}

/// A section header with an "i".
struct SettingsHelpHeader: View {
    let title: String
    let help: SettingsHelp

    var body: some View {
        HStack(spacing: 8) {
            Text(title)
            SettingsHelpButton(title: title, help: help)
                .font(.body)
        }
    }
}
