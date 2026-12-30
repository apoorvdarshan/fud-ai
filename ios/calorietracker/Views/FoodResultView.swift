import SwiftUI

struct FoodSubmissionGate {
    private(set) var isSubmitting = false

    mutating func begin() -> Bool {
        guard !isSubmitting else { return false }
        isSubmitting = true
        return true
    }
}

struct FoodResultView: View {
    private enum ScrollTarget: Hashable {
        case quantity
    }

    let images: [UIImage]
    let emoji: String?
    let source: FoodSource
    let progressiveMeal: Bool
    let productMetadata: FoodProductMetadata?
    let aiAllergens: [String]
    /// For a single food whose values came from USDA (#762): its description, and the
    /// calories and macros that came with it, so the note goes once any of them is edited.
    let referenceFood: String?
    private let referenceMacros: MealIngredientTotals
    /// The model on this iPhone that answered because hosted AI couldn't be reached.
    let answeredBy: AIProvider?
    /// True when a barcode Open Food Facts could not use was prefilled from the
    /// user's own earlier nutrition-label scan (#485).
    let usesSavedBarcodeLabel: Bool
    /// False when the review re-logs an entry that already holds one portion of
    /// a split recipe, so that portion is never split again (#458).
    let allowsRecipeServings: Bool

    @State private var baseServingSizeGrams: Double
    @State private var servingUnitOptions: [ServingUnitOption]
    @State private var servingSizeIsKnown: Bool

    @State private var name: String
    @State private var servingSizeGrams: Double
    @State private var servingSizeText: String
    @State private var selectedServingUnitID: String
    @State private var quantityFocusRequest = 0
    @State private var isQuantityEditing = false
    @State private var nutritionUnlocked = false
    @State private var hasUnfinishedSum = false
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @State private var editableCalories: Int
    @State private var editableProtein: Double
    @State private var editableCarbs: Double
    @State private var editableFat: Double
    @State private var editableNutrients: MealMicronutrientSnapshot
    @State private var editableIngredients: [MealIngredient]
    @State private var nutrientsEstimator = MissingNutrientsEstimator()
    @State private var recipeServings = 1
    @State private var ingredientEditor: IngredientEditorTarget?
    @State private var showWhatIfSheet = false
    @State private var imagePreview: FullScreenImagePreview?
    @State private var submissionGate = FoodSubmissionGate()
    @State private var mealTypeOverride: MealType?
    private var mealType: MealType {
        MealScheduleSettings.current.mealType(for: DiaryDay.clock(for: loggedAt), overridingWith: mealTypeOverride)
    }
    // Editable log date/time; seeded from the diary day being viewed (now when
    // it is today) so an untouched save behaves exactly like before.
    @State private var loggedAt: Date

    let profile: UserProfile
    let entriesForDate: (Date) -> [FoodEntry]
    let weightMetric: Bool
    var onLog: (FoodEntry) -> Void
    @Environment(\.dismiss) private var dismiss

    // Scaling factor based on user-adjusted serving size
    private var scale: Double {
        guard baseServingSizeGrams > 0 else { return 1 }
        return servingSizeGrams / baseServingSizeGrams
    }

    // Computed scaled nutrition values
    private var scaledCalories: Int { Int(round(Double(editableCalories) * scale)) }
    private var scaledProtein: Double { editableProtein * scale }
    private var scaledCarbs: Double { editableCarbs * scale }
    private var scaledFat: Double { editableFat * scale }
    private var scaledNutrients: MealMicronutrientSnapshot { editableNutrients.portion(scale: scale) }
    private var selectedServingOption: ServingUnitOption {
        ServingUnitOption.option(matching: selectedServingUnitID, in: servingUnitOptions)
    }
    private var selectedServingQuantity: Double? {
        ServingAmountExpression.evaluate(servingSizeText)
    }

    init(
        images: [UIImage] = [],
        emoji: String? = nil,
        source: FoodSource,
        name: String,
        calories: Int,
        protein: Double,
        carbs: Double,
        fat: Double,
        ingredients: [MealIngredient] = [],
        progressiveMeal: Bool = false,
        productMetadata: FoodProductMetadata? = nil,
        aiAllergens: [String] = [],
        referenceFood: String? = nil,
        answeredBy: AIProvider? = nil,
        usesSavedBarcodeLabel: Bool = false,
        isNewFood: Bool = true,
        allowsRecipeServings: Bool = true,
        servingSizeGrams: Double = 100,
        nutrients: MealMicronutrientSnapshot = MealMicronutrientSnapshot(),
        servingUnitOptions: [ServingUnitOption] = [],
        selectedServingUnit: String? = nil,
        selectedServingQuantity: Double? = nil,
        servingSizeIsKnown: Bool = true,
        logDate: Date = .now,
        profile: UserProfile,
        entriesForDate: @escaping (Date) -> [FoodEntry],
        weightMetric: Bool,
        onLog: @escaping (FoodEntry) -> Void
    ) {
        let normalizedServingUnitOptions = servingSizeIsKnown
            ? ServingUnitOption.normalizedOptions(servingUnitOptions, totalGrams: servingSizeGrams)
            : [.loggedServing(quantity: servingSizeGrams)]
        let initialServingUnitID = ServingUnitOption.openingUnitID(
            selected: servingSizeIsKnown ? selectedServingUnit : "serving",
            options: normalizedServingUnitOptions,
            prefersGrams: servingSizeIsKnown && FoodMeasurementSettings.preferGramsByDefault,
            isNewFood: isNewFood
        )
        let headerCalories: Int
        let headerProtein: Double
        let headerCarbs: Double
        let headerFat: Double
        if ingredients.isEmpty {
            headerCalories = calories
            headerProtein = protein
            headerCarbs = carbs
            headerFat = fat
        } else {
            let totals = ingredients.ingredientTotals
            headerCalories = totals.calories
            headerProtein = totals.protein
            headerCarbs = totals.carbs
            headerFat = totals.fat
        }
        self.images = images
        self.emoji = emoji
        self.source = source
        self.progressiveMeal = progressiveMeal
        self.productMetadata = productMetadata
        self.aiAllergens = aiAllergens
        self.referenceFood = ingredients.isEmpty ? referenceFood : nil
        self.referenceMacros = MealIngredientTotals(
            grams: servingSizeGrams, calories: headerCalories, protein: headerProtein, carbs: headerCarbs, fat: headerFat
        )
        self.answeredBy = answeredBy
        self.usesSavedBarcodeLabel = usesSavedBarcodeLabel
        self.allowsRecipeServings = allowsRecipeServings
        self._baseServingSizeGrams = State(initialValue: servingSizeGrams)
        self._servingUnitOptions = State(initialValue: normalizedServingUnitOptions)
        self._servingSizeIsKnown = State(initialValue: servingSizeIsKnown)
        self._name = State(initialValue: name)
        self._servingSizeGrams = State(initialValue: servingSizeGrams)
        self._servingSizeText = State(initialValue: ServingUnitOption.initialQuantityText(
            totalGrams: servingSizeGrams,
            selectedUnitID: initialServingUnitID,
            selectedQuantity: selectedServingQuantity,
            options: normalizedServingUnitOptions
        ))
        self._selectedServingUnitID = State(initialValue: initialServingUnitID)
        self._editableCalories = State(initialValue: headerCalories)
        self._editableProtein = State(initialValue: headerProtein)
        self._editableCarbs = State(initialValue: headerCarbs)
        self._editableFat = State(initialValue: headerFat)
        self._editableNutrients = State(initialValue: nutrients)
        self._editableIngredients = State(initialValue: ingredients)
        self._loggedAt = State(initialValue: logDate)
        self.profile = profile
        self.entriesForDate = entriesForDate
        self.weightMetric = weightMetric
        self.onLog = onLog
    }

