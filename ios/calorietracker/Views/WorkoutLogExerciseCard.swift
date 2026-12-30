import SwiftUI
import UIKit

// MARK: - Planned workout cards

struct WorkoutLogSetFocus: Hashable {
    enum Field: Hashable { case weight, reps, rpe, distance }

    let exerciseID: UUID
    let setID: UUID
    let field: Field
}

struct WorkoutLogExerciseCard: View {
    let exercise: StrengthPlannedExercise
    let weightUnit: WeightUnit
    let rpeScale: StrengthWorkoutRPEScale
    let isSaved: Bool
    let lastTimeSummary: String?
    let focusedField: FocusState<WorkoutLogSetFocus?>.Binding
    /// VoiceOver actions; nil at the first/last position.
    let moveUp: (() -> Void)?
    let moveDown: (() -> Void)?
    let openDetail: () -> Void
    let showHistory: () -> Void
    let toggleSaved: () -> Void
    let removeExercise: () -> Void
    let timerAction: (StrengthExerciseTimerAction) -> Void
    let setEffort: (StrengthWorkoutIntensity) -> Void
    let updateSetCount: (Int) -> Void
    let updateWeight: (UUID, String) -> Void
    let updateReps: (UUID, String) -> Void
    let updateRPE: (UUID, String) -> Void
    let updateDistance: (Double?) -> Void
    let updateSeconds: (Double?) -> Void
    /// The set whose rest is counting down, when it belongs to this exercise.
    var restingSetID: UUID? = nil
    /// Nil when rest is unavailable (rest timer off, or not today's log).
    var startRest: ((UUID) -> Void)? = nil
    @Environment(\.dynamicTypeSize) private var typeSize

    private var isCardio: Bool { exercise.isCardio }
    private var muscleNames: String { exercise.primaryMuscles.map(ExerciseLabels.term).joined(separator: ", ") }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            header

