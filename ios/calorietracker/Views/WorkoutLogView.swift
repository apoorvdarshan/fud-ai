import SwiftUI
import UIKit

private enum WorkoutLogLayout {
    static let coordinateSpace = "fudai.workout-log.list"
}

private struct WorkoutLogCardFramePreferenceKey: PreferenceKey {
    static let defaultValue: [UUID: CGRect] = [:]

    static func reduce(value: inout [UUID: CGRect], nextValue: () -> [UUID: CGRect]) {
        value.merge(nextValue(), uniquingKeysWith: { _, latest in latest })
    }
}

/// The optional strength diary. Its information stays in `StrengthWorkoutStore`,
/// separate from the food diary, while the visual language is bridged through
/// Fud AI's existing workout theme tokens.
struct WorkoutLogView: View {
    @AppStorage("hideVoiceShortcut") private var hideVoiceShortcut = false
    @Environment(StrengthWorkoutStore.self) private var workoutStore
    @Environment(ImportedHealthWorkoutStore.self) private var importedHealthWorkoutStore
    @Environment(WeightStore.self) private var weightStore
    @Environment(ProfileStore.self) private var profileStore
    @AppStorage(WeightUnit.storageKey) private var weightUnitRaw = WeightUnit.lbs.rawValue
    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @AppStorage(OutdoorActivitySettings.enabledKey) private var walkRunQuickLogEnabled = false

    @State private var pickerRequest: WorkoutLogPickerRequest?
    @State private var outdoorActivitySheet: OutdoorActivityDurationSheet.ActivityKind?
    @State private var isCreateExercisePresented = false
    @State private var isCopySheetPresented = false
    @State private var isTextSheetPresented = false
    @State private var workoutInputUsesVoice = false
    @State private var voiceAssistant = VoiceAssistantController.shared
    @State private var restTimer = WorkoutRestTimerController.shared
    @State private var isRoutinesSheetPresented = false
    @State private var isSaveRoutinePresented = false
    @State private var routineName = ""
    @State private var selectedDetailItem: ExerciseLibraryItem?
    @State private var historyRequest: WorkoutLogExerciseHistoryRequest?

    @State private var isNoPerformedSetAlertPresented = false
    @State private var isCalculatingBurn = false
    @State private var workoutCardFrames: [UUID: CGRect] = [:]
    @State private var pendingWorkoutDeletion: StrengthPlannedExercise?
    /// The day reordering was started on; cleared when the day changes or
    /// fewer than two exercises remain (see `WorkoutLogReorderMode`).
    @State private var reorderingDateKey: String?
    @FocusState private var focusedSetField: WorkoutLogSetFocus?

    private var isWorkoutDeletionPresented: Binding<Bool> {
        Binding(
            get: { pendingWorkoutDeletion != nil },
            set: { presented in
                if !presented { pendingWorkoutDeletion = nil }
            }
        )
    }

    private var library: ExerciseLibraryService { workoutStore.exerciseLibrary }
    private let session: WorkoutLogSessionState
    private let embedsInNavigationStack: Bool
    private let onShowLibrary: (() -> Void)?

    init(
        session: WorkoutLogSessionState = WorkoutLogSessionState(),
        embedsInNavigationStack: Bool = true,
        onShowLibrary: (() -> Void)? = nil
    ) {
        self.session = session
        self.embedsInNavigationStack = embedsInNavigationStack
        self.onShowLibrary = onShowLibrary
    }

    private var selectedDate: Date {
        get { session.selectedDate }
        nonmutating set { session.selectedDate = newValue }
    }

    private var selectedDateBinding: Binding<Date> {
        Binding(
            get: { session.selectedDate },
            set: { session.selectedDate = $0 }
        )
    }

    private var selectedExercises: [StrengthPlannedExercise] {
        workoutStore.exercises(for: selectedDate)
    }

    private var selectedDateKey: String {
        StrengthWorkoutStore.dateKey(for: selectedDate)
    }

    /// Rest runs only on today's log, and only while the rest timer is on.
    private var isRestAvailable: Bool {
        workoutStore.preferences.restSeconds > 0 && Calendar.current.isDateInToday(selectedDate)
    }

