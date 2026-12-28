import PhotosUI
import SwiftUI

struct EditFoodEntryView: View {
    private enum ScrollTarget: Hashable {
        case quantity
    }

    let entry: FoodEntry
    @Environment(FoodStore.self) private var foodStore
    @Environment(ProfileStore.self) private var profileStore
    @Environment(\.dismiss) private var dismiss

    @State private var nutritionUnlocked = false
    @State private var hasUnfinishedSum = false
    // Base values (the entry's nutrition at its logged serving size)
    @State private var baseCalories: Int
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @State private var baseProtein: Double
    @State private var baseCarbs: Double
    @State private var baseFat: Double
    @State private var baseServingSizeGrams: Double
    @State private var baseNutrients: MealMicronutrientSnapshot
    @State private var baseIngredients: [MealIngredient]
    @State private var nutrientsEstimator = MissingNutrientsEstimator()
    @State private var aiAllergens: [String]
    @State private var servingUnitOptions: [ServingUnitOption]
    @State private var servingSizeIsKnown: Bool
    @State private var recipeServings = 1
    @State private var ingredientEditor: IngredientEditorTarget?

    @State private var emoji: String?
    /// Chosen here, so neither a recalculation nor the automatic emoji replaces it.
    @State private var didPickEmoji = false
    @State private var showIconPicker = false
    /// Opened once the icon picker is gone, as one page can't cover another that is closing.
    @State private var nextPhotoSource: FoodIconPicker.PhotoSource?
    @State private var showCamera = false
    @State private var showPhotoLibrary = false
    @State private var capturedImage: UIImage?
    @State private var pickedPhotoItem: PhotosPickerItem?
    /// A photo added here, in the diary's own quality. It is stored when the entry is saved.
    @State private var addedPhoto: Data?
    @State private var offersRecalculation = false
    @State private var photoError: String?
    @State private var customNote: String
    @State private var savedNote: String
    @State private var dictation = NoteDictation()
    @State private var isReprocessing: Bool = false
    @State private var reprocessingError: String? = nil
    /// The model on this iPhone that reprocessed the food because hosted AI couldn't be reached.
    @State private var answeredBy: AIProvider?
    @State private var isDeleteConfirmationPresented = false
    @State private var removedPhotoIDs = Set<FoodEntryPhoto.ID>()
    @State private var imagePreview: FullScreenImagePreview?

    @State private var name: String
    @State private var servingSizeGrams: Double
    @State private var servingSizeText: String
    @State private var selectedServingUnitID: String
    @State private var quantityFocusRequest = 0
    @State private var isQuantityEditing = false
    @State private var mealType: MealType
    @State private var loggedAt: Date

    private var scale: Double {
        guard baseServingSizeGrams > 0 else { return 1 }
        return servingSizeGrams / baseServingSizeGrams
    }

    private var scaledCalories: Int { Int(round(Double(baseCalories) * scale)) }
    private var scaledProtein: Double { baseProtein * scale }
    private var scaledCarbs: Double { baseCarbs * scale }
    private var scaledFat: Double { baseFat * scale }
    private var scaledNutrients: MealMicronutrientSnapshot {
        scale == 1 ? baseNutrients : baseNutrients.portion(scale: scale)
    }
    private var scaledIngredients: [MealIngredient] {
        baseIngredients.map { $0.removingPhotos(withIDs: removedPhotoIDs).scaled(by: scale) }
    }
    private var selectedServingOption: ServingUnitOption {
        ServingUnitOption.option(matching: selectedServingUnitID, in: servingUnitOptions)
    }
    private var selectedServingQuantity: Double? {
        ServingAmountExpression.evaluate(servingSizeText)
    }

    private var entryWithEditedIngredients: FoodEntry {
        var edited = entry
        edited.ingredients = baseIngredients
        return edited
    }

