import SwiftUI

/// Text shared by the repeating food screens.
enum RepeatingFoodText {
    static let table = "RepeatingFoods"

    /// ISO weekdays (1 = Monday ... 7 = Sunday) in the order the user's week runs.
    static func orderedWeekdays(firstWeekday: Int = Calendar.current.firstWeekday) -> [Int] {
        // Calendar counts 1 = Sunday; ISO counts 7 = Sunday.
        let first = (firstWeekday + 5) % 7 + 1
        return (0..<7).map { (first - 1 + $0) % 7 + 1 }
    }

    enum WeekdayStyle {
        case full, short, veryShort
    }

    static func weekdayName(_ weekday: Int, style: WeekdayStyle, locale: Locale = .current) -> String {
        var calendar = Calendar(identifier: .gregorian)
        calendar.locale = locale
        let symbols: [String]
        switch style {
        case .full: symbols = calendar.standaloneWeekdaySymbols
        case .short: symbols = calendar.shortStandaloneWeekdaySymbols
        case .veryShort: symbols = calendar.veryShortStandaloneWeekdaySymbols
        }
        // Symbols start on Sunday.
        let index = weekday % 7
        return symbols.indices.contains(index) ? symbols[index] : ""
    }

    /// "8:00 AM", or "08:00" where the clock has 24 hours.
    static func time(minuteOfDay: Int, locale: Locale = .current) -> String {
        let minute = RepeatingFoodRules.clampedMinuteOfDay(minuteOfDay)
        let utc = TimeZone(secondsFromGMT: 0) ?? .gmt
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = utc
        let date = Date(timeIntervalSince1970: TimeInterval(minute) * 60)
        return date.formatted(Date.FormatStyle(date: .omitted, time: .shortened, locale: locale, calendar: calendar, timeZone: utc))
    }

    /// "Every day at 8:00 AM" or "Mon, Wed, Fri at 8:00 AM".
    static func schedule(
        weekdays: Set<Int>,
        minuteOfDay: Int,
        locale: Locale = .current,
        firstWeekday: Int = Calendar.current.firstWeekday
    ) -> String {
        let time = time(minuteOfDay: minuteOfDay, locale: locale)
        if RepeatingFoodRules.validWeekdays(weekdays) == RepeatingFoodRules.allWeekdays {
            return String(localized: "Every day at \(time)", table: table)
        }
        let days = orderedWeekdays(firstWeekday: firstWeekday)
            .filter(weekdays.contains)
            .map { weekdayName($0, style: .short, locale: locale) }
            .formatted(.list(type: .and, width: .narrow).locale(locale))
        return String(localized: "\(days) at \(time)", table: table)
    }

    static func schedule(for food: RepeatingFood) -> String {
        schedule(weekdays: food.weekdays, minuteOfDay: food.minuteOfDay)
    }

    /// "Tue, Dec 16".
    static func day(_ day: RepeatingDay, locale: Locale = .current) -> String {
        let utc = TimeZone(secondsFromGMT: 0) ?? .gmt
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = utc
        let noon = Date(timeIntervalSince1970: TimeInterval(day.ordinal) * 86_400 + 43_200)
        return noon.formatted(
            Date.FormatStyle(locale: locale, calendar: calendar, timeZone: utc)
                .weekday(.abbreviated).month(.abbreviated).day()
        )
    }

    /// "Skips Tue, Dec 16".
    static func skips(_ day: RepeatingDay, locale: Locale = .current) -> String {
        String(localized: "Skips \(self.day(day, locale: locale))", table: table)
    }
}

// MARK: - Edit Food

/// "Repeat…" among a diary entry's actions. Once the food repeats, the row says so and
/// opens its schedule instead of adding a second one.
struct RepeatFoodActionRow: View {
    /// The entry as it is saved in the diary.
    let entry: FoodEntry
    /// The entry as it is shown, unsaved edits included: what a new repeating food copies.
    let current: () -> FoodEntry

    @Environment(RepeatingFoodStore.self) private var store: RepeatingFoodStore?
    @State private var editor: RepeatingScheduleEditor.Target?

    private let table = RepeatingFoodText.table

    var body: some View {
        if let store {
            let repeating = store.repeatingFood(for: entry)
            Button {
                editor = repeating.map { .edit($0) } ?? .create(current())
            } label: {
                Label {
                    if let repeating {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Repeats", tableName: table)
                            Text(verbatim: caption(for: repeating))
                                .font(.caption)
                                .foregroundStyle(.secondary)
                        }
                    } else {
                        Text("Repeat…", tableName: table)
                    }
                } icon: {
                    Image(systemName: "repeat")
                }
            }
            .tint(AppColors.calorie)
            .accessibilityIdentifier("food.editor.repeat")
            .sheet(item: $editor) { target in
                RepeatingScheduleEditor(target: target)
            }
        }
    }

    private func caption(for food: RepeatingFood) -> String {
        food.isPaused ? String(localized: "Paused", table: table) : RepeatingFoodText.schedule(for: food)
    }
}

