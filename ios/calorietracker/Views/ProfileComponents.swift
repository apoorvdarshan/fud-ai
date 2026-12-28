import SwiftUI

// MARK: - Settings Rows

// Every settings page is a List with `settingsList()`: rows at least 52 high, with a small icon in
// the colour of its meaning, the name, and the value or switch at the right edge.

enum SettingsRowLayout {
    static let iconWidth: CGFloat = 26
    static let iconSpacing: CGFloat = 12
}

/// A setting's icon in one fixed column, then its name, so names and dividers line up.
struct SettingsLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        SettingsLabelBody(configuration: configuration)
    }
}

private struct SettingsLabelBody: View {
    let configuration: LabelStyleConfiguration
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1

    var body: some View {
        HStack(spacing: SettingsRowLayout.iconSpacing) {
            configuration.icon
                .frame(width: SettingsRowLayout.iconWidth * min(scale, 1.4))
                .accessibilityHidden(true)
            configuration.title
        }
    }
}

/// Puts a grey line under a setting's name, starting where the name starts.
private struct SettingsDetailModifier: ViewModifier {
    @ScaledMetric(relativeTo: .body) private var scale: CGFloat = 1

    func body(content: Content) -> some View {
        content
            .font(.footnote)
            .foregroundStyle(.secondary)
            .fixedSize(horizontal: false, vertical: true)
            .padding(.leading, SettingsRowLayout.iconWidth * min(scale, 1.4) + SettingsRowLayout.iconSpacing)
    }
}

extension View {
    /// The look of every settings `List` or `Form`. Its sections still set `listRowBackground`.
    func settingsList() -> some View {
        labelStyle(SettingsLabelStyle())
            .fontDesign(.rounded)
            .headerProminence(.increased)
            .environment(\.defaultMinListRowHeight, 52)
            .listSectionSpacing(AppLayout.cardSpacing)
            .contentMargins(.top, 12, for: .scrollContent)
            .scrollContentBackground(.hidden)
            // As a view it also fills the space behind the keyboard, which is white otherwise.
            .background(AppColors.appBackground.ignoresSafeArea())
    }

    /// The grey line that says what the setting above it means.
    func settingsDetail() -> some View {
        modifier(SettingsDetailModifier())
    }
}

/// A setting's name with its icon in the colour of its meaning.
struct SettingsLabel: View {
    let title: Text
    let systemImage: String
    var color: Color = AppColors.calorie

    init(_ title: LocalizedStringKey, systemImage: String, color: Color = AppColors.calorie) {
        self.init(Text(title), systemImage: systemImage, color: color)
    }

    init(_ title: Text, systemImage: String, color: Color = AppColors.calorie) {
        self.title = title
        self.systemImage = systemImage
        self.color = color
    }

    var body: some View {
        Label {
            title
        } icon: {
            Image(systemName: systemImage)
                .foregroundStyle(color)
        }
        // Set here too: a list gives the label of a switch, menu or picker its own style.
        .labelStyle(SettingsLabelStyle())
    }
}

/// The arrow of a row that opens a sheet, like the one a NavigationLink draws itself. It points down on
/// a row that has opened more rows under it.
struct SettingsChevron: View {
    var isOpen = false

    var body: some View {
        Image(systemName: isOpen ? "chevron.down" : "chevron.forward")
            .font(.footnote.weight(.semibold))
            .foregroundStyle(.tertiary)
            .accessibilityHidden(true)
    }
}

/// A setting's name with its value at the right edge, or under the name when the text is large.
struct SettingsValueRow: View {
    let title: String
    var systemImage: String?
    var color: Color = AppColors.calorie
    var value: String?
    var showsChevron = false
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        HStack(spacing: 8) {
            if let systemImage {
                Label {
                    text
                } icon: {
                    Image(systemName: systemImage)
                        .foregroundStyle(color)
                }
            } else {
                text
            }
            if showsChevron {
                if value == nil || typeSize.isAccessibilitySize { Spacer(minLength: 0) }
                SettingsChevron()
            }
        }
        .contentShape(.rect)
    }

    private var text: some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2))
            : AnyLayout(HStackLayout(spacing: 12))
        return layout {
            Text(title)
            if let value {
                if !typeSize.isAccessibilitySize { Spacer(minLength: 0) }
                Text(value)
                    .foregroundStyle(.secondary)
                    .lineLimit(typeSize.isAccessibilitySize ? nil : 1)
                    .minimumScaleFactor(0.65)
            }
        }
    }
}

/// A setting picked from a menu that opens from the whole row, or from everything right of the "i". A long
/// value gets smaller, where a menu `Picker` would wrap it or drop it under the name.
struct SettingsMenuRow<Option: Hashable>: View {
    let title: String
    let systemImage: String
    var color: Color = AppColors.calorie
    @Binding var selection: Option
    let options: [Option]
    let label: (Option) -> String
    /// What the row shows when the menu's own label is too long for it.
    var shortLabel: ((Option) -> String)? = nil
    /// A picture in front of the option, in the menu and on the row.
    var image: ((Option) -> UIImage)? = nil
    var help: SettingsHelp? = nil
    var identifier: String? = nil
    @Environment(\.dynamicTypeSize) private var typeSize

    private var isLarge: Bool { typeSize.isAccessibilitySize }