    private var visiblePhotos: [FoodEntryPhoto] {
        // A photo can only be added while there is no other.
        if let addedPhoto { return [FoodEntryPhoto(id: .primaryData, data: addedPhoto)] }
        return entryWithEditedIngredients.editablePhotos.filter { !removedPhotoIDs.contains($0.id) }
    }

    private func withEditedPhotos(_ entry: FoodEntry) -> FoodEntry {
        var edited = entry.removingPhotos(withIDs: removedPhotoIDs)
        if let addedPhoto {
            edited.imageFilename = nil
            edited.imageData = addedPhoto
        }
        return edited
    }

    init(entry: FoodEntry) {
        self.entry = entry
        let serving = entry.reviewServingReference
        let normalizedServingUnitOptions = entry.hasKnownServingSize
            ? ServingUnitOption.normalizedOptions(entry.servingUnitOptions, totalGrams: serving)
            : entry.reviewServingUnitOptions
        let initialServingUnitID = ServingUnitOption.openingUnitID(
            selected: entry.reviewSelectedServingUnit,
            options: normalizedServingUnitOptions,
            prefersGrams: entry.hasKnownServingSize && FoodMeasurementSettings.preferGramsByDefault,
            isNewFood: false
        )
        self._baseCalories = State(initialValue: entry.calories)
        self._baseProtein = State(initialValue: entry.protein)
        self._baseCarbs = State(initialValue: entry.carbs)
        self._baseFat = State(initialValue: entry.fat)
        self._baseServingSizeGrams = State(initialValue: serving)
        self._baseNutrients = State(initialValue: MealMicronutrientSnapshot(from: entry))
        self._baseIngredients = State(initialValue: entry.ingredients)
        self._aiAllergens = State(initialValue: entry.aiAllergens)
        self._servingUnitOptions = State(initialValue: normalizedServingUnitOptions)
        self._servingSizeIsKnown = State(initialValue: entry.hasKnownServingSize)
        self._emoji = State(initialValue: entry.emoji)
        self._customNote = State(initialValue: entry.customNote ?? "")
        self._savedNote = State(initialValue: entry.customNote ?? "")
        self._name = State(initialValue: entry.name)
        self._servingSizeGrams = State(initialValue: serving)
        self._servingSizeText = State(initialValue: ServingUnitOption.initialQuantityText(
            totalGrams: serving,
            selectedUnitID: initialServingUnitID,
            selectedQuantity: entry.reviewSelectedServingQuantity,
            options: normalizedServingUnitOptions
        ))
        self._selectedServingUnitID = State(initialValue: initialServingUnitID)
        self._mealType = State(initialValue: entry.mealType)
        self._loggedAt = State(initialValue: entry.timestamp)
    }

    private static func formatGrams(_ value: Double) -> String {
        if value == value.rounded() {
            return String(Int(value))
        }
        return String(format: "%.1f", value)
    }

    /// Nil while there is nothing to log.
    private var missingNutrients: MissingNutrients? {
        guard scale > 0, !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return MissingNutrients(
            name: name, grams: servingSizeIsKnown ? servingSizeGrams : nil, calories: scaledCalories,
            protein: scaledProtein, carbs: scaledCarbs, fat: scaledFat, nutrients: scaledNutrients
        )
    }

    private var estimatedFood: EstimatedFood {
        EstimatedFood(
            name: name, calories: baseCalories, protein: baseProtein, carbs: baseCarbs, fat: baseFat,
            grams: baseServingSizeGrams, ingredients: baseIngredients
        )
    }

