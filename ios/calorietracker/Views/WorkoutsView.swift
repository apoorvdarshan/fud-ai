import SwiftUI
import UIKit

struct WorkoutsView: View {
    @ObservedSetting(WorkoutTabMode.storageKey) private var selectedModeRaw = WorkoutTabMode.defaultMode.rawValue
    @AppStorage(AppThemeColor.storageKey) private var appThemeColorRaw = AppThemeColor.defaultColor.rawValue
    @Environment(ProfileStore.self) private var profileStore
    @State private var workoutLogSession = WorkoutLogSessionState()

    private var trainsOutsideApp: Bool { profileStore.profile.trainsOutsideApp }

    private var selectedMode: WorkoutTabMode {
        WorkoutTabMode.mode(for: selectedModeRaw, trainsOutsideApp: trainsOutsideApp)
    }

    var body: some View {
        NavigationStack {
            Group {
                if selectedMode == .log {
                    WorkoutLogView(
                        session: workoutLogSession,
                        embedsInNavigationStack: false,
                        onShowLibrary: { showMode(.library) }
                    )
                    .transition(.opacity)
                } else {
                    ExerciseLibraryBrowserView(
                        onShowWorkoutLog: trainsOutsideApp ? nil : { showMode(.log) }
                    )
                    .background(WorkoutsScreenBackground())
                    .navigationTitle("Workouts")
                    .navigationBarTitleDisplayMode(.inline)
                    .toolbar(.hidden, for: .navigationBar)
                    .transition(.opacity)
                }
            }
            .readableWidth()
            .background(WorkoutBackground())
        }
        // Refresh static workout theme tokens without replacing this stack or
        // discarding its route and session-only timer state.
        .animation(.easeInOut(duration: 0.2), value: appThemeColorRaw)
        .onChange(of: workoutLogSession.selectedDate, initial: true) { _, day in
            VoiceAssistantNavigator.shared.workoutDiaryDate = day
        }
    }

    private func showMode(_ mode: WorkoutTabMode) {
        withAnimation(.easeInOut(duration: 0.2)) {
            UserDefaults.standard.set(mode.rawValue, forKey: WorkoutTabMode.storageKey)
        }
    }
}

private struct ExerciseLibraryBrowserView: View {
    @Environment(StrengthWorkoutStore.self) private var workoutStore
    var onShowWorkoutLog: (() -> Void)?

    @State private var searchText = ""
    @State private var debouncedSearchText = ""
    @State private var displayItems: [ExerciseLibraryItem] = []
    @State private var filterGeneration = 0
    @State private var searchDebounceTask: Task<Void, Never>?
    @State private var filterPersistTask: Task<Void, Never>?
    @State private var selectedSplitGroupTitles: Set<String> = []
    @State private var selectedLevels: Set<String> = []
    @State private var selectedRawEquipment: Set<String> = []
    @State private var selectedPrimaryMuscles: Set<String> = []
    @State private var selectedSecondaryMuscles: Set<String> = []
    @State private var selectedForces: Set<String> = []
    @State private var selectedMechanics: Set<String> = []
    @State private var selectedCategories: Set<String> = []
    @State private var selectedSort: ExerciseLibrarySort = .name
    @State private var showsOnlyUserExercises = false
    @State private var isCreateExercisePresented = false
    @State private var editingExerciseRequest: EditingExerciseRequest?
    @State private var selectedDetailItem: ExerciseLibraryItem?

    private var service: ExerciseLibraryService { workoutStore.exerciseLibrary }

    private var selectedWorkoutSplit: StrengthWorkoutSplit {
        workoutStore.preferences.split
    }

    private var bodyPartFilterTitle: String {
        String(localized: "Body Part")
    }

    private var usesBodyPartSplitFilter: Bool {
        selectedWorkoutSplit == .fullBody || selectedWorkoutSplit == .custom
    }

    private var splitGroups: [StrengthWorkoutSplitGroup] {
        StrengthWorkoutSplitGroup.selectionGroups(
            for: selectedWorkoutSplit,
            availablePrimaryMuscles: service.availablePrimaryMuscles,
            availableSecondaryMuscles: service.availableSecondaryMuscles
        )
    }

    private var selectedSplitGroups: [StrengthWorkoutSplitGroup] {
        splitGroups.filter { selectedSplitGroupTitles.contains($0.title) }
    }

    private var shouldShowPrimaryFilter: Bool {
        !(usesBodyPartSplitFilter && !selectedSplitGroupTitles.isEmpty)
    }