    private var whatIfDayEntries: [FoodEntry] {
        entriesForDate(loggedAt)
    }

    private static func formatGrams(_ value: Double) -> String {
        if value == value.rounded() {
            return String(Int(value))
        }
        return String(format: "%.1f", value)
    }

    private var safeInverseScale: Double {
        scale > 0 ? scale : 1
    }

    /// The field shows the energy unit in use; the entry stores kcal.
    private func updateBaseCalories(from text: String) {
        let kcal = energyUnit.kcalAmount(fromDisplayed: FoodNutritionSection.amount(from: text) ?? 0)
        editableCalories = Int(round(kcal / safeInverseScale))
    }

    private func updateBaseDouble(from text: String, set: (Double) -> Void) {
        set((FoodNutritionSection.amount(from: text) ?? 0) / safeInverseScale)
    }

    private func toggleNutritionLock() {
        nutritionUnlocked.toggle()
        if !nutritionUnlocked {
            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        }
    }

    /// The USDA description while the values are still the ones it supplied.
    private var shownReferenceFood: String? {
        guard editableIngredients.isEmpty,
              editableCalories == referenceMacros.calories,
              editableProtein == referenceMacros.protein,
              editableCarbs == referenceMacros.carbs,
              editableFat == referenceMacros.fat
        else { return nil }
        return referenceFood
    }

    private var scaledIngredients: [MealIngredient] {
        editableIngredients.map { $0.scaled(by: scale) }
    }

    /// Nil while there is nothing to log yet.
    private var missingNutrients: MissingNutrients? {
        guard scale > 0, !name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return MissingNutrients(
            name: name, grams: servingSizeIsKnown ? servingSizeGrams : nil, calories: scaledCalories,
            protein: scaledProtein, carbs: scaledCarbs, fat: scaledFat, nutrients: scaledNutrients
        )
    }

