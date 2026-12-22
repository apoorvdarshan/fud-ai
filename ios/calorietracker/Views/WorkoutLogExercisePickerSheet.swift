import SwiftUI
import UIKit

// MARK: - Exercise picker

enum WorkoutLogPickerSource: String, CaseIterable, Identifiable {
    case dataset = "Dataset"
    case saved = "Saved"
    /// Exercises the user created themselves.
    case mine = "Mine"

    var id: String { rawValue }

    var title: String {
        switch self {
        case .dataset: return String(localized: "Dataset")
        case .saved: return String(localized: "Saved")
        case .mine: return String(localized: "Mine")
        }
    }

    func includes(itemID: String, savedIDs: Set<String>) -> Bool {
        switch self {
        case .dataset: return true
        case .saved: return savedIDs.contains(itemID)
        case .mine: return UserExercise.isUserExercise(itemID)
        }
    }
}

struct WorkoutLogPickerContext: Hashable {
    static let all = WorkoutLogPickerContext(title: "All Workouts", displayTitle: String(localized: "All Exercises"), muscles: [])
    static let saved = WorkoutLogPickerContext(title: "Saved", displayTitle: String(localized: "Saved"), muscles: [])

    /// Stays English: saved filters and icons are looked up by it.
    let title: String
    let displayTitle: String
    let muscles: Set<String>

    var id: String { title }
}

struct WorkoutLogPickerRequest: Identifiable {
    let id = UUID()
    let context: WorkoutLogPickerContext
    let initialSource: WorkoutLogPickerSource
}

struct WorkoutLogPickerContextMenuLabel: View {
    let context: WorkoutLogPickerContext

    var body: some View {
        if context.id == WorkoutLogPickerContext.saved.id {
            Label(context.displayTitle, systemImage: "bookmark.fill")
        } else {
            Label(
                context.displayTitle,
                image: MuscleGlyphAsset.name(title: context.title, muscles: context.muscles)
            )
        }
    }
}

private struct WorkoutLogPickerFilterState: Codable, Equatable {
    var searchText = ""
    var levels: Set<String> = []
    var equipment: Set<String> = []
    var primaryMuscles: Set<String> = []
    var secondaryMuscles: Set<String> = []
    var forces: Set<String> = []
    var mechanics: Set<String> = []
    var categories: Set<String> = []
    var sort: ExerciseLibrarySort = .name
}

private enum WorkoutLogPickerFilterStateStore {
    static func load(contextID: String) -> WorkoutLogPickerFilterState {
        guard let data = UserDefaults.standard.data(forKey: key(contextID)),
              let state = try? JSONDecoder().decode(WorkoutLogPickerFilterState.self, from: data)
        else { return WorkoutLogPickerFilterState() }
        return state
    }

    static func save(_ state: WorkoutLogPickerFilterState, contextID: String) {
        guard let data = try? JSONEncoder().encode(state) else { return }
        UserDefaults.standard.set(data, forKey: key(contextID))
    }

    private static func key(_ contextID: String) -> String {
        "fudai.workouts.picker.filter.v1.\(contextID)"
    }
}

private struct WorkoutPickerEditingExerciseRequest: Identifiable {
    let id: String
}

struct WorkoutLogExercisePickerSheet: View {
    @Environment(StrengthWorkoutStore.self) private var workoutStore
    let request: WorkoutLogPickerRequest
    let selectedDate: Date
    let onDone: () -> Void

    @AppStorage("fudai.workouts.picker.source.v1") private var sourceRaw = WorkoutLogPickerSource.dataset.rawValue
    @State private var searchText = ""
    @State private var debouncedSearchText = ""
    @State private var displayExercises: [ExerciseLibraryItem] = []
    @State private var searchDebounceTask: Task<Void, Never>?
    @State private var filterPersistTask: Task<Void, Never>?
    @State private var selectedLevels: Set<String> = []
    @State private var selectedEquipment: Set<String> = []
    @State private var selectedPrimaryMuscles: Set<String> = []
    @State private var selectedSecondaryMuscles: Set<String> = []
    @State private var selectedForces: Set<String> = []
    @State private var selectedMechanics: Set<String> = []
    @State private var selectedCategories: Set<String> = []
    @State private var selectedSort: ExerciseLibrarySort = .name
    @State private var previewItem: ExerciseLibraryItem?
    @State private var isCreateExercisePresented = false
    @State private var editingExerciseRequest: WorkoutPickerEditingExerciseRequest?

