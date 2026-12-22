import SwiftUI
import UIKit

// MARK: - Planned workout cards

struct WorkoutLogSetFocus: Hashable {
    enum Field: Hashable { case weight, reps, rpe }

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
    /// The set whose rest is counting down, when it belongs to this exercise.
    var restingSetID: UUID? = nil
    /// Nil when rest is unavailable (rest timer off, or not today's log).
    var startRest: ((UUID) -> Void)? = nil
    @Environment(\.colorScheme) private var colorScheme

    private var isCardio: Bool { exercise.isCardio }
    private var muscleNames: String { exercise.primaryMuscles.map(ExerciseLabels.term).joined(separator: ", ") }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Button(action: openDetail) {
                HStack(alignment: .center, spacing: 12) {
                    AnimatedExerciseVisual(
                        exerciseName: exercise.name,
                        imagePaths: exercise.imagePaths,
                        height: 64,
                        fillsWidth: false,
                        allowsDerivedImageLookup: false,
                        animatesFrames: false
                    )
                    .frame(width: 64, height: 64)
                    .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .overlay {
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .stroke(Color.workoutHairline.opacity(0.48), lineWidth: 0.7)
                    }
                    .clipped()
                    .layoutPriority(0)
                    .accessibilityHidden(true)

                    VStack(alignment: .leading, spacing: 6) {
                        Text(exercise.name)
                            .font(.system(.headline, design: .rounded, weight: .semibold))
                            .foregroundStyle(Color.workoutCharcoal)
                            .lineLimit(2)

                        Text("\(muscleNames) - \(ExerciseLabels.term(exercise.rawEquipment))")
                            .font(.system(.caption, design: .rounded, weight: .semibold))
                            .foregroundStyle(Color.workoutMutedText)
                            .lineLimit(1)
                            .minimumScaleFactor(0.72)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .layoutPriority(1)

                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(Color.workoutMutedText.opacity(0.72))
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

            if !isCardio {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    if let lastTimeSummary {
                        Text("Last time: \(lastTimeSummary)")
                            .font(.system(.caption, design: .rounded, weight: .semibold))
                            .foregroundStyle(Color.workoutMutedText)
                            .lineLimit(2)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    } else {
                        Spacer(minLength: 0)
                    }

                    Button(action: showHistory) {
                        Text("History")
                            .font(.system(.caption, design: .rounded, weight: .heavy))
                            .foregroundStyle(Color.workoutAccent)
                    }
                    .buttonStyle(.plain)
                    .accessibilityHint("Shows past logged sets for this exercise")
                }
            }

            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .center, spacing: 6) {
                    Image(systemName: isCardio ? "figure.run" : "list.number")
                        .font(.caption.weight(.heavy))
                        .foregroundStyle(Color.workoutMutedText)

                    if isCardio {
                        // Cardio has no RPE fields, so effort is chosen directly (Moderate by default).
                        effortMenu
                    }

                    Spacer(minLength: 0)

                    if !isCardio {
                        Stepper(
                            value: Binding(get: { exercise.sets.count }, set: updateSetCount),
                            in: 1...12
                        ) {
                            Text("\(exercise.sets.count)")
                                .font(.caption.weight(.heavy))
                                .foregroundStyle(Color.workoutCharcoal)
                                .lineLimit(1)
                        }
                        .fixedSize()
                        .accessibilityLabel("Sets")
                        .accessibilityValue("\(exercise.sets.count)")
                        .accessibilityHint("Adjust from one to twelve sets")

                    }

                    HStack(spacing: 0) {
                        WorkoutExerciseTimerControls(
                            exerciseID: exercise.id,
                            exerciseName: exercise.name,
                            timer: exercise.timer,
                            action: timerAction
                        )
                        Button(action: toggleSaved) {
                            Image(systemName: isSaved ? "bookmark.fill" : "bookmark")
                                .font(.system(size: 17, weight: .bold))
                                .frame(width: 36, height: 36)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                        .foregroundStyle(isSaved ? Color.workoutAccent : Color.workoutMutedText.opacity(0.72))
                        .accessibilityLabel(isSaved ? "Unsave exercise" : "Save exercise")
                        .accessibilityHint(isSaved ? "Removes this exercise from Saved" : "Adds this exercise to Saved")

                        Button(role: .destructive, action: removeExercise) {
                            Image(systemName: "trash")
                                .font(.system(size: 17, weight: .bold))
                                .frame(width: 36, height: 36)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                        .foregroundStyle(Color(red: 0.78, green: 0.14, blue: 0.12))
                        .accessibilityLabel("Remove exercise")
                        .accessibilityHint("Removes this exercise from the selected day")
                    }
                }

                if !isCardio {
                    VStack(spacing: 0) {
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

                            if index < exercise.sets.count - 1 {
                                Divider()
                                    .overlay(Color.workoutHairline.opacity(0.5))
                                    .padding(.leading, 64)
                            }
                        }
                    }
                }


            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.workoutPanel, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .stroke(Color.workoutHairline.opacity(0.82), lineWidth: 0.8)
        }
        .shadow(color: shadowColor, radius: colorScheme == .light ? 0 : 12, x: 0, y: colorScheme == .light ? 0 : 7)
    }

