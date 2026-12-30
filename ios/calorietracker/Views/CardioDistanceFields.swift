import SwiftUI

/// Distance, time and pace on a cardio exercise's diary card.
struct CardioLogFields: View {
    let exercise: StrengthPlannedExercise
    let sport: CardioSport
    let focusedField: FocusState<WorkoutLogSetFocus?>.Binding
    let updateDistance: (Double?) -> Void
    let updateSeconds: (Double?) -> Void
    @AppStorage(HeightUnit.storageKey) private var heightUnit = HeightUnit.ftin
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var isTypingTime = false

    private var isMetric: Bool { heightUnit == .cm }
    private var focus: WorkoutLogSetFocus {
        WorkoutLogSetFocus(exerciseID: exercise.id, setID: exercise.id, field: .distance)
    }

    var body: some View {
        let layout = typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 8))
            : AnyLayout(HStackLayout(alignment: .bottom, spacing: WorkoutLogSetLayout.spacing))
        layout {
            column(CardioDistance.unit(sport, metric: isMetric).symbol) {
                CardioDistanceField(meters: exercise.distance, sport: sport, isMetric: isMetric, onChange: updateDistance)
                    .focused(focusedField, equals: focus)
                    .simultaneousGesture(TapGesture().onEnded { focusedField.wrappedValue = focus })
                    .accessibilityIdentifier("workout.distance.\(exercise.id)")
            }
            column(String(localized: "Duration", table: CardioDistance.table)) { timeButton }
            column(CardioDistance.rateTitle(sport.rate)) { rate }
        }
        .sheet(isPresented: $isTypingTime) {
            CardioDurationSheet(seconds: exercise.savedSeconds, onSave: updateSeconds)
        }
    }

    private func column(_ title: String, @ViewBuilder content: () -> some View) -> some View {
        VStack(spacing: 2) {
            Text(verbatim: title)
                .font(.system(.caption, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.7)
                .accessibilityHidden(true)
            content()
        }
        .frame(maxWidth: .infinity)
    }

    private var timeButton: some View {
        Button {
            focusedField.wrappedValue = nil
            isTypingTime = true
        } label: {
            Text(verbatim: exercise.savedSeconds.map(CardioDistance.durationText) ?? "0:00")
                .foregroundStyle(exercise.savedSeconds == nil ? AnyShapeStyle(.tertiary) : AnyShapeStyle(.primary))
                .cardioBox()
        }
        .buttonStyle(.plain)
        // A timer that is counting or paused owns the time until it is stopped.
        .disabled(exercise.timer.map { $0.hasStarted && !$0.isSaved } ?? false)
        .accessibilityLabel(Text("Duration", tableName: CardioDistance.table))
        .accessibilityValue(exercise.savedSeconds.map(Self.spoken) ?? "")
        .accessibilityHint(Text("Enter hours, minutes and seconds", tableName: CardioDistance.table))
        .accessibilityIdentifier("workout.duration.\(exercise.id)")
    }

    private var rate: some View {
        let text = CardioDistance.rate(sport, meters: exercise.distance, seconds: exercise.savedSeconds, metric: isMetric)
        return Text(verbatim: text ?? "–")
            .font(.system(.body, design: .rounded, weight: .semibold).monospacedDigit())
            .foregroundStyle(text == nil ? AnyShapeStyle(.tertiary) : AnyShapeStyle(Color.workoutAccent))
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .frame(maxWidth: .infinity, minHeight: 40)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(CardioDistance.rateTitle(sport.rate))
            .accessibilityValue(text ?? "")
            .accessibilityHidden(text == nil)
            .accessibilityIdentifier("workout.rate.\(exercise.id)")
    }

    private static func spoken(_ seconds: Double) -> String {
        Duration.seconds(seconds.rounded(.down)).formatted(.units(allowed: [.hours, .minutes, .seconds], width: .wide))
    }
}