    private func applyIngredientChanges(_ displayedIngredients: [MealIngredient]) {
        // While a recipe split is active the edit is to one portion, so the split carries over.
        let keptSplit = RecipeServings.keepingSplit(
            displayedIngredients: displayedIngredients,
            scale: scale,
            servings: recipeServings,
            options: servingUnitOptions,
            selectedUnitID: selectedServingUnitID
        )
        let nextIngredients = keptSplit?.ingredients ?? displayedIngredients
        baseNutrients = baseNutrients.stretched(
            oldGrams: baseIngredients.ingredientTotals.grams,
            newGrams: nextIngredients.ingredientTotals.grams
        )
        baseIngredients = nextIngredients
        let totals = nextIngredients.ingredientTotals
        baseCalories = totals.calories
        baseProtein = totals.protein
        baseCarbs = totals.carbs
        baseFat = totals.fat
        if let keptSplit {
            baseServingSizeGrams = totals.grams
            recipeServings = keptSplit.split.servings
            servingUnitOptions = keptSplit.split.options
            selectedServingUnitID = keptSplit.split.selectedUnitID
            servingSizeGrams = keptSplit.split.servingSizeGrams
            servingSizeText = keptSplit.split.quantityText
            servingSizeIsKnown = true
            return
        }
        guard totals.grams > 0 else { return }
        baseServingSizeGrams = totals.grams
        servingSizeGrams = totals.grams
        servingSizeText = Self.formatGrams(totals.grams)
        selectedServingUnitID = ServingUnitOption.grams.unit
        servingUnitOptions = []
        servingSizeIsKnown = true
        // The edited list is now the whole meal again, so any split is gone.
        recipeServings = 1
    }

    /// Shown only for a real ingredient breakdown with a known total mass (#458).
    /// An entry logged as one serving of a split recipe holds only that portion,
    /// so it never offers the split again.
    private var recipeServingsBinding: Binding<Int>? {
        guard !RecipeServings.isLoggedPortion(options: entry.servingUnitOptions),
              RecipeServings.isAvailable(
                  ingredientCount: baseIngredients.count,
                  totalGrams: baseServingSizeGrams,
                  servingSizeIsKnown: servingSizeIsKnown
              )
        else { return nil }
        return Binding(get: { recipeServings }, set: applyRecipeServings)
    }

    private func applyRecipeServings(_ servings: Int) {
        let split = RecipeServings.split(
            options: servingUnitOptions,
            totalGrams: baseServingSizeGrams,
            servings: servings
        )
        recipeServings = split.servings
        servingUnitOptions = split.options
        selectedServingUnitID = split.selectedUnitID
        servingSizeGrams = split.servingSizeGrams
        servingSizeText = split.quantityText
    }