    private var estimatedFood: EstimatedFood {
        EstimatedFood(
            name: name, calories: editableCalories, protein: editableProtein, carbs: editableCarbs, fat: editableFat,
            grams: baseServingSizeGrams, ingredients: editableIngredients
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
        editableNutrients = editableNutrients.stretched(
            oldGrams: editableIngredients.ingredientTotals.grams,
            newGrams: nextIngredients.ingredientTotals.grams
        )
        editableIngredients = nextIngredients
        let totals = nextIngredients.ingredientTotals
        editableCalories = totals.calories
        editableProtein = totals.protein
        editableCarbs = totals.carbs
        editableFat = totals.fat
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
    private var recipeServingsBinding: Binding<Int>? {
        guard allowsRecipeServings,
              RecipeServings.isAvailable(
                  ingredientCount: editableIngredients.count,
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
                    if !images.isEmpty {
                        Section {
                            FoodPhotoStrip(
                                ids: Array(images.indices),
                                image: { images.indices.contains($0) ? images[$0] : nil },
                                onOpen: { imagePreview = FullScreenImagePreview(images: images, initialIndex: $0) }
                            )
                        }
                    }

                    if usesSavedBarcodeLabel {
                        SavedBarcodeLabelNoticeSection()
                            .listRowBackground(AppColors.appCard)
                    }

                    Section {
                        FoodSummaryCard(
                            name: $name,
                            emoji: images.isEmpty ? emoji : nil,
                            calories: scaledCalories,
                            protein: scaledProtein,
                            carbs: scaledCarbs,
                            fat: scaledFat,
                            editing: .init(
                                isUnlocked: nutritionUnlocked,
                                onToggleLock: toggleNutritionLock,
                                onCalories: updateBaseCalories,
                                onProtein: { updateBaseDouble(from: $0) { editableProtein = $0 } },
                                onCarbs: { updateBaseDouble(from: $0) { editableCarbs = $0 } },
                                onFat: { updateBaseDouble(from: $0) { editableFat = $0 } }
                            )
                        )
                    } footer: {
                        if shownReferenceFood != nil || answeredBy != nil {
                            VStack(alignment: .leading, spacing: 6) {
                                if let answeredBy { Text(HostedBackupText.foodNote(answeredBy)) }
                                if let shownReferenceFood {
                                    Text(
                                        "Nutrition from USDA FoodData Central: \(shownReferenceFood)",
                                        comment: "Food review: note under the nutrition values of a single food whose values came from the bundled USDA database. The placeholder is USDA's English description of the food."
                                    )
                                }
                            }
                        }
                    }
                    .listRowBackground(AppColors.appCard)

                    // Allergen safety stays near the top for configured sensitivities;
                    // the longer product details sit at the end of the form (#426).
                    if !profile.configuredAllergenSensitivities.isEmpty {
                        Section("Allergen Check") {
                            Text(
                                makeFoodEntry(includeImage: false).allergenAnalysis(
                                    for: profile.configuredAllergenSensitivities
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
                        nutrients: $editableNutrients, scale: scale, shown: scaledNutrients,
                        isUnlocked: nutritionUnlocked, estimate: missingNutrients, estimator: nutrientsEstimator
                    )

                    Section("Meal") {
                        FoodMealTypeRow(mealType: Binding(get: { mealType }, set: { mealTypeOverride = $0 }))
                        DatePicker("Date", selection: Binding(get: { loggedAt }, set: { loggedAt = DiaryDay.picked($0, from: loggedAt) }), in: MealPlanning.selectableDates(), displayedComponents: .date)
                            .tint(AppColors.calorie)
                        DatePicker("Time", selection: $loggedAt, displayedComponents: .hourAndMinute)
                            .tint(AppColors.calorie)
                    }
                    .listRowBackground(AppColors.appCard)

                    if let productMetadata, productMetadata.hasDisplayDetails {
                        FoodProductMetadataSection(
                            metadata: productMetadata,
                            allergenSensitivities: profile.configuredAllergenSensitivities
                        )
                        .listRowBackground(AppColors.appCard)
                    }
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
                .contentMargins(.top, 8, for: .scrollContent)
                .navigationTitle("Review Food")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Cancel") { dismiss() }
                    }
                    FoodBarTitle(title: String(localized: "Review Food"))
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("What if?") { showWhatIfSheet = true }
                            .font(.system(.body, design: .rounded))
                            .tint(AppColors.calorie)
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        FoodMainActionButton("Log", action: logFood)
                            .disabled(submissionGate.isSubmitting || hasUnfinishedSum)
                    }
                    .staysInBar()
                }
                .sheet(isPresented: $showWhatIfSheet) {
                    WhatIfMealImpactSheet(
                        entry: makeFoodEntry(includeImage: false),
                        dayEntries: whatIfDayEntries,
                        profile: profile,
                        weightMetric: weightMetric
                    )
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
                .fullScreenImagePreview($imagePreview)
            }
        }
    }

    private func scrollQuantityIntoView(_ proxy: ScrollViewProxy) {
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.15) {
            withAnimation(.easeInOut(duration: 0.2)) {
                proxy.scrollTo(ScrollTarget.quantity, anchor: .bottom)
            }
        }
    }

    private func logFood() {
        guard submissionGate.begin() else { return }
        let entry = makeFoodEntry(includeImage: true)
        onLog(entry)
        dismiss()
    }

    private func makeFoodEntry(includeImage: Bool) -> FoodEntry {
        var entry = FoodEntry(
            name: name,
            calories: scaledCalories,
            protein: scaledProtein,
            carbs: scaledCarbs,
            fat: scaledFat,
            timestamp: loggedAt,
            imageData: includeImage ? images.first?.jpegData(compressionQuality: 0.5) : nil,
            additionalImageData: includeImage ? images.dropFirst().compactMap { $0.jpegData(compressionQuality: 0.5) } : [],
            emoji: emoji,
            source: source,
            mealType: mealType,
            servingSizeGrams: servingSizeIsKnown ? servingSizeGrams : nil,
            servingUnitOptions: servingSizeIsKnown ? servingUnitOptions : [],
            selectedServingUnit: servingSizeIsKnown
                ? (servingUnitOptions.isEmpty ? nil : selectedServingOption.unit)
                : "serving",
            selectedServingQuantity: servingSizeIsKnown
                ? (servingUnitOptions.isEmpty ? nil : selectedServingQuantity)
                : selectedServingQuantity,
            progressiveMeal: progressiveMeal,
            ingredients: scaledIngredients,
            productMetadata: productMetadata,
            aiAllergens: aiAllergens
        )
        entry.copyNutrients(from: scaledNutrients)
        return entry
    }

}

/// Explains a review prefilled from the user's saved nutrition label for a
/// barcode, and how to forget that label without any extra settings (#485).
private struct SavedBarcodeLabelNoticeSection: View {
    var body: some View {
        Section {
            Label {
                Text("Using your saved label for this barcode")
            } icon: {
                Image(systemName: "barcode.viewfinder")
                    .foregroundStyle(AppColors.calorie)
            }
        } footer: {
            Text("Open Food Facts has no nutrition for this product. To forget this label, delete the food logs that used it.")
        }
    }
}

struct IngredientEditorTarget: Identifiable {
    let id = UUID()
    let index: Int?
    let ingredient: MealIngredient
}

struct MealIngredientsSection: View {
    let ingredients: [MealIngredient]
    let onEdit: (Int) -> Void
    var onAdd: (() -> Void)? = nil
    var addMenu: AnyView? = nil
    /// "Servings in recipe" stepper; nil hides it (#458).
    var recipeServings: Binding<Int>? = nil
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit

    /// The picture column is there only when at least one ingredient has a picture.
    private var showsPictures: Bool {
        ingredients.contains { $0.imageFilename != nil || $0.emoji != nil }
    }