    private var isReordering: Bool {
        WorkoutLogReorderMode.retainedDateKey(
            reorderingDateKey,
            selectedDateKey: selectedDateKey,
            exerciseCount: selectedExercises.count
        ) != nil
    }

    /// Clears the stored day once reordering no longer applies, so it does not
    /// come back when the user returns to that day or adds an exercise.
    private func endReorderingIfNeeded() {
        reorderingDateKey = WorkoutLogReorderMode.retainedDateKey(
            reorderingDateKey,
            selectedDateKey: selectedDateKey,
            exerciseCount: selectedExercises.count
        )
    }

    private var importedHealthWorkouts: [ImportedHealthWorkout] {
        importedHealthWorkoutStore.workouts(on: selectedDate)
    }

    private var weightUnit: WeightUnit {
        WeightUnit(rawValue: weightUnitRaw) ?? .lbs
    }

    private var completedSetCount: Int {
        // Match Delts: a set counts once reps are entered. Weight/RPE alone is
        // still a planned, incomplete set.
        selectedExercises.flatMap(\.sets).filter { !$0.reps.isEmpty }.count
    }

    private var completedRepCount: Int {
        selectedExercises.flatMap(\.sets).reduce(0) { $0 + (Int($1.reps) ?? 0) }
    }

    private var currentBodyWeightKg: Double {
        weightStore.latestEntry?.weightKg ?? profileStore.profile.weightKg
    }

    private var splitGroups: [StrengthWorkoutSplitGroup] {
        StrengthWorkoutSplitGroup.selectionGroups(
            for: workoutStore.preferences.split,
            availablePrimaryMuscles: library.availablePrimaryMuscles,
            availableSecondaryMuscles: library.availableSecondaryMuscles
        )
    }

    private var copyableDays: [WorkoutLogCopyDay] {
        workoutStore.previousPlanDates(before: selectedDate).map { date in
            WorkoutLogCopyDay(date: date, exercises: workoutStore.exercises(for: date))
        }
    }

    /// Match Home's nutrition diary: respond only to a deliberate horizontal flick.
    /// This is attached to summary/empty-state surfaces rather than exercise cards,
    /// preserving their native Save and Delete swipe actions.
    private var daySwipeGesture: some Gesture {
        DragGesture(minimumDistance: 24)
            .onEnded { value in
                guard let delta = WorkoutLogDaySwipeNavigation.dayDelta(for: value.translation) else { return }
                changeDay(by: delta)
            }
    }

    var body: some View {
        Group {
            if embedsInNavigationStack {
                NavigationStack {
                    workoutContent
                }
            } else {
                workoutContent
            }
        }
        .workoutScreen()
        // Observe theme changes without re-keying the selected diary day.
        .animation(.easeInOut(duration: 0.2), value: appThemeColorRaw)
        .alert(
            "Delete Workout Log?",
            isPresented: isWorkoutDeletionPresented,
            presenting: pendingWorkoutDeletion
        ) { exercise in
            Button("Cancel", role: .cancel) { pendingWorkoutDeletion = nil }
            Button("Delete", role: .destructive) {
                confirmWorkoutDeletion(exercise)
            }
        } message: { _ in
            Text("This removes the workout from your diary. Saved exercises are kept.")
        }
    }