// MARK: - Schedule editor

/// Days, time and meal for a repeating food: a new one made from a diary entry, or one
/// that already repeats.
struct RepeatingScheduleEditor: View {
    enum Target: Identifiable {
        case create(FoodEntry)
        case edit(RepeatingFood)

        var id: UUID {
            switch self {
            case .create(let entry): entry.id
            case .edit(let food): food.id
            }
        }

        var food: FoodEntry {
            switch self {
            case .create(let entry): entry
            case .edit(let food): food.food
            }
        }
    }

    let target: Target

    @Environment(RepeatingFoodStore.self) private var store: RepeatingFoodStore?
    @Environment(FoodStore.self) private var foodStore
    @Environment(\.dismiss) private var dismiss
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    @State private var everyDay: Bool
    @State private var weekdays: Set<Int>
    @State private var time: Date
    @State private var mealType: MealType
    @State private var showSaveFailed = false

    private let table = RepeatingFoodText.table

    init(target: Target) {
        self.target = target
        switch target {
        case .create(let entry):
            _everyDay = State(initialValue: true)
            _weekdays = State(initialValue: RepeatingFoodRules.allWeekdays)
            _time = State(initialValue: entry.timestamp)
            _mealType = State(initialValue: entry.mealType)
        case .edit(let food):
            _everyDay = State(initialValue: food.repeatsEveryDay)
            _weekdays = State(initialValue: food.weekdays)
            _time = State(initialValue: RepeatingDay(.now, calendar: .current)
                .date(atMinuteOfDay: food.minuteOfDay, calendar: .current))
            _mealType = State(initialValue: food.food.mealType)
        }
    }

    private var isEditing: Bool {
        if case .edit = target { return true }
        return false
    }