    var body: some View {
        Section {
            if ingredients.isEmpty {
                Text("No ingredient breakdown yet")
                    .foregroundStyle(.secondary)
            } else {
                ForEach(Array(ingredients.enumerated()), id: \.element.id) { index, ingredient in
                    Button {
                        onEdit(index)
                    } label: {
                        HStack(spacing: 12) {
                            if showsPictures { picture(of: ingredient) }
                            VStack(alignment: .leading, spacing: 3) {
                                HStack(alignment: .firstTextBaseline, spacing: 10) {
                                    Text(ingredient.name)
                                        .font(.system(.body, design: .rounded, weight: .medium))
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                    Text(energyUnit.format(kcal: ingredient.calories))
                                        .font(.system(.subheadline, design: .rounded, weight: .semibold))
                                        .monospacedDigit()
                                }
                                HStack(spacing: 8) {
                                    Text(verbatim: details(of: ingredient))
                                        .font(.system(.footnote, design: .rounded))
                                        .foregroundStyle(.secondary)
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                    if ingredient.referenceFood != nil { ReferenceFoodMark() }
                                }
                            }
                            SettingsChevron()
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }

            if let addMenu {
                addMenu
            } else if let onAdd {
                Button(action: onAdd) {
                    Label("Add Ingredient", systemImage: "plus.circle.fill")
                        .font(.system(.body, design: .rounded, weight: .semibold))
                }
                .tint(AppColors.calorie)
            }

            if let recipeServings {
                Stepper(value: recipeServings, in: RecipeServings.range) {
                    HStack {
                        Text("Servings in recipe")
                        Spacer()
                        Text(String(recipeServings.wrappedValue))
                            .monospacedDigit()
                            .foregroundStyle(.secondary)
                    }
                }
            }
        } header: {
            Text("Ingredients")
        } footer: {
            VStack(alignment: .leading, spacing: 4) {
                Text("Ingredient changes update the meal's calorie and macro totals automatically.")
                if ingredients.contains(where: { $0.referenceFood != nil }) {
                    Text("USDA marks ingredients whose calories and macros come from USDA FoodData Central for the estimated weight.")
                }
                if recipeServings != nil {
                    Text("Set this after adding every ingredient. Fud AI splits the recipe so you log 1 serving, and Saved Meals keep that serving size.")
                }
            }
        }
    }

    private func picture(of ingredient: MealIngredient) -> some View {
        Group {
            if let filename = ingredient.imageFilename,
               let data = FoodImageStore.shared.load(filename: filename),
               let image = UIImage(data: data) {
                Image(uiImage: image).resizable().scaledToFill()
            } else if let emoji = ingredient.emoji {
                Text(emoji).font(.title2)
            } else {
                Image(systemName: "fork.knife").foregroundStyle(.secondary)
            }
        }
        .frame(width: 40, height: 40)
        .background(Color.primary.opacity(0.06))
        .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
        .accessibilityHidden(true)
    }

    /// "140g · P 43.4g · C 0g · F 5g"
    private func details(of ingredient: MealIngredient) -> String {
        [
            MacroValueFormatter.withUnit(ingredient.grams),
            String(localized: "P", comment: "Abbreviation for protein.") + " " + MacroValueFormatter.withUnit(ingredient.protein),
            String(localized: "C", comment: "Abbreviation for carbs.") + " " + MacroValueFormatter.withUnit(ingredient.carbs),
            String(localized: "F", comment: "Abbreviation for fat.") + " " + MacroValueFormatter.withUnit(ingredient.fat)
        ].joined(separator: " · ")
    }
}

/// Marks an ingredient whose calories and macros come from the bundled USDA
/// database for its estimated weight (#762).
struct ReferenceFoodMark: View {
    var body: some View {
        Text(verbatim: "USDA")
            .font(.system(.caption2, design: .rounded, weight: .semibold))
            .foregroundStyle(.secondary)
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(Color.primary.opacity(0.06), in: Capsule())
            .accessibilityLabel(Text(
                "Values from USDA FoodData Central",
                comment: "Accessibility label of the USDA mark on an ingredient whose calories and macros come from the bundled USDA database."
            ))
    }
}

struct IngredientEditorSheet: View {
    let target: IngredientEditorTarget
    let onSave: (MealIngredient) -> Void
    let onDelete: (() -> Void)?

    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    /// Calories here are in the energy unit in use; save converts to kcal.
    @State private var numbers: IngredientNumbers
    private let energyUnit: EnergyUnit

    init(target: IngredientEditorTarget, onSave: @escaping (MealIngredient) -> Void, onDelete: (() -> Void)?) {
        let energyUnit = EnergyUnit.current
        self.target = target
        self.onSave = onSave
        self.onDelete = onDelete
        self.energyUnit = energyUnit
        _numbers = State(initialValue: IngredientNumbers(IngredientPortion(
            grams: target.ingredient.grams, calories: energyUnit.displayAmount(kcal: Double(target.ingredient.calories)),
            protein: target.ingredient.protein, carbs: target.ingredient.carbs, fat: target.ingredient.fat
        )))
        _name = State(initialValue: target.ingredient.name)
    }

    private var parsedIngredient: MealIngredient? {
        let trimmedName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedName.isEmpty, let portion = numbers.portion else { return nil }
        var ingredient = target.ingredient
        ingredient.name = trimmedName
        ingredient.grams = portion.grams
        ingredient.calories = energyUnit.kcal(fromDisplayed: portion.calories)
        ingredient.protein = portion.protein
        ingredient.carbs = portion.carbs
        ingredient.fat = portion.fat
        ingredient.referenceFood = MealIngredient.referenceFood(keptFrom: target.ingredient, edited: ingredient)
        return ingredient
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Ingredient") {
                    TextField("Name", text: $name)
                    valueRow("Weight", text: box(\.grams) { $0.setWeight($1) }, unit: "g", sum: .ingredientWeight)
                    KitchenScaleButton { numbers.setWeight(MacroValueFormatter.string($0)) }
                    valueRow("Calories", text: box(\.calories) { $0.setCalories($1) }, unit: energyUnit.symbol, sum: .calories)
                }
                .listRowBackground(AppColors.appCard)
                Section("Macros") {
                    valueRow("Protein", text: box(\.protein) { $0.setProtein($1) }, unit: "g")
                    valueRow("Carbs", text: box(\.carbs) { $0.setCarbs($1) }, unit: "g")
                    valueRow("Fat", text: box(\.fat) { $0.setFat($1) }, unit: "g")
                }
                .listRowBackground(AppColors.appCard)
                if let onDelete {
                    Section {
                        Button("Remove Ingredient", role: .destructive) {
                            onDelete()
                            dismiss()
                        }
                    }
                    .listRowBackground(AppColors.appCard)
                }
            }
            .settingsList()
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                FoodBarTitle(title: title)
                ToolbarItem(placement: .confirmationAction) {
                    FoodMainActionButton("Save") {
                        guard let ingredient = parsedIngredient else { return }
                        onSave(ingredient)
                        dismiss()
                    }
                    .disabled(parsedIngredient == nil)
                }
            }
        }
    }