    private var workoutContent: some View {
        ScrollViewReader { proxy in
                List {
                    Section {
                        WorkoutLogWeekStrip(
                            selectedDate: selectedDateBinding,
                            workoutCountForDate: workoutStore.workoutCount
                        )
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                        .listRowInsets(EdgeInsets())
                    }

                    Section {
                        WorkoutLogBurnHero(
                            workoutCount: selectedExercises.count,
                            setCount: completedSetCount,
                            repCount: completedRepCount,
                            caloriesBurned: workoutStore.caloriesBurned(on: selectedDate),
                            isCalculatingBurn: isCalculatingBurn,
                            calculateBurn: calculateBurn,
                            changeDay: { changeDay(by: $0) }
                        )
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                        .listRowInsets(EdgeInsets())
                    }

                    if !importedHealthWorkouts.isEmpty {
                        Section {
                            ImportedHealthWorkoutDaySection(workouts: importedHealthWorkouts)
                                .contentShape(Rectangle())
                                .simultaneousGesture(daySwipeGesture)
                                .listRowBackground(Color.clear)
                                .listRowSeparator(.hidden)
                                .listRowInsets(EdgeInsets())
                        }
                    }

                    Section {
                        if selectedExercises.isEmpty {
                            WorkoutLogEmptyRoutineRow(splitTitle: workoutStore.preferences.split.title)
                                .contentShape(Rectangle())
                                .simultaneousGesture(daySwipeGesture)
                                .listRowBackground(Color.clear)
                                .listRowSeparator(.hidden)
                                .listRowInsets(EdgeInsets(top: 7, leading: 0, bottom: 7, trailing: 0))
                        } else if isReordering {
                            let count = selectedExercises.count
                            ForEach(Array(selectedExercises.enumerated()), id: \.element.id) { index, exercise in
                                WorkoutLogReorderRow(
                                    exercise: exercise,
                                    position: index + 1,
                                    canMoveUp: index > 0,
                                    canMoveDown: index < count - 1,
                                    moveUp: { moveExercise(exercise, by: -1) },
                                    moveDown: { moveExercise(exercise, by: 1) }
                                )
                                .listRowBackground(Color.clear)
                                .listRowSeparator(.hidden)
                                .listRowInsets(EdgeInsets(top: 5, leading: 0, bottom: 5, trailing: 0))
                            }
                            // Long-press dragging is offered only here, so it never
                            // competes with set fields or swipe actions on normal cards.
                            .onMove { source, destination in
                                withAnimation(.snappy(duration: 0.25)) {
                                    workoutStore.moveExercises(fromOffsets: source, toOffset: destination, on: selectedDate)
                                }
                            }
                        } else {
                            let count = selectedExercises.count
                            ForEach(Array(selectedExercises.enumerated()), id: \.element.id) { index, exercise in
                                WorkoutLogExerciseCard(
                                    exercise: exercise,
                                    weightUnit: weightUnit,
                                    rpeScale: workoutStore.preferences.rpeScale,
                                    isSaved: workoutStore.savedExerciseIDs.contains(exercise.itemID),
                                    lastTimeSummary: workoutStore.lastExerciseLiftSummary(
                                        itemID: exercise.itemID,
                                        name: exercise.name,
                                        before: selectedDate,
                                        displayUnit: weightUnit
                                    ),
                                    focusedField: $focusedSetField,
                                    moveUp: index > 0 ? { moveExercise(exercise, by: -1) } : nil,
                                    moveDown: index < count - 1 ? { moveExercise(exercise, by: 1) } : nil,
                                    openDetail: {
                                        guard focusedSetField == nil else { return }
                                        selectedDetailItem = exercise.libraryItem
                                    },
                                    showHistory: {
                                        historyRequest = WorkoutLogExerciseHistoryRequest(
                                            itemID: exercise.itemID,
                                            name: exercise.name
                                        )
                                    },
                                    toggleSaved: {
                                        workoutStore.toggleSaved(exercise.itemID)
                                    },
                                    removeExercise: {
                                        requestWorkoutDeletion(exercise)
                                    },
                                    timerAction: { action in
                                        dismissSetKeyboard()
                                        workoutStore.updateTimer(action, exerciseID: exercise.id, on: selectedDate)
                                    },
                                    setEffort: { intensity in
                                        workoutStore.setTimerIntensity(intensity, exerciseID: exercise.id, on: selectedDate)
                                    },
                                    updateSetCount: { count in
                                        changeSetCount(count, exercise: exercise)
                                    },
                                    updateWeight: { setID, value in
                                        workoutStore.updateSet(
                                            exerciseID: exercise.id,
                                            setID: setID,
                                            on: selectedDate,
                                            weight: value,
                                            weightUnit: weightUnit
                                        )
                                    },
                                    updateReps: { setID, value in
                                        logReps(value, setID: setID, exercise: exercise)
                                    },
                                    updateRPE: { setID, value in
                                        workoutStore.updateSet(
                                            exerciseID: exercise.id,
                                            setID: setID,
                                            on: selectedDate,
                                            rpe: value
                                        )
                                    },
                                    updateDistance: { meters in
                                        workoutStore.setDistance(meters, exerciseID: exercise.id, on: selectedDate)
                                    },
                                    updateSeconds: { seconds in
                                        workoutStore.setTimerSeconds(seconds, exerciseID: exercise.id, on: selectedDate)
                                    },
                                    restingSetID: restTimer.timer?.exerciseID == exercise.id ? restTimer.timer?.setID : nil,
                                    startRest: isRestAvailable ? { setID in
                                        startRest(after: setID, in: exercise)
                                    } : nil
                                )
                                .background {
                                    GeometryReader { geometry in
                                        Color.clear
                                            .allowsHitTesting(false)
                                            .preference(
                                                key: WorkoutLogCardFramePreferenceKey.self,
                                                value: [
                                                    exercise.id: geometry.frame(
                                                        in: .named(WorkoutLogLayout.coordinateSpace)
                                                    )
                                                ]
                                            )
                                    }
                                }
                                .id(exercise.id)
                                .listRowBackground(Color.clear)
                                .listRowSeparator(.hidden)
                                .listRowInsets(EdgeInsets(top: 7, leading: 0, bottom: 7, trailing: 0))
                                .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                    Button {
                                        requestWorkoutDeletion(exercise)
                                    } label: {
                                        Label("Delete", systemImage: "trash.fill")
                                    }
                                    .tint(Color(red: 0.58, green: 0.10, blue: 0.08))

                                    Button {
                                        workoutStore.toggleSaved(exercise.itemID)
                                    } label: {
                                        let isSaved = workoutStore.savedExerciseIDs.contains(exercise.itemID)
                                        Label(
                                            isSaved ? "Unsave" : "Save",
                                            systemImage: isSaved ? "bookmark.slash.fill" : "bookmark.fill"
                                        )
                                    }
                                    .tint(Color(red: 0.18, green: 0.42, blue: 0.16))
                                }
                            }
                        }
                    } header: {
                        // Where a long button text leaves no room, the number goes under the day, then the button under both.
                        ViewThatFits(in: .horizontal) {
                            HStack(spacing: 10) {
                                dayTitleAndCount
                                reorderButton
                            }
                            HStack(spacing: 10) {
                                VStack(alignment: .leading, spacing: 0) { dayTitleAndCount }
                                reorderButton
                            }
                            VStack(alignment: .trailing, spacing: 4) {
                                HStack(spacing: 10) { dayTitleAndCount }
                                reorderButton
                            }
                        }
                        .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                        .textCase(nil)
                        .listRowInsets(EdgeInsets(top: 8, leading: 0, bottom: 4, trailing: 0))
                        .contentShape(Rectangle())
                        .simultaneousGesture(daySwipeGesture)
                    }
                }
                .coordinateSpace(name: WorkoutLogLayout.coordinateSpace)
                .scrollContentBackground(.hidden)
                .background(Color.workoutBackground.ignoresSafeArea())
                .listSectionSpacing(8)
                .scrollDismissesKeyboard(.interactively)
                .contentMargins(.top, 4, for: .scrollContent)
                .contentMargins(.bottom, voiceAssistant.isActive || hideVoiceShortcut ? 96 : 168, for: .scrollContent)
                // Pinned below the navigation bar so it stays visible above the
                // keyboard while the next set is being typed.
                .safeAreaInset(edge: .top, spacing: 0) {
                    if let timer = restTimer.timer {
                        WorkoutRestTimerBar(
                            timer: timer,
                            onExtend: { restTimer.extend() },
                            onSkip: { restTimer.skip() }
                        )
                        .padding(.horizontal, 16)
                        .padding(.top, 4)
                        .padding(.bottom, 8)
                        .transition(.move(edge: .top).combined(with: .opacity))
                    }
                }
                .animation(.snappy(duration: 0.25), value: restTimer.timer == nil)
                .animation(.snappy, value: selectedDate)
                .onPreferenceChange(WorkoutLogCardFramePreferenceKey.self) { frames in
                    workoutCardFrames = frames
                }
                .simultaneousGesture(
                    SpatialTapGesture(
                        coordinateSpace: .named(WorkoutLogLayout.coordinateSpace)
                    )
                        .onEnded { value in
                            guard WorkoutLogKeyboardDismissal.shouldDismiss(
                                at: value.location,
                                cardFrames: Array(workoutCardFrames.values)
                            ) else { return }
                            dismissSetKeyboard()
                        }
                )
                .onChange(of: selectedDateKey) { _, _ in endReorderingIfNeeded() }
                .onChange(of: selectedExercises.count) { _, _ in endReorderingIfNeeded() }
                .onChange(of: focusedSetField) { oldValue, newValue in
                    guard let setID = newValue?.setID,
                          setID != oldValue?.setID
                    else { return }

                    revealFocusedSet(setID, in: proxy)
                }
                .onChange(of: restTimer.timer == nil) { _, _ in
                    // Filling the first reps starts rest and inserts a pinned bar.
                    // Reposition the edit row in the newly shortened viewport.
                    if let id = focusedSetField?.setID { revealFocusedSet(id, in: proxy) }
                }
                .overlay(alignment: .bottomTrailing) {
                    if focusedSetField == nil {
                        VStack(spacing: 12) {
                            if !voiceAssistant.isActive, !hideVoiceShortcut {
                                VoiceAssistantHomeButton(controller: voiceAssistant)
                            }
                            addExerciseMenu
                        }
                        .padding(24)
                        .simultaneousGesture(
                            TapGesture().onEnded(dismissSetKeyboard)
                        )
                    }
                }
                .safeAreaInset(edge: .bottom, spacing: 0) {
                    if focusedSetField != nil {
                        HStack {
                            Spacer()
                            Button("Done", action: dismissSetKeyboard)
                                .padding(.horizontal, 12)
                                .frame(minHeight: 44)
                                .accessibilityIdentifier("workouts.keyboard.done")
                        }
                        .padding(.horizontal, 10)
                        .background(Color.workoutBackground)
                    }
                }
            }
            // Keep the chrome quiet: the date strip and burn calculator lead.
            .navigationTitle("")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar(.visible, for: .navigationBar)
            .toolbar {
                if let onShowLibrary {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button {
                            guard focusedSetField == nil else {
                                dismissSetKeyboard()
                                return
                            }
                            onShowLibrary()
                        } label: {
                            Image(systemName: "dumbbell.fill")
                                .font(.system(size: 18, weight: .bold))
                        }
                        .tint(Color.workoutAccent)
                        .accessibilityLabel("Exercise library")
                        .accessibilityHint("Switches back to the workout library")
                    }
                }


            }
            .navigationDestination(item: $selectedDetailItem) { item in
                ExerciseLibraryDetailView(item: item)
            }
            .alert("Log a workout first", isPresented: $isNoPerformedSetAlertPresented) {
                Button("OK", role: .cancel) {}
            } message: {
                Text("Stop and save an exercise timer, or enter reps for a strength exercise on \(selectedDateTitle), before calculating workout calories.")
            }
            .sheet(item: $pickerRequest) { request in
                WorkoutLogExercisePickerSheet(
                    request: request,
                    selectedDate: selectedDate,
                    onDone: { pickerRequest = nil }
                )
                .presentationDetents([.large])
                .presentationDragIndicator(.visible)
            }
            .sheet(isPresented: $isCreateExercisePresented) {
                UserExerciseEditorView()
            }
            .sheet(isPresented: $isRoutinesSheetPresented) {
                WorkoutRoutinesSheet(
                    onApply: { routine in
                        workoutStore.applyRoutine(routine.id, to: selectedDate)
                        isRoutinesSheetPresented = false
                    },
                    onClose: { isRoutinesSheetPresented = false }
                )
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
            }
            .alert("Save Routine", isPresented: $isSaveRoutinePresented) {
                TextField("Routine name", text: $routineName)
                Button("Cancel", role: .cancel) {}
                Button("Save") {
                    workoutStore.saveRoutine(named: routineName, from: selectedDate)
                }
                .disabled(StrengthWorkoutRoutinePlanner.sanitizedName(routineName).isEmpty)
            } message: {
                Text("Saves this day's exercises with their planned sets, reps and weights.")
            }
            .sheet(isPresented: $isCopySheetPresented) {
                WorkoutLogCopySheet(
                    days: copyableDays,
                    targetTitle: selectedDateTitle,
                    onCopy: { sourceDate, includeSetDetails in
                        workoutStore.copyPlan(from: sourceDate, to: selectedDate, includeSetDetails: includeSetDetails)
                        isCopySheetPresented = false
                    },
                    onClose: { isCopySheetPresented = false }
                )
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
            }
            .sheet(item: $historyRequest) { request in
                WorkoutLogExerciseHistorySheet(
                    request: request,
                    selectedDate: selectedDate,
                    weightUnit: weightUnit,
                    history: workoutStore.exerciseLiftHistory(
                        itemID: request.itemID,
                        name: request.name,
                        before: selectedDate
                    ),
                    onClose: { historyRequest = nil }
                )
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
            }
            .sheet(item: $outdoorActivitySheet) { activity in
                OutdoorActivityDurationSheet(activity: activity) { minutes, intensity in
                    logQuickOutdoorActivity(activity, minutes: minutes, intensity: intensity)
                }
            }
        }

    private var addExerciseMenu: some View {
        Menu {
            Button { workoutInputUsesVoice = false; isTextSheetPresented = true } label: {
                Label("Text", systemImage: "text.bubble")
            }
            Button { workoutInputUsesVoice = true; isTextSheetPresented = true } label: {
                Label("Voice", systemImage: "mic")
            }
            Section {
                Button {
                    pickerRequest = WorkoutLogPickerRequest(context: .saved, initialSource: .saved)
                } label: {
                    WorkoutLogPickerContextMenuLabel(context: .saved)
                }

                Button {
                    isCreateExercisePresented = true
                } label: {
                    Label("Create exercise", systemImage: "plus.circle")
                }

                Button {
                    isCopySheetPresented = true
                } label: {
                    Label("Copy from day", systemImage: "calendar.badge.plus")
                }

                Button {
                    isRoutinesSheetPresented = true
                } label: {
                    Label("Start from routine", systemImage: "list.bullet.rectangle.portrait")
                }

                if !selectedExercises.isEmpty {
                    Button {
                        routineName = ""
                        isSaveRoutinePresented = true
                    } label: {
                        Label("Save as routine", systemImage: "square.and.arrow.down")
                    }
                }

                if walkRunQuickLogEnabled {
                    Button {
                        outdoorActivitySheet = .walking
                    } label: {
                        Label("Walking", systemImage: "figure.walk")
                    }
                    Button {
                        outdoorActivitySheet = .running
                    } label: {
                        Label("Running", systemImage: "figure.run")
                    }
                }

                if splitGroups.isEmpty {
                    Button {
                        pickerRequest = WorkoutLogPickerRequest(context: .all, initialSource: .dataset)
                    } label: {
                        WorkoutLogPickerContextMenuLabel(context: .all)
                    }
                } else {
                    ForEach(splitGroups) { group in
                        Button {
                            pickerRequest = WorkoutLogPickerRequest(
                                context: WorkoutLogPickerContext(title: group.title, displayTitle: group.localizedTitle, muscles: group.muscles),
                                initialSource: .dataset
                            )
                        } label: {
                            WorkoutLogPickerContextMenuLabel(
                                context: WorkoutLogPickerContext(title: group.title, displayTitle: group.localizedTitle, muscles: group.muscles)
                            )
                        }
                    }
                }
            }
        } label: {
            Image(systemName: "plus")
                .font(.system(size: 26, weight: .semibold))
                .foregroundStyle(AppColors.onCalorie)
                .frame(width: 60, height: 60)
                .background(Color.workoutAccent, in: Circle())
        }
        .tint(Color.workoutAccent)
        .accessibilityLabel("Add workout")
        .popover(isPresented: $isTextSheetPresented, arrowEdge: .bottom) {
            WorkoutTextView(selectedDate: selectedDate, unit: weightUnit, bodyWeightKg: currentBodyWeightKg,
                onAdded: { selectedDate = $0 }, startsWithVoice: workoutInputUsesVoice)
                .presentationCompactAdaptation(.popover)
        }
    }

    @ViewBuilder
    private var dayTitleAndCount: some View {
        AppSectionTitle(selectedDateTitle)
            .foregroundStyle(Color.primary)
        Text(workoutCountText(selectedExercises.count))
            .font(.system(.footnote, design: .rounded))
            .foregroundStyle(Color.secondary)
            .lineLimit(1)
            .layoutPriority(1)
    }

    /// A labeled header button rather than a hidden long-press drag keeps reordering discoverable.
    @ViewBuilder
    private var reorderButton: some View {
        if selectedExercises.count > 1 {
            AppChip(
                title: isReordering ? String(localized: "Done") : String(localized: "Reorder"),
                systemImage: isReordering ? "checkmark" : "arrow.up.arrow.down",
                isSelected: isReordering
            ) {
                dismissSetKeyboard()
                withAnimation(.snappy(duration: 0.25)) {
                    reorderingDateKey = isReordering ? nil : selectedDateKey
                }
            }
            .layoutPriority(1)
            .accessibilityIdentifier("workout.log.reorder")
        }
    }

    private func moveExercise(_ exercise: StrengthPlannedExercise, by offset: Int) {
        withAnimation(.snappy(duration: 0.25)) {
            workoutStore.moveExercise(exercise.id, by: offset, on: selectedDate)
        }
        AppHaptics.impact(.light)
    }

    private var selectedDateTitle: String {
        if Calendar.current.isDateInToday(selectedDate) { return String(localized: "Today") }
        if Calendar.current.isDateInTomorrow(selectedDate) { return String(localized: "Tomorrow") }
        if Calendar.current.isDateInYesterday(selectedDate) { return String(localized: "Yesterday") }
        return selectedDate.formatted(.dateTime.weekday(.wide).month(.abbreviated).day())
    }

    private func workoutCountText(_ count: Int) -> String {
        String(localized: "\(count) workouts")
    }

    /// Logging a set (its reps first filled in) on today's log starts the rest
    /// countdown; clearing a logged set's reps and typing them again does not.
    private func logReps(_ value: String, setID: UUID, exercise: StrengthPlannedExercise) {
        let previousReps = currentReps(setID: setID, exerciseID: exercise.id)
        workoutStore.updateSet(exerciseID: exercise.id, setID: setID, on: selectedDate, reps: value)
        guard WorkoutRestTimer.shouldStart(
            previousReps: previousReps,
            newReps: currentReps(setID: setID, exerciseID: exercise.id),
            restSeconds: workoutStore.preferences.restSeconds,
            isToday: Calendar.current.isDateInToday(selectedDate),
            alreadyRested: restTimer.hasRested(setID: setID)
        ) else { return }
        startRest(after: setID, in: exercise)
    }

    private func currentReps(setID: UUID, exerciseID: UUID) -> String {
        selectedExercises.first { $0.id == exerciseID }?.sets.first { $0.id == setID }?.reps ?? ""
    }

    /// On today's log, adding a set with the stepper finishes the previous set
    /// and starts its rest.
    private func changeSetCount(_ count: Int, exercise: StrengthPlannedExercise) {
        let before = currentSets(exerciseID: exercise.id)
        workoutStore.setSetCount(count, exerciseID: exercise.id, on: selectedDate)
        guard let setID = WorkoutRestTimer.setFinishedByAddingSets(
            before: before,
            after: currentSets(exerciseID: exercise.id),
            restSeconds: workoutStore.preferences.restSeconds,
            isToday: Calendar.current.isDateInToday(selectedDate),
            running: restTimer.timer
        ) else { return }
        startRest(after: setID, in: exercise)
    }

    private func currentSets(exerciseID: UUID) -> [StrengthPlannedSet] {
        selectedExercises.first { $0.id == exerciseID }?.sets ?? []
    }

    private func startRest(after setID: UUID, in exercise: StrengthPlannedExercise) {
        restTimer.start(
            exerciseID: exercise.id,
            setID: setID,
            exerciseName: exercise.name,
            durationSeconds: workoutStore.preferences.restSeconds
        )
    }

    private func changeDay(by delta: Int) {
        guard focusedSetField == nil,
              session.moveSelectedDay(by: delta)
        else { return }
        AppHaptics.impact(.light)
    }

    private func logQuickOutdoorActivity(
        _ activity: OutdoorActivityDurationSheet.ActivityKind,
        minutes: Int,
        intensity: StrengthWorkoutIntensity
    ) {
        guard minutes > 0 else { return }
        let exerciseID = activity == .walking
            ? OutdoorActivitySettings.walkingExerciseID
            : OutdoorActivitySettings.runningExerciseID
        guard let item = library.exercises.first(where: { $0.id == exerciseID }) else { return }

        workoutStore.logQuickCardio(item, minutes: minutes, on: selectedDate, intensity: intensity)
        if let estimate = StrengthWorkoutBurnEstimator.estimate(
            exercises: workoutStore.exercises(for: selectedDate),
            bodyWeightKg: currentBodyWeightKg,
            defaultWeightUnit: weightUnit,
            defaultRPEScale: workoutStore.preferences.rpeScale
        ) {
            _ = workoutStore.upsertCalculatedWorkout(
                on: selectedDate,
                caloriesBurned: estimate.calories,
                weightUnit: weightUnit
            )
        }
        AppHaptics.impact(.medium)
    }

    private func calculateBurn() {
        guard !isCalculatingBurn else { return }

        dismissSetKeyboard()

        guard StrengthWorkoutBurnEstimator.estimate(
            exercises: selectedExercises,
            bodyWeightKg: currentBodyWeightKg,
            defaultWeightUnit: weightUnit,
            defaultRPEScale: workoutStore.preferences.rpeScale
        ) != nil else {
            isNoPerformedSetAlertPresented = true
            return
        }

        let calculationDate = selectedDate
        let calculationWeightUnit = weightUnit
        isCalculatingBurn = true
        AppHaptics.impact(.medium)

        Task { @MainActor in
            // Keep the local calculation state visible long enough to read rather
            // than flashing past between two rendered frames.
            try? await Task.sleep(for: .milliseconds(450))

            // Use the same saved timer/set state that the store snapshots below.
            // A timer may have been resumed or discarded during the animation.
            guard let estimate = StrengthWorkoutBurnEstimator.estimate(
                exercises: workoutStore.exercises(for: calculationDate),
                bodyWeightKg: currentBodyWeightKg,
                defaultWeightUnit: calculationWeightUnit,
                defaultRPEScale: workoutStore.preferences.rpeScale
            ) else {
                isCalculatingBurn = false
                isNoPerformedSetAlertPresented = true
                return
            }

            withAnimation(.snappy(duration: 0.25)) {
                _ = workoutStore.upsertCalculatedWorkout(
                    on: calculationDate,
                    caloriesBurned: estimate.calories,
                    weightUnit: calculationWeightUnit
                )
            }
            isCalculatingBurn = false
        }
    }

    private func dismissKeyboard() {
        UIApplication.shared.sendAction(
            #selector(UIResponder.resignFirstResponder),
            to: nil,
            from: nil,
            for: nil
        )
    }

    private func dismissSetKeyboard() {
        guard focusedSetField != nil else { return }
        focusedSetField = nil
        dismissKeyboard()
    }

    private func revealFocusedSet(_ id: UUID, in proxy: ScrollViewProxy) {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
            guard focusedSetField?.setID == id else { return }
            withAnimation(.snappy(duration: 0.25)) {
                proxy.scrollTo(id, anchor: .center)
            }
        }
    }

    private func requestWorkoutDeletion(_ exercise: StrengthPlannedExercise) {
        dismissSetKeyboard()
        pendingWorkoutDeletion = exercise
    }

    private func confirmWorkoutDeletion(_ exercise: StrengthPlannedExercise) {
        workoutStore.removeExercise(exercise.id, on: selectedDate)
        pendingWorkoutDeletion = nil
    }
}