    private var library: ExerciseLibraryService { workoutStore.exerciseLibrary }

    init(request: WorkoutLogPickerRequest, selectedDate: Date, onDone: @escaping () -> Void) {
        self.request = request
        self.selectedDate = selectedDate
        self.onDone = onDone
        let state = WorkoutLogPickerFilterStateStore.load(contextID: request.context.id)
        _searchText = State(initialValue: state.searchText)
        _debouncedSearchText = State(initialValue: state.searchText)
        _selectedLevels = State(initialValue: state.levels)
        _selectedEquipment = State(initialValue: state.equipment)
        _selectedPrimaryMuscles = State(initialValue: state.primaryMuscles)
        _selectedSecondaryMuscles = State(initialValue: state.secondaryMuscles)
        _selectedForces = State(initialValue: state.forces)
        _selectedMechanics = State(initialValue: state.mechanics)
        _selectedCategories = State(initialValue: state.categories)
        _selectedSort = State(initialValue: state.sort)
    }

    private var isSavedContext: Bool {
        request.context.id == WorkoutLogPickerContext.saved.id
    }

    private var showsSourcePicker: Bool { !isSavedContext }

    private var source: WorkoutLogPickerSource {
        isSavedContext ? .saved : (WorkoutLogPickerSource(rawValue: sourceRaw) ?? .dataset)
    }

    private var sourceBinding: Binding<WorkoutLogPickerSource> {
        Binding(
            get: { source },
            set: { sourceRaw = $0.rawValue }
        )
    }

    private var hidesPrimaryFilter: Bool {
        (workoutStore.preferences.split == .fullBody || workoutStore.preferences.split == .custom)
            && !request.context.muscles.isEmpty
    }

    private var filterState: WorkoutLogPickerFilterState {
        WorkoutLogPickerFilterState(
            searchText: searchText,
            levels: selectedLevels,
            equipment: selectedEquipment,
            primaryMuscles: selectedPrimaryMuscles,
            secondaryMuscles: selectedSecondaryMuscles,
            forces: selectedForces,
            mechanics: selectedMechanics,
            categories: selectedCategories,
            sort: selectedSort
        )
    }

    private var hasActiveFilters: Bool {
        !searchText.isEmpty
            || !selectedLevels.isEmpty
            || !selectedEquipment.isEmpty
            || !selectedPrimaryMuscles.isEmpty
            || !selectedSecondaryMuscles.isEmpty
            || !selectedForces.isEmpty
            || !selectedMechanics.isEmpty
            || !selectedCategories.isEmpty
            || selectedSort != .name
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    if showsSourcePicker {
                        Picker("Source", selection: sourceBinding) {
                            ForEach(WorkoutLogPickerSource.allCases) { source in
                                Text(source.title).tag(source)
                            }
                        }
                        .pickerStyle(.segmented)
                        .listRowInsets(EdgeInsets(top: 0, leading: 20, bottom: 4, trailing: 20))
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                    }

                    filterStrip
                        .listRowInsets(EdgeInsets(top: 0, leading: 20, bottom: 6, trailing: 20))
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)