    var body: some View {
        let layout = isLarge ? AnyLayout(VStackLayout(alignment: .leading)) : AnyLayout(HStackLayout(spacing: 8))
        Group {
            if let help {
                layout {
                    HStack(spacing: 8) {
                        name.accessibilityHidden(true)
                        SettingsHelpButton(title: title, help: help)
                    }
                    .layoutPriority(1)
                    menu { value }
                }
            } else {
                menu {
                    layout {
                        name.layoutPriority(1)
                        value
                    }
                }
            }
        }
        // As tall as a row with a switch, so a grey line under either starts at the same place.
        .frame(minHeight: isLarge ? nil : 26)
    }

    private var name: some View {
        SettingsLabel(Text(title), systemImage: systemImage, color: color)
            .foregroundStyle(Color.primary)
            .multilineTextAlignment(.leading)
    }

    private var value: some View {
        HStack(spacing: 5) {
            HStack(spacing: 0) {
                if let image { Image(uiImage: image(selection)) }
                Text((shortLabel ?? label)(selection))
                    .multilineTextAlignment(.trailing)
                    .lineLimit(isLarge ? nil : 1)
                    .minimumScaleFactor(isLarge ? 1 : 0.7)
            }
            Image(systemName: "chevron.up.chevron.down")
                .font(.footnote)
        }
        // Not `.secondary`, which would be a pale version of the menu's tint.
        .foregroundStyle(Color.secondary)
        .frame(maxWidth: .infinity, alignment: .trailing)
    }

    private func menu(@ViewBuilder content: () -> some View) -> some View {
        Menu {
            Picker(title, selection: $selection) {
                ForEach(options, id: \.self) { option in
                    Group {
                        if let image {
                            Label { Text(label(option)) } icon: { Image(uiImage: image(option)) }
                        } else {
                            Text(label(option))
                        }
                    }
                    .tag(option)
                }
            }
            .pickerStyle(.inline)
            .labelsHidden()
        } label: {
            content()
                .frame(minHeight: 48)
                .contentShape(.rect)
        }
        // Easy to hit without making the row taller than the others.
        .padding(.vertical, isLarge ? 0 : -11)
        .accessibilityLabel(title)
        .accessibilityValue(label(selection))
        .accessibilityIdentifier(identifier ?? "")
    }
}

/// A row that shows a value and opens its editor.
struct ProfileInfoRow: View {
    let icon: String
    let label: String
    let value: String
    var color: Color = AppColors.calorie
    var help: SettingsHelp? = nil
    var action: (() -> Void)? = nil
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        if let help {
            // The "i" sits between two halves of the row, since a button can't hold another one.
            let isLarge = typeSize.isAccessibilitySize
            let layout = isLarge
                ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4)) : AnyLayout(HStackLayout(spacing: 8))
            layout {
                HStack(spacing: 8) {
                    Button {
                        action?()
                    } label: {
                        SettingsValueRow(title: LocalizedDisplayText.text(label), systemImage: icon, color: color)
                    }
                    .accessibilityHidden(true)
                    SettingsHelpButton(title: LocalizedDisplayText.text(label), help: help)
                }
                .layoutPriority(1)
                Button {
                    action?()
                } label: {
                    HStack(spacing: 8) {
                        Spacer(minLength: 0)
                        Text(value)
                            .foregroundStyle(.secondary)
                            .lineLimit(isLarge ? nil : 1)
                            .minimumScaleFactor(isLarge ? 1 : 0.75)
                        if action != nil { SettingsChevron() }
                    }
                    .contentShape(.rect)
                }
                .accessibilityLabel(LocalizedDisplayText.text(label))
                .accessibilityValue(value)
            }
            .buttonStyle(.plain)
            .disabled(action == nil)
        } else {
            Button {
                action?()
            } label: {
                SettingsValueRow(
                    title: LocalizedDisplayText.text(label), systemImage: icon, color: color,
                    value: value, showsChevron: action != nil
                )
            }
            .buttonStyle(.plain)
            .disabled(action == nil)
        }
    }
}

// MARK: - Picker Sheets

/// A small sheet that sets one value: Cancel and the title in the bar, the wheel on a card, Save,
/// and quieter actions under it.
struct WheelSheet<Header: View, Wheel: View, Extra: View>: View {
    let title: String
    var canSave = true
    let onSave: () -> Void
    /// Stands above the card, such as the unit switch.
    @ViewBuilder var header: Header
    @ViewBuilder var wheel: Wheel
    @ViewBuilder var extra: Extra
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            VStack(spacing: AppLayout.cardSpacing) {
                header
                wheel
                    .frame(maxWidth: .infinity)
                    .appCard(padding: 0)
                Button("Save") {
                    onSave()
                    dismiss()
                }
                .buttonStyle(AppPrimaryButtonStyle())
                .disabled(!canSave)
                extra
                    .font(.system(.subheadline, design: .rounded, weight: .medium))
                Spacer(minLength: 0)
            }
            .padding(.horizontal, AppLayout.sideMargin)
            .padding(.top, 8)
            .background(AppColors.appBackground)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
    }
}

extension WheelSheet where Header == EmptyView, Extra == EmptyView {
    init(title: String, onSave: @escaping () -> Void, @ViewBuilder wheel: () -> Wheel) {
        self.init(title: title, onSave: onSave, header: {}, wheel: wheel, extra: {})
    }
}

extension WheelSheet where Header == EmptyView {
    init(
        title: String, onSave: @escaping () -> Void,
        @ViewBuilder wheel: () -> Wheel, @ViewBuilder extra: () -> Extra
    ) {
        self.init(title: title, onSave: onSave, header: {}, wheel: wheel, extra: extra)
    }
}