    var body: some View {
        NavigationStack {
            ScrollViewReader { scrollProxy in
                List {
                    let photos = visiblePhotos
                    if !photos.isEmpty {
                        Section {
                            FoodPhotoStrip(
                                ids: photos.map(\.id),
                                image: { index in
                                    photos.indices.contains(index) ? photos[index].data.flatMap(UIImage.init(data:)) : nil
                                },
                                onOpen: { openPreview(of: photos, at: $0) },
                                onRemove: { index in
                                    guard photos.indices.contains(index) else { return }
                                    if addedPhoto != nil {
                                        addedPhoto = nil
                                        offersRecalculation = false
                                    } else {
                                        removedPhotoIDs.insert(photos[index].id)
                                    }
                                }
                            )
                        }
                        if offersRecalculation {
                            Section {
                                Button(action: reprocess) {
                                    Label {
                                        Text("Recalculate with photo", tableName: FoodIconPicker.table)
                                    } icon: {
                                        Image(systemName: "sparkles")
                                    }
                                }
                                .labelStyle(FoodActionLabelStyle())
                                .disabled(dictation.isActive)
                                .accessibilityIdentifier("food.editor.recalculate")
                            } footer: {
                                if let reprocessingError {
                                    Text(reprocessingError).foregroundStyle(.red)
                                } else {
                                    Text("AI uses the photo, name and note to work out new numbers. Nothing changes in your diary until you tap Save.", tableName: FoodIconPicker.table)
                                }
                            }
                            .listRowBackground(AppColors.appCard)
                        }
                    }

                    Section {
                        FoodSummaryCard(
                            name: $name,
                            emoji: photos.isEmpty ? shownEmoji : nil,
                            calories: scaledCalories,
                            protein: scaledProtein,
                            carbs: scaledCarbs,
                            fat: scaledFat,
                            onChangeIcon: { showIconPicker = true }
                        )
                    } footer: {
                        if let answeredBy { Text(HostedBackupText.foodNote(answeredBy)) }
                    }
                    .listRowBackground(AppColors.appCard)

                    // Allergen safety stays near the top for configured sensitivities;
                    // the longer product details sit at the end of the form (#426).
                    if !profileStore.profile.configuredAllergenSensitivities.isEmpty {
                        Section("Allergen Check") {
                            Text(
                                editedEntry.allergenAnalysis(
                                    for: profileStore.profile.configuredAllergenSensitivities
                                ).summary
                            )
                            Text("Check the package label and follow your clinician's advice.")
                                .font(.footnote)
                                .foregroundStyle(.secondary)
                        }
                        .listRowBackground(AppColors.appCard)
                    }

                    Section("Serving") {
                        ServingUnitEditor(
                            quantityText: $servingSizeText,
                            servingSizeGrams: $servingSizeGrams,
                            selectedUnitID: $selectedServingUnitID,
                            unitOptions: $servingUnitOptions,
                            allowsGramUnit: servingSizeIsKnown,
                            focusRequest: quantityFocusRequest,
                            onEditingChanged: { editing in
                                isQuantityEditing = editing
                            },
                            onClear: {
                                servingSizeText = ""
                                quantityFocusRequest += 1
                            }
                        )
                        .id(ScrollTarget.quantity)
                        if servingSizeIsKnown && !selectedServingOption.isGramUnit {
                            HStack {
                                Text("Total")
                                Spacer()
                                Text("~\(Self.formatGrams(servingSizeGrams)) g")
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                    .listRowBackground(AppColors.appCard)

                    MealIngredientsSection(
                        ingredients: scaledIngredients,
                        onEdit: { index in
                            ingredientEditor = IngredientEditorTarget(index: index, ingredient: scaledIngredients[index])
                        },
                        addMenu: AnyView(
                            IngredientAddMenuButton(
                                onManual: {
                                    ingredientEditor = IngredientEditorTarget(
                                        index: nil,
                                        ingredient: MealIngredient(name: "", grams: 100, calories: 0, protein: 0, carbs: 0, fat: 0)
                                    )
                                },
                                onIngredient: { ingredient in
                                    applyIngredientChanges(scaledIngredients + [ingredient])
                                }
                            )
                        ),
                        recipeServings: recipeServingsBinding
                    )
                    .listRowBackground(AppColors.appCard)

                    FoodNutritionSection(
                        nutrients: $baseNutrients, scale: scale, shown: scaledNutrients,
                        isUnlocked: nutritionUnlocked, onToggleLock: { nutritionUnlocked.toggle() },
                        estimate: missingNutrients, estimator: nutrientsEstimator
                    )

                    Section("Reprocess with AI") {
                        VStack(alignment: .leading, spacing: 4) {
                            ZStack(alignment: .topLeading) {
                                if customNote.isEmpty {
                                    Text("Add a note to refine this entry — e.g. “large bowl, extra olive oil” — then tap Reprocess.")
                                        .foregroundStyle(.secondary)
                                        .padding(.top, 8)
                                        .allowsHitTesting(false)
                                }
                                TextEditor(text: $customNote)
                                    .scrollContentBackground(.hidden)
                                    .padding(.horizontal, -5)
                                    .frame(minHeight: 80)
                                    .disabled(dictation.isActive)
                            }
                            .font(.subheadline)
                            NoteDictationBar(dictation: dictation, text: $customNote)
                        }

                        if let errorMsg = reprocessingError {
                            Text(errorMsg)
                                .font(.footnote)
                                .foregroundStyle(.red)
                        }
                    }
                    .listRowBackground(AppColors.appCard)

                    Section("Meal") {
                        FoodMealTypeRow(mealType: $mealType)
                        DatePicker("Date", selection: $loggedAt, in: MealPlanning.selectableDates(including: entry.timestamp), displayedComponents: .date)
                            .tint(AppColors.calorie)
                        DatePicker("Time", selection: $loggedAt, displayedComponents: .hourAndMinute)
                            .tint(AppColors.calorie)
                    }
                    .listRowBackground(AppColors.appCard)

                    if let productMetadata = entry.productMetadata,
                       productMetadata.hasDisplayDetails {
                        FoodProductMetadataSection(
                            metadata: productMetadata,
                            allergenSensitivities: profileStore.profile.configuredAllergenSensitivities
                        )
                        .listRowBackground(AppColors.appCard)
                    }

                    Section {
                        Button {
                            withAnimation(.snappy) {
                                foodStore.toggleFavorite(entry)
                            }
                        } label: {
                            Label(
                                foodStore.isFavorite(entry) ? "Remove from Favorites" : "Save to Favorites",
                                systemImage: foodStore.isFavorite(entry) ? "heart.slash.fill" : "heart.fill"
                            )
                        }

                        RepeatFoodActionRow(entry: entry) { withEditedPhotos(editedEntry) }

                        // Share this meal as it's shown, unsaved serving and note edits included (issue #107)
                        Button {
                            MealShare.presentShareSheet(for: [sharedEntry])
                        } label: {
                            Label("Share Meal", systemImage: "square.and.arrow.up")
                        }
                    } header: {
                        Text("Actions")
                    } footer: {
                        Text("Send this meal to a friend — they can add it to their Fud AI in one tap.")
                    }
                    .labelStyle(FoodActionLabelStyle())
                    .listRowBackground(AppColors.appCard)

                    Section {
                        Button(role: .destructive) {
                            isDeleteConfirmationPresented = true
                        } label: {
                            Label("Delete Food Log", systemImage: "trash.fill")
                        }
                        .labelStyle(FoodActionLabelStyle(color: .red, textColor: .red))
                    }
                    .listRowBackground(AppColors.appCard)
                }
                .settingsList()
                .environment(\.hasUnfinishedFoodSum, $hasUnfinishedSum)
                .estimatesMissingNutrients(of: estimatedFood, with: nutrientsEstimator)
                .background(KeyboardDismissTapInstaller())
                .safeAreaInset(edge: .bottom) {
                    if isQuantityEditing {
                        Color.clear.frame(height: 12)
                    }
                }
                .onChange(of: isQuantityEditing) { _, editing in
                    guard editing else { return }
                    scrollQuantityIntoView(scrollProxy)
                }
                .disabled(isReprocessing)
                .overlay {
                    if isReprocessing { AnalyzingView(image: nil) }
                }
                .contentMargins(.top, 8, for: .scrollContent)
                .navigationTitle("Edit Food")
                .navigationBarTitleDisplayMode(.inline)
                .alert("Delete Food Log?", isPresented: $isDeleteConfirmationPresented) {
                    Button("Delete", role: .destructive) {
                        foodStore.deleteEntry(entry)
                        dismiss()
                    }
                    Button("Cancel", role: .cancel) { }
                } message: {
                    Text("This removes the food from your diary. Saved favorites are kept.")
                }
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { dismiss() }
                    }
                    FoodBarTitle(title: String(localized: "Edit Food"))
                    ToolbarItem(placement: .confirmationAction) {
                        if isReprocessing {
                            ProgressView()
                        } else if noteChanged {
                            FoodMainActionButton("Reprocess", action: reprocess)
                                .disabled(dictation.isActive)
                        } else {
                            FoodMainActionButton("Save", action: saveChanges)
                                .disabled(dictation.isActive || hasUnfinishedSum)
                        }
                    }
                }
                .sheet(item: $ingredientEditor) { target in
                    IngredientEditorSheet(
                        target: target,
                        onSave: { ingredient in
                            var next = scaledIngredients
                            if let index = target.index, next.indices.contains(index) {
                                next[index] = ingredient
                            } else {
                                next.append(ingredient)
                            }
                            applyIngredientChanges(next)
                        },
                        onDelete: target.index.map { index in
                            {
                                var next = scaledIngredients
                                guard next.indices.contains(index) else { return }
                                next.remove(at: index)
                                applyIngredientChanges(next)
                            }
                        }
                    )
                }
                .sheet(isPresented: $showIconPicker, onDismiss: openPhotoSource) {
                    FoodIconPicker(
                        selected: emoji,
                        onEmoji: { picked in
                            emoji = picked
                            didPickEmoji = true
                        },
                        onPhoto: { nextPhotoSource = $0 }
                    )
                }
                .fullScreenCover(isPresented: $showCamera) {
                    FudCameraView(image: $capturedImage, offersAR: false)
                        .ignoresSafeArea()
                }
                .onChange(of: capturedImage) { _, image in
                    guard let image else { return }
                    capturedImage = nil
                    add(image)
                }
                .photosPicker(isPresented: $showPhotoLibrary, selection: $pickedPhotoItem, matching: .images)
                .onChange(of: pickedPhotoItem) { _, item in
                    guard let item else { return }
                    pickedPhotoItem = nil
                    Task {
                        if let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) {
                            add(image)
                        } else {
                            photoError = String(localized: "Couldn't load that photo.")
                        }
                    }
                }
                .alert(photoError ?? "", isPresented: Binding(get: { photoError != nil }, set: { if !$0 { photoError = nil } })) {
                    Button("OK", role: .cancel) { }
                }
                // The automatic emoji can arrive while this page is open; saving must not undo it.
                .onChange(of: foodStore.entriesRevision) {
                    guard !didPickEmoji, emoji == entry.emoji,
                          let saved = foodStore.entries.first(where: { $0.id == entry.id }) else { return }
                    emoji = saved.emoji
                }
                .fullScreenImagePreview($imagePreview)
            }
        }
        .onDisappear { dictation.discard() }
    }