    private var title: String {
        target.index == nil ? String(localized: "Add Ingredient") : String(localized: "Edit Ingredient")
    }

    private func box(
        _ text: KeyPath<IngredientNumbers, String>, set: @escaping (inout IngredientNumbers, String) -> Void
    ) -> Binding<String> {
        Binding(get: { numbers[keyPath: text] }, set: { set(&numbers, $0) })
    }

    private func valueRow(_ label: String, text: Binding<String>, unit: String, sum: FoodNumberSum = .macro) -> some View {
        FoodNutrientRow(label: label, unit: unit) {
            FoodSumField(label: label, text: text, sum: sum)
                .frame(maxWidth: 110)
                .accessibilityIdentifier("ingredient.\(label.lowercased())")
        }
    }
}

private struct WhatIfMealImpactSheet: View {
    let entry: FoodEntry
    let dayEntries: [FoodEntry]
    let profile: UserProfile
    let weightMetric: Bool

    @Environment(\.dismiss) private var dismiss
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    @State private var isLoadingSuggestion = true
    @State private var suggestion: String?
    @State private var suggestionError: String?

    private var currentTotals: WhatIfMacroTotals {
        WhatIfMacroTotals(entries: dayEntries)
    }

    private var mealTotals: WhatIfMacroTotals {
        WhatIfMacroTotals(entry: entry)
    }

    private var afterTotals: WhatIfMacroTotals {
        currentTotals + mealTotals
    }

    private var goals: WhatIfMacroTotals {
        WhatIfMacroTotals(
            calories: profile.effectiveCalories,
            protein: Double(profile.effectiveProtein),
            carbs: Double(profile.effectiveCarbs),
            fat: Double(profile.effectiveFat)
        )
    }

    private var suggestionTaskID: String {
        [
            entry.name,
            "\(entry.calories)",
            MacroValueFormatter.string(entry.protein),
            MacroValueFormatter.string(entry.carbs),
            MacroValueFormatter.string(entry.fat),
            "\(dayEntries.count)",
            "\(profile.effectiveCalories)",
            "\(profile.effectiveProtein)",
            "\(profile.effectiveCarbs)",
            "\(profile.effectiveFat)"
        ].joined(separator: "|")
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    WhatIfImpactRow(
                        label: "Calories",
                        added: "+\(energyUnit.format(kcal: entry.calories))",
                        after: "\(energyUnit.number(kcal: afterTotals.calories)) / \(energyUnit.format(kcal: goals.calories))",
                        remaining: remainingCaloriesText,
                        isOver: afterTotals.calories > goals.calories
                    )
                    WhatIfImpactRow(
                        label: "Protein",
                        added: "+\(MacroValueFormatter.withUnit(entry.protein))",
                        after: "\(MacroValueFormatter.string(afterTotals.protein)) / \(profile.effectiveProtein)g",
                        remaining: remainingMacroText(afterTotals.protein, goal: Double(profile.effectiveProtein)),
                        isOver: false
                    )
                    WhatIfImpactRow(
                        label: "Carbs",
                        added: "+\(MacroValueFormatter.withUnit(entry.carbs))",
                        after: "\(MacroValueFormatter.string(afterTotals.carbs)) / \(profile.effectiveCarbs)g",
                        remaining: remainingMacroText(afterTotals.carbs, goal: Double(profile.effectiveCarbs)),
                        isOver: afterTotals.carbs > Double(profile.effectiveCarbs)
                    )
                    WhatIfImpactRow(
                        label: "Fat",
                        added: "+\(MacroValueFormatter.withUnit(entry.fat))",
                        after: "\(MacroValueFormatter.string(afterTotals.fat)) / \(profile.effectiveFat)g",
                        remaining: remainingMacroText(afterTotals.fat, goal: Double(profile.effectiveFat)),
                        isOver: afterTotals.fat > Double(profile.effectiveFat)
                    )
                } header: {
                    Text("Impact on Today")
                } footer: {
                    Text("This does not log the meal. It shows what today would look like if you logged \(entry.name).")
                }
                .listRowBackground(AppColors.appCard)