extension WheelSheet where Extra == EmptyView {
    init(
        title: String, onSave: @escaping () -> Void,
        @ViewBuilder header: () -> Header, @ViewBuilder wheel: () -> Wheel
    ) {
        self.init(title: title, onSave: onSave, header: header, wheel: wheel, extra: {})
    }
}

/// One wheel of whole numbers.
struct WheelColumn: View {
    let title: Text
    @Binding var selection: Int
    let values: [Int]
    var width: CGFloat = 100
    var label: (Int) -> Text = { Text("\($0)") }

    var body: some View {
        Picker(selection: $selection) {
            ForEach(values, id: \.self) { value in
                label(value).tag(value)
                    .font(.system(.title2, design: .rounded, weight: .semibold))
            }
        } label: {
            title
        }
        .pickerStyle(.wheel)
        .frame(width: width)
        .clipped()
    }
}

/// The unit beside a wheel.
struct WheelUnit: View {
    let text: Text

    init(_ text: Text) { self.text = text }

    var body: some View {
        text
            .font(.system(.title3, design: .rounded))
            .foregroundStyle(.secondary)
            .padding(.leading, 4)
    }
}

// MARK: - Height Picker Sheet

struct HeightPickerSheet: View {
    @AppStorage("heightUnit") private var heightUnitRaw = "ftin"
    let currentHeightCm: Double
    let onSave: (Double) -> Void

    @State private var feet: Int
    @State private var inches: Int
    @State private var cm: Int

    init(currentHeightCm: Double, onSave: @escaping (Double) -> Void) {
        self.currentHeightCm = currentHeightCm
        self.onSave = onSave
        // Round to the nearest inch — truncating shows 5'6" for a 170 cm / 5'7" pick.
        let totalInches = Int((currentHeightCm / 2.54).rounded())
        _cm = State(initialValue: Int(currentHeightCm.rounded()))
        _feet = State(initialValue: totalInches / 12)
        _inches = State(initialValue: totalInches % 12)
    }

    private var useMetric: Bool { heightUnitRaw == "cm" }

    var body: some View {
        WheelSheet(title: String(localized: "Height")) {
            onSave(useMetric ? Double(cm) : Double(feet) * 30.48 + Double(inches) * 2.54)
        } header: {
            Picker("Unit", selection: $heightUnitRaw) {
                Text("cm").tag("cm")
                Text("ft / in").tag("ftin")
            }
            .pickerStyle(.segmented)
            .onChange(of: heightUnitRaw) { _, newValue in
                // Convert the currently selected value so toggling mid-edit keeps it,
                // clamped into the destination wheel's rows (100...250 cm / 3'0"...8'11")
                // so the selection never lands on a tag the wheel doesn't offer.
                if newValue == "cm" {
                    cm = min(250, max(100, Int((Double(feet) * 30.48 + Double(inches) * 2.54).rounded())))
                } else {
                    let totalInches = min(107, max(36, Int((Double(cm) / 2.54).rounded())))
                    feet = totalInches / 12
                    inches = totalInches % 12
                }
            }
        } wheel: {
            HStack(spacing: 0) {
                if useMetric {
                    WheelColumn(title: Text("cm"), selection: $cm, values: Array(100...250))
                    WheelUnit(Text("cm"))
                } else {
                    WheelColumn(title: Text("Feet"), selection: $feet, values: Array(3...8), width: 80)
                    WheelUnit(Text("ft"))
                    WheelColumn(title: Text("Inches"), selection: $inches, values: Array(0...11), width: 80)
                    WheelUnit(Text("in"))
                }
            }
        }
        .presentationDetents([.medium])
    }
}

// MARK: - Weight Picker Sheet

struct WeightPickerSheet: View {
    @AppStorage("weightUnit") private var weightUnitRaw = "lbs"
    let title: String
    let currentWeightKg: Double
    let onSave: (Double) -> Void

    @State private var wholeNumber: Int
    @State private var decimal: Int

    init(title: String = LocalizedDisplayText.text("Weight"), currentWeightKg: Double, onSave: @escaping (Double) -> Void) {
        self.title = title
        self.currentWeightKg = currentWeightKg
        self.onSave = onSave
        // Respect the stored preference at the time the sheet is created.
        let metric = UserDefaults.standard.string(forKey: "weightUnit") == "kg"
        let displayValue = metric ? currentWeightKg : currentWeightKg * 2.20462
        let whole = Int(displayValue)
        let dec = min(9, max(0, Int((displayValue - Double(whole)) * 10 + 0.5)))
        _wholeNumber = State(initialValue: whole)
        _decimal = State(initialValue: dec)
    }

    private var useMetric: Bool { weightUnitRaw == "kg" }

    var body: some View {
        WheelSheet(title: title) {
            let value = Double(wholeNumber) + Double(decimal) / 10.0
            onSave(useMetric ? value : value / 2.20462)
        } header: {
            Picker("Unit", selection: $weightUnitRaw) {
                Text("kg").tag("kg")
                Text("lbs").tag("lbs")
            }
            .pickerStyle(.segmented)
            .onChange(of: weightUnitRaw) { _, newValue in
                // Convert the currently selected value so toggling mid-edit keeps it,
                // clamped into the destination wheel's rows (30...300 kg / 50...500 lbs)
                // so the selection never lands on a tag the wheel doesn't offer.
                let value = Double(wholeNumber) + Double(decimal) / 10.0
                let converted = newValue == "kg" ? value / 2.20462 : value * 2.20462
                let bounds = newValue == "kg" ? 30.0...300.0 : 50.0...500.0
                let clamped = min(bounds.upperBound, max(bounds.lowerBound, converted))
                let whole = Int(clamped)
                wholeNumber = whole
                decimal = min(9, max(0, Int((clamped - Double(whole)) * 10 + 0.5)))
            }
        } wheel: {
            HStack(spacing: 0) {
                WheelColumn(title: Text("Whole"), selection: $wholeNumber, values: Array(useMetric ? 30...300 : 50...500))
                Text(".")
                    .font(.system(size: 36, weight: .bold, design: .rounded))
                    .offset(y: -1)
                WheelColumn(title: Text("Decimal"), selection: $decimal, values: Array(0...9), width: 70)
                WheelUnit(Text(verbatim: useMetric ? "kg" : "lbs"))
            }
        }
        .presentationDetents([.medium])
    }
}