    private var primaryFilterOptions: [String] {
        guard !selectedSplitGroups.isEmpty else { return service.availablePrimaryMuscles }
        let allowedMuscles = Set(selectedSplitGroups.flatMap(\.muscles))
        return service.availablePrimaryMuscles.filter(allowedMuscles.contains)
    }

    private var profileRawEquipmentOptions: [String] {
        service.availableRawEquipment
    }

    private var effectiveRawEquipmentSelection: Set<String> {
        if selectedRawEquipment.isEmpty {
            return Set(profileRawEquipmentOptions)
        }
        return selectedRawEquipment
    }

    private var hasActiveFilters: Bool {
        !searchText.isEmpty ||
            !selectedSplitGroupTitles.isEmpty ||
            !selectedLevels.isEmpty ||
            !selectedRawEquipment.isEmpty ||
            !selectedPrimaryMuscles.isEmpty ||
            !selectedSecondaryMuscles.isEmpty ||
            !selectedForces.isEmpty ||
            !selectedMechanics.isEmpty ||
            !selectedCategories.isEmpty ||
            showsOnlyUserExercises ||
            selectedSort != .name
    }

    private var filterStateSnapshot: ExerciseFilterState {
        ExerciseFilterState(
            searchText: searchText,
            splitIdentifier: selectedWorkoutSplit.rawValue,
            splitGroups: selectedSplitGroupTitles,
            levels: selectedLevels,
            rawEquipment: selectedRawEquipment,
            primaryMuscles: selectedPrimaryMuscles,
            secondaryMuscles: selectedSecondaryMuscles,
            forces: selectedForces,
            mechanics: selectedMechanics,
            categories: selectedCategories,
            sort: selectedSort,
            onlyUserExercises: showsOnlyUserExercises
        )
    }