                Section("AI Suggestion") {
                    if isLoadingSuggestion {
                        HStack(spacing: 12) {
                            ProgressView()
                            Text("Checking fit with your goals...")
                                .foregroundStyle(.secondary)
                        }
                        .padding(.vertical, 4)
                        WaitingFactCard()
                    } else if let suggestion {
                        Text(suggestion)
                            .textSelection(.enabled)
                    } else if let suggestionError {
                        VStack(alignment: .leading, spacing: 10) {
                            Text(suggestionError)
                                .foregroundStyle(.secondary)
                            Button("Retry") {
                                Task { await loadSuggestion() }
                            }
                            .font(.system(.body, design: .rounded, weight: .semibold))
                            .tint(AppColors.calorie)
                        }
                    }
                }
                .listRowBackground(AppColors.appCard)
            }
            .settingsList()
            .navigationTitle("What if?")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                        .font(.system(.body, design: .rounded, weight: .semibold))
                        .tint(AppColors.calorie)
                }
            }
            .task(id: suggestionTaskID) {
                await loadSuggestion()
            }
        }
    }

    private var remainingCaloriesText: String {
        let remaining = energyUnit.displayValue(kcal: goals.calories) - energyUnit.displayValue(kcal: afterTotals.calories)
        if remaining >= 0 {
            return String(localized: "\(energyUnit.format(displayed: remaining)) left")
        }
        return String(localized: "\(energyUnit.format(displayed: abs(remaining))) over")
    }

    private func remainingMacroText(_ value: Double, goal: Double) -> String {
        let remaining = goal - value
        if remaining >= 0 {
            return String(localized: "\(MacroValueFormatter.string(remaining))g left")
        }
        return String(localized: "\(MacroValueFormatter.string(abs(remaining)))g over")
    }

    @MainActor
    private func loadSuggestion() async {
        isLoadingSuggestion = true
        suggestion = nil
        suggestionError = nil

        do {
            let text = try await GeminiService.suggestMealWhatIf(
                entry: entry,
                dayEntries: dayEntries,
                profile: profile,
                weightMetric: weightMetric
            )
            suggestion = text.isEmpty
                ? String(localized: "No suggestion returned. You can still review the numbers above before logging.")
                : text
        } catch {
            suggestionError = GeminiService.analysisErrorMessage(error)
        }

        isLoadingSuggestion = false
    }
}

private struct WhatIfImpactRow: View {
    let label: String
    let added: String
    let after: String
    let remaining: String
    let isOver: Bool

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text(LocalizedDisplayText.text(label))
                    .fontWeight(.medium)
                Text(after)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }

            Spacer()

            VStack(alignment: .trailing, spacing: 3) {
                Text(added)
                    .fontWeight(.bold)
                    .foregroundStyle(AppColors.calorie)
                Text(remaining)
                    .font(.footnote)
                    .foregroundStyle(isOver ? Color.red : .secondary)
            }
        }
        .monospacedDigit()
        .padding(.vertical, 2)
    }
}

private struct WhatIfMacroTotals {
    var calories: Int
    var protein: Double
    var carbs: Double
    var fat: Double

    static let zero = WhatIfMacroTotals(calories: 0, protein: 0, carbs: 0, fat: 0)

    init(calories: Int, protein: Double, carbs: Double, fat: Double) {
        self.calories = calories
        self.protein = protein
        self.carbs = carbs
        self.fat = fat
    }

    init(entry: FoodEntry) {
        self.init(
            calories: entry.calories,
            protein: entry.protein,
            carbs: entry.carbs,
            fat: entry.fat
        )
    }

    init(entries: [FoodEntry]) {
        self = entries.reduce(.zero) { totals, entry in
            totals + WhatIfMacroTotals(entry: entry)
        }
    }

    static func + (lhs: WhatIfMacroTotals, rhs: WhatIfMacroTotals) -> WhatIfMacroTotals {
        WhatIfMacroTotals(
            calories: lhs.calories + rhs.calories,
            protein: lhs.protein + rhs.protein,
            carbs: lhs.carbs + rhs.carbs,
            fat: lhs.fat + rhs.fat
        )
    }
}

struct KeyboardDismissTapInstaller: UIViewRepresentable {
    func makeUIView(context: Context) -> KeyboardDismissTapView {
        KeyboardDismissTapView()
    }

    func updateUIView(_ uiView: KeyboardDismissTapView, context: Context) {
        uiView.installIfNeeded()
    }

    static func dismantleUIView(_ uiView: KeyboardDismissTapView, coordinator: ()) {
        uiView.removeGesture()
    }
}

final class KeyboardDismissTapView: UIView, UIGestureRecognizerDelegate {
    private weak var installedWindow: UIWindow?
    private var tapGesture: UITapGestureRecognizer?

    override func didMoveToWindow() {
        super.didMoveToWindow()
        installIfNeeded()
    }

    func installIfNeeded() {
        guard let window, installedWindow !== window else { return }
        removeGesture()

        let gesture = UITapGestureRecognizer(target: self, action: #selector(handleTap))
        gesture.cancelsTouchesInView = false
        gesture.delegate = self
        window.addGestureRecognizer(gesture)

        installedWindow = window
        tapGesture = gesture
    }

    func removeGesture() {
        if let tapGesture, let installedWindow {
            installedWindow.removeGestureRecognizer(tapGesture)
        }
        tapGesture = nil
        installedWindow = nil
    }

    @objc private func handleTap() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }

    func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
        !touch.viewContainsInputOrControl
    }
}

struct EndEditingDecimalTextField: UIViewRepresentable {
    @Binding var text: String
    let focusRequest: Int
    var onEditingChanged: (Bool) -> Void
    var keyboardType: UIKeyboardType = .decimalPad
    var placeholder: String = "0"
    var accessibilityLabel: String? = nil
    var showsCalculatorToolbar = false
    /// For the number boxes beside Quantity, which take other results than it does (`FoodSumField`).
    var sum: FoodNumberSum? = nil
    var look: FoodSumField.Look? = nil