// MARK: - Body Fat Picker Sheets

private struct BodyFatWheelRow: View {
    @Binding var percentage: Int

    var body: some View {
        HStack(spacing: 0) {
            WheelColumn(
                title: Text("Percentage"), selection: $percentage, values: Array(BodyFatWheel.values),
                label: { Text(verbatim: BodyFatWheel.label(for: $0)) }
            )
            WheelUnit(Text("%"))
        }
    }
}

struct BodyFatPickerSheet: View {
    @Environment(\.dismiss) private var dismiss
    let onSave: (Double?) -> Void

    @State private var percentage: Int

    init(currentPercentage: Double?, onSave: @escaping (Double?) -> Void) {
        self.onSave = onSave
        _percentage = State(initialValue: BodyFatWheel.selection(for: currentPercentage ?? 0.2))
    }

    var body: some View {
        WheelSheet(title: String(localized: "Body Fat %")) {
            onSave(BodyFatWheel.fraction(for: percentage))
        } wheel: {
            BodyFatWheelRow(percentage: $percentage)
        } extra: {
            Button("Remove Body Fat %") {
                onSave(nil)
                dismiss()
            }
            .foregroundStyle(.red)
        }
        .presentationDetents([.medium])
    }
}

/// Same wheel + Save UX as BodyFatPickerSheet but the title and the destructive
/// button text are framed as a "goal" — which is a separate, optional, display-
/// only number that lives alongside `bodyFatPercentage` on UserProfile.
struct GoalBodyFatPickerSheet: View {
    @Environment(\.dismiss) private var dismiss
    let currentBodyFat: Double?
    let onSave: (Double?) -> Void

    @State private var percentage: Int

    init(currentGoal: Double?, currentBodyFat: Double?, onSave: @escaping (Double?) -> Void) {
        self.currentBodyFat = currentBodyFat
        self.onSave = onSave
        // Seed from the existing goal, falling back to the user's current
        // body-fat value so the wheel lands somewhere sensible on first open.
        let seed = currentGoal ?? currentBodyFat ?? 0.15
        _percentage = State(initialValue: BodyFatWheel.selection(for: seed))
    }

    var body: some View {
        WheelSheet(title: String(localized: "Body Fat Goal")) {
            onSave(BodyFatWheel.fraction(for: percentage))
        } header: {
            if let bf = currentBodyFat {
                Text("Currently \(Int(bf * 100))%")
                    .font(.system(.subheadline, design: .rounded))
                    .foregroundStyle(.secondary)
            }
        } wheel: {
            BodyFatWheelRow(percentage: $percentage)
        } extra: {
            Button("Remove Goal") {
                onSave(nil)
                dismiss()
            }
            .foregroundStyle(.red)
        }
        .presentationDetents([.medium])
    }
}

// MARK: - Day Start

/// The time the food and water diary moves to the next day (#860).
struct DayStartRow: View {
    @AppStorage(DiaryDay.startKey) private var minutes = 0

    var body: some View {
        SettingsMenuRow(
            title: String(localized: "Day Starts At", comment: "Settings: the time of day the food diary's new day starts. Midnight unless changed."),
            systemImage: "moon.stars", color: AppColors.food, selection: $minutes,
            options: DiaryDay.choices, label: Self.label, identifier: "settings.dayStart"
        )
    }

    /// The time as the phone shows it, 12 or 24 hours, and a word for midnight.
    static func label(_ minutes: Int) -> String {
        guard minutes > 0, let time = Calendar.current.date(
            // A day no clock change falls on.
            from: DateComponents(year: 2026, month: 1, day: 15, hour: minutes / 60, minute: minutes % 60)
        ) else { return String(localized: "Midnight", comment: "Settings: the usual start of the diary's day, 12 AM.") }
        return time.formatted(date: .omitted, time: .shortened)
    }
}

// MARK: - Meal Time Settings

struct MealTimeSettingsView: View {
    @AppStorage(MealScheduleSettings.breakfastStartKey)
    private var breakfastStartMinutes = MealSchedule.defaults.breakfastStartMinutes
    @AppStorage(MealScheduleSettings.lunchStartKey)
    private var lunchStartMinutes = MealSchedule.defaults.lunchStartMinutes
    @AppStorage(MealScheduleSettings.dinnerStartKey)
    private var dinnerStartMinutes = MealSchedule.defaults.dinnerStartMinutes
    @AppStorage(MealScheduleSettings.snackStartKey)
    private var snackStartMinutes = MealSchedule.defaults.snackStartMinutes