    var body: some View {
        // Search, filter chips, and the results header stay pinned; only the
        // exercise list scrolls beneath them.
        VStack(alignment: .leading, spacing: 0) {
            filters
                .padding(.horizontal, AppLayout.sideMargin)
                .padding(.top, 12)
                .padding(.bottom, 4)

            ExerciseResultsHeader(
                count: displayItems.count,
                selectedSort: $selectedSort,
                canReset: hasActiveFilters,
                onReset: {
                    withAnimation(.snappy) {
                        resetFilters()
                    }
                }
            )
            .padding(.horizontal, AppLayout.sideMargin)
            .padding(.bottom, 4)

            scrollingList
        }
        .workoutScreen()
        .onAppear {
            applyFilterState(ExerciseFilterStateStore.load(key: ExerciseFilterStateStore.workoutsKey))
            debouncedSearchText = searchText
            refreshDisplayItems()
            normalizeSplitGroupSelection()
            normalizePrimaryFilterSelection()
            normalizeEquipmentFilterSelection()
        }
        .onDisappear {
            filterPersistTask?.cancel()
            ExerciseFilterStateStore.save(filterStateSnapshot, key: ExerciseFilterStateStore.workoutsKey)
        }
        .onChange(of: searchText) { _, newValue in
            WorkoutSearchDebounce.schedule(task: &searchDebounceTask) {
                debouncedSearchText = newValue
                refreshDisplayItems()
            }
            scheduleFilterPersist()
        }
        .onChange(of: selectedSplitGroupTitles) { _, _ in
            refreshDisplayItems()
            scheduleFilterPersist()
            normalizePrimaryFilterSelection()
        }
        .onChange(of: selectedLevels) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: selectedRawEquipment) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: selectedPrimaryMuscles) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: selectedSecondaryMuscles) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: selectedForces) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: selectedMechanics) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: selectedCategories) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: selectedSort) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: showsOnlyUserExercises) { _, _ in refreshDisplayItems(); scheduleFilterPersist() }
        .onChange(of: selectedWorkoutSplit) {
            selectedSplitGroupTitles.removeAll()
            refreshDisplayItems()
            scheduleFilterPersist()
            normalizePrimaryFilterSelection()
        }
        .onChange(of: userExercisesFingerprint) { _, _ in refreshDisplayItems() }
        .navigationDestination(item: $selectedDetailItem) { item in
            ExerciseLibraryDetailView(
                item: item,
                onEdit: UserExercise.isUserExercise(item.id) ? {
                    selectedDetailItem = nil
                    editingExerciseRequest = EditingExerciseRequest(id: item.id)
                } : nil
            )
        }
        .sheet(isPresented: $isCreateExercisePresented) {
            UserExerciseEditorView()
        }
        .sheet(item: $editingExerciseRequest) { request in
            UserExerciseEditorView(
                existingItemID: request.id,
                onSaved: { saved in
                    refreshDisplayItems()
                    if selectedDetailItem?.id == saved.id {
                        selectedDetailItem = saved
                    }
                },
                onDeleted: {
                    if selectedDetailItem?.id == request.id {
                        selectedDetailItem = nil
                    }
                    refreshDisplayItems()
                }
            )
        }
    }

    private var userExercisesFingerprint: String {
        workoutStore.userExercises.map {
            "\($0.itemID)|\($0.name)|\($0.imagePaths.joined(separator: ","))"
        }.joined(separator: ";")
    }

    private var scrollingList: some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                if displayItems.isEmpty {
                    AppEmptyState(
                        systemImage: "line.3.horizontal.decrease",
                        title: String(localized: "No exercises match"),
                        message: String(localized: "Try a different muscle, equipment, or search — or create your own exercise."),
                        actionTitle: String(localized: "Create exercise"),
                        action: { isCreateExercisePresented = true }
                    )
                    .padding(AppLayout.cardPadding)
                } else {
                    ForEach(displayItems) { item in
                        Button {
                            selectedDetailItem = item
                        } label: {
                            ExerciseLibraryRow(item: item, detail: item.sortDetail(selectedSort))
                        }
                        .accessibilityIdentifier("workouts.exercise.\(item.id)")
                        .buttonStyle(.plain)

                        if item.id != displayItems.last?.id {
                            Divider().padding(.leading, 88)
                        }
                    }
                }
            }
            .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous))
            .padding(.horizontal, AppLayout.sideMargin)
            .padding(.bottom, 112)
        }
        .contentMargins(.bottom, 104, for: .scrollContent)
        .scrollDismissesKeyboard(.immediately)
    }

    private var filters: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                WorkoutsSearchPill(searchText: $searchText)

                if let onShowWorkoutLog {
                    Button(action: onShowWorkoutLog) {
                        Image(systemName: "figure.strengthtraining.traditional")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(Color.workoutAccent)
                            .frame(width: 48, height: 48)
                            .exerciseSearchSurface()
                    }
                    .workoutPressable()
                    .accessibilityLabel("Workout log")
                    .accessibilityHint("Opens your workout diary")
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    filterMenuPill(
                        title: String(
                            localized: "workouts.filter.source",
                            defaultValue: "Source",
                            comment: "Exercise library filter title: all exercises or only ones the user created"
                        ),
                        value: showsOnlyUserExercises
                            ? String(localized: "Mine")
                            : String(
                                localized: "workouts.filter.source.all",
                                defaultValue: "All",
                                comment: "Exercise library Source filter value when exercises from every source are shown"
                            ),
                        systemImage: "person.crop.circle",
                        isActive: showsOnlyUserExercises
                    ) {
                        menuChoice(String(localized: "All Sources"), isSelected: !showsOnlyUserExercises) {
                            showsOnlyUserExercises = false
                        }
                        menuChoice(String(localized: "Mine"), isSelected: showsOnlyUserExercises) {
                            showsOnlyUserExercises = true
                        }
                    }

                    filterMenuPill(
                        title: bodyPartFilterTitle,
                        value: selectedSplitGroups.first?.localizedTitle ?? selectionTitle(selectedSplitGroupTitles),
                        systemImage: "square.grid.2x2",
                        isActive: !selectedSplitGroupTitles.isEmpty
                    ) {
                        menuChoice(
                            String(localized: "All \(bodyPartFilterTitle)"),
                            isSelected: selectedSplitGroupTitles.isEmpty
                        ) {
                            selectedSplitGroupTitles.removeAll()
                        }
                        ForEach(splitGroups) { group in
                            muscleMenuChoice(
                                group.title,
                                label: group.localizedTitle,
                                muscles: group.muscles,
                                isSelected: selectedSplitGroupTitles.contains(group.title)
                            ) {
                                selectedSplitGroupTitles = [group.title]
                            }
                        }
                    }

                    if shouldShowPrimaryFilter {
                        filterMenuPill(
                            title: String(localized: "Primary"),
                            value: primaryFilterTitle,
                            systemImage: "scope",
                            isActive: !selectedPrimaryMuscles.isEmpty
                        ) {
                            menuChoice(allPrimaryMenuTitle, isSelected: selectedPrimaryMuscles.isEmpty) {
                                selectedPrimaryMuscles.removeAll()
                            }
                            ForEach(primaryFilterOptions, id: \.self) { muscle in
                                muscleMenuChoice(muscle, muscles: [muscle], isSelected: selectedPrimaryMuscles.contains(muscle)) {
                                    selectedPrimaryMuscles = [muscle]
                                }
                            }
                        }
                    }

                    filterMenuPill(
                        title: String(localized: "Secondary"),
                        value: selectionTitle(selectedSecondaryMuscles),
                        systemImage: "scope",
                        isActive: !selectedSecondaryMuscles.isEmpty
                    ) {
                        menuChoice(String(localized: "All Secondary"), isSelected: selectedSecondaryMuscles.isEmpty) {
                            selectedSecondaryMuscles.removeAll()
                        }
                        ForEach(service.availableSecondaryMuscles, id: \.self) { muscle in
                            muscleMenuChoice(muscle, muscles: [muscle], isSelected: selectedSecondaryMuscles.contains(muscle)) {
                                selectedSecondaryMuscles = [muscle]
                            }
                        }
                    }

                    filterMenuPill(
                        title: String(localized: "Equipment"),
                        value: equipmentFilterTitle,
                        systemImage: "dumbbell.fill",
                        isActive: !selectedRawEquipment.isEmpty
                    ) {
                        menuChoice(allEquipmentMenuTitle, isSelected: selectedRawEquipment.isEmpty) {
                            selectedRawEquipment.removeAll()
                        }
                        ForEach(profileRawEquipmentOptions, id: \.self) { equipment in
                            menuChoice(equipment, isSelected: selectedRawEquipment.contains(equipment)) {
                                selectedRawEquipment = [equipment]
                            }
                        }
                    }

                    filterMenuPill(
                        title: String(localized: "Level"),
                        value: selectionTitle(selectedLevels),
                        systemImage: "chart.bar.fill",
                        isActive: !selectedLevels.isEmpty
                    ) {
                        menuChoice(String(localized: "All Levels"), isSelected: selectedLevels.isEmpty) { selectedLevels.removeAll() }
                        ForEach(service.availableLevels, id: \.self) { level in
                            menuChoice(level, isSelected: selectedLevels.contains(level)) {
                                selectedLevels = [level]
                            }
                        }
                    }

                    filterMenuPill(
                        title: String(localized: "Force"),
                        value: selectionTitle(selectedForces),
                        systemImage: "arrow.left.arrow.right",
                        isActive: !selectedForces.isEmpty
                    ) {
                        menuChoice(String(localized: "All Forces"), isSelected: selectedForces.isEmpty) { selectedForces.removeAll() }
                        ForEach(service.availableForces, id: \.self) { force in
                            menuChoice(force, isSelected: selectedForces.contains(force)) {
                                selectedForces = [force]
                            }
                        }
                    }

                    filterMenuPill(
                        title: String(localized: "Mechanic"),
                        value: selectionTitle(selectedMechanics),
                        systemImage: "gearshape",
                        isActive: !selectedMechanics.isEmpty
                    ) {
                        menuChoice(String(localized: "All Mechanics"), isSelected: selectedMechanics.isEmpty) { selectedMechanics.removeAll() }
                        ForEach(service.availableMechanics, id: \.self) { mechanic in
                            menuChoice(mechanic, isSelected: selectedMechanics.contains(mechanic)) {
                                selectedMechanics = [mechanic]
                            }
                        }
                    }

                    filterMenuPill(
                        title: String(localized: "Category"),
                        value: categoryFilterTitle,
                        systemImage: "tag",
                        isActive: !selectedCategories.isEmpty
                    ) {
                        menuChoice(String(localized: "All Categories"), isSelected: selectedCategories.isEmpty) { selectedCategories.removeAll() }
                        ForEach(service.availableCategoryCounts) { categoryCount in
                            menuChoice(categoryMenuTitle(categoryCount), isSelected: selectedCategories.contains(categoryCount.category)) {
                                selectedCategories = [categoryCount.category]
                            }
                        }
                    }
                }
                .padding(.vertical, 1)
            }
            // The chips run on to the edge of the screen instead of ending at the margin.
            .scrollClipDisabled()
        }
    }

    private var equipmentFilterTitle: String {
        if selectedRawEquipment.isEmpty {
            return String(localized: "All \(profileRawEquipmentOptions.count)")
        }
        return selectionTitle(selectedRawEquipment)
    }

    private var primaryFilterTitle: String {
        if selectedPrimaryMuscles.isEmpty {
            return String(localized: "All \(primaryFilterOptions.count)")
        }
        return selectionTitle(selectedPrimaryMuscles)
    }

    private var allPrimaryMenuTitle: String {
        String(localized: "All Primary (\(primaryFilterOptions.count))")
    }

    private var allEquipmentMenuTitle: String {
        String(localized: "All Equipment (\(profileRawEquipmentOptions.count))")
    }

    private var categoryFilterTitle: String {
        selectionTitle(selectedCategories)
    }

    private func categoryMenuTitle(_ categoryCount: ExerciseCategoryCount) -> String {
        categoryCount.category
    }

    private func refreshDisplayItems() {
        filterGeneration += 1
        let generation = filterGeneration
        let rawEquipmentSelection = effectiveRawEquipmentSelection
        guard !rawEquipmentSelection.isEmpty else {
            displayItems = []
            return
        }

        let exercises = service.exercises
        let splitMuscles = Set(selectedSplitGroups.flatMap(\.muscles))
        let request = ExerciseLibraryFilterRequest(
            levels: selectedLevels,
            rawEquipment: rawEquipmentSelection,
            primaryMuscles: selectedPrimaryMuscles,
            secondaryMuscles: selectedSecondaryMuscles,
            forces: selectedForces,
            mechanics: selectedMechanics,
            categories: selectedCategories,
            sort: selectedSort,
            searchText: debouncedSearchText,
            splitMuscles: splitMuscles,
            onlyUserExercises: showsOnlyUserExercises
        )

        Task.detached(priority: .userInitiated) {
            let filtered = ExerciseLibraryFilterEngine.filter(exercises: exercises, request: request)
            await MainActor.run {
                guard generation == filterGeneration else { return }
                displayItems = filtered
            }
        }
    }

    private func scheduleFilterPersist() {
        let snapshot = filterStateSnapshot
        WorkoutSearchDebounce.schedule(
            task: &filterPersistTask,
            delayNanoseconds: WorkoutSearchDebounce.persistDelayNanoseconds
        ) {
            ExerciseFilterStateStore.save(snapshot, key: ExerciseFilterStateStore.workoutsKey)
        }
    }

    private func resetFilters() {
        searchDebounceTask?.cancel()
        searchText = ""
        debouncedSearchText = ""
        selectedSplitGroupTitles.removeAll()
        selectedLevels.removeAll()
        selectedRawEquipment.removeAll()
        selectedPrimaryMuscles.removeAll()
        selectedSecondaryMuscles.removeAll()
        selectedForces.removeAll()
        selectedMechanics.removeAll()
        selectedCategories.removeAll()
        selectedSort = .name
        showsOnlyUserExercises = false
        refreshDisplayItems()
        scheduleFilterPersist()
    }

    private func applyFilterState(_ state: ExerciseFilterState) {
        searchText = state.searchText
        debouncedSearchText = state.searchText
        selectedSplitGroupTitles = state.splitIdentifier == selectedWorkoutSplit.rawValue
            ? singleStoredSelection(state.splitGroups)
            : []
        selectedLevels = singleStoredSelection(state.levels)
        selectedRawEquipment = singleStoredSelection(state.rawEquipment)
        selectedPrimaryMuscles = singleStoredSelection(state.primaryMuscles)
        selectedSecondaryMuscles = singleStoredSelection(state.secondaryMuscles)
        selectedForces = singleStoredSelection(state.forces)
        selectedMechanics = singleStoredSelection(state.mechanics)
        selectedCategories = singleStoredSelection(state.categories)
        selectedSort = state.sort
        showsOnlyUserExercises = state.onlyUserExercises
    }

    private func normalizeSplitGroupSelection() {
        let validTitles = Set(splitGroups.map(\.title))
        selectedSplitGroupTitles = singleStoredSelection(selectedSplitGroupTitles.intersection(validTitles))
    }

    private func normalizePrimaryFilterSelection() {
        if !shouldShowPrimaryFilter {
            selectedPrimaryMuscles.removeAll()
            return
        }

        let validOptions = Set(primaryFilterOptions)
        guard !validOptions.isEmpty else {
            selectedPrimaryMuscles.removeAll()
            return
        }
        selectedPrimaryMuscles = singleStoredSelection(selectedPrimaryMuscles.intersection(validOptions))
    }

    private func normalizeEquipmentFilterSelection() {
        let validOptions = Set(profileRawEquipmentOptions)
        selectedRawEquipment = singleStoredSelection(selectedRawEquipment.intersection(validOptions))
    }

    private func selectionTitle(_ selection: Set<String>) -> String {
        if selection.isEmpty { return String(localized: "All") }
        if selection.count == 1 { return selection.first ?? String(localized: "All") }
        return String(localized: "\(selection.count) selected")
    }

    private func singleStoredSelection(_ selection: Set<String>) -> Set<String> {
        guard let value = selection.sorted().first else { return [] }
        return [value]
    }

    private func filterMenuPill<Content: View>(
        title: String,
        value: String,
        systemImage: String,
        isActive: Bool,
        @ViewBuilder content: () -> Content
    ) -> some View {
        Menu {
            content()
        } label: {
            ExerciseFilterChip(title: title, value: value, systemImage: systemImage, isActive: isActive)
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
        label: String? = nil,
        muscles: Set<String>,
        isSelected: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            if isSelected {
                Label(label ?? ExerciseLabels.term(title), systemImage: "checkmark")
            } else {
                Label(label ?? ExerciseLabels.term(title), image: MuscleGlyphAsset.name(title: title, muscles: muscles))
            }
        }
    }
}