    private var shownEmoji: String {
        emoji.flatMap { $0.isEmpty ? nil : $0 } ?? FoodEmoji.placeholder
    }

    private func openPhotoSource() {
        switch nextPhotoSource {
        case .camera: showCamera = true
        case .library: showPhotoLibrary = true
        case nil: break
        }
        nextPhotoSource = nil
    }

    /// The same quality as the photos of food logged from the review page.
    private func add(_ image: UIImage) {
        guard let data = image.jpegData(compressionQuality: 0.5) else {
            photoError = String(localized: "Couldn't load that photo.")
            return
        }
        reprocessingError = nil
        addedPhoto = data
        offersRecalculation = true
    }

    private func openPreview(of photos: [FoodEntryPhoto], at index: Int) {
        let items = photos.compactMap { photo in
            photo.data.flatMap(UIImage.init(data:)).map { (id: photo.id, image: $0) }
        }
        guard !items.isEmpty, photos.indices.contains(index) else { return }
        imagePreview = FullScreenImagePreview(
            images: items.map(\.image),
            initialIndex: items.firstIndex { $0.id == photos[index].id } ?? 0
        )
    }

    private func scrollQuantityIntoView(_ proxy: ScrollViewProxy) {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) {
            withAnimation(.easeInOut(duration: 0.2)) {
                proxy.scrollTo(ScrollTarget.quantity, anchor: .bottom)
            }
        }
    }

    private var noteChanged: Bool {
        customNote.trimmingCharacters(in: .whitespacesAndNewlines) != savedNote
    }

    /// Re-run the AI on this entry with the edited note and overwrite the fields in
    /// place, then mark the note as saved (so the toolbar reverts to "Save").
    private func reprocess() {
        Task {
            isReprocessing = true
            reprocessingError = nil
            do {
                let editedEntry = withEditedPhotos(entryWithEditedIngredients)
                let newAnalysis = try await foodStore.reprocessEntry(editedEntry, withNote: customNote)

                name = newAnalysis.name
                baseCalories = newAnalysis.calories
                baseProtein = newAnalysis.protein
                baseCarbs = newAnalysis.carbs
                baseFat = newAnalysis.fat
                baseServingSizeGrams = newAnalysis.servingSizeGrams
                servingSizeIsKnown = newAnalysis.servingSizeIsKnown
                baseNutrients = MealMicronutrientSnapshot(from: newAnalysis)
                baseIngredients = newAnalysis.ingredients
                aiAllergens = newAnalysis.aiAllergens
                if !didPickEmoji { emoji = newAnalysis.emoji }
                offersRecalculation = false
                answeredBy = newAnalysis.answeredBy

                servingUnitOptions = newAnalysis.servingSizeIsKnown
                    ? ServingUnitOption.normalizedOptions(
                        newAnalysis.servingUnitOptions,
                        totalGrams: newAnalysis.servingSizeGrams
                    )
                    : [.loggedServing(quantity: newAnalysis.selectedServingQuantity ?? 1)]
                let initialServingUnitID = ServingUnitOption.openingUnitID(
                    selected: newAnalysis.servingSizeIsKnown
                        ? newAnalysis.selectedServingUnit
                        : "serving",
                    options: servingUnitOptions,
                    prefersGrams: newAnalysis.servingSizeIsKnown && FoodMeasurementSettings.preferGramsByDefault,
                    isNewFood: true
                )
                selectedServingUnitID = initialServingUnitID
                recipeServings = 1
                servingSizeGrams = newAnalysis.servingSizeGrams
                servingSizeText = ServingUnitOption.initialQuantityText(
                    totalGrams: newAnalysis.servingSizeGrams,
                    selectedUnitID: initialServingUnitID,
                    selectedQuantity: newAnalysis.selectedServingQuantity,
                    options: servingUnitOptions
                )

                savedNote = customNote.trimmingCharacters(in: .whitespacesAndNewlines)
            } catch {
                reprocessingError = GeminiService.analysisErrorMessage(error)
            }
            isReprocessing = false
        }
    }

    private func saveChanges() {
        if foodStore.updateEntry(withEditedPhotos(editedEntry)), let addedPhoto {
            MealPhotoGalleryExport.saveToGalleryIfEnabled(data: addedPhoto)
        }
        dismiss()
    }

    /// What Share sends: the edited entry, keeping the saved name while the field is
    /// empty (a shared meal needs a name), as Android does.
    private var sharedEntry: FoodEntry {
        var shared = editedEntry
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        shared.name = trimmed.isEmpty ? entry.name : trimmed
        return shared
    }

    /// The entry as currently edited: what Save writes and what Share builds on.
    private var editedEntry: FoodEntry {
        var edited = FoodEntry(
            id: entry.id,
            name: name,
            calories: scaledCalories,
            protein: scaledProtein,
            carbs: scaledCarbs,
            fat: scaledFat,
            timestamp: loggedAt,
            imageData: entry.imageData,
            imageFilename: entry.imageFilename,
            additionalImageData: entry.additionalImageData,
            additionalImageFilenames: entry.additionalImageFilenames,
            emoji: emoji,
            source: entry.source,
            mealType: mealType,
            servingSizeGrams: servingSizeIsKnown ? servingSizeGrams : nil,
            servingUnitOptions: servingSizeIsKnown ? servingUnitOptions : [],
            selectedServingUnit: servingSizeIsKnown
                ? (servingUnitOptions.isEmpty ? nil : selectedServingOption.unit)
                : "serving",
            selectedServingQuantity: servingSizeIsKnown
                ? (servingUnitOptions.isEmpty ? nil : selectedServingQuantity)
                : selectedServingQuantity,
            customNote: customNote.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? nil : customNote,
            progressiveMeal: entry.progressiveMeal,
            ingredients: scaledIngredients,
            productMetadata: entry.productMetadata,
            aiAllergens: aiAllergens,
            // Moving the entry to another day keeps it linked to the food that logged it.
            repeatingFoodID: entry.repeatingFoodID
        )
        edited.copyNutrients(from: scaledNutrients)
        return edited
    }
}