    var body: some View {
        List {
            Section {
                mealTimePicker(
                    title: String(localized: "Breakfast starts"),
                    icon: "sunrise.fill",
                    minutes: $breakfastStartMinutes,
                    allowedMinutes: validRange(0, lunchStartMinutes - 15)
                )
                mealTimePicker(
                    title: String(localized: "Lunch starts"),
                    icon: "sun.max.fill",
                    minutes: $lunchStartMinutes,
                    allowedMinutes: validRange(breakfastStartMinutes + 15, dinnerStartMinutes - 15)
                )
                mealTimePicker(
                    title: String(localized: "Dinner starts"),
                    icon: "moon.fill",
                    minutes: $dinnerStartMinutes,
                    allowedMinutes: validRange(lunchStartMinutes + 15, snackStartMinutes - 15)
                )
                mealTimePicker(
                    title: String(localized: "Late snack starts"),
                    icon: "cup.and.saucer.fill",
                    minutes: $snackStartMinutes,
                    allowedMinutes: validRange(dinnerStartMinutes + 15, 1439)
                )
            } header: {
                Text("Automatic Meal Selection")
            } footer: {
                Text("Each meal continues until the next one starts. Late Snack continues overnight until Breakfast starts. You can still change the meal manually before logging.")
            }
            .listRowBackground(AppColors.appCard)

            Section {
                Button {
                    let defaults = MealSchedule.defaults
                    breakfastStartMinutes = defaults.breakfastStartMinutes
                    lunchStartMinutes = defaults.lunchStartMinutes
                    dinnerStartMinutes = defaults.dinnerStartMinutes
                    snackStartMinutes = defaults.snackStartMinutes
                } label: {
                    SettingsLabel("Restore Default Times", systemImage: "arrow.counterclockwise")
                }
                .foregroundStyle(AppColors.calorie)
            }
            .listRowBackground(AppColors.appCard)
        }
        .settingsList()
        .navigationTitle("Meal Times")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear(perform: repairInvalidScheduleIfNeeded)
    }

    @ViewBuilder
    private func mealTimePicker(
        title: String,
        icon: String,
        minutes: Binding<Int>,
        allowedMinutes: ClosedRange<Int>
    ) -> some View {
        DatePicker(
            selection: dateBinding(minutes),
            in: dateRange(allowedMinutes),
            displayedComponents: .hourAndMinute
        ) {
            SettingsLabel(Text(title), systemImage: icon, color: AppColors.food)
        }
        .tint(AppColors.calorie)
    }

    private func dateBinding(_ minutes: Binding<Int>) -> Binding<Date> {
        Binding(
            get: { date(for: minutes.wrappedValue) },
            set: { newDate in
                let components = Calendar.current.dateComponents([.hour, .minute], from: newDate)
                minutes.wrappedValue = (components.hour ?? 0) * 60 + (components.minute ?? 0)
            }
        )
    }

    private func dateRange(_ minutes: ClosedRange<Int>) -> ClosedRange<Date> {
        date(for: minutes.lowerBound)...date(for: minutes.upperBound)
    }

    private func date(for minutes: Int) -> Date {
        Calendar.current.date(
            byAdding: .minute,
            value: Swift.min(Swift.max(minutes, 0), 1439),
            to: Calendar.current.startOfDay(for: .now)
        ) ?? .now
    }

    private func validRange(_ proposedLowerBound: Int, _ proposedUpperBound: Int) -> ClosedRange<Int> {
        let lowerBound = Swift.min(Swift.max(proposedLowerBound, 0), 1439)
        let upperBound = Swift.max(lowerBound, Swift.min(Swift.max(proposedUpperBound, 0), 1439))
        return lowerBound...upperBound
    }

    private func repairInvalidScheduleIfNeeded() {
        let stored = MealSchedule(
            breakfastStartMinutes: breakfastStartMinutes,
            lunchStartMinutes: lunchStartMinutes,
            dinnerStartMinutes: dinnerStartMinutes,
            snackStartMinutes: snackStartMinutes
        )
        guard !stored.isValid else { return }
        let defaults = MealSchedule.defaults
        breakfastStartMinutes = defaults.breakfastStartMinutes
        lunchStartMinutes = defaults.lunchStartMinutes
        dinnerStartMinutes = defaults.dinnerStartMinutes
        snackStartMinutes = defaults.snackStartMinutes
    }
}

// MARK: - Nutrition Picker Sheet

struct NutritionPickerSheet: View {
    @Environment(\.dismiss) private var dismiss
    let label: String
    let unit: String
    let currentValue: Int
    let range: ClosedRange<Int>
    let step: Int
    /// 10 when every number here is ten times the amount, so that it can have tenths.
    let scale: Int
    let allowsCustomValue: Bool
    let guidanceUpperLimit: Int?
    let customValueDetail: ((Int) -> String?)?
    let onSave: (Int) -> Void
    /// Optional callback to revert this macro to auto-balanced (custom value cleared).
    /// When provided, a button labeled `resetLabel` appears in the sheet.
    var onResetToAuto: (() -> Void)? = nil
    /// Label for the reset button (defaults to the macro "Reset to Auto-balance" wording).
    var resetLabel: String = String(localized: "Reset to Auto-balance")
    /// Optional live wheel-selection reporter, for hosts that need the current
    /// value before Save (e.g. to convert it when a unit switcher flips).
    var onValueChange: ((Int) -> Void)? = nil
    /// Stands above the wheel, such as a unit switch.
    var header: AnyView?

    @State private var selectedValue: Int
    @State private var isEnteringCustomValue: Bool
    @State private var customValueText: String
    @State private var customFocusRequest = 0