private struct WorkoutsSearchPill: View {
    @Binding var searchText: String

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(.secondary)

            TextField("Search", text: $searchText)
                .accessibilityIdentifier("workouts.search")
                .textFieldStyle(.plain)
                .font(.system(.body, design: .rounded))
                .foregroundStyle(.primary)
                .lineLimit(1)
                .frame(maxWidth: .infinity)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()

            if !searchText.isEmpty {
                Button {
                    searchText = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.secondary)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("workouts.search.clear")
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.leading, 14)
        .padding(.trailing, searchText.isEmpty ? 14 : 2)
        .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
        .exerciseSearchSurface()
    }
}

private extension View {
    func exerciseSearchSurface() -> some View {
        let shape = RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
        return background(AppColors.appCard, in: shape).contentShape(shape)
    }
}

private struct ExerciseLibraryRow: View {
    let item: ExerciseLibraryItem
    let detail: String
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        HStack(spacing: 12) {
            AnimatedExerciseVisual(
                exerciseName: item.name,
                imagePaths: item.imagePaths,
                height: 64,
                fillsWidth: false,
                allowsDerivedImageLookup: false,
                animatesFrames: false
            )
            .frame(width: 64, height: 64)
            .accessibilityHidden(true)

            VStack(alignment: .leading, spacing: 2) {
                Text(item.displayName)
                    .font(.system(.body, design: .rounded, weight: .semibold))
                    .foregroundStyle(.primary)
                    .lineLimit(typeSize.isAccessibilitySize ? nil : 2)

                Text(verbatim: "\(item.primaryMusclesTitle) - \(ExerciseLabels.term(item.rawEquipment)) - \(detail)")
                    .font(.system(.footnote, design: .rounded))
                    .foregroundStyle(.secondary)
                    .lineLimit(typeSize.isAccessibilitySize ? nil : 2)
            }
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)