    func makeUIView(context: Context) -> UITextField {
        let textField = look.map { FittingTextField(look: $0) } ?? UITextField()
        textField.delegate = context.coordinator
        textField.keyboardType = keyboardType
        textField.textAlignment = .right
        textField.placeholder = placeholder
        textField.accessibilityLabel = accessibilityLabel
        let body = UIFont.systemFont(ofSize: 17, weight: .medium)
        textField.font = UIFontMetrics(forTextStyle: .body).scaledFont(
            for: body.fontDescriptor.withDesign(.rounded).map { UIFont(descriptor: $0, size: 0) } ?? body
        )
        textField.adjustsFontForContentSizeCategory = true
        if let look { apply(look, to: textField, isRightToLeft: context.environment.layoutDirection == .rightToLeft) }
        context.coordinator.textField = textField
        textField.inputAccessoryView = context.coordinator.makeInputAccessoryView()
        textField.addTarget(context.coordinator, action: #selector(Coordinator.textDidChange(_:)), for: .editingChanged)
        return textField
    }

    func updateUIView(_ textField: UITextField, context: Context) {
        if textField.text != text {
            textField.text = text
        }
        textField.keyboardType = keyboardType
        textField.placeholder = placeholder
        textField.accessibilityLabel = accessibilityLabel
        if let look {
            textField.textColor = UIColor(look.color)
            textField.setNeedsLayout()
        }
        context.coordinator.update(text: $text, onEditingChanged: onEditingChanged)
        context.coordinator.refreshPreview(for: text)
        if context.coordinator.lastFocusRequest != focusRequest {
            context.coordinator.lastFocusRequest = focusRequest
            DispatchQueue.main.async {
                // A tap inside a number being typed only moves the cursor.
                if look != nil, textField.isFirstResponder { return }
                textField.becomeFirstResponder()
                Self.moveCaretToEnd(in: textField)
            }
        }
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: UITextField, context: Context) -> CGSize? {
        guard let look else { return nil }
        let font = look.font
        let shown = text.isEmpty ? placeholder : text
        // Room for the cursor after the last digit.
        let ideal = ceil((shown as NSString).size(withAttributes: [.font: font]).width) + 4
        let width = proposal.width ?? ideal
        return CGSize(width: look.hugsText ? min(ideal, width) : width, height: ceil(font.lineHeight))
    }

    private func apply(_ look: FoodSumField.Look, to textField: UITextField, isRightToLeft: Bool) {
        textField.adjustsFontForContentSizeCategory = false
        textField.font = look.font
        // A sum reads from left to right in every language.
        let paragraph = NSMutableParagraphStyle()
        paragraph.baseWritingDirection = .leftToRight
        paragraph.alignment = (look.alignment == .leading) == isRightToLeft ? .right : .left
        textField.defaultTextAttributes[.paragraphStyle] = paragraph
        textField.textAlignment = paragraph.alignment
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(
            text: $text,
            focusRequest: focusRequest,
            onEditingChanged: onEditingChanged,
            showsCalculatorToolbar: showsCalculatorToolbar,
            sum: sum
        )
    }

    private static func moveCaretToEnd(in textField: UITextField) {
        let end = textField.endOfDocument
        textField.selectedTextRange = textField.textRange(from: end, to: end)
    }

    final class Coordinator: NSObject, UITextFieldDelegate {
        @Binding private var text: String
        var lastFocusRequest: Int
        private var onEditingChanged: (Bool) -> Void
        private let showsCalculatorToolbar: Bool
        private let sum: FoodNumberSum?
        /// What an unfinished sum goes back to when the box is left.
        private var lastUsable = ""
        weak var textField: UITextField?
        private weak var equalsButton: UIButton?

        init(
            text: Binding<String>,
            focusRequest: Int,
            onEditingChanged: @escaping (Bool) -> Void,
            showsCalculatorToolbar: Bool,
            sum: FoodNumberSum?
        ) {
            self._text = text
            self.lastFocusRequest = focusRequest
            self.onEditingChanged = onEditingChanged
            self.showsCalculatorToolbar = showsCalculatorToolbar
            self.sum = sum
        }

        func update(text: Binding<String>, onEditingChanged: @escaping (Bool) -> Void) {
            _text = text
            self.onEditingChanged = onEditingChanged
        }

        @objc func textDidChange(_ textField: UITextField) {
            text = textField.text ?? ""
            noteUsable(text)
            refreshPreview(for: text)
        }

        func makeInputAccessoryView() -> UIView {
            if showsCalculatorToolbar {
                return makeCalculatorAccessoryView()
            }

            let doneItem = UIBarButtonItem(title: "Done", style: .plain, target: self, action: #selector(doneTapped))
            doneItem.tintColor = Self.calorieTint

            let toolbar = UIToolbar()
            toolbar.items = [flexibleSpace(), doneItem]
            toolbar.sizeToFit()
            return toolbar
        }

        private func makeCalculatorAccessoryView() -> UIView {
            let accessory = UIView()
            accessory.frame = CGRect(x: 0, y: 0, width: UIScreen.main.bounds.width, height: 52)
            accessory.autoresizingMask = [.flexibleWidth]
            accessory.backgroundColor = .clear

            let material: UIVisualEffect
            if #available(iOS 26.0, *) {
                let glass = UIGlassEffect(style: .regular)
                glass.tintColor = Self.calorieTint.withAlphaComponent(0.08)
                material = glass
            } else {
                material = UIBlurEffect(style: .systemChromeMaterial)
            }
            let glassSurface = UIVisualEffectView(effect: material)
            glassSurface.clipsToBounds = true
            glassSurface.layer.cornerRadius = 16
            glassSurface.layer.cornerCurve = .continuous
            glassSurface.translatesAutoresizingMaskIntoConstraints = false
            accessory.addSubview(glassSurface)

            let clear = button("C", action: #selector(clearTapped), accessibilityLabel: String(localized: "Clear", comment: "Calculator key read by VoiceOver."))
            let add = button("+", action: #selector(addTapped), accessibilityLabel: String(localized: "calculator.add", defaultValue: "Add", comment: "Calculator key read by VoiceOver."))
            let subtract = button("−", action: #selector(subtractTapped), accessibilityLabel: String(localized: "Subtract", comment: "Calculator key read by VoiceOver."))
            let multiply = button("×", action: #selector(multiplyTapped), accessibilityLabel: String(localized: "Multiply", comment: "Calculator key read by VoiceOver."))
            let divide = button("÷", action: #selector(divideTapped), accessibilityLabel: String(localized: "Divide", comment: "Calculator key read by VoiceOver."))
            let equals = button("=", action: #selector(equalsTapped), accessibilityLabel: String(localized: "Equals", comment: "Calculator key read by VoiceOver."))
            let done = button(String(localized: "Done"), action: #selector(doneTapped), accessibilityLabel: String(localized: "Done"), emphasized: true)
            equalsButton = equals

            let stack = UIStackView(arrangedSubviews: [clear, add, subtract, multiply, divide, equals, done])
            stack.axis = .horizontal
            stack.alignment = .fill
            stack.distribution = .fillEqually
            stack.spacing = 5
            stack.translatesAutoresizingMaskIntoConstraints = false
            glassSurface.contentView.addSubview(stack)
            NSLayoutConstraint.activate([
                glassSurface.leadingAnchor.constraint(equalTo: accessory.leadingAnchor, constant: 8),
                glassSurface.trailingAnchor.constraint(equalTo: accessory.trailingAnchor, constant: -8),
                glassSurface.topAnchor.constraint(equalTo: accessory.topAnchor, constant: 4),
                glassSurface.bottomAnchor.constraint(equalTo: accessory.bottomAnchor, constant: -4),
                stack.leadingAnchor.constraint(equalTo: glassSurface.contentView.leadingAnchor, constant: 5),
                stack.trailingAnchor.constraint(equalTo: glassSurface.contentView.trailingAnchor, constant: -5),
                stack.topAnchor.constraint(equalTo: glassSurface.contentView.topAnchor, constant: 4),
                stack.bottomAnchor.constraint(equalTo: glassSurface.contentView.bottomAnchor, constant: -4)
            ])
            return accessory
        }

        @objc func doneTapped() {
            collapseExpressionIfValid()
            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        }

        @objc private func clearTapped() {
            replaceText(with: "")
        }

        @objc private func addTapped() { append(operation: "+") }
        @objc private func subtractTapped() { append(operation: "−") }
        @objc private func multiplyTapped() { append(operation: "×") }
        @objc private func divideTapped() { append(operation: "÷") }

        @objc private func equalsTapped() {
            collapseExpressionIfValid()
        }

        func textFieldDidBeginEditing(_ textField: UITextField) {
            noteUsable(textField.text ?? "")
            onEditingChanged(true)
            DispatchQueue.main.async {
                EndEditingDecimalTextField.moveCaretToEnd(in: textField)
            }
        }

        func textFieldDidEndEditing(_ textField: UITextField) {
            let typed = textField.text ?? ""
            if let sum, FoodNumberSum.isSum(typed) {
                replaceText(with: sum.resolved(typed) ?? lastUsable)
            }
            onEditingChanged(false)
        }

        func refreshPreview(for expression: String) {
            guard showsCalculatorToolbar, let result = result(of: expression) else {
                equalsButton?.setTitle("=", for: .normal)
                return
            }
            equalsButton?.setTitle("= \(result)", for: .normal)
        }

        /// The result of a finished sum, as the box writes it.
        private func result(of expression: String) -> String? {
            if let sum { return FoodNumberSum.isSum(expression) ? sum.resolved(expression) : nil }
            guard ServingAmountExpression.containsOperation(expression),
                  let result = ServingAmountExpression.evaluate(expression), result > 0 else { return nil }
            return ServingUnitEditor.formatQuantity(result)
        }

        private func noteUsable(_ typed: String) {
            if let usable = sum?.resolved(typed) { lastUsable = usable }
        }

        private func append(operation: Character) {
            replaceText(with: ServingAmountExpression.appending(operation, to: text))
        }

        private func collapseExpressionIfValid() {
            if sum != nil {
                if let result = result(of: text) { replaceText(with: result) }
                return
            }
            guard let result = ServingAmountExpression.evaluate(text), result > 0 else { return }
            replaceText(with: ServingUnitEditor.formatQuantity(result))
        }

        private func replaceText(with newValue: String) {
            text = newValue
            textField?.text = newValue
            noteUsable(newValue)
            refreshPreview(for: newValue)
            if let textField {
                EndEditingDecimalTextField.moveCaretToEnd(in: textField)
            }
        }

        private func button(
            _ title: String,
            action: Selector,
            accessibilityLabel: String,
            emphasized: Bool = false
        ) -> UIButton {
            let button = UIButton(type: .system)
            button.setTitle(title, for: .normal)
            button.setTitleColor(emphasized ? UIColor(AppColors.onCalorie) : Self.calorieTint, for: .normal)
            button.titleLabel?.font = .systemFont(ofSize: 16, weight: .semibold)
            button.titleLabel?.adjustsFontSizeToFitWidth = true
            button.titleLabel?.minimumScaleFactor = 0.72
            button.backgroundColor = emphasized ? Self.calorieTint : .clear
            button.layer.cornerRadius = 10
            button.accessibilityLabel = accessibilityLabel
            button.addTarget(self, action: action, for: .touchUpInside)
            return button
        }

        private func flexibleSpace() -> UIBarButtonItem {
            UIBarButtonItem(systemItem: .flexibleSpace)
        }

        private static var calorieTint: UIColor { UIColor(AppColors.calorie) }
    }
}

private extension UITouch {
    var viewContainsInputOrControl: Bool {
        var currentView = view
        while let view = currentView {
            if view is UITextField || view is UITextView || view is UIControl {
                return true
            }
            currentView = view.superview
        }
        return false
    }
}