    init(
        label: String,
        unit: String,
        currentValue: Int,
        range: ClosedRange<Int>,
        step: Int,
        scale: Int = 1,
        allowsCustomValue: Bool = false,
        guidanceUpperLimit: Int? = nil,
        customValueDetail: ((Int) -> String?)? = nil,
        onSave: @escaping (Int) -> Void,
        onResetToAuto: (() -> Void)? = nil,
        resetLabel: String = String(localized: "Reset to Auto-balance"),
        onValueChange: ((Int) -> Void)? = nil,
        header: AnyView? = nil
    ) {
        self.label = label
        self.unit = unit
        self.currentValue = currentValue
        self.range = range
        self.step = step
        self.scale = scale
        self.allowsCustomValue = allowsCustomValue
        self.guidanceUpperLimit = guidanceUpperLimit
        self.customValueDetail = customValueDetail
        self.onSave = onSave
        self.onResetToAuto = onResetToAuto
        self.resetLabel = resetLabel
        self.onValueChange = onValueChange
        self.header = header
        // Snap to nearest step and clamp into range so the wheel opens at the current value.
        let snapped = (currentValue / step) * step
        let clamped = min(max(snapped, range.lowerBound), range.upperBound)
        _selectedValue = State(initialValue: clamped)
        let isPresetValue = range.contains(currentValue)
            && (currentValue - range.lowerBound).isMultiple(of: step)
        _isEnteringCustomValue = State(initialValue: allowsCustomValue && !isPresetValue)
        _customValueText = State(initialValue: Self.text(currentValue, scale: scale))
    }

    private var customValue: Int? { Self.value(of: customValueText, scale: scale) }

    /// "17", or "1.7" when the numbers are ten times the amount.
    static func text(_ value: Int, scale: Int, locale: Locale = .current) -> String {
        guard scale > 1 else { return String(value) }
        return NutrientAmount.editText(Double(value) / Double(scale), locale: locale)
    }

    /// What was typed, in the numbers of this sheet; nil when it is no allowed goal.
    static func value(of text: String, scale: Int, locale: Locale = .current) -> Int? {
        guard let amount = ServingUnitEditor.parseDecimal(text, locale: locale) else { return nil }
        let value = (amount * Double(scale)).rounded()
        guard (0...Double(OptionalNutrientGoals.maximumCustomGoal)).contains(value) else { return nil }
        return Int(value)
    }

    /// Keeps the digits, and for an amount with tenths the first separator and one digit after it.
    static func tidied(_ text: String, scale: Int, locale: Locale = .current) -> String {
        guard scale > 1 else { return String(text.filter(\.isNumber).prefix(7)) }
        var result = "", decimals: Int?
        for character in text {
            if character.isNumber {
                guard decimals.map({ $0 < 1 }) ?? (result.count < 5) else { continue }
                result.append(character)
                decimals = decimals.map { $0 + 1 }
            } else if decimals == nil, character == "." || String(character) == locale.decimalSeparator {
                result.append(character)
                decimals = 0
            }
        }
        return result
    }

    private var valueToSave: Int? {
        isEnteringCustomValue ? customValue : selectedValue
    }

    var body: some View {
        WheelSheet(title: LocalizedDisplayText.text(label), canSave: valueToSave != nil) {
            if let valueToSave { onSave(valueToSave) }
        } header: {
            header
        } wheel: {
            if isEnteringCustomValue {
                customValueField
            } else {
                HStack(spacing: 0) {
                    WheelColumn(
                        title: Text(LocalizedDisplayText.text(label)), selection: $selectedValue,
                        values: Array(stride(from: range.lowerBound, through: range.upperBound, by: step)), width: 120,
                        label: { value in
                            // Every row has its tenth: 1.0, 1.1, 1.2.
                            scale == 1 ? Text("\(value)") : Text(
                                Double(value) / Double(scale), format: .number.precision(.fractionLength(1))
                            )
                        }
                    )
                    .onChange(of: selectedValue) { _, newValue in
                        onValueChange?(newValue)
                    }
                    WheelUnit(Text(verbatim: unit))
                }
            }
        } extra: {
            if allowsCustomValue {
                Button(isEnteringCustomValue ? "Use preset wheel" : "Custom amount") {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        isEnteringCustomValue.toggle()
                        if isEnteringCustomValue {
                            customValueText = Self.text(selectedValue, scale: scale)
                            customFocusRequest += 1
                        }
                    }
                }
                .foregroundStyle(AppColors.calorie)
                .frame(minHeight: 32)
            }
            if let resetAction = onResetToAuto {
                Button(resetLabel) {
                    resetAction()
                    dismiss()
                }
                .foregroundStyle(.secondary)
                .frame(minHeight: 32)
            }
        }
        .presentationDetents([.medium, .large])
    }

    private var customValueField: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                EndEditingDecimalTextField(
                    text: Binding(
                        get: { customValueText },
                        set: { newValue in
                            customValueText = Self.tidied(newValue, scale: scale)
                        }
                    ),
                    focusRequest: customFocusRequest,
                    onEditingChanged: { _ in },
                    keyboardType: scale == 1 ? .numberPad : .decimalPad,
                    placeholder: "0",
                    accessibilityLabel: String(localized: "Custom \(LocalizedDisplayText.text(label)) goal", comment: "Field for typing your own daily goal. The value is a nutrient, such as Fiber.")
                )
                .frame(height: 28)

                Text(unit)
                    .font(.system(.title3, design: .rounded))
                    .foregroundStyle(.secondary)
            }
            .appField()

            Group {
                if let customValue, let detail = customValueDetail?(customValue) {
                    Text(detail)
                }

                if let customValue, let upperLimit = guidanceUpperLimit, customValue > upperLimit {
                    Label {
                        Text("Above the general adult upper intake level. Use only if recommended by a healthcare professional.")
                    } icon: {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .foregroundStyle(AppColors.warning)
                    }
                } else if customValue == nil, scale == 1 {
                    Text("Enter a whole number from 0 to 999,999.")
                }
            }
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(.secondary)
        }
        .padding(AppLayout.cardPadding)
    }
}