            Image(systemName: "chevron.right")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(.tertiary)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
        .accessibilityValue(item.databaseMetadataSummary)
    }
}

private struct EditingExerciseRequest: Identifiable {
    let id: String
}

struct ExerciseLibraryDetailView: View {
    let item: ExerciseLibraryItem
    var onEdit: (() -> Void)?
    @State private var isMetricsPresented = false
    @State private var isImageReportPresented = false
    @Environment(ProfileStore.self) private var profileStore

    var body: some View {
        GeometryReader { geometry in
            let screenWidth = geometry.size.width

            ZStack(alignment: .top) {
                ScrollView(.vertical) {
                    VStack(alignment: .leading, spacing: 0) {
                        Color.clear
                            .frame(width: screenWidth, height: 294)

                        VStack(alignment: .leading, spacing: 24) {
                            DetailInstructionSection(
                                exerciseName: item.name,
                                instructions: item.instructions
                            )
                        }
                        .padding(.horizontal, AppLayout.sideMargin)
                        .padding(.top, AppLayout.sectionSpacing)
                        .padding(.bottom, 40)
                        .frame(width: screenWidth, alignment: .leading)
                    }
                }
                .scrollIndicators(.hidden)
                .scrollDismissesKeyboard(.interactively)

                detailHero(width: screenWidth)
                    .zIndex(1)
            }
            .frame(width: screenWidth, alignment: .top)
        }
        .workoutScreen()
        .navigationTitle(item.displayName)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.visible, for: .navigationBar)
        .toolbarBackground(.visible, for: .navigationBar)
        .toolbarBackground(Color.workoutBackground, for: .navigationBar)
        .toolbar {
            if let onEdit {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Edit", action: onEdit)
                        .tint(Color.workoutAccent)
                }
            }
        }
        .sheet(isPresented: $isImageReportPresented) {
            let asset = FreeExerciseDBAssetResolver.preferredVisualAsset(for: item.imagePaths, gender: profileStore.profile.gender)
            let visual = asset.frames.first.map {
                switch $0 {
                case .authored(let frame): frame.name
                case .file: "catalog-photo"
                }
            } ?? "unavailable"
            ExerciseImageReportSheet(item: item, visual: visual)
        }
    }

    private func detailHero(width: CGFloat) -> some View {
        ZStack(alignment: .topTrailing) {
            AnimatedExerciseVisual(
                exerciseName: item.name,
                imagePaths: item.imagePaths,
                height: 294,
                allowsDerivedImageLookup: false
            )

            if isMetricsPresented {
                Color.black.opacity(0.5)
                    .allowsHitTesting(false)
                    .transition(.opacity)

                ExerciseHeroMetricOverlay(item: item)
                    .padding(.top, 12)
                    .padding(.leading, 12)
                    .padding(.trailing, 68)
                    .frame(maxHeight: .infinity, alignment: .topLeading)
                    .transition(.asymmetric(
                        insertion: .move(edge: .trailing).combined(with: .opacity),
                        removal: .move(edge: .trailing).combined(with: .opacity)
                    ))
            }

            Button {
                withAnimation(.snappy(duration: 0.28)) {
                    isMetricsPresented.toggle()
                }
            } label: {
                heroButton("info")
            }
            .workoutPressable()
            .accessibilityLabel(isMetricsPresented ? String(localized: "Hide exercise details") : String(localized: "Show exercise details"))

            if !UserExercise.isUserExercise(item.id), !item.id.hasPrefix("custom_activity_") {
                Button {
                    isImageReportPresented = true
                } label: {
                    heroButton("flag")
                }
                .workoutPressable()
                .frame(maxHeight: .infinity, alignment: .bottom)
                .accessibilityLabel(Text("Report image issue", tableName: "ExerciseImageReport"))
                .accessibilityIdentifier("workouts.exercise.reportImage")
            }
        }
        .frame(height: 294)
        .clipShape(RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous))
        .padding(.horizontal, AppLayout.sideMargin)
        // Opaque, so the instructions scrolling behind this pinned picture don't show beside it.
        .background(Color.workoutBackground)
        .frame(width: width, height: 294)
        .animation(.snappy(duration: 0.28), value: isMetricsPresented)
        .clipped()
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("workouts.exercise.visual.\(item.id)")
        .accessibilityLabel(Text("\(item.displayName) exercise visual"))
    }

    private func heroButton(_ systemImage: String) -> some View {
        Image(systemName: systemImage)
            .font(.system(size: 17, weight: .semibold))
            .foregroundStyle(Color.workoutAccent)
            .frame(width: 44, height: 44)
            .background(AppColors.appCard, in: Circle())
            .padding(12)
    }
}