    private var shadowColor: Color {
        colorScheme == .light ? .clear : Color.black.opacity(0.22)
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
            .font(.system(.caption, design: .rounded, weight: .heavy))
            .foregroundStyle(Color.workoutAccent)
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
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
                    .font(.system(.title3, design: .rounded, weight: .heavy))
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
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .clipped()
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
        .padding(.vertical, 10)
        .padding(.leading, 14)
        .padding(.trailing, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.workoutPanel, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .stroke(Color.workoutHairline.opacity(0.82), lineWidth: 0.8)
        }
    }

    private func moveButton(systemImage: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 20, weight: .bold))
                .frame(width: 48, height: 48)
                .background(Color.workoutAccent.opacity(enabled ? 0.14 : 0.05), in: Circle())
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
                    .font(.system(size: 17, weight: .bold))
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
        .foregroundStyle(!hasStarted ? Color.workoutMutedText.opacity(0.72) : Color.workoutAccent)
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

    var body: some View {
        HStack(spacing: 8) {
            Text("Set \(setIndex + 1)")
                .font(.system(.subheadline, design: .rounded, weight: .bold))
                .foregroundStyle(Color.workoutMutedText)
                .lineLimit(1)
                .minimumScaleFactor(0.82)
                .frame(width: 46, alignment: .leading)

            WorkoutLogSetValueField(
                placeholder: weightUnit.rawValue,
                text: Binding(get: { set.displayWeight(in: weightUnit) }, set: updateWeight),
                keyboardType: .decimalPad,
                focus: WorkoutLogSetFocus(exerciseID: exerciseID, setID: set.id, field: .weight),
                focusedField: focusedField
            )
            .frame(maxWidth: .infinity)

            WorkoutLogSetValueField(
                placeholder: String(localized: "workout.set.reps", defaultValue: "Reps", comment: "Placeholder in a very narrow number field; use a short form"),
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

            if let startRest {
                WorkoutRestSetButton(setNumber: setIndex + 1, isResting: isResting, action: startRest)
            }
        }
        .padding(.vertical, 7)
        .contentShape(Rectangle())
        .accessibilityHint("Opens set weight, reps and RPE input")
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
            .font(.system(.subheadline, design: .rounded, weight: .bold).monospacedDigit())
            .foregroundStyle(Color.workoutCharcoal)
            .multilineTextAlignment(.center)
            .focused(focusedField, equals: focus)
            .padding(.horizontal, 10)
            .frame(height: 36)
            .background(Color.workoutCard.opacity(0.74), in: RoundedRectangle(cornerRadius: 11, style: .continuous))
            .overlay {
                RoundedRectangle(cornerRadius: 11, style: .continuous)
                    .stroke(Color.workoutHairline.opacity(0.4), lineWidth: 0.6)
                    .allowsHitTesting(false)
            }
            .contentShape(Rectangle())
            .simultaneousGesture(TapGesture().onEnded { focusedField.wrappedValue = focus })
    }
}

struct WorkoutLogEmptyRoutineRow: View {
    let splitTitle: String
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "plus.circle")
                .font(.title2.weight(.semibold))
                .foregroundStyle(Color.workoutAccent)

            VStack(alignment: .leading, spacing: 3) {
                Text("No workouts logged")
                    .font(.headline.weight(.semibold))
                    .foregroundStyle(Color.workoutCharcoal)
                Text(String.localizedStringWithFormat(
                    String(localized: String.LocalizationValue("Use + to pick %@ workouts for this day")),
                    LocalizedDisplayText.text(splitTitle)
                ))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(Color.workoutMutedText)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.workoutPanel.opacity(0.94), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay {
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .stroke(Color.workoutHairline.opacity(0.95), lineWidth: 1)
        }
        .shadow(color: shadowColor, radius: colorScheme == .light ? 0 : 10, x: 0, y: colorScheme == .light ? 0 : 5)
        .accessibilityElement(children: .combine)
    }

    private var shadowColor: Color {
        colorScheme == .light ? .clear : Color.black.opacity(0.16)
    }
}