// MARK: - Notification Settings Sections

/// The notification sections of Settings → Tracking & Notifications, shown below
/// the tracking rows inside ProfileView's list (#432).
struct NotificationSettingsSections: View {
    @Environment(NotificationManager.self) private var notificationManager
    @Environment(FastingStore.self) private var fastingStore
    @AppStorage("notificationsEnabled") private var notificationsEnabled = false

    @AppStorage("breakfastReminderEnabled") private var breakfastEnabled = true
    @AppStorage("breakfastReminderHour") private var breakfastHour = 8
    @AppStorage("breakfastReminderMinute") private var breakfastMinute = 0

    @AppStorage("lunchReminderEnabled") private var lunchEnabled = true
    @AppStorage("lunchReminderHour") private var lunchHour = 12
    @AppStorage("lunchReminderMinute") private var lunchMinute = 0

    @AppStorage("dinnerReminderEnabled") private var dinnerEnabled = true
    @AppStorage("dinnerReminderHour") private var dinnerHour = 19
    @AppStorage("dinnerReminderMinute") private var dinnerMinute = 0

    @AppStorage("streakReminderEnabled") private var streakEnabled = true
    @AppStorage("streakReminderHour") private var streakHour = 21
    @AppStorage("streakReminderMinute") private var streakMinute = 0

    @AppStorage("dailySummaryEnabled") private var summaryEnabled = true
    @AppStorage("dailySummaryHour") private var summaryHour = 20
    @AppStorage("dailySummaryMinute") private var summaryMinute = 0

    @AppStorage("weightLogReminderEnabled") private var weightLogEnabled = true
    @AppStorage("weightLogReminderHour") private var weightLogHour = 8
    @AppStorage("weightLogReminderMinute") private var weightLogMinute = 0

    @AppStorage("bodyFatLogReminderEnabled") private var bodyFatLogEnabled = false
    @AppStorage("bodyFatLogReminderHour") private var bodyFatLogHour = 8
    @AppStorage("bodyFatLogReminderMinute") private var bodyFatLogMinute = 0

    @AppStorage("appUpdateNotificationsEnabled") private var appUpdatesEnabled = true
    @AppStorage(WaterSettings.enabledKey) private var waterTrackingEnabled = false
    @AppStorage(WaterSettings.reminderEnabledKey) private var waterReminderEnabled = false
    @AppStorage(WaterSettings.reminderHourKey) private var waterReminderHour = 14
    @AppStorage(WaterSettings.reminderMinuteKey) private var waterReminderMinute = 0
    @AppStorage(FastingSettings.enabledKey) private var fastingTrackingEnabled = false
    @AppStorage(FastingSettings.notificationEnabledKey) private var fastingGoalNotificationEnabled = true