private struct ExerciseImageReportSheet: View {
    let item: ExerciseLibraryItem
    let visual: String
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @State private var note = ""
    @State private var githubURL: URL?

    private var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "unknown"
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Text(verbatim: item.displayName).font(.headline)
                    TextField(
                        text: $note,
                        prompt: Text("What looks wrong in the image?", tableName: "ExerciseImageReport"),
                        axis: .vertical
                    ) {
                        Text("What looks wrong in the image?", tableName: "ExerciseImageReport")
                    }
                    .lineLimit(3...6)
                    .onChange(of: note) { _, current in
                        if current.unicodeScalars.count > ExerciseImageReport.noteLimit {
                            note = ExerciseImageReport.cleanNote(current)
                        }
                    }
                    .accessibilityIdentifier("workouts.exercise.imageReportNote")
                } footer: {
                    Text("Reports become public. Don't include private information.", tableName: "ExerciseImageReport")
                }
                .listRowBackground(AppColors.appCard)
                Section {
                    Button {
                        githubURL = ExerciseImageReport.issueURL(
                            exercise: item.name, id: item.id, visual: visual, version: version, note: note
                        )
                    } label: {
                        Label("Report an Issue on GitHub", systemImage: "arrow.up.right.square")
                    }
                    Button {
                        UIPasteboard.general.string = ExerciseImageReport.text(
                            exercise: item.name, id: item.id, visual: visual, version: version, note: note
                        )
                        openURL(FudAILinks.discord)
                    } label: {
                        Label("Report an Issue on Discord", systemImage: "bubble.left.and.bubble.right")
                    }
                } footer: {
                    Text("The app copies the report. In Fud AI’s Discord server, run /bug and paste it in the report field.", tableName: "ExerciseImageReport")
                }
                .disabled(ExerciseImageReport.cleanNote(note).isEmpty)
                .listRowBackground(AppColors.appCard)
            }
            .workoutScreen()
            .navigationTitle(Text("Report image issue", tableName: "ExerciseImageReport"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
        .sheet(isPresented: Binding(get: { githubURL != nil }, set: { if !$0 { githubURL = nil } })) {
            if let githubURL { SafariView(url: githubURL).ignoresSafeArea() }
        }
    }
}