    private var chosenWeekdays: Set<Int> {
        everyDay ? RepeatingFoodRules.allWeekdays : weekdays
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    foodSummary
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    Toggle(isOn: $everyDay) {
                        Text("Every day", tableName: table)
                    }
                    .tint(AppColors.calorie)
                    .accessibilityIdentifier("repeatingFood.everyDay")
                    if !everyDay {
                        weekdayPicker
                    }
                } header: {
                    Text("Days", tableName: table)
                } footer: {
                    if chosenWeekdays.isEmpty {
                        Text("Choose at least one day.", tableName: table)
                    }
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    DatePicker(selection: $time, displayedComponents: .hourAndMinute) {
                        Text("Time", tableName: table)
                    }
                    .tint(AppColors.calorie)
                    Picker(selection: $mealType) {
                        ForEach(MealType.allCases, id: \.self) { meal in
                            Label(meal.displayName, systemImage: meal.icon)
                                .tag(meal)
                        }
                    } label: {
                        Text("Meal", tableName: table)
                    }
                    .pickerStyle(.menu)
                    .tint(AppColors.calorie)
                } footer: {
                    Text("Fud AI adds this food to your diary at this time on the days you choose. If the app is closed then, it is added the next time you open it.", tableName: table)
                }
                .listRowBackground(AppColors.appCard)
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationTitle(isEditing ? Text("Edit schedule", tableName: table) : Text("Repeat", tableName: table))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button {
                        dismiss()
                    } label: {
                        Text("Cancel", tableName: table)
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(action: save) {
                        Text("Save", tableName: table)
                            .font(.system(.body, design: .rounded, weight: .semibold))
                    }
                    .tint(AppColors.calorie)
                    .disabled(chosenWeekdays.isEmpty)
                    .accessibilityIdentifier("repeatingFood.save")
                }
            }
            .alert(Text("Couldn't save this change. Try again.", tableName: table), isPresented: $showSaveFailed) {}
        }
    }

    private var foodSummary: some View {
        HStack(spacing: 12) {
            RepeatingFoodIcon(food: target.food)
            VStack(alignment: .leading, spacing: 3) {
                Text(verbatim: target.food.name)
                    .font(.system(.body, design: .rounded, weight: .medium))
                    .fixedSize(horizontal: false, vertical: true)
                Text(verbatim: energyUnit.format(kcal: target.food.calories))
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var weekdayPicker: some View {
        HStack(spacing: 6) {
            ForEach(RepeatingFoodText.orderedWeekdays(), id: \.self) { weekday in
                let isOn = weekdays.contains(weekday)
                Button {
                    if isOn {
                        weekdays.remove(weekday)
                    } else {
                        weekdays.insert(weekday)
                    }
                } label: {
                    Text(verbatim: RepeatingFoodText.weekdayName(weekday, style: .veryShort))
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .foregroundStyle(isOn ? AppColors.onCalorie : Color.primary)
                        .background(
                            isOn ? AppColors.calorie : Color.primary.opacity(0.06),
                            in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
                        )
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text(verbatim: RepeatingFoodText.weekdayName(weekday, style: .full)))
                .accessibilityAddTraits(isOn ? .isSelected : [])
            }
        }
    }

    private func save() {
        guard let store, !chosenWeekdays.isEmpty else { return }
        let minuteOfDay = RepeatingFoodRules.minuteOfDay(of: time, calendar: .current)
        let saved: Bool
        switch target {
        case .create(let entry):
            saved = store.add(
                entry, weekdays: chosenWeekdays, minuteOfDay: minuteOfDay, mealType: mealType, loggingInto: foodStore
            ) != nil
        case .edit(let food):
            saved = store.updateSchedule(
                id: food.id, weekdays: chosenWeekdays, minuteOfDay: minuteOfDay, mealType: mealType, loggingInto: foodStore
            )
        }
        if saved {
            dismiss()
        } else {
            showSaveFailed = true
        }
    }
}

// MARK: - Saved Meals

/// The "Repeating" part of the Saved Meals sheet. The foods that repeat come first in
/// the list; while there are none, the hint about the feature goes after the saved foods
/// instead, so it never pushes them down.
struct RepeatingFoodsSection: View {
    enum Part {
        case foods, hint
    }

    let part: Part
    var searchText: String = ""

    @Environment(RepeatingFoodStore.self) private var store: RepeatingFoodStore?

    private let table = RepeatingFoodText.table

    private var query: String {
        searchText.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var body: some View {
        if let store {
            switch part {
            case .foods:
                let foods = matching(store.foods)
                if !foods.isEmpty {
                    Section {
                        ForEach(foods) { food in
                            RepeatingFoodManageRow(food: food)
                        }
                    } header: {
                        Text("Repeating", tableName: table)
                    }
                }
            case .hint:
                if store.foods.isEmpty, query.isEmpty {
                    Section {
                        VStack(spacing: 10) {
                            AppIconTile("repeat", color: AppColors.food, size: 56)
                            Text("Foods you have every day, like a vitamin or your morning coffee, can log themselves. Open a logged food and choose Repeat.", tableName: table)
                                .font(.system(.subheadline, design: .rounded))
                                .foregroundStyle(.secondary)
                                .multilineTextAlignment(.center)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                        .listRowBackground(AppColors.appCard)
                    } header: {
                        Text("Repeating", tableName: table)
                    }
                }
            }
        }
    }

    /// The same match the saved foods use: any part of the name, ignoring case and accents.
    private func matching(_ foods: [RepeatingFood]) -> [RepeatingFood] {
        guard !query.isEmpty else { return foods }
        return foods.filter {
            $0.food.name.range(of: query, options: [.caseInsensitive, .diacriticInsensitive]) != nil
        }
    }
}

/// One repeating food with its actions. Each row keeps its own editor and confirmation,
/// so only the row that was tapped presents anything.
private struct RepeatingFoodManageRow: View {
    let food: RepeatingFood

    @Environment(RepeatingFoodStore.self) private var store: RepeatingFoodStore?
    @Environment(FoodStore.self) private var foodStore
    @State private var editor: RepeatingScheduleEditor.Target?
    @State private var confirmStop = false

    private let table = RepeatingFoodText.table

    private var skippedDay: RepeatingDay? {
        food.isPaused ? nil : RepeatingFoodRules.upcomingSkippedDay(for: food, now: .now, calendar: .current)
    }

    var body: some View {
        RepeatingFoodRow(
            food: food,
            skippedDay: skippedDay,
            isOn: Binding(
                get: { !food.isPaused },
                set: { isOn in _ = store?.setPaused(!isOn, id: food.id, loggingInto: foodStore) }
            ),
            undoSkip: { day in withAnimation { _ = store?.undoSkip(id: food.id, day: day, loggingInto: foodStore) } }
        )
        .listRowBackground(AppColors.appCard)
        .contentShape(Rectangle())
        .onTapGesture { editor = .edit(food) }
        .swipeActions(edge: .trailing) {
            Button(role: .destructive) {
                confirmStop = true
            } label: {
                Label { Text("Stop repeating", tableName: table) } icon: { Image(systemName: "stop.circle.fill") }
            }
            if !food.isPaused {
                skipButton.tint(AppColors.calorie)
            }
        }
        .contextMenu {
            if !food.isPaused {
                skipButton
            }
            Button {
                editor = .edit(food)
            } label: {
                Label { Text("Edit schedule", tableName: table) } icon: { Image(systemName: "calendar.badge.clock") }
            }
            Button(role: .destructive) {
                confirmStop = true
            } label: {
                Label { Text("Stop repeating", tableName: table) } icon: { Image(systemName: "stop.circle") }
            }
        }
        .accessibilityAction(named: Text("Edit schedule", tableName: table)) { editor = .edit(food) }
        .sheet(item: $editor) { target in
            RepeatingScheduleEditor(target: target)
        }
        .alert(Text("Stop repeating?", tableName: table), isPresented: $confirmStop) {
            Button(role: .destructive) {
                withAnimation { _ = store?.remove(id: food.id, sharingPhotosWith: foodStore) }
            } label: {
                Text("Stop repeating", tableName: table)
            }
            Button(role: .cancel) {} label: {
                Text("Cancel", tableName: table)
            }
        } message: {
            Text("Entries already logged stay in your diary.", tableName: table)
        }
    }

    /// "Skip next", or "Undo skip" while a day is already skipped.
    @ViewBuilder
    private var skipButton: some View {
        if let skippedDay {
            Button {
                withAnimation { _ = store?.undoSkip(id: food.id, day: skippedDay, loggingInto: foodStore) }
            } label: {
                Label { Text("Undo skip", tableName: table) } icon: { Image(systemName: "arrow.uturn.backward") }
            }
        } else {
            Button {
                withAnimation { _ = store?.skipNext(id: food.id) }
            } label: {
                Label { Text("Skip next", tableName: table) } icon: { Image(systemName: "forward.end.fill") }
            }
        }
    }
}

private struct RepeatingFoodRow: View {
    let food: RepeatingFood
    let skippedDay: RepeatingDay?
    @Binding var isOn: Bool
    let undoSkip: (RepeatingDay) -> Void

    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    private let table = RepeatingFoodText.table

    var body: some View {
        HStack(spacing: 12) {
            RepeatingFoodIcon(food: food.food)

            VStack(alignment: .leading, spacing: 3) {
                Text(verbatim: food.food.name)
                    .font(.system(.body, design: .rounded, weight: .medium))
                    .fixedSize(horizontal: false, vertical: true)
                Text(verbatim: energyUnit.format(kcal: food.food.calories))
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .foregroundStyle(AppColors.calorie)
                Text(verbatim: RepeatingFoodText.schedule(for: food))
                    .font(.system(.caption, design: .rounded))
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                if food.isPaused {
                    Text("Paused", tableName: table)
                        .font(.system(.caption, design: .rounded, weight: .medium))
                        .foregroundStyle(.secondary)
                } else if let skippedDay {
                    HStack(spacing: 8) {
                        Text(verbatim: RepeatingFoodText.skips(skippedDay))
                            .font(.system(.caption, design: .rounded, weight: .medium))
                            .foregroundStyle(.secondary)
                        Button {
                            undoSkip(skippedDay)
                        } label: {
                            Text("Undo", tableName: table)
                                .font(.system(.caption, design: .rounded, weight: .semibold))
                        }
                        .buttonStyle(.borderless)
                        .tint(AppColors.calorie)
                        .accessibilityLabel(Text("Undo skip", tableName: table))
                    }
                }
            }

            Spacer(minLength: 0)

            Toggle(isOn: $isOn) {
                Text("Repeat \(food.food.name)", tableName: table)
            }
            .labelsHidden()
            .tint(AppColors.calorie)
        }
        .padding(.vertical, 4)
    }
}

private struct RepeatingFoodIcon: View {
    let food: FoodEntry

    var body: some View {
        Group {
            if !food.thumbnailPhotoCandidates.isEmpty {
                FoodEntryThumbnailView(photos: food.thumbnailPhotoCandidates, size: 44, showsAdditionalBadge: false)
            } else if let emoji = food.emoji {
                Text(verbatim: emoji)
                    .font(.system(size: 24))
            } else {
                Image(systemName: "fork.knife")
                    .font(.title3)
                    .foregroundStyle(AppColors.food)
            }
        }
        .frame(width: 44, height: 44)
        .background(Color.primary.opacity(0.05), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .accessibilityHidden(true)
    }
}