/// A number box for a distance in the unit its sport uses. It holds what is typed while it has
/// the keyboard, so "5." isn't turned into "5".
struct CardioDistanceField: View {
    let meters: Double?
    let sport: CardioSport
    let isMetric: Bool
    let onChange: (Double?) -> Void
    @State private var typed: String?
    @FocusState private var isFocused: Bool

    private var unit: CardioDistanceUnit { CardioDistance.unit(sport, metric: isMetric) }
    private var saved: String { CardioDistance.input(meters, unit: unit) }

    var body: some View {
        TextField("", text: Binding(
            get: { typed ?? saved },
            set: { proposed in
                let previous = typed ?? saved
                let text = CardioDistance.sanitizedInput(proposed, previous: previous, unit: unit)
                // Focusing alone reports the same text; saving it would round the stored distance.
                guard text != previous else { return }
                typed = text
                onChange(CardioDistance.meters(fromInput: text, unit: unit))
            }
        ), prompt: Text(verbatim: "0"))
            .keyboardType(unit.decimals > 0 ? .decimalPad : .numberPad)
            .textFieldStyle(.plain)
            .multilineTextAlignment(.center)
            .focused($isFocused)
            .cardioBox()
            .onChange(of: isFocused) { _, focused in if !focused { typed = nil } }
            .onChange(of: isMetric) { typed = nil }
            .accessibilityLabel("\(String(localized: "Distance", table: CardioDistance.table)) (\(unit.symbol))")
    }
}

/// Types a workout's time. Saving with every box empty takes the time away.
struct CardioDurationSheet: View {
    let onSave: (Double?) -> Void
    private let initial: CardioTimeInput
    @State private var input: CardioTimeInput
    @FocusState private var focus: Field?
    @Environment(\.dismiss) private var dismiss

    private enum Field { case hours, minutes, seconds }

    init(seconds: Double?, onSave: @escaping (Double?) -> Void) {
        self.onSave = onSave
        initial = CardioTimeInput(totalSeconds: seconds)
        _input = State(initialValue: initial)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                HStack(alignment: .bottom, spacing: 10) {
                    box(String(localized: "Hours"), text: $input.hours, field: .hours)
                    box(String(localized: "Minutes"), text: $input.minutes, field: .minutes)
                    box(String(localized: "Seconds", table: CardioDistance.table), text: $input.seconds, field: .seconds)
                }
                .appCard()
                .padding(AppLayout.sideMargin)
            }
            .background(AppColors.appBackground)
            .navigationTitle(Text("Duration", tableName: CardioDistance.table))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        onSave(input.totalSeconds)
                        dismiss()
                    }
                    .disabled(input == initial || (input.totalSeconds == nil && initial.totalSeconds == nil))
                    .accessibilityIdentifier("workout.duration.save")
                }
            }
        }
        .presentationDetents([.height(230), .medium])
        .onAppear { focus = .minutes }
    }

    private func box(_ title: String, text: Binding<String>, field: Field) -> some View {
        VStack(spacing: 4) {
            Text(verbatim: title)
                .font(.system(.caption, design: .rounded, weight: .medium))
                .foregroundStyle(.secondary)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .accessibilityHidden(true)
            TextField("", text: Binding(
                get: { text.wrappedValue }, set: { text.wrappedValue = CardioTimeInput.sanitized($0) }
            ), prompt: Text(verbatim: "0"))
                .keyboardType(.numberPad)
                .textFieldStyle(.plain)
                .multilineTextAlignment(.center)
                .focused($focus, equals: field)
                .cardioBox()
                .accessibilityLabel(title)
        }
        .frame(maxWidth: .infinity)
    }
}

private extension View {
    /// Looks like the weight and reps boxes of a strength card.
    func cardioBox() -> some View {
        font(.system(.body, design: .rounded, weight: .semibold).monospacedDigit())
            .lineLimit(1)
            .minimumScaleFactor(0.6)
            .padding(.horizontal, 4)
            .frame(maxWidth: .infinity, minHeight: 40)
            .background(Color.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
            .contentShape(Rectangle())
    }
}