private struct ExerciseHeroMetricOverlay: View {
    let item: ExerciseLibraryItem

    var body: some View {
        VStack(alignment: .center, spacing: 6) {
            HStack(spacing: 8) {
                metricButton(title: String(localized: "Level"), value: item.rawLevel, systemImage: "chart.bar.fill", compact: true)
                metricButton(title: String(localized: "Category"), value: item.category, systemImage: "tag", compact: true)
            }

            HStack(spacing: 8) {
                metricButton(title: String(localized: "Force"), value: item.force, systemImage: "arrow.left.arrow.right", compact: true)
                metricButton(title: String(localized: "Mechanic"), value: item.mechanic, systemImage: "gearshape", compact: true)
            }

            metricButton(title: String(localized: "Primary"), value: item.primaryMusclesTitle, systemImage: "scope", compact: false, valueLineLimit: 2)
            metricButton(title: String(localized: "Secondary"), value: item.secondaryMusclesTitle, systemImage: "scope", compact: false, valueLineLimit: 3)
            metricButton(title: String(localized: "Equipment"), value: item.rawEquipment, systemImage: "dumbbell.fill", compact: false, valueLineLimit: 2)
        }
        .frame(maxWidth: .infinity)
    }

    private func metricButton(title: String, value: String, systemImage: String, compact: Bool = true, valueLineLimit: Int = 1) -> some View {
        let valueFontSize: CGFloat = compact ? 15 : (valueLineLimit > 2 ? 13 : 14)

        return VStack(alignment: .leading, spacing: 3) {
            Label(title, systemImage: systemImage)
                .font(.system(size: 11, weight: .medium, design: .rounded))
                .foregroundStyle(.secondary)
                .lineLimit(1)

            Text(ExerciseLabels.term(value))
                .font(.system(size: valueFontSize, weight: .semibold, design: .rounded))
                .foregroundStyle(Color.workoutCharcoal)
                .lineLimit(valueLineLimit)
                .minimumScaleFactor(0.50)
                .allowsTightening(true)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, compact ? 6 : 5)
        .frame(maxWidth: .infinity, minHeight: compact ? 44 : (valueLineLimit > 2 ? 50 : 42), alignment: .leading)
        .background(AppColors.appCard, in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous))
    }
}