            if !isCardio, let lastTimeSummary {
                Text("Last time: \(lastTimeSummary)")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            if typeSize.isAccessibilitySize {
                VStack(alignment: .leading, spacing: 4) {
                    amountControl
                    HStack(spacing: 0) { actions }
                }
            } else {
                HStack(spacing: 0) {
                    amountControl
                    Spacer(minLength: 4)
                    actions
                }
            }

            if let sport = exercise.cardioSport {
                CardioLogFields(
                    exercise: exercise, sport: sport, focusedField: focusedField,
                    updateDistance: updateDistance, updateSeconds: updateSeconds
                )
            }

            if !isCardio { setRows }
        }
        .appCard()
    }

    private var header: some View {
        Button(action: openDetail) {
            HStack(alignment: .center, spacing: 12) {
                AnimatedExerciseVisual(
                    exerciseName: exercise.name,
                    imagePaths: exercise.imagePaths,
                    height: 56,
                    fillsWidth: false,
                    allowsDerivedImageLookup: false,
                    animatesFrames: false
                )
                .frame(width: 56, height: 56)
                .clipShape(RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
                .layoutPriority(0)
                .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text(exercise.name)
                        .font(.system(.headline, design: .rounded, weight: .semibold))
                        .foregroundStyle(.primary)
                        .lineLimit(typeSize.isAccessibilitySize ? nil : 2)

                    Text("\(muscleNames) - \(ExerciseLabels.term(exercise.rawEquipment))")
                        .font(.system(.footnote, design: .rounded))
                        .foregroundStyle(.secondary)
                        .lineLimit(typeSize.isAccessibilitySize ? nil : 1)
                        .minimumScaleFactor(0.8)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .layoutPriority(1)

                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("\(exercise.name), \(muscleNames), \(ExerciseLabels.term(exercise.rawEquipment))")
        .accessibilityHint("Opens exercise instructions")
        .accessibilityActions {
            if let moveUp { Button("Move up", action: moveUp) }
            if let moveDown { Button("Move down", action: moveDown) }
        }
    }

    @ViewBuilder
    private var amountControl: some View {
        if isCardio {
            // Cardio has no RPE fields, so effort is chosen directly (Moderate by default).
            effortMenu
        } else {
            Stepper(
                value: Binding(get: { exercise.sets.count }, set: updateSetCount),
                in: 1...12
            ) {
                Text("\(exercise.sets.count)")
                    .font(.system(.headline, design: .rounded, weight: .bold))
                    .monospacedDigit()
                    .lineLimit(1)
                    .frame(minWidth: 20, alignment: .leading)
            }
            .fixedSize()
            .accessibilityLabel("Sets")
            .accessibilityValue("\(exercise.sets.count)")
            .accessibilityHint("Adjust from one to twelve sets")
        }
    }

    @ViewBuilder
    private var actions: some View {
        if !isCardio {
            Button(action: showHistory) {
                // The word where it fits, else the icon, so the line never wraps.
                ViewThatFits(in: .horizontal) {
                    Text("History")
                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                        .fixedSize()
                    actionIcon("clock.arrow.circlepath").frame(width: 44)
                }
                .foregroundStyle(Color.workoutAccent)
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .trailing)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .layoutPriority(1)
            .accessibilityLabel("History")
            .accessibilityHint("Shows past logged sets for this exercise")
        }

        WorkoutExerciseTimerControls(
            exerciseID: exercise.id,
            exerciseName: exercise.name,
            timer: exercise.timer,
            action: timerAction
        )

        Button(action: toggleSaved) {
            actionIcon(isSaved ? "bookmark.fill" : "bookmark")
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(isSaved ? Color.workoutAccent : Color.secondary)
        .accessibilityLabel(isSaved ? "Unsave exercise" : "Save exercise")
        .accessibilityHint(isSaved ? "Removes this exercise from Saved" : "Adds this exercise to Saved")

        Button(role: .destructive, action: removeExercise) {
            actionIcon("trash")
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(.red)
        // The icon, not its touch area, lines up with the card's edge.
        .padding(.trailing, -12)
        .accessibilityLabel("Remove exercise")
        .accessibilityHint("Removes this exercise from the selected day")
    }

    private func actionIcon(_ systemImage: String) -> some View {
        Image(systemName: systemImage).font(.system(size: 17, weight: .medium))
    }

    private var setRows: some View {
        VStack(spacing: 0) {
            WorkoutLogSetHeadings(weightUnit: weightUnit, showsRest: startRest != nil)

            ForEach(Array(exercise.sets.enumerated()), id: \.element.id) { index, set in
                WorkoutLogSetRow(
                    exerciseID: exercise.id,
                    setIndex: index,
                    set: set,
                    rpeScale: rpeScale,
                    weightUnit: weightUnit,
                    focusedField: focusedField,
                    updateWeight: { updateWeight(set.id, $0) },
                    updateReps: { updateReps(set.id, $0) },
                    updateRPE: { updateRPE(set.id, $0) },
                    isResting: restingSetID == set.id,
                    startRest: startRest.map { start -> () -> Void in { start(set.id) } }
                )
                .id(set.id)
            }
        }
        // The largest size at which "102.5" still fits its field.
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }

    private var effortMenu: some View {
        let effort = StrengthWorkoutBurnEstimator.timerIntensity(for: exercise, defaultRPEScale: rpeScale)
        return Menu {
            Picker("Effort", selection: Binding(get: { effort }, set: { if $0 != effort { setEffort($0) } })) {
                ForEach(StrengthWorkoutIntensity.allCases) { option in
                    Text(option.localizedTitle).tag(option)
                }
            }
        } label: {
            HStack(spacing: 3) {
                Text("Effort: \(effort.localizedTitle)")
                    .lineLimit(1)
                Image(systemName: "chevron.up.chevron.down")
                    .font(.caption2.weight(.bold))
            }
            .font(.system(.subheadline, design: .rounded, weight: .semibold))
            .foregroundStyle(Color.workoutAccent)
            .padding(.horizontal, 12)
            .padding(.vertical, 7)
            .background(Color.workoutAccent.opacity(0.12), in: Capsule())
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .menuStyle(.button)
        .buttonStyle(.plain)
        .accessibilityLabel("Effort")
        .accessibilityValue(effort.localizedTitle)
    }
}

/// Compact row used while reordering: large, labeled arrows instead of a
/// drag-only gesture, so the order can be changed one step at a time.
struct WorkoutLogReorderRow: View {
    let exercise: StrengthPlannedExercise
    let position: Int
    let canMoveUp: Bool
    let canMoveDown: Bool
    let moveUp: () -> Void
    let moveDown: () -> Void

    var body: some View {
        HStack(spacing: 8) {
            HStack(spacing: 12) {
                Text(position, format: .number)
                    .font(.system(.title3, design: .rounded, weight: .bold))
                    .monospacedDigit()
                    .foregroundStyle(Color.workoutAccent)
                    .frame(minWidth: 26)

                AnimatedExerciseVisual(
                    exerciseName: exercise.name,
                    imagePaths: exercise.imagePaths,
                    height: 48,
                    fillsWidth: false,
                    allowsDerivedImageLookup: false,
                    animatesFrames: false
                )
                .frame(width: 48, height: 48)
                .clipShape(RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
                .accessibilityHidden(true)

                Text(exercise.name)
                    .font(.system(.headline, design: .rounded, weight: .semibold))
                    .foregroundStyle(Color.workoutCharcoal)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .accessibilityElement(children: .combine)

            moveButton(systemImage: "chevron.up", enabled: canMoveUp, action: moveUp)
                .accessibilityLabel(Text("Move \(exercise.name) up"))
            moveButton(systemImage: "chevron.down", enabled: canMoveDown, action: moveDown)
                .accessibilityLabel(Text("Move \(exercise.name) down"))
        }
        .appCard(padding: 12)
    }

    private func moveButton(systemImage: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 18, weight: .semibold))
                .frame(width: 48, height: 48)
                .background(enabled ? Color.workoutAccent.opacity(0.14) : Color.primary.opacity(0.06), in: Circle())
                .contentShape(Circle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(enabled ? Color.workoutAccent : Color.workoutMutedText.opacity(0.4))
        .disabled(!enabled)
    }
}

private struct WorkoutExerciseTimerControls: View {
    let exerciseID: UUID
    let exerciseName: String
    let timer: StrengthExerciseTimer?
    let action: (StrengthExerciseTimerAction) -> Void
    @State private var showingActions = false

    private var isRunning: Bool { timer?.isRunning == true }
    private var isSaved: Bool { timer?.isSaved == true }
    /// Choosing an effort first stores an empty timer; it still reads as "Start timer".
    private var hasStarted: Bool { timer?.hasStarted == true }
    private var stateText: String {
        if isRunning {
            return String(localized: "workout.timer.running", defaultValue: "running", comment: "VoiceOver, after the elapsed time: exercise timer state")
        }
        return isSaved
            ? String(localized: "workout.timer.saved", defaultValue: "saved", comment: "VoiceOver, after the elapsed time: exercise timer state")
            : String(localized: "workout.timer.paused", defaultValue: "paused", comment: "VoiceOver, after the elapsed time: exercise timer state")
    }

    var body: some View {
        Button {
            if !hasStarted { action(.start) } else { showingActions = true }
        } label: {
            VStack(spacing: 1) {
                Image(systemName: isRunning ? "stopwatch.fill" : "stopwatch")
                    .font(.system(size: 17, weight: .medium))
                if hasStarted {
                    TimelineView(.animation(minimumInterval: 1, paused: !isRunning)) { context in
                        Text(durationText(at: context.date))
                            .font(.system(size: 9, weight: .semibold, design: .rounded).monospacedDigit())
                            .lineLimit(1)
                            .minimumScaleFactor(0.6)
                            .accessibilityIdentifier("workout.timer.\(exerciseID).elapsed")
                    }
                }
            }
            .frame(width: 44, height: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(hasStarted ? Color.workoutAccent : Color.secondary)
        .accessibilityLabel(hasStarted ? "Timer options for \(exerciseName)" : "Start timer for \(exerciseName)")
        .accessibilityValue(!hasStarted ? "" : "\(durationText(at: .now)), \(stateText)")
        .accessibilityIdentifier("workout.timer.\(exerciseID).primary")
        .confirmationDialog("Timer for \(exerciseName)", isPresented: $showingActions, titleVisibility: .visible) {
            Button(isRunning ? "Pause" : "Resume") { action(isRunning ? .pause : .resume) }
            if !isSaved {
                Button("Stop & save") { action(.stop) }
            }
            Button("Restart timer") { action(.restart) }
            Button("Discard timer", role: .destructive) { action(.discard) }
            Button("Cancel", role: .cancel) { }
        }
    }

    private func durationText(at date: Date) -> String {
        let elapsed = timer?.elapsedSeconds(at: date) ?? 0
        let seconds = elapsed.isFinite ? Int(min(max(0, elapsed), Double(Int.max / 2))) : 0
        if seconds >= 3_600 {
            return "\(seconds / 3_600):" + String(format: "%02d:%02d", seconds / 60 % 60, seconds % 60)
        }
        return String(format: "%02d:%02d", seconds / 60, seconds % 60)
    }
}

enum WorkoutLogSetLayout {
    static let spacing: CGFloat = 8
    static let nameWidth: CGFloat = 46
    static let restWidth: CGFloat = 36
    static var repsTitle: String {
        String(localized: "workout.set.reps", defaultValue: "Reps", comment: "Placeholder in a very narrow number field; use a short form")
    }
}

/// Says once per card what the three number columns are. VoiceOver gets it from the fields.
struct WorkoutLogSetHeadings: View {
    let weightUnit: WeightUnit
    let showsRest: Bool
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let stacks = typeSize.isAccessibilitySize
        HStack(spacing: WorkoutLogSetLayout.spacing) {
            if !stacks { Color.clear.frame(width: WorkoutLogSetLayout.nameWidth, height: 1) }
            heading(weightUnit.rawValue)
            heading(WorkoutLogSetLayout.repsTitle)
            heading("RPE")
            if showsRest, !stacks { Color.clear.frame(width: WorkoutLogSetLayout.restWidth, height: 1) }
        }
        .accessibilityHidden(true)
    }

    private func heading(_ title: String) -> some View {
        Text(verbatim: title)
            .font(.system(.caption, design: .rounded, weight: .medium))
            .foregroundStyle(.secondary)
            .lineLimit(1)
            .minimumScaleFactor(0.7)
            // Without its full height it would shrink at large text sizes, on some cards only.
            .fixedSize(horizontal: false, vertical: true)
            .frame(maxWidth: .infinity)
    }
}

private struct WorkoutLogSetRow: View {
    let exerciseID: UUID
    let setIndex: Int
    let set: StrengthPlannedSet
    let rpeScale: StrengthWorkoutRPEScale
    let weightUnit: WeightUnit
    let focusedField: FocusState<WorkoutLogSetFocus?>.Binding
    let updateWeight: (String) -> Void
    let updateReps: (String) -> Void
    let updateRPE: (String) -> Void
    var isResting = false
    var startRest: (() -> Void)? = nil
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        Group {
            if typeSize.isAccessibilitySize {
                // Large numbers need the whole width, so the set's name goes above them.
                VStack(spacing: 0) {
                    HStack {
                        name(.subheadline)
                        Spacer()
                        restButton
                    }
                    HStack(spacing: WorkoutLogSetLayout.spacing) { fields }
                }
            } else {
                HStack(spacing: WorkoutLogSetLayout.spacing) {
                    // Some languages need a long word for "Set": smaller then, or only the number.
                    ViewThatFits(in: .horizontal) {
                        name(.subheadline)
                        name(.caption2)
                        Text(setIndex + 1, format: .number)
                            .font(.system(.subheadline, design: .rounded, weight: .medium))
                            .foregroundStyle(.secondary)
                    }
                    .frame(width: WorkoutLogSetLayout.nameWidth, alignment: .leading)
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel("Set \(setIndex + 1)")
                    fields
                    restButton
                }
            }
        }
        .padding(.vertical, 4)
        .contentShape(Rectangle())
        .accessibilityHint("Opens set weight, reps and RPE input")
    }

    private func name(_ style: Font.TextStyle) -> some View {
        Text("Set \(setIndex + 1)")
            .font(.system(style, design: .rounded, weight: .medium))
            .foregroundStyle(.secondary)
            .lineLimit(1)
    }

    @ViewBuilder
    private var restButton: some View {
        if let startRest {
            WorkoutRestSetButton(setNumber: setIndex + 1, isResting: isResting, action: startRest)
        }
    }

    @ViewBuilder
    private var fields: some View {
        WorkoutLogSetValueField(
            placeholder: weightUnit.rawValue,
            text: Binding(get: { set.displayWeight(in: weightUnit) }, set: updateWeight),
            keyboardType: .decimalPad,
            focus: WorkoutLogSetFocus(exerciseID: exerciseID, setID: set.id, field: .weight),
            focusedField: focusedField
        )
        .frame(maxWidth: .infinity)

        WorkoutLogSetValueField(
            placeholder: WorkoutLogSetLayout.repsTitle,
            text: Binding(get: { set.reps }, set: updateReps),
            keyboardType: .numberPad,
            focus: WorkoutLogSetFocus(exerciseID: exerciseID, setID: set.id, field: .reps),
            focusedField: focusedField
        )
        .frame(maxWidth: .infinity)

        WorkoutLogSetValueField(
            placeholder: "RPE",
            text: Binding(get: { set.rpe }, set: updateRPE),
            keyboardType: rpeScale.allowsDecimalInput ? .decimalPad : .numberPad,
            focus: WorkoutLogSetFocus(exerciseID: exerciseID, setID: set.id, field: .rpe),
            focusedField: focusedField
        )
        .frame(maxWidth: .infinity)
    }
}

private struct WorkoutLogSetValueField: View {
    let placeholder: String
    @Binding var text: String
    let keyboardType: UIKeyboardType
    let focus: WorkoutLogSetFocus
    let focusedField: FocusState<WorkoutLogSetFocus?>.Binding

    var body: some View {
        // Store bindings normalize text as it changes. Let UIKit keep the caret
        // instead of applying a deferred String.Index from a different value.
        TextField(placeholder, text: $text)
            .keyboardType(keyboardType)
            .textFieldStyle(.plain)
            .font(.system(.body, design: .rounded, weight: .semibold).monospacedDigit())
            .foregroundStyle(.primary)
            .multilineTextAlignment(.center)
            .focused(focusedField, equals: focus)
            .padding(.horizontal, 2)
            .frame(maxWidth: .infinity, minHeight: 40)
            .background(Color.primary.opacity(0.06), in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
            .contentShape(Rectangle())
            .simultaneousGesture(TapGesture().onEnded { focusedField.wrappedValue = focus })
    }
}

struct WorkoutLogEmptyRoutineRow: View {
    let splitTitle: String

    var body: some View {
        AppRow(
            systemImage: "dumbbell.fill",
            color: AppColors.energyBurn,
            title: String(localized: "No workouts logged"),
            subtitle: String.localizedStringWithFormat(
                String(localized: String.LocalizationValue("Use + to pick %@ workouts for this day")),
                LocalizedDisplayText.text(splitTitle)
            )
        )
        .appCard(padding: 12)
        .accessibilityElement(children: .combine)
    }
}