                    resultsHeader
                        .listRowInsets(EdgeInsets(top: 0, leading: 20, bottom: 10, trailing: 20))
                        .listRowBackground(Color.clear)
                        .listRowSeparator(.hidden)
                }

                Section {
                    if displayExercises.isEmpty {
                        VStack(alignment: .leading, spacing: 12) {
                            Text(emptyStateMessage)
                                .foregroundStyle(Color.workoutMutedText)
                            if source != .saved {
                                Button {
                                    isCreateExercisePresented = true
                                } label: {
                                    Label("Create exercise", systemImage: "plus.circle.fill")
                                        .font(.subheadline.weight(.semibold))
                                }
                                .buttonStyle(.borderless)
                                .foregroundStyle(Color.workoutAccent)
                            }
                        }
                        .listRowBackground(Color.workoutPanel.opacity(0.22))
                    } else {
                        ForEach(displayExercises.prefix(120)) { item in
                            WorkoutLogPickerRow(
                                item: item,
                                isSelected: workoutStore.containsExercise(item.id, on: selectedDate),
                                isSaved: workoutStore.savedExerciseIDs.contains(item.id),
                                action: {
                                    workoutStore.toggleExercise(item, on: selectedDate)
                                },
                                toggleSaved: {
                                    workoutStore.toggleSaved(item.id)
                                },
                                previewAction: {
                                    dismissKeyboard()
                                    previewItem = item
                                }
                            )
                            .listRowBackground(
                                Color.workoutPanel.opacity(workoutStore.containsExercise(item.id, on: selectedDate) ? 0.28 : 0.18)
                            )
                            .swipeActions(edge: .leading, allowsFullSwipe: true) {
                                bookmarkSwipe(for: item)
                            }
                            .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                bookmarkSwipe(for: item)
                            }
                        }
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .listStyle(.plain)
            .contentMargins(.top, 0, for: .scrollContent)
            .background(Color.workoutBackground)
            .scrollDismissesKeyboard(.immediately)
            .contentShape(Rectangle())
            .onTapGesture {
                dismissKeyboard()
            }
            .searchable(text: $searchText, placement: .navigationBarDrawer(displayMode: .always), prompt: "Search workouts")
            .listSectionSpacing(0)
            .navigationTitle("Add \(request.context.displayTitle)")
            .navigationBarTitleDisplayMode(.inline)
            .navigationDestination(item: $previewItem) { item in
                ExerciseLibraryDetailView(
                    item: item,
                    onEdit: UserExercise.isUserExercise(item.id) ? {
                        previewItem = nil
                        editingExerciseRequest = WorkoutPickerEditingExerciseRequest(id: item.id)
                    } : nil
                )
                    .safeAreaInset(edge: .bottom, spacing: 0) {
                        WorkoutLogPreviewActionBar(
                            isSelected: workoutStore.containsExercise(item.id, on: selectedDate),
                            action: {
                                guard libraryItemStillExists(item.id) else {
                                    previewItem = nil
                                    return
                                }
                                if let fresh = workoutStore.exerciseLibrary.exercises.first(where: { $0.id == item.id }) {
                                    workoutStore.toggleExercise(fresh, on: selectedDate)
                                }
                            }
                        )
                    }
            }
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    if source != .saved {
                        Button {
                            isCreateExercisePresented = true
                        } label: {
                            Image(systemName: "plus")
                        }
                        .accessibilityLabel("Create exercise")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done", action: onDone)
                        .font(.headline.weight(.heavy))
                        .foregroundStyle(Color.workoutAccent)
                }
            }
            .sheet(isPresented: $isCreateExercisePresented) {
                UserExerciseEditorView { item in
                    workoutStore.toggleExercise(item, on: selectedDate)
                }
            }
            .sheet(item: $editingExerciseRequest) { request in
                UserExerciseEditorView(
                    existingItemID: request.id,
                    onSaved: { saved in
                        refreshDisplayExercises()
                        if previewItem?.id == saved.id {
                            previewItem = saved
                        }
                    },
                    onDeleted: {
                        if previewItem?.id == request.id {
                            previewItem = nil
                        }
                        refreshDisplayExercises()
                    }
                )
            }
            .keepsWorkoutLogToolbarDuringSearch()
        }
        .onAppear {
            refreshDisplayExercises()
            normalizePrimaryFilterSelection()
            normalizeEquipmentFilterSelection()
        }
        .onDisappear {
            filterPersistTask?.cancel()
            WorkoutLogPickerFilterStateStore.save(filterState, contextID: request.context.id)
        }
        .onChange(of: searchText) { _, newValue in
            WorkoutSearchDebounce.schedule(task: &searchDebounceTask) {
                debouncedSearchText = newValue
                refreshDisplayExercises()
            }
            scheduleFilterPersist()
        }
        .onChange(of: selectedLevels) { _, _ in refreshDisplayExercises(); scheduleFilterPersist() }
        .onChange(of: selectedEquipment) { _, _ in refreshDisplayExercises(); scheduleFilterPersist() }
        .onChange(of: selectedPrimaryMuscles) { _, _ in refreshDisplayExercises(); scheduleFilterPersist() }
        .onChange(of: selectedSecondaryMuscles) { _, _ in refreshDisplayExercises(); scheduleFilterPersist() }
        .onChange(of: selectedForces) { _, _ in refreshDisplayExercises(); scheduleFilterPersist() }
        .onChange(of: selectedMechanics) { _, _ in refreshDisplayExercises(); scheduleFilterPersist() }
        .onChange(of: selectedCategories) { _, _ in refreshDisplayExercises(); scheduleFilterPersist() }
        .onChange(of: selectedSort) { _, _ in refreshDisplayExercises(); scheduleFilterPersist() }
        .onChange(of: sourceRaw) { _, _ in refreshDisplayExercises() }
        .onChange(of: request.context.muscles) {
            refreshDisplayExercises()
            normalizePrimaryFilterSelection()
        }
        .onChange(of: hidesPrimaryFilter) {
            normalizePrimaryFilterSelection()
        }
        .onChange(of: availableEquipment) {
            normalizeEquipmentFilterSelection()
            refreshDisplayExercises()
        }
        .onChange(of: workoutStore.savedExerciseIDs) { _, _ in refreshDisplayExercises() }
        .onChange(of: userExercisesFingerprint) { _, _ in refreshDisplayExercises() }
    }

    private var userExercisesFingerprint: String {
        workoutStore.userExercises.map {
            "\($0.itemID)|\($0.name)|\($0.imagePaths.joined(separator: ","))"
        }.joined(separator: ";")
    }

    private var emptyStateMessage: LocalizedStringKey {
        if source == .saved { return "No saved workouts yet." }
        if source == .mine && workoutStore.userExercises.isEmpty { return "No custom exercises yet." }
        return "No matching exercises."
    }

    private func libraryItemStillExists(_ itemID: String) -> Bool {
        workoutStore.exerciseLibrary.exercises.contains { $0.id == itemID }
    }

    private func refreshDisplayExercises() {
        // The profile equipment preference scopes the catalog, but must not hide the
        // user's own exercises (often "Unspecified" equipment) in the Mine list.
        let implicitEquipment: Set<String> = source == .mine ? [] : Set(availableEquipment)
        let effectiveEquipment = selectedEquipment.isEmpty
            ? implicitEquipment
            : selectedEquipment
        let filtered = library.filtered(
            levels: selectedLevels,
            rawEquipment: effectiveEquipment,
            primaryMuscles: selectedPrimaryMuscles,
            secondaryMuscles: selectedSecondaryMuscles,
            forces: selectedForces,
            mechanics: selectedMechanics,
            categories: selectedCategories,
            sort: selectedSort,
            searchText: debouncedSearchText
        )

        displayExercises = filtered.filter { item in
            let matchesContext = request.context.muscles.isEmpty
                || item.primaryMuscles.contains(where: request.context.muscles.contains)
                || item.secondaryMuscles.contains(where: request.context.muscles.contains)
            let matchesSource = source.includes(itemID: item.id, savedIDs: workoutStore.savedExerciseIDs)
            return matchesContext && matchesSource
        }
    }

    private func scheduleFilterPersist() {
        let snapshot = filterState
        let contextID = request.context.id
        WorkoutSearchDebounce.schedule(
            task: &filterPersistTask,
            delayNanoseconds: WorkoutSearchDebounce.persistDelayNanoseconds
        ) {
            WorkoutLogPickerFilterStateStore.save(snapshot, contextID: contextID)
        }
    }

    private func bookmarkSwipe(for item: ExerciseLibraryItem) -> some View {
        Button {
            workoutStore.toggleSaved(item.id)
        } label: {
            let isSaved = workoutStore.savedExerciseIDs.contains(item.id)
            Label(
                isSaved ? "Unsave" : "Save",
                systemImage: isSaved ? "bookmark.slash.fill" : "bookmark.fill"
            )
        }
        .tint(Color.workoutAccent)
    }

    private var resultsHeader: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 2) {
                Text("\(displayExercises.count) exercises")
                    .font(.headline.weight(.semibold))
                    .foregroundStyle(Color.workoutCharcoal)
                    .textCase(nil)

                Text(selectedSort.title)
                    .font(.caption)
                    .foregroundStyle(Color.workoutMutedText)
                    .textCase(nil)
            }

            Spacer()

            Button(action: resetFilters) {
                Label("Reset", systemImage: "arrow.counterclockwise")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(hasActiveFilters ? Color.workoutInferno : Color.workoutMutedText)
                    .lineLimit(1)
                    .padding(.horizontal, 11)
                    .frame(height: 34)
                    .background(
                        (hasActiveFilters ? Color.workoutInferno : Color.workoutPanel).opacity(hasActiveFilters ? 0.10 : 0.22),
                        in: Capsule()
                    )
                    .overlay {
                        Capsule()
                            .stroke(
                                (hasActiveFilters ? Color.workoutInferno : Color.workoutHairline).opacity(hasActiveFilters ? 0.28 : 0.24),
                                lineWidth: 0.5
                            )
                    }
            }
            .disabled(!hasActiveFilters)
            .buttonStyle(.plain)
            .workoutPressable()

            Menu {
                ForEach(ExerciseLibrarySort.allCases) { sort in
                    menuChoice(sort.title, isSelected: selectedSort == sort) {
                        selectedSort = sort
                    }
                }
            } label: {
                Label("Sort", systemImage: "arrow.up.arrow.down")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(selectedSort == .name ? Color.workoutMutedText : Color.workoutAccent)
                    .lineLimit(1)
                    .padding(.horizontal, 11)
                    .frame(height: 34)
                    .background(Color.workoutPanel.opacity(selectedSort == .name ? 0.30 : 0.46), in: Capsule())
                    .overlay {
                        Capsule()
                            .stroke(
                                (selectedSort == .name ? Color.workoutHairline : Color.workoutAccent).opacity(0.32),
                                lineWidth: 0.5
                            )
                    }
            }
            .buttonStyle(.plain)
            .workoutPressable()
        }
    }

    private var filterStrip: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 9) {
                if !hidesPrimaryFilter {
                    filterMenu(
                        title: String(localized: "Primary"),
                        value: primaryFilterTitle,
                        systemImage: "scope",
                        isActive: !selectedPrimaryMuscles.isEmpty
                    ) {
                        menuChoice(String(localized: "All Primary (\(contextPrimaryMuscles.count))"), isSelected: selectedPrimaryMuscles.isEmpty) {
                            selectedPrimaryMuscles.removeAll()
                        }
                        ForEach(contextPrimaryMuscles, id: \.self) { value in
                            muscleMenuChoice(value, muscles: [value], isSelected: selectedPrimaryMuscles.contains(value)) {
                                selectedPrimaryMuscles = [value]
                            }
                        }
                    }
                }

                filterMenu(
                    title: String(localized: "Secondary"),
                    value: selectionTitle(selectedSecondaryMuscles),
                    systemImage: "scope",
                    isActive: !selectedSecondaryMuscles.isEmpty
                ) {
                    menuChoice(String(localized: "All Secondary"), isSelected: selectedSecondaryMuscles.isEmpty) { selectedSecondaryMuscles.removeAll() }
                    ForEach(library.availableSecondaryMuscles, id: \.self) { value in
                        muscleMenuChoice(value, muscles: [value], isSelected: selectedSecondaryMuscles.contains(value)) {
                            selectedSecondaryMuscles = [value]
                        }
                    }
                }

                filterMenu(
                    title: String(localized: "Equipment"),
                    value: equipmentFilterTitle,
                    systemImage: "dumbbell.fill",
                    isActive: !selectedEquipment.isEmpty
                ) {
                    menuChoice(String(localized: "All Equipment (\(availableEquipment.count))"), isSelected: selectedEquipment.isEmpty) {
                        selectedEquipment.removeAll()
                    }
                    ForEach(availableEquipment, id: \.self) { value in
                        menuChoice(value, isSelected: selectedEquipment.contains(value)) { selectedEquipment = [value] }
                    }
                }

                filterMenu(
                    title: String(localized: "Level"),
                    value: selectionTitle(selectedLevels),
                    systemImage: "chart.bar.fill",
                    isActive: !selectedLevels.isEmpty
                ) {
                    menuChoice(String(localized: "All Levels"), isSelected: selectedLevels.isEmpty) { selectedLevels.removeAll() }
                    ForEach(library.availableLevels, id: \.self) { value in
                        menuChoice(value, isSelected: selectedLevels.contains(value)) { selectedLevels = [value] }
                    }
                }

                filterMenu(
                    title: String(localized: "Force"),
                    value: selectionTitle(selectedForces),
                    systemImage: "arrow.left.arrow.right",
                    isActive: !selectedForces.isEmpty
                ) {
                    menuChoice(String(localized: "All Forces"), isSelected: selectedForces.isEmpty) { selectedForces.removeAll() }
                    ForEach(library.availableForces, id: \.self) { value in
                        menuChoice(value, isSelected: selectedForces.contains(value)) { selectedForces = [value] }
                    }
                }

                filterMenu(
                    title: String(localized: "Mechanic"),
                    value: selectionTitle(selectedMechanics),
                    systemImage: "gearshape",
                    isActive: !selectedMechanics.isEmpty
                ) {
                    menuChoice(String(localized: "All Mechanics"), isSelected: selectedMechanics.isEmpty) { selectedMechanics.removeAll() }
                    ForEach(library.availableMechanics, id: \.self) { value in
                        menuChoice(value, isSelected: selectedMechanics.contains(value)) { selectedMechanics = [value] }
                    }
                }

                filterMenu(
                    title: String(localized: "Category"),
                    value: selectionTitle(selectedCategories),
                    systemImage: "tag",
                    isActive: !selectedCategories.isEmpty
                ) {
                    menuChoice(String(localized: "All Categories"), isSelected: selectedCategories.isEmpty) { selectedCategories.removeAll() }
                    ForEach(library.availableCategoryCounts) { value in
                        menuChoice(value.category, isSelected: selectedCategories.contains(value.category)) {
                            selectedCategories = [value.category]
                        }
                    }
                }
            }
            .padding(.vertical, 1)
        }
    }

    private var contextPrimaryMuscles: [String] {
        guard !request.context.muscles.isEmpty else { return library.availablePrimaryMuscles }
        return library.availablePrimaryMuscles.filter(request.context.muscles.contains)
    }

    private var availableEquipment: [String] {
        let preferred = workoutStore.preferences.equipment
        guard !preferred.isEmpty else { return library.availableRawEquipment }
        return library.availableRawEquipment.filter(preferred.contains)
    }

    private var equipmentFilterTitle: String {
        selectedEquipment.isEmpty ? String(localized: "All \(availableEquipment.count)") : selectionTitle(selectedEquipment)
    }

    private var primaryFilterTitle: String {
        selectedPrimaryMuscles.isEmpty ? String(localized: "All \(contextPrimaryMuscles.count)") : selectionTitle(selectedPrimaryMuscles)
    }

    private func selectionTitle(_ selection: Set<String>) -> String {
        if selection.isEmpty { return String(localized: "All") }
        if selection.count == 1 { return selection.first ?? String(localized: "All") }
        return String(localized: "\(selection.count) selected")
    }

    private func filterMenu<Content: View>(
        title: String,
        value: String,
        systemImage: String,
        isActive: Bool,
        @ViewBuilder content: () -> Content
    ) -> some View {
        Menu(content: content) {
            WorkoutLogFilterPill(
                title: title,
                value: value,
                systemImage: systemImage,
                isActive: isActive
            )
        }
        .workoutPressable()
    }

    private func menuChoice(_ title: String, isSelected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            if isSelected {
                Label(ExerciseLabels.term(title), systemImage: "checkmark")
            } else {
                Text(ExerciseLabels.term(title))
            }
        }
    }

    private func muscleMenuChoice(
        _ title: String,
        muscles: Set<String>,
        isSelected: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            if isSelected {
                Label(ExerciseLabels.term(title), systemImage: "checkmark")
            } else {
                Label(ExerciseLabels.term(title), image: MuscleGlyphAsset.name(title: title, muscles: muscles))
            }
        }
    }

    private func normalizePrimaryFilterSelection() {
        if hidesPrimaryFilter {
            selectedPrimaryMuscles.removeAll()
            return
        }
        let valid = Set(contextPrimaryMuscles)
        selectedPrimaryMuscles = singleStoredSelection(selectedPrimaryMuscles.intersection(valid))
    }

    private func normalizeEquipmentFilterSelection() {
        let valid = Set(availableEquipment)
        selectedEquipment = singleStoredSelection(selectedEquipment.intersection(valid))
    }

    private func singleStoredSelection(_ selection: Set<String>) -> Set<String> {
        guard let value = selection.sorted().first else { return [] }
        return [value]
    }

    private func resetFilters() {
        searchDebounceTask?.cancel()
        searchText = ""
        debouncedSearchText = ""
        selectedLevels.removeAll()
        selectedEquipment.removeAll()
        selectedPrimaryMuscles.removeAll()
        selectedSecondaryMuscles.removeAll()
        selectedForces.removeAll()
        selectedMechanics.removeAll()
        selectedCategories.removeAll()
        selectedSort = .name
        refreshDisplayExercises()
        scheduleFilterPersist()
    }

    private func dismissKeyboard() {
        UIApplication.shared.sendAction(
            #selector(UIResponder.resignFirstResponder),
            to: nil,
            from: nil,
            for: nil
        )
    }
}

private extension View {
    @ViewBuilder
    func keepsWorkoutLogToolbarDuringSearch() -> some View {
        if #available(iOS 17.1, *) {
            searchPresentationToolbarBehavior(.avoidHidingContent)
        } else {
            self
        }
    }
}