private struct DetailInstructionSection: View {
    let exerciseName: String
    let instructions: [String]
    @Environment(\.openURL) private var openURL

    var body: some View {
        VStack(alignment: .leading, spacing: AppLayout.cardSpacing) {
            Button {
                if let url = youtubeSearchURL(for: exerciseName) {
                    openURL(url)
                }
            } label: {
                AppRow(
                    systemImage: "play.rectangle.fill",
                    title: String(localized: "Watch on YouTube"),
                    subtitle: String(localized: "Opens YouTube search — not an official Fud AI video")
                ) {
                    Image(systemName: "arrow.up.right")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.tertiary)
                }
                .multilineTextAlignment(.leading)
                .appCard(padding: 12)
            }
            .workoutPressable()
            .accessibilityHint(String(localized: "Opens YouTube search — not an official Fud AI video"))

            VStack(alignment: .leading, spacing: 16) {
                AppCardHeader(title: String(localized: "Instructions"), value: instructions.count.formatted(), tint: .secondary)

                ForEach(Array(instructions.enumerated()), id: \.offset) { index, instruction in
                    HStack(alignment: .firstTextBaseline, spacing: 12) {
                        Text("\(index + 1)")
                            .font(.system(.subheadline, design: .rounded, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(Color.workoutAccent)
                            .frame(minWidth: 28, minHeight: 28)
                            .background(Color.workoutAccent.opacity(0.14), in: Circle())

                        Text(instruction)
                            .font(.system(.callout, design: .rounded))
                            .foregroundStyle(.primary)
                            .lineSpacing(3)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
            }
            .appCard()
        }
    }

    private func youtubeSearchURL(for exerciseName: String) -> URL? {
        var components = URLComponents(string: "https://www.youtube.com/results")
        components?.queryItems = [
            URLQueryItem(name: "search_query", value: "\(exerciseName) exercise")
        ]
        return components?.url
    }
}

private struct WorkoutsScreenBackground: View {
    var body: some View {
        WorkoutBackground()
    }
}