    var body: some View {
        // Master toggle
        Section {
            SettingsHelpRow(String(localized: "Notifications"), systemImage: "bell.fill", help: .notifications) { title in
                Toggle(title, isOn: $notificationsEnabled)
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("settings.notifications.enabled")
            }
            .task {
                await notificationManager.refreshAuthorizationStatus()
            }
            .onChange(of: notificationsEnabled) { _, enabled in
                if enabled {
                    Task {
                        let granted = await notificationManager.requestAuthorization()
                        if !granted {
                            notificationsEnabled = false
                        } else {
                            applyMealReminders()
                            applyWaterReminder()
                            applyFastingGoalNotification()
                            WorkoutRestTimerController.shared.rescheduleNotification()
                            await notificationManager.scheduleProductHuntLaunchReminderIfNeeded()
                            await RevenueCatManager.shared.refreshCustomerInfo()
                        }
                    }
                } else {
                    WrappedNotification.cancel()
                    notificationManager.cancelAllNotifications()
                }
            }
        } footer: {
            if notificationManager.authorizationStatus == .denied {
                Button {
                    if let url = URL(string: UIApplication.openSettingsURLString) {
                        UIApplication.shared.open(url)
                    }
                } label: {
                    Text("Notifications are disabled in system settings. Tap to open Settings.")
                        .multilineTextAlignment(.leading)
                        .foregroundStyle(AppColors.calorie)
                }
            }
        }
        .listRowBackground(AppColors.appCard)

        if notificationsEnabled {
            // Meal Reminders
            Section {
                NotificationTimeRow(
                    label: "Breakfast",
                    icon: "sunrise.fill",
                    color: AppColors.food,
                    isEnabled: $breakfastEnabled,
                    hour: $breakfastHour,
                    minute: $breakfastMinute
                )
                .onChange(of: breakfastEnabled) { _, _ in applyMealReminders() }
                .onChange(of: breakfastHour) { _, _ in applyMealReminders() }
                .onChange(of: breakfastMinute) { _, _ in applyMealReminders() }

                NotificationTimeRow(
                    label: "Lunch",
                    icon: "sun.max.fill",
                    color: AppColors.food,
                    isEnabled: $lunchEnabled,
                    hour: $lunchHour,
                    minute: $lunchMinute
                )
                .onChange(of: lunchEnabled) { _, _ in applyMealReminders() }
                .onChange(of: lunchHour) { _, _ in applyMealReminders() }
                .onChange(of: lunchMinute) { _, _ in applyMealReminders() }

                NotificationTimeRow(
                    label: "Dinner",
                    icon: "moon.fill",
                    color: AppColors.food,
                    isEnabled: $dinnerEnabled,
                    hour: $dinnerHour,
                    minute: $dinnerMinute
                )
                .onChange(of: dinnerEnabled) { _, _ in applyMealReminders() }
                .onChange(of: dinnerHour) { _, _ in applyMealReminders() }
                .onChange(of: dinnerMinute) { _, _ in applyMealReminders() }
            } header: {
                SettingsHelpHeader(title: String(localized: "Meal Reminders"), help: .mealReminders)
            }
            .listRowBackground(AppColors.appCard)

            if waterTrackingEnabled {
                WaterReminderSettingsSection(
                    isEnabled: $waterReminderEnabled,
                    hour: $waterReminderHour,
                    minute: $waterReminderMinute,
                    reschedule: applyWaterReminder
                )
            }

            if fastingTrackingEnabled {
                Section {
                    Toggle(isOn: $fastingGoalNotificationEnabled) {
                        SettingsLabel("Goal Reached", systemImage: "timer", color: AppColors.fasting)
                    }
                    .tint(AppColors.calorie)
                    .onChange(of: fastingGoalNotificationEnabled) { _, _ in
                        applyFastingGoalNotification()
                    }
                } header: {
                    Text("Fasting")
                } footer: {
                    Text("Notifies you once when the active fast reaches its goal. The timer continues until you end it.")
                }
                .listRowBackground(AppColors.appCard)
            }

            // Smart Notifications
            Section {
                NotificationTimeRow(
                    label: "Streak Reminder",
                    icon: "flame.fill",
                    isEnabled: $streakEnabled,
                    hour: $streakHour,
                    minute: $streakMinute,
                    help: .streak
                )

                NotificationTimeRow(
                    label: "Daily Summary",
                    icon: "chart.bar.fill",
                    isEnabled: $summaryEnabled,
                    hour: $summaryHour,
                    minute: $summaryMinute,
                    help: .dailySummary
                )

                NotificationTimeRow(
                    label: "Log Weight",
                    icon: "scalemass.fill",
                    color: AppColors.body,
                    isEnabled: $weightLogEnabled,
                    hour: $weightLogHour,
                    minute: $weightLogMinute,
                    help: .logWeight
                )

                NotificationTimeRow(
                    label: "Log Body Fat",
                    icon: "percent",
                    color: AppColors.body,
                    isEnabled: $bodyFatLogEnabled,
                    hour: $bodyFatLogHour,
                    minute: $bodyFatLogMinute,
                    help: .logBodyFat
                )
            } header: {
                Text("Smart Notifications")
            }
            .listRowBackground(AppColors.appCard)

            // App Updates
            Section {
                Toggle(isOn: $appUpdatesEnabled) {
                    SettingsLabel("App Updates", systemImage: "arrow.down.circle.fill")
                }
                .tint(AppColors.calorie)
            } header: {
                Text("App")
            } footer: {
                Text("Get notified when a new version is available. Tap the notification to open the App Store.")
            }
            .listRowBackground(AppColors.appCard)
        }
    }

    private func applyMealReminders() {
        notificationManager.scheduleMealReminders(
            breakfastEnabled: breakfastEnabled, breakfastHour: breakfastHour, breakfastMinute: breakfastMinute,
            lunchEnabled: lunchEnabled, lunchHour: lunchHour, lunchMinute: lunchMinute,
            dinnerEnabled: dinnerEnabled, dinnerHour: dinnerHour, dinnerMinute: dinnerMinute
        )
    }

    private func applyWaterReminder() {
        notificationManager.scheduleWaterReminder(
            enabled: notificationsEnabled && waterTrackingEnabled && waterReminderEnabled,
            hour: waterReminderHour,
            minute: waterReminderMinute,
            schedule: WaterReminderSchedule(defaults: .standard)
        )
    }

    private func applyFastingGoalNotification() {
        notificationManager.scheduleFastingGoal(
            enabled: notificationsEnabled && fastingTrackingEnabled && fastingGoalNotificationEnabled,
            session: fastingStore.activeSession
        )
    }
}

// MARK: - Notification Time Row

struct NotificationTimeRow: View {
    let label: String
    let icon: String
    var color: Color = AppColors.calorie
    @Binding var isEnabled: Bool
    @Binding var hour: Int
    @Binding var minute: Int
    var help: SettingsHelp? = nil

    private var timeDate: Binding<Date> {
        Binding(
            get: {
                Calendar.current.date(bySettingHour: hour, minute: minute, second: 0, of: Date()) ?? Date()
            },
            set: { newDate in
                let components = Calendar.current.dateComponents([.hour, .minute], from: newDate)
                hour = components.hour ?? hour
                minute = components.minute ?? minute
            }
        )
    }

    var body: some View {
        VStack(spacing: 8) {
            if let help {
                SettingsHelpRow(LocalizedDisplayText.text(label), systemImage: icon, color: color, help: help) { title in
                    Toggle(title, isOn: $isEnabled)
                        .tint(AppColors.calorie)
                }
            } else {
                Toggle(isOn: $isEnabled) {
                    SettingsLabel(Text(LocalizedDisplayText.text(label)), systemImage: icon, color: color)
                }
                .tint(AppColors.calorie)
            }

            if isEnabled {
                DatePicker(
                    "Time",
                    selection: timeDate,
                    displayedComponents: .hourAndMinute
                )
                .datePickerStyle(.compact)
                .labelsHidden()
                .frame(maxWidth: .infinity, alignment: .trailing)
            }
        }
    }
}
