import Foundation
import CoreFoundation
import UIKit

struct GeminiService {
    struct FoodAnalysis {
        var name: String
        var calories: Int
        var protein: Double
        var carbs: Double
        var fat: Double
        var servingSizeGrams: Double
        var emoji: String?
        var sugar: Double?
        var addedSugar: Double?
        var fiber: Double?
        var saturatedFat: Double?
        var monounsaturatedFat: Double?
        var polyunsaturatedFat: Double?
        var cholesterol: Double?
        var caffeine: Double?
        var supplementalNutrients: [String: Double] = [:]
        var sodium: Double?
        var potassium: Double?
        var transFat: Double?
        var calcium: Double?
        var iron: Double?
        var magnesium: Double?
        var zinc: Double?
        var vitaminA: Double?
        var vitaminC: Double?
        var vitaminD: Double?
        var vitaminB12: Double?
        var vitaminE: Double?
        var vitaminK: Double?
        var folate: Double?
        var omega3: Double?
        var servingUnitOptions: [ServingUnitOption] = []
        var selectedServingUnit: String?
        var selectedServingQuantity: Double?
        /// False only for a restored/legacy log whose nutrition totals are
        /// known but whose original food mass was never recoverable.
        var servingSizeIsKnown = true
        var requiresServingUnitFallback = false
        var progressiveMeal = false
        var ingredients: [MealIngredient] = []
        var productMetadata: FoodProductMetadata? = nil
        var aiAllergens: [String] = []
        /// For a single food: the USDA description its values came from (#762).
        /// Ingredients carry their own; see `MealIngredient.referenceFood`.
        var referenceFood: String? = nil

        /// When the model also returned a breakdown, the header macros are the sum of that list.
        func withIngredientMacroTotals() -> FoodAnalysis {
            guard !ingredients.isEmpty else { return self }
            let totals = ingredients.ingredientTotals
            var next = self
            next.calories = totals.calories
            next.protein = totals.protein
            next.carbs = totals.carbs
            next.fat = totals.fat
            return next
        }
    }

    struct NutritionLabelAnalysis {
        var name: String
        var caloriesPer100g: Double
        var proteinPer100g: Double
        var carbsPer100g: Double
        var fatPer100g: Double
        var servingSizeGrams: Double?
        var sugarPer100g: Double?
        var addedSugarPer100g: Double?
        var fiberPer100g: Double?
        var saturatedFatPer100g: Double?
        var monounsaturatedFatPer100g: Double?
        var polyunsaturatedFatPer100g: Double?
        var cholesterolPer100g: Double?
        var caffeinePer100g: Double?
        var supplementalNutrientsPer100g: [String: Double] = [:]
        var sodiumPer100g: Double?
        var potassiumPer100g: Double?
        var transFatPer100g: Double?
        var calciumPer100g: Double?
        var ironPer100g: Double?
        var magnesiumPer100g: Double?
        var zincPer100g: Double?
        var vitaminAPer100g: Double?
        var vitaminCPer100g: Double?
        var vitaminDPer100g: Double?
        var vitaminB12Per100g: Double?
        var vitaminEPer100g: Double?
        var vitaminKPer100g: Double?
        var folatePer100g: Double?
        var omega3Per100g: Double?
        var servingUnitOptions: [ServingUnitOption] = []
        var requiresServingUnitFallback = false
        var aiAllergens: [String] = []

        func scaled(to grams: Double) -> FoodAnalysis {
            let selectedOption = servingUnitOptions.first
            let scale = grams / 100
            return FoodAnalysis(
                name: name,
                calories: Int(round(caloriesPer100g * scale)),
                protein: proteinPer100g * scale,
                carbs: carbsPer100g * scale,
                fat: fatPer100g * scale,
                servingSizeGrams: grams,
                sugar: sugarPer100g.map { round($0 * scale * 10) / 10 },
                addedSugar: addedSugarPer100g.map { round($0 * scale * 10) / 10 },
                fiber: fiberPer100g.map { round($0 * scale * 10) / 10 },
                saturatedFat: saturatedFatPer100g.map { round($0 * scale * 10) / 10 },
                monounsaturatedFat: monounsaturatedFatPer100g.map { round($0 * scale * 10) / 10 },
                polyunsaturatedFat: polyunsaturatedFatPer100g.map { round($0 * scale * 10) / 10 },
                cholesterol: cholesterolPer100g.map { round($0 * scale * 10) / 10 },
                caffeine: caffeinePer100g.map { round($0 * scale * 10) / 10 },
                supplementalNutrients: NutrientMap.rounded(supplementalNutrientsPer100g, scaledBy: scale),
                sodium: sodiumPer100g.map { round($0 * scale * 10) / 10 },
                potassium: potassiumPer100g.map { round($0 * scale * 10) / 10 },
                transFat: transFatPer100g.map { round($0 * scale * 10) / 10 },
                calcium: calciumPer100g.map { round($0 * scale * 10) / 10 },
                iron: ironPer100g.map { round($0 * scale * 10) / 10 },
                magnesium: magnesiumPer100g.map { round($0 * scale * 10) / 10 },
                zinc: zincPer100g.map { round($0 * scale * 10) / 10 },
                vitaminA: vitaminAPer100g.map { round($0 * scale * 10) / 10 },
                vitaminC: vitaminCPer100g.map { round($0 * scale * 10) / 10 },
                vitaminD: vitaminDPer100g.map { round($0 * scale * 10) / 10 },
                vitaminB12: vitaminB12Per100g.map { round($0 * scale * 10) / 10 },
                vitaminE: vitaminEPer100g.map { round($0 * scale * 10) / 10 },
                vitaminK: vitaminKPer100g.map { round($0 * scale * 10) / 10 },
                folate: folatePer100g.map { round($0 * scale * 10) / 10 },
                omega3: omega3Per100g.map { round($0 * scale * 10) / 10 },
                servingUnitOptions: servingUnitOptions,
                selectedServingUnit: selectedOption?.unit,
                selectedServingQuantity: selectedOption?.quantity(for: grams),
                aiAllergens: aiAllergens
            )
        }
    }

    /// AI-computed daily targets returned by `calculateGoals`.
    struct GoalCalculation {
        var calories: Int
        var protein: Int
        var carbs: Int
        var fat: Int
        var reason: String?
        var maintenance: Int?
        var nutrients: OptionalNutrientGoals?
        /// Whether the maintenance came from the user's own food and weight logs.
        var fromLogs = false

        /// Enough logs beat everything else. Until then, Energy Burn, then the profile formula.
        static func ownMaintenance(profile: UserProfile, measured: Int?, learned: Int? = nil) -> Int {
            [learned, profile.startingEnergyBurn(measured), Int(profile.tdee)].compactMap { $0 }
                .first { (800...6000).contains($0) } ?? min(6000, max(800, Int(profile.tdee)))
        }

        static func local(profile: UserProfile, measured: Int?, learned: Int?) -> Self {
            let maintenance = ownMaintenance(profile: profile, measured: measured, learned: learned)
            let calories = min(6000, max(800, maintenance + profile.calorieAdjustment))
            // Match the 4/4/9 sum exactly, including when a low target leaves little room.
            let minimumFat = 10 + (calories - 10) % 4
            let protein = min(max(10, profile.proteinGoal), 500, (calories - minimumFat * 9) / 4)
            let capacity = min(400, (calories - protein * 4) / 9)
            let fat = max(minimumFat, GeminiService.closestFat(
                to: min(capacity, max(10, profile.fatGoal)), maximum: capacity, requiredRemainder: calories % 4
            ))
            return Self(calories: calories, protein: protein, carbs: (calories - protein * 4 - fat * 9) / 4,
                        fat: fat, maintenance: maintenance, fromLogs: learned == maintenance)
        }

        func apply(to profile: inout UserProfile) {
            profile.planMaintenance = maintenance
            profile.planMaintenanceFromLogs = maintenance == nil ? nil : fromLogs
            profile.customCalories = calories
            profile.customProtein = protein
            profile.customCarbs = carbs
            profile.customFat = fat
            profile.autoBalanceMacro = nil
            profile.clearLocks()
            if let nutrients { OptionalNutrientGoals.save(OptionalNutrientGoals.current.applying(nutrients)) }
        }
    }

    private struct MacroTotals {
        var calories: Int
        var protein: Double
        var carbs: Double
        var fat: Double

        static let zero = MacroTotals(calories: 0, protein: 0, carbs: 0, fat: 0)

        static func + (lhs: MacroTotals, rhs: MacroTotals) -> MacroTotals {
            MacroTotals(
                calories: lhs.calories + rhs.calories,
                protein: lhs.protein + rhs.protein,
                carbs: lhs.carbs + rhs.carbs,
                fat: lhs.fat + rhs.fat
            )
        }
    }

    enum AnalysisError: LocalizedError {
        case noAPIKey
        case imageConversionFailed
        case photoLimit(provider: String, limit: Int)
        case networkError(Error)
        case invalidResponse
        case apiError(String)
        case requestFailed(AIErrorKind)

        var errorDescription: String? {
            switch self {
            case .noAPIKey:
                return AIErrorKind.noKey.message
            case .photoLimit(let provider, let limit):
                return String(localized: "\(provider) accepts at most \(limit) photos per request. Keep your selection to \(limit) photos.")
            case .imageConversionFailed:
                return AIErrorKind.imageConversion.message
            case .networkError(let error):
                return AIErrorKind.network(error).message
            case .invalidResponse:
                return AIErrorKind.invalidResponse.message
            case .apiError(let message):
                return AIErrorKind.classify(status: 0, raw: message).message
            case .requestFailed(let kind):
                return kind.message
            }
        }
    }

    static func analysisErrorMessage(_ error: Error) -> String {
        if error is AnalysisError || error is AnalysisFallbackError || error is Gemma4LocalModelManager.LocalModelError {
            return error.localizedDescription
        }
        if let hosted = error as? HostedAIQuotaError, let message = hosted.errorDescription {
            return message
        }
        if let hosted = error as? HostedAIServiceError, let message = hosted.errorDescription {
            return message
        }
        if (error as NSError).domain == NSURLErrorDomain { return AIErrorKind.network(error).message }
        return AIErrorKind.generic.message
    }

    static func foodNameInstruction(
        localization: String = Bundle.main.preferredLocalizations.first(where: { $0 != "Base" }) ?? "en"
    ) -> String {
        let language = Locale(identifier: "en").localizedString(forIdentifier: localization) ?? localization
        return AIPrompts.text("food.language", ["language": language, "language_code": localization])
    }

    /// The rules every food request ends with, whichever prompt it starts from. The USDA (#762)
    /// and amino acid (#491) instructions stay opt-in.
    static func withFoodAnalysisAddenda(
        _ prompt: String,
        referenceFoods: Bool = ReferenceFoodSettings.isEnabled,
        aminoAcids: Bool = AminoAcidSettings.isEnabled
    ) -> String {
        if referenceFoods { ReferenceFoodSettings.preloadIfEnabled() }
        return AIPrompts.joined(
            prompt,
            foodNameInstruction(),
            CanonicalFoodAllergens.prompt,
            referenceFoods ? ReferenceFoodSettings.promptInstruction : nil,
            aminoAcids ? AminoAcidEstimates.foodPromptInstruction : nil
        )
    }

    /// What the user typed about their photos, or nil when they typed nothing.
    private static func mealNote(_ description: String?) -> String? {
        guard let description, !description.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return nil }
        return AIPrompts.text("food.note", ["description": description])
    }

    // MARK: - Public API (unchanged interface)

    static func suggestMealWhatIf(
        entry: FoodEntry,
        dayEntries: [FoodEntry],
        profile: UserProfile,
        weightMetric: Bool
    ) async throws -> String {
        return try await runWithHostedQuota(.whatIf) {
        let current = macroTotals(for: dayEntries)
        let meal = macroTotals(for: entry)
        let after = current + meal
        let goals = MacroTotals(
            calories: profile.effectiveCalories,
            protein: Double(profile.effectiveProtein),
            carbs: Double(profile.effectiveCarbs),
            fat: Double(profile.effectiveFat)
        )
        let remaining = MacroTotals(
            calories: goals.calories - after.calories,
            protein: goals.protein - after.protein,
            carbs: goals.carbs - after.carbs,
            fat: goals.fat - after.fat
        )
        let existingMeals = dayEntries.isEmpty
            ? AIPrompts.text("what_if.no_meals")
            : dayEntries.prefix(12).map { "- \($0.name): \(macroLine(macroTotals(for: $0)))" }.joined(separator: "\n")
        let weight = weightMetric
            ? String(format: "%.1f kg", profile.weightKg)
            : String(format: "%.1f lb", profile.weightKg * 2.20462)
        let bodyFat = profile.bodyFatPercentage.map { "\(Int(($0 * 100).rounded()))%" } ?? "not set"
        let prompt = AIPrompts.joined(
            AIPrompts.text("what_if.meal", [
                "goal": profile.goal.displayName,
                "activity": profile.activityLevel.displayName,
                "weight": weight,
                "body_fat": bodyFat,
                "targets": macroLine(goals),
                "logged": macroLine(current),
                "meal_name": entry.name,
                "meal": macroLine(meal),
                "after": macroLine(after),
                "remaining": macroLine(remaining),
                "existing_meals": existingMeals,
            ]),
            // Nil for kcal users, so their prompt is unchanged.
            EnergyUnit.current.aiReplyInstruction()
        )

        let text = try await callAI(prompt: prompt, image: nil, jsonResponse: false)
        return text.trimmingCharacters(in: .whitespacesAndNewlines)
        }
    }

    static func analyzeWorkout(description: String, date: Date, unit: WeightUnit,
                               library: [ExerciseLibraryItem]) async throws -> WorkoutTextDraft {
        guard !description.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, description.count <= 16000 else {
            throw WorkoutTextError.invalid(String(localized: "The workout conversation is too long. Please start over."))
        }
        return try await runWithHostedQuota(.workoutAI) {
            let searchResponse = try await callAI(prompt: WorkoutTextDraft.searchPrompt(description: description), image: nil)
            let queries = WorkoutTextDraft.searchQueries(searchResponse, fallback: description)
            let prompt = WorkoutTextDraft.prompt(description: description, selectedDate: date, unit: unit, library: library, searchQueries: queries)
            return try WorkoutTextDraft.parse(try await callAI(prompt: prompt, image: nil), library: library)
        }
    }

    static func analyzeTextInput(
        description: String,
        skipHostedMetering: Bool = false,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> FoodAnalysis {
        let prompt = AIPrompts.text("food.text", ["description": description])
        progress?(AnalysisProgressUpdate(stage: .preparing))
        return try await runWithHostedQuota(.textFood, skip: skipHostedMetering) {
            let analysis = try await callTextFoodAnalysis(
                prompt: withFoodAnalysisAddenda(prompt),
                description: description,
                progress: progress
            )
            // The repair request may hit the provider again. Only call the result
            // "validating" after it has actually answered.
            let repaired = await addingFallbackServingUnits(
                to: analysis,
                image: nil,
                description: description,
                progress: progress
            )
            progress?(AnalysisProgressUpdate(stage: .validating))
            return repaired
        }
    }

    static func autoAnalyze(
        image: UIImage,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> FoodAnalysis {
        let prompt = AIPrompts.text("food.photo_or_label")
        progress?(AnalysisProgressUpdate(stage: .preparing))
        return try await runWithHostedQuota(.photoFood) {
            let text = try await callAI(prompt: withFoodAnalysisAddenda(prompt), image: image, progress: progress)
            let analysis = try parseFoodAnalysis(from: text)
            let repaired = await addingFallbackServingUnits(
                to: analysis,
                image: image,
                description: nil,
                progress: progress
            )
            progress?(AnalysisProgressUpdate(stage: .validating))
            return repaired
        }
    }

    static func analyzeFood(
        image: UIImage,
        description: String? = nil,
        skipHostedMetering: Bool = false,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> FoodAnalysis {
        let prompt = AIPrompts.joined(AIPrompts.text("food.photo"), mealNote(description))

        progress?(AnalysisProgressUpdate(stage: .preparing))
        return try await runWithHostedQuota(.photoFood, skip: skipHostedMetering) {
            if let onDevice = try await analyzeFoodWithAppleIntelligenceIfSelected(
                images: [image],
                description: description,
                progress: progress
            ) {
                let repaired = await addingFallbackServingUnits(
                    to: onDevice,
                    image: image,
                    description: description,
                    progress: progress
                )
                progress?(AnalysisProgressUpdate(stage: .validating))
                return repaired
            }
            let text = try await callAI(prompt: withFoodAnalysisAddenda(prompt), image: image, progress: progress)
            let analysis = try parseFoodAnalysis(from: text)
            let repaired = await addingFallbackServingUnits(
                to: analysis,
                image: image,
                description: description,
                progress: progress
            )
            progress?(AnalysisProgressUpdate(stage: .validating))
            return repaired
        }
    }

    static func multiPhotoAnalysisPrompt(
        progressiveMeal: Bool,
        description: String? = nil,
        portionScaleSection: String? = nil
    ) -> String {
        AIPrompts.joined(
            AIPrompts.text(progressiveMeal ? "food.photos_progressive" : "food.photos"),
            mealNote(description),
            portionScaleSection
        )
    }

    static func analyzeFood(
        images: [UIImage],
        description: String? = nil,
        progressiveMeal: Bool = false,
        skipHostedMetering: Bool = false,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> FoodAnalysis {
        guard !images.isEmpty else { throw AnalysisError.imageConversionFailed }

        // Photos taken with the AR Measure camera carry the table's real-world scale (#601).
        // Every photo is sent: hosted analysis fails up front rather than drop any (#801).
        let portionScaleSection = PortionScale.promptSection(for: images.map(PortionScaleRegistry.scale(for:)))
        let prompt = multiPhotoAnalysisPrompt(
            progressiveMeal: progressiveMeal,
            description: description,
            portionScaleSection: portionScaleSection
        )

        progress?(AnalysisProgressUpdate(stage: .preparing))
        return try await runWithHostedQuota(.photoFood, skip: skipHostedMetering) {
            let labelText = OnDeviceLabelText(images: images)
            if let onDevice = try await analyzeFoodWithAppleIntelligenceIfSelected(
                images: images,
                description: description,
                progressiveMeal: progressiveMeal,
                labelText: labelText,
                portionScaleSection: portionScaleSection,
                progress: progress
            ) {
                var result = await addingFallbackServingUnits(
                    to: onDevice,
                    image: images[0],
                    description: description,
                    progress: progress
                )
                result.progressiveMeal = progressiveMeal
                progress?(AnalysisProgressUpdate(stage: .validating))
                return result
            }
            let text = try await callAI(prompt: withFoodAnalysisAddenda(prompt), images: images, labelText: labelText, progress: progress)
            let analysis = try parseFoodAnalysis(from: text)
            var result = await addingFallbackServingUnits(
                to: analysis,
                image: images[0],
                description: description,
                progress: progress
            )
            result.progressiveMeal = progressiveMeal
            progress?(AnalysisProgressUpdate(stage: .validating))
            return result
        }
    }

    static func analyzeNutritionLabel(image: UIImage) async throws -> NutritionLabelAnalysis {
        let prompt = AIPrompts.joined(
            AIPrompts.text("label.per_100g"),
            foodNameInstruction(),
            CanonicalFoodAllergens.prompt,
            AminoAcidSettings.isEnabled ? AminoAcidEstimates.labelPromptInstruction : nil
        )
        return try await runWithHostedQuota(.photoFood) {
            let text = try await callAI(prompt: prompt, image: image)
            let analysis = try parseNutritionLabel(from: text)
            return await addingFallbackServingUnits(to: analysis, image: image)
        }
    }

    /// Estimates the nutrients that `food` lacks, for the portion it describes.
    static func estimateMissingNutrients(_ food: MissingNutrients) async throws -> [FoodNutrient: Double] {
        func parse(_ text: String) throws -> [FoodNutrient: Double] {
            guard let data = extractJSON(from: text).data(using: .utf8),
                  let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
            else { throw AnalysisError.invalidResponse }
            let estimates = food.estimates(from: json)
            guard !estimates.isEmpty else { throw AnalysisError.invalidResponse }
            return estimates
        }
        return try await runWithHostedQuota(.missingNutrients) {
            try parse(await callAI(prompt: food.prompt, images: [], validatePrimary: { _ = try parse($0) }))
        }
    }

    /// Extracts clearly positive/elevated sensitizations from an ISAC/ALEX-style allergy lab report image.
    /// Returns plain common food/allergen names (not component codes). Empty if none found.
    static func extractAllergensFromLabReport(image: UIImage) async throws -> [String] {
        try await extractAllergensFromLabReport(images: [image])
    }

    static func extractAllergensFromLabReport(images: [UIImage]) async throws -> [String] {
        guard !images.isEmpty else { throw AnalysisError.imageConversionFailed }
        let prompt = AIPrompts.text("lab_report.allergens")
        return try await runWithHostedQuota(.allergensLab) {
            let text = try await callAI(prompt: prompt, images: images)
            return try parseAllergensFromLabReport(from: text)
        }
    }

    /// Identifies the exercise in a custom-exercise photo. Metadata is limited to
    /// `options`; the result only prefills the editor and is never saved here.
    static func suggestUserExercise(
        image: UIImage,
        options: UserExerciseAIFill.Options
    ) async throws -> UserExerciseAIFill.Suggestion {
        try await runWithHostedQuota(.workoutAI) {
            let text = try await callAI(prompt: UserExerciseAIFill.prompt(options: options), image: image)
            return try UserExerciseAIFill.parse(text, options: options)
        }
    }

    // MARK: - AI Goal Calculation

    /// AI-driven daily target calculation. Sends the app's full formula set, the user's
    /// profile / goals / settings plus a completeness-aware, privacy-safe evidence pack, so the
    /// model can use longer-term real signals without treating partial diary days as true intake.
    static func calculateGoals(
        profile: UserProfile,
        measuredTdee: Int? = nil,
        measurement: BodyMeasurement? = nil,
        evidence: GoalEvidence? = nil,
        heightMetric: Bool,
        weightMetric: Bool,
        countTowardHostedQuota: Bool = true
    ) async throws -> GoalCalculation {
        func compute() async throws -> GoalCalculation {
        let weight = weightMetric
            ? String(format: "%.1f kg", profile.weightKg)
            : String(format: "%.1f lb", profile.weightKg * 2.20462)
        let height = heightMetric
            ? String(format: "%.0f cm", profile.heightCm)
            : String(format: "%.1f in", profile.heightCm / 2.54)
        let canonicalWeight = String(format: "%.1f kg", profile.weightKg)
        let canonicalHeight = String(format: "%.1f cm", profile.heightCm)
        let bodyFat = profile.bodyFatPercentage.map {
            "\(Int(($0 * 100).rounded()))% (fraction \(String(format: "%.3f", $0)))"
        } ?? "not set"
        let goalWeight = profile.goalWeightKg.map { kg in
            let preferred = weightMetric
                ? String(format: "%.1f kg", kg)
                : String(format: "%.1f lb", kg * 2.20462)
            return "\(String(format: "%.1f kg", kg)) (preferred display: \(preferred))"
        } ?? "not set"
        let weekly = profile.weeklyChangeKg.map { String(format: "%.2f kg/week", $0) } ?? "not set (maintain)"
        let bmrMethod = profile.usesBodyFatForBMR ? "Katch-McArdle (automatic because body fat is known)" : "Mifflin-St Jeor"

        // Maintenance worked out from the user's own diary and scale. It is arithmetic on the
        // evidence pack, done here so the model starts from the figure instead of redoing it.
        let learned = evidence.flatMap { EmpiricalMaintenance.estimate(evidence: $0, formulaCalories: profile.tdee) }
        let learnedSection = learned.map { learned in
            AIPrompts.text("goals.learned_maintenance", [
                "calories": "\(learned.calories)",
                "margin": "\(learned.margin)",
                "window_days": "\(learned.windowDays)",
                "complete_days": "\(learned.completeDays)",
                "weekly_change": String(format: "%+.2f", learned.weeklyChangeKg),
                "weigh_in_days": "\(learned.weighInDays)",
                "data_only_calories": "\(learned.caloriesFromDataAlone)",
            ])
        }

        // Energy Burn toggle: until there are enough logs, the maintenance their phone or watch
        // measured replaces the formula TDEE as the calorie anchor.
        let measuredSection = learned == nil ? profile.startingEnergyBurn(measuredTdee).map {
            AIPrompts.text("goals.energy_burn", ["calories": "\($0)", "health_source": "Apple Health"])
        } : nil

        let trainsElsewhereSection = profile.trainsOutsideApp ? AIPrompts.text("goals.trains_elsewhere") : nil

        // Optional tape-measure circumferences + derived metrics. Extra signal only — never overrides
        // the formulas. A shrinking waist alongside flat/declining weight implies recomposition.
        // An evidence pack owns recency. When it has no recent measurements, do not silently
        // fall back to an undated value that may be years old.
        let measurementsSection = evidence == nil
            ? measurement?.promptSummary(gender: profile.gender, heightCm: profile.heightCm)
                .map { AIPrompts.text("goals.measurements", ["measurements": $0]) }
            : nil

        let evidenceSection = evidence.map {
            AIPrompts.text("goals.evidence", ["evidence": $0.promptSection(profile: profile)])
        }

        let prompt = AIPrompts.joined(
            AIPrompts.text("goals.calculate", [
                "bmr_method": bmrMethod,
                "calorie_adjustment": "\(profile.calorieAdjustment)",
                "sex": profile.gender.rawValue,
                "age": "\(profile.age)",
                "height": "\(canonicalHeight) (preferred display: \(height))",
                "weight": "\(canonicalWeight) (preferred display: \(weight))",
                "body_fat": bodyFat,
                "activity": profile.activityLevel.displayName,
                "goal": profile.goal.displayName,
                "weekly_change": weekly,
                "goal_weight": goalWeight,
                // Truncated like the formula calorie target, so the two add up.
                "bmr": "\(Int(profile.bmr))",
                "tdee": "\(Int(profile.tdee))",
                "formula_calories": "\(profile.dailyCalories)",
                "formula_protein": "\(profile.proteinGoal)",
                "formula_carbs": "\(profile.carbsGoal)",
                "formula_fat": "\(profile.fatGoal)",
                "saved_calories": "\(profile.effectiveCalories)",
                "saved_protein": "\(profile.effectiveProtein)",
                "saved_carbs": "\(profile.effectiveCarbs)",
                "saved_fat": "\(profile.effectiveFat)",
            ]),
            measuredSection,
            learnedSection,
            trainsElsewhereSection,
            measurementsSection,
            evidenceSection
        )

        let text = try await callAI(prompt: prompt, images: [], validatePrimary: {
            _ = try parseGoalCalculation(from: $0, profile: profile, combined: true, learned: learned, measuredTdee: measuredTdee)
        })
        return try parseGoalCalculation(from: text, profile: profile, combined: true, learned: learned, measuredTdee: measuredTdee)
        }

        do {
            if countTowardHostedQuota {
                return try await runWithHostedQuota(.manualRecalculateGoals(llmCalls: 1)) {
                    try await compute()
                }
            }
            // Never spend free scans on a weekly or onboarding request.
            if AIModeSettings.isHosted, !(await AIGate.hostedPlanConfirmedForAutomaticWork()) {
                throw HostedAIQuotaError.noActiveSubscription
            }
            return try await compute()
        } catch {
            if error is CancellationError || Task.isCancelled { throw CancellationError() }
            let learned = evidence.flatMap { EmpiricalMaintenance.estimate(evidence: $0, formulaCalories: profile.tdee) }
            return .local(profile: profile, measured: measuredTdee, learned: learned?.calories)
        }
    }

    // MARK: - Weight Forecast Insight

    /// Asks the user's selected LLM to summarize their weight trend and suggest 2–3 adjustments
    /// in plain English. Caller provides an already-computed WeightForecast so the LLM gets hard
    /// numbers instead of guessing.
    static func analyzeWeightTrend(
        profile: UserProfile,
        forecast: WeightForecast,
        recentAvgMacros: (protein: Int, carbs: Int, fat: Int)?,
        heightMetric: Bool,
        weightMetric: Bool
    ) async throws -> String {
        let unit = weightMetric ? "kg" : "lbs"
        let wUnit: (Double) -> String = { kg in
            weightMetric ? String(format: "%.1f kg", kg) : String(format: "%.1f lbs", kg * 2.20462)
        }
        let weekly: (Double) -> String = { kg in
            weightMetric ? String(format: "%+.2f kg/week", kg) : String(format: "%+.2f lbs/week", kg * 2.20462)
        }

        var lines: [String] = []
        lines.append("User profile:")
        lines.append("- Sex: \(profile.gender.rawValue)")
        lines.append("- Age: \(profile.age)")
        lines.append("- Height: \(heightMetric ? String(format: "%.0f cm", profile.heightCm) : String(format: "%.1f in", profile.heightCm / 2.54))")
        lines.append("- Current weight: \(wUnit(forecast.currentWeightKg))")
        lines.append("- Activity level: \(profile.activityLevel.displayName)")
        lines.append("- Goal: \(profile.goal.displayName)")
        if let goal = profile.goalWeightKg {
            lines.append("- Goal weight: \(wUnit(goal))")
        }
        if let bf = profile.bodyFatPercentage {
            lines.append("- Body fat: \(Int(bf * 100))%")
        }
        lines.append("")
        lines.append("Energy balance (from \(forecast.daysOfFoodData) days of logged food):")
        lines.append("- Avg daily intake: \(forecast.avgDailyCalories) kcal")
        lines.append("- TDEE estimate: \(forecast.tdee) kcal")
        lines.append("- Daily balance: \(forecast.dailyEnergyBalance >= 0 ? "+" : "")\(forecast.dailyEnergyBalance) kcal")
        if let macros = recentAvgMacros {
            lines.append("- Avg macros: \(macros.protein)g protein, \(macros.carbs)g carbs, \(macros.fat)g fat")
        }
        lines.append("")
        lines.append("Projection:")
        lines.append("- Predicted (from diet): \(weekly(forecast.predictedWeeklyChangeKg))")
        if let observed = forecast.observedWeeklyChangeKg {
            lines.append("- Observed (from \(forecast.weightEntriesUsed) weight entries): \(weekly(observed))")
        }
        lines.append("- Expected weight in 30 days: \(wUnit(forecast.predictedWeight30dKg))")
        lines.append("- Expected weight in 90 days: \(wUnit(forecast.predictedWeight90dKg))")
        if let days = forecast.daysToGoal {
            lines.append("- At current pace, reach goal in ~\(days) days")
        }
        if forecast.trendsDisagree {
            lines.append("- NOTE: predicted and observed trends differ by >0.3 kg/week (possibly under-logging food).")
        }

        let prompt = AIPrompts.joined(
            AIPrompts.text("weight_trend.insight", ["weight_unit": unit, "trend": lines.joined(separator: "\n")]),
            // Nil for kcal users, so their prompt is unchanged.
            EnergyUnit.current.aiReplyInstruction()
        )
        return try await callAI(prompt: prompt, image: nil, jsonResponse: false)
    }

    private static func macroTotals(for entries: [FoodEntry]) -> MacroTotals {
        entries.reduce(.zero) { totals, entry in
            totals + macroTotals(for: entry)
        }
    }

    private static func macroTotals(for entry: FoodEntry) -> MacroTotals {
        MacroTotals(
            calories: entry.calories,
            protein: entry.protein,
            carbs: entry.carbs,
            fat: entry.fat
        )
    }

    private static func macroLine(_ totals: MacroTotals) -> String {
        "\(totals.calories) kcal, \(formatGrams(totals.protein))g protein, \(formatGrams(totals.carbs))g carbs, \(formatGrams(totals.fat))g fat"
    }

    private static func formatGrams(_ value: Double) -> String {
        if abs(value.rounded() - value) < 0.0001 {
            return String(Int(value.rounded()))
        }
        return String(format: "%.1f", value)
    }

    // MARK: - Unified AI Call Router

    /// - Parameter jsonResponse: true (default) for prompts that demand a JSON object; providers with
    ///   structured output are asked for `application/json` so they cannot wander off into prose.
    ///   Pass false for the few plain-English prompts.
    private static func callAI(
        prompt: String,
        image: UIImage?,
        jsonResponse: Bool = true,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> String {
        try await callAI(
            prompt: prompt,
            images: image.map { [$0] } ?? [],
            jsonResponse: jsonResponse,
            progress: progress
        )
    }

    private static func callTextFoodAnalysis(
        prompt: String,
        description: String,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> FoodAnalysis {
        if AIModeSettings.isHosted {
            progress?(AnalysisProgressUpdate(stage: .requesting))
            let text = try await HostedAIService.generate(
                prompt: prompt,
                imageDataList: [],
                systemInstruction: AIProviderSettings.currentUserContext,
                maxImages: HostedAIConstants.maxImagesForCurrentPlan
            )
            progress?(AnalysisProgressUpdate(stage: .responding))
            return try parseFoodAnalysis(from: text)
        }
        // The provider and model are resolved before the request starts; the optional
        // estimate is read from the local history only for a real meal analysis.
        let primary = AIProviderSettings.currentConfig(requiresVision: false)
        if primary.provider.requiresAPIKey, primary.apiKey == nil {
            throw AnalysisError.noAPIKey
        }
        let durationStore = AnalysisDurationStore()
        // The local history is only touched for real meal analyses with a progress
        // reporter; goals, chat and workout prompts must not skew the estimate.
        let primaryEstimate = progress == nil ? nil : durationStore.estimate(
            provider: primary.provider,
            model: primary.model,
            kind: .text
        )
        progress?(AnalysisProgressUpdate(
            stage: .requesting,
            provider: primary.provider,
            model: primary.model,
            estimateSeconds: primaryEstimate
        ))

        do {
            let analysis = try await dispatchFoodAnalysis(
                provider: primary.provider,
                model: primary.model,
                baseURL: primary.baseURL,
                apiKey: primary.apiKey,
                prompt: prompt,
                description: description
            )
            progress?(AnalysisProgressUpdate(stage: .responding))
            return analysis
        } catch {
            if error is CancellationError { throw error }
            guard let fallback = AIProviderSettings.currentTextFallbackConfig(
                excludingPrimary: primary.provider,
                model: primary.model
            ) else {
                throw error
            }
            // The primary request failed: say so plainly instead of looking stuck.
            if progress != nil {
                progress?(AnalysisProgressUpdate(
                    stage: .fallback,
                    attempt: 2,
                    provider: fallback.provider,
                    model: fallback.model,
                    estimateSeconds: durationStore.estimate(
                        provider: fallback.provider,
                        model: fallback.model,
                        kind: .text
                    )
                ))
            }
            do {
                let analysis = try await dispatchFoodAnalysis(
                    provider: fallback.provider,
                    model: fallback.model,
                    baseURL: fallback.baseURL,
                    apiKey: fallback.apiKey,
                    prompt: prompt,
                    description: description
                )
                progress?(AnalysisProgressUpdate(
                    stage: .responding,
                    attempt: 2,
                    provider: fallback.provider,
                    model: fallback.model
                ))
                return analysis
            } catch let fallbackError {
                if fallbackError is CancellationError { throw fallbackError }
                let chosenError = AIRequestErrorPolicy.errorToSurface(
                    primaryProvider: primary.provider, primaryError: error, fallbackError: fallbackError
                )
                let detail = (chosenError as? AnalysisError)?.localizedDescription
                    ?? (primary.provider.localGemmaVariant != nil ? chosenError.localizedDescription : AIErrorKind.generic.message)
                throw AnalysisFallbackError(primaryName: primary.provider.displayName,
                    fallbackName: fallback.provider.displayName, detail: detail)
            }
        }
    }

    private static func analyzeFoodWithAppleIntelligenceIfSelected(
        images: [UIImage],
        description: String?,
        progressiveMeal: Bool = false,
        labelText: OnDeviceLabelText? = nil,
        portionScaleSection: String? = nil,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> FoodAnalysis? {
        guard !AIModeSettings.isHosted else { return nil }
        let primary = AIProviderSettings.currentConfig(requiresVision: true)
        guard primary.provider == .appleIntelligence else { return nil }
        // The model runs on this iPhone, so no remote provider is contacted. Say so
        // instead of naming a provider that never answers. The local history still
        // applies, so a photo analysis gets the same estimate as a cloud request.
        let estimate = progress == nil ? nil : AnalysisDurationStore().estimate(
            provider: primary.provider,
            model: primary.model,
            kind: .image
        )
        progress?(AnalysisProgressUpdate(
            stage: .requesting,
            provider: primary.provider,
            model: primary.model,
            estimateSeconds: estimate
        ))
        #if canImport(FoundationModels)
        if #available(iOS 27.0, *) {
            do {
                var analysis = try await OnDeviceFoodService.analyzeImages(
                    images: images,
                    description: description,
                    progressiveMeal: progressiveMeal,
                    labelText: try await labelText?.section(),
                    portionScaleSection: portionScaleSection
                )
                analysis.progressiveMeal = progressiveMeal
                return analysis
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                // Let callAI retry / use the configured image fallback.
                return nil
            }
        }
        #endif
        return nil
    }

    private static func dispatchFoodAnalysis(
        provider: AIProvider,
        model: String,
        baseURL: String,
        apiKey: String?,
        prompt: String,
        description: String
    ) async throws -> FoodAnalysis {
        if provider == .appleIntelligence {
            #if canImport(FoundationModels)
            if #available(iOS 26.0, *) {
                return try await OnDeviceFoodService.analyzeTextInput(description: description)
            }
            #endif
            throw AnalysisError.requestFailed(.unsupportedDevice)
        }

        let text = try await dispatch(
            provider: provider,
            model: model,
            baseURL: baseURL,
            apiKey: apiKey,
            prompt: prompt,
            imageDataList: []
        )
        return try parseFoodAnalysis(from: text)
    }

    private static func runWithHostedQuota<T>(
        _ action: HostedAIAction,
        skip: Bool = false,
        _ work: () async throws -> T
    ) async throws -> T {
        if skip || !AIModeSettings.isHosted {
            return try await work()
        }
        return try await AIGate.runWithHostedQuota(action, work)
    }

    /// - Parameter labelText: adds the nutrition label text to `prompt` only
    ///   for a provider that runs on this iPhone, whether it is the selected
    ///   provider or the image fallback, so cloud requests keep the original
    ///   prompt (#486).
    private static func callAI(
        prompt: String,
        images: [UIImage],
        jsonResponse: Bool = true,
        labelText: OnDeviceLabelText? = nil,
        validatePrimary: ((String) throws -> Void)? = nil,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> String {
        let kind: AnalysisKind = images.isEmpty ? .text : .image
        if AIModeSettings.isHosted {
            // The Worker rejects more photos than the plan allows (3 on the free scans, 10
            // with a plan). Fail before encoding or sending anything (no hosted action is
            // spent) instead of analyzing only some (#801).
            let limit = HostedAIConstants.maxImagesForCurrentPlan
            guard images.count <= limit else {
                throw HostedAIServiceError.tooManyImages(limit: limit)
            }
            let imageDataList = try images.map { try encodedJPEGData(for: $0) }
            progress?(AnalysisProgressUpdate(stage: .requesting))
            let text = try await HostedAIService.generate(
                prompt: prompt,
                imageDataList: imageDataList,
                systemInstruction: AIProviderSettings.currentUserContext,
                maxImages: limit
            )
            progress?(AnalysisProgressUpdate(stage: .responding))
            return text
        }
        // The provider and model are resolved before the request starts; the optional
        // estimate is read from the local history only for a real meal analysis.
        let primary = AIProviderSettings.currentConfig(requiresVision: !images.isEmpty)
        if validatePrimary == nil, primary.provider.requiresAPIKey, primary.apiKey == nil {
            throw AnalysisError.noAPIKey
        }
        let imageDataList = try images.map {
            try encodedJPEGData(for: $0)
        }
        let durationStore = AnalysisDurationStore()
        let primaryEstimate = progress == nil ? nil : durationStore.estimate(
            provider: primary.provider,
            model: primary.model,
            kind: kind
        )
        progress?(AnalysisProgressUpdate(
            stage: .requesting,
            provider: primary.provider,
            model: primary.model,
            estimateSeconds: primaryEstimate
        ))
        // Some BYOK models accept fewer images than the app's picker allows (Groq's
        // Qwen models take three). Never analyze a silently truncated set: route to
        // a capable fallback with the full set, or reject with the provider's limit.
        let primaryLimit = AIProvider.requestImageLimit(provider: primary.provider, model: primary.model)
        if let primaryLimit, images.count > primaryLimit {
            if let fallback = AIProviderSettings.currentImageFallbackConfig(
                excludingPrimary: primary.provider, model: primary.model),
               AIProvider.requestImageLimit(provider: fallback.provider, model: fallback.model) == nil {
                // Announce the provider that will actually run, so the progress UI and
                // the duration sample attribute the wait to it, not to Groq.
                progress?(AnalysisProgressUpdate(
                    stage: .fallback,
                    attempt: 2,
                    provider: fallback.provider,
                    model: fallback.model,
                    estimateSeconds: durationStore.estimate(
                        provider: fallback.provider,
                        model: fallback.model,
                        kind: kind
                    )
                ))
                return try await dispatch(
                    provider: fallback.provider,
                    model: fallback.model,
                    baseURL: fallback.baseURL,
                    apiKey: fallback.apiKey,
                    prompt: try await labelText?.prompt(prompt, for: fallback.provider) ?? prompt,
                    imageDataList: imageDataList,
                    jsonResponse: jsonResponse
                )
            }
            throw AnalysisError.photoLimit(provider: primary.provider.displayName, limit: primaryLimit)
        }

        do {
            if primary.provider.requiresAPIKey, primary.apiKey == nil { throw AnalysisError.noAPIKey }
            let text = try await dispatch(
                provider: primary.provider,
                model: primary.model,
                baseURL: primary.baseURL,
                apiKey: primary.apiKey,
                prompt: try await labelText?.prompt(prompt, for: primary.provider) ?? prompt,
                imageDataList: imageDataList,
                jsonResponse: jsonResponse
            )
            try validatePrimary?(text)
            progress?(AnalysisProgressUpdate(stage: .responding))
            return text
        } catch {
            if error is CancellationError { throw error }
            // imageConversionFailed is local — fallback won't help, rethrow.
            // For everything else (network / 5xx / 4xx / parser failure) try fallback.
            if case AnalysisError.imageConversionFailed = error { throw error }
            let fallback = images.isEmpty
                ? AIProviderSettings.currentTextFallbackConfig(
                    excludingPrimary: primary.provider,
                    model: primary.model
                )
                : AIProviderSettings.currentImageFallbackConfig(
                    excludingPrimary: primary.provider,
                    model: primary.model
                )
            guard let fallback else {
                throw error
            }
            // The primary request failed: say so plainly instead of looking stuck.
            if progress != nil {
                progress?(AnalysisProgressUpdate(
                    stage: .fallback,
                    attempt: 2,
                    provider: fallback.provider,
                    model: fallback.model,
                    estimateSeconds: durationStore.estimate(
                        provider: fallback.provider,
                        model: fallback.model,
                        kind: kind
                    )
                ))
            }
            do {
                // A fallback that cannot take the full photo set is no help: surface
                // the original error rather than analyzing a truncated set.
                if let fallbackLimit = AIProvider.requestImageLimit(provider: fallback.provider, model: fallback.model),
                   images.count > fallbackLimit {
                    throw error
                }
                let text = try await dispatch(
                    provider: fallback.provider,
                    model: fallback.model,
                    baseURL: fallback.baseURL,
                    apiKey: fallback.apiKey,
                    prompt: try await labelText?.prompt(prompt, for: fallback.provider) ?? prompt,
                    imageDataList: imageDataList,
                    jsonResponse: jsonResponse
                )
                progress?(AnalysisProgressUpdate(
                    stage: .responding,
                    attempt: 2,
                    provider: fallback.provider,
                    model: fallback.model
                ))
                return text
            } catch let fallbackError {
                if fallbackError is CancellationError { throw fallbackError }
                let chosenError = AIRequestErrorPolicy.errorToSurface(
                    primaryProvider: primary.provider, primaryError: error, fallbackError: fallbackError
                )
                let detail = (chosenError as? AnalysisError)?.localizedDescription
                    ?? (primary.provider.localGemmaVariant != nil ? chosenError.localizedDescription : AIErrorKind.generic.message)
                throw AnalysisFallbackError(primaryName: primary.provider.displayName,
                    fallbackName: fallback.provider.displayName, detail: detail)
            }
        }
    }

    static func encodedJPEGData(for image: UIImage, maxDimension: CGFloat = 1_600) throws -> Data {
        let pixelWidth = image.size.width * image.scale
        let pixelHeight = image.size.height * image.scale
        guard pixelWidth > 0, pixelHeight > 0 else {
            throw AnalysisError.imageConversionFailed
        }

        let longestSide = max(pixelWidth, pixelHeight)
        let scale = min(1, maxDimension / longestSide)
        let targetSize = CGSize(
            width: max(1, (pixelWidth * scale).rounded()),
            height: max(1, (pixelHeight * scale).rounded())
        )
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        format.opaque = true
        let uploadImage = UIGraphicsImageRenderer(size: targetSize, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }

        guard let data = uploadImage.jpegData(compressionQuality: 0.8) else {
            throw AnalysisError.imageConversionFailed
        }
        return data
    }

    /// Exercise only the chosen model, without diary data, instructions, Hosted AI or backups.
    static func testConnection(_ config: AIProviderSettings.RequestConfig, photo: Bool) async throws {
        var images: [Data] = []
        if photo {
            let sample = UIGraphicsImageRenderer(size: CGSize(width: 128, height: 128)).image { context in
                UIColor.red.setFill()
                context.fill(CGRect(x: 0, y: 0, width: 128, height: 128))
            }
            images = [try encodedJPEGData(for: sample)]
        }
        let result = try await dispatch(
            provider: config.provider, model: config.model, baseURL: config.baseURL, apiKey: config.apiKey,
            prompt: "Reply with OK.", imageDataList: images, jsonResponse: false, includeInstructions: false
        )
        guard !result.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { throw AnalysisError.invalidResponse }
    }

    private static func dispatch(provider: AIProvider, model: String, baseURL: String, apiKey: String?, prompt: String, imageDataList: [Data], jsonResponse: Bool = true, includeInstructions: Bool = true) async throws -> String {
        let instructions = includeInstructions ? AIProviderSettings.currentUserContext : nil
        switch provider.apiFormat {
        case .onDevice:
            if !imageDataList.isEmpty {
                #if canImport(FoundationModels)
                if #available(iOS 27.0, *) {
                    return try await OnDeviceAIService.respond(
                        to: prompt,
                        imageDataList: imageDataList,
                        instructions: instructions
                    )
                }
                #endif
                throw AnalysisError.requestFailed(.textOnly)
            }
            #if canImport(FoundationModels)
            if #available(iOS 26.0, *) {
                return try await OnDeviceAIService.respond(
                    to: prompt,
                    instructions: instructions
                )
            }
            #endif
            throw AnalysisError.requestFailed(.unsupportedDevice)
        case .liteRTLocal:
            let manager = await Gemma4LocalModelManager.manager(for: provider)
            return try await localGemmaResponse(prompt: prompt, expectsJSON: jsonResponse) { attemptPrompt in
                try await manager.generate(
                    prompt: attemptPrompt,
                    images: imageDataList,
                    systemPrompt: instructions,
                    maxOutputTokens: AIProviderSettings.maxResponseTokens
                )
            }
        case .gemini:
            guard let key = apiKey else { throw AnalysisError.noAPIKey }
            return try await callGemini(baseURL: baseURL, model: model, apiKey: key, prompt: prompt, imageDataList: imageDataList, jsonResponse: jsonResponse, userContext: instructions)
        case .openaiCompatible:
            return try await callOpenAICompatible(baseURL: baseURL, model: model, apiKey: apiKey, provider: provider, prompt: prompt, imageDataList: imageDataList, structuredOutput: jsonResponse, userContext: instructions)
        case .anthropic:
            guard let key = apiKey else { throw AnalysisError.noAPIKey }
            return try await callAnthropic(baseURL: baseURL, model: model, apiKey: key, prompt: prompt, imageDataList: imageDataList, userContext: instructions)
        }
    }

    /// A truncated or malformed local response gets one compact, still-offline retry.
    /// Do not retry device/runtime failures or report them as a network problem.
    static func localGemmaResponse(
        prompt: String,
        expectsJSON: Bool,
        generate: (String) async throws -> String
    ) async throws -> String {
        func attempt(_ prompt: String) async throws -> String {
            try Task.checkCancellation()
            do {
                return try await generate(prompt)
            } catch let error as Gemma4LocalModelManager.LocalModelError {
                if case .emptyResponse = error, expectsJSON { return "" }
                throw error
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                throw Gemma4LocalModelManager.LocalModelError.inferenceFailed
            }
        }
        func valid(_ text: String) -> Bool {
            guard let data = extractJSON(from: text).data(using: .utf8),
                  let value = try? JSONSerialization.jsonObject(with: data) else { return false }
            if prompt.contains(CanonicalFoodAllergens.prompt), let food = value as? [String: Any] {
                let keys = food["calories_per_100g"] == nil
                    ? ["calories", "protein", "carbs", "fat"]
                    : ["calories_per_100g", "protein_per_100g", "carbs_per_100g", "fat_per_100g"]
                return (food["name"] as? String)?.isEmpty == false
                    && keys.allSatisfy { food[$0] is NSNumber }
            }
            return value is [String: Any] || value is [Any]
        }
        let first = try await attempt(prompt)
        if !expectsJSON || valid(first) { return first }
        let second = try await attempt(prompt + "\n\nReturn one compact JSON object only, without Markdown or explanation. Do not invent values. Omit unavailable optional fields.")
        guard valid(second) else { throw Gemma4LocalModelManager.LocalModelError.unusableResponse }
        return second
    }

    // MARK: - Gemini Format

    private static func callGemini(baseURL: String, model: String, apiKey: String?, prompt: String, imageDataList: [Data], jsonResponse: Bool, userContext: String?) async throws -> String {
        // Send the API key in the X-goog-api-key header, not the URL query string,
        // so it doesn't end up in server logs / proxies.
        guard let apiKey else { throw AnalysisError.noAPIKey }
        guard let url = URL(string: "\(baseURL)/models/\(model):generateContent") else {
            throw AnalysisError.requestFailed(.invalidURL)
        }
        let maxOutputTokens = AIProviderSettings.maxResponseTokens
        let generationConfig = GeminiRequestConfiguration.generationConfig(
            model: model,
            maxOutputTokens: maxOutputTokens,
            jsonResponse: jsonResponse
        )

        func request(_ requestPrompt: String) async throws -> GeminiRequestConfiguration.TextResponse {
            var parts: [[String: Any]] = []
            for imageData in imageDataList {
                parts.append([
                    "inlineData": [
                        "mimeType": "image/jpeg",
                        "data": imageData.base64EncodedString()
                    ]
                ])
            }
            parts.append(["text": requestPrompt])

            var body: [String: Any] = [
                "contents": [["parts": parts]]
            ]
            if let userContext {
                body["systemInstruction"] = ["parts": [["text": userContext]]]
            }
            if let generationConfig {
                body["generationConfig"] = generationConfig
            }

            let data = try await makeRequest(
                url: url,
                headers: ["Content-Type": "application/json", "X-goog-api-key": apiKey],
                body: body,
                provider: .gemini,
                retryDelaysNs: GeminiRequestConfiguration.interactiveRetryDelaysNs
            )
            return try GeminiRequestConfiguration.parseTextResponse(from: data)
        }

        var response = try await request(prompt)
        if response.wasTruncated {
            response = try await request(
                GeminiRequestConfiguration.compactRetryPrompt(
                    prompt,
                    maxOutputTokens: maxOutputTokens,
                    jsonResponse: jsonResponse
                )
            )
            if response.wasTruncated {
                throw AnalysisError.requestFailed(.truncated)
            }
        }
        guard let text = response.text else { throw AnalysisError.invalidResponse }
        return text
    }

    // MARK: - OpenAI-Compatible Format (OpenAI, xAI, OpenRouter, Together, Groq, Ollama)

    struct OpenAITextResponse {
        let text: String?
        let finishReason: String?
        let hasReasoning: Bool

        var wasTruncated: Bool { finishReason == "length" }
        var needsCompactRetry: Bool { wasTruncated || (text == nil && hasReasoning) }
    }

    static func parseOpenAITextResponse(from data: Data) throws -> OpenAITextResponse {
        guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { throw AnalysisError.invalidResponse }

        let errorMessage = (json["error"] as? [String: Any])?["message"] as? String
        guard let choice = (json["choices"] as? [[String: Any]])?.first else {
            if let errorMessage, !errorMessage.isEmpty { throw AnalysisError.apiError(errorMessage) }
            throw AnalysisError.invalidResponse
        }
        let finishReason = choice["finish_reason"] as? String
        if finishReason == "error" {
            throw AnalysisError.apiError(errorMessage ?? "The AI provider returned an error.")
        }
        guard let message = choice["message"] as? [String: Any] else {
            throw AnalysisError.invalidResponse
        }

        let text = compatibleVisibleText(message)

        let hasReasoning = !(message["reasoning"] as? String ?? "").isEmpty
            || !(message["reasoning_content"] as? String ?? "").isEmpty
            || !((message["reasoning_details"] as? [[String: Any]]) ?? []).isEmpty
        return OpenAITextResponse(text: text, finishReason: finishReason, hasReasoning: hasReasoning)
    }

    static func compatibleVisibleText(_ message: [String: Any]) -> String? {
        let text: String
        if let string = message["content"] as? String {
            text = string.trimmingCharacters(in: .whitespacesAndNewlines)
        } else {
            text = ((message["content"] as? [[String: Any]]) ?? [])
                .filter { ["text", "output_text"].contains(($0["type"] as? String) ?? "text") }
                .compactMap { ($0["text"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) }
                .filter { !$0.isEmpty }
                .joined(separator: "\n")
        }
        return text.isEmpty ? nil : text
    }

    private static func compactOpenAIRetryPrompt(_ prompt: String) -> String {
        """
        \(prompt)

        IMPORTANT: The previous response did not contain a complete answer. Return only the requested compact JSON object, with no reasoning, explanation, or markdown. Keep the complete response under \(AIProviderSettings.maxResponseTokens) tokens.
        """
    }

    private static func callOpenAICompatible(baseURL: String, model: String, apiKey: String?, provider: AIProvider, prompt: String, imageDataList: [Data], structuredOutput: Bool, userContext: String?) async throws -> String {
        if !imageDataList.isEmpty, AIProvider.isKnownTextOnlyModel(provider: provider, model: model) {
            throw AnalysisError.requestFailed(.modelTextOnly)
        }
        guard let url = URL(string: "\(baseURL)/chat/completions") else {
            throw AnalysisError.requestFailed(.invalidURL)
        }

        var headers = ["Content-Type": "application/json"]
        if let apiKey {
            headers["Authorization"] = "Bearer \(apiKey)"
        }
        if provider == .openrouter {
            headers["HTTP-Referer"] = "https://github.com/apoorvdarshan/fud-ai"
            headers["X-Title"] = "Fud AI"
        }

        func request(_ requestPrompt: String, compactRetry: Bool) async throws -> OpenAITextResponse {
            var content: [[String: Any]] = imageDataList.map { imageData in
                [
                    "type": "image_url",
                    "image_url": ["url": "data:image/jpeg;base64,\(imageData.base64EncodedString())"],
                ]
            }
            content.append(["type": "text", "text": requestPrompt])

            var messages: [[String: Any]] = []
            if let userContext {
                messages.append(["role": "system", "content": userContext])
            }
            messages.append(["role": "user", "content": content])

            var body: [String: Any] = [
                "model": model,
                "messages": messages,
            ]
            body[provider.openAICompatibleTokenLimitKey(for: model)] = provider.outputTokenLimit(for: model)
            body.merge(provider.openAICompatibleExtraBody(model: model, endpoint: url)) { current, _ in current }
            if let limit = provider.compatibleRequestByteLimit,
               try JSONSerialization.data(withJSONObject: body).count > limit {
                throw AnalysisError.apiError(String(localized: "The AI request is too large. Try fewer or smaller photos."))
            }
            if provider == .openrouter {
                body["reasoning"] = AIProviderSettings.openRouterReasoningEffort.requestOptions(compactRetry: compactRetry, exclude: true, structuredModel: structuredOutput ? model : nil, autoEffort: provider.catalog?.reasoningEffort?[model])
            }
            let data = try await makeRequest(url: url, headers: headers, body: body, provider: provider)
            return try parseOpenAITextResponse(from: data)
        }

        var response = try await request(prompt, compactRetry: false)
        if response.needsCompactRetry {
            response = try await request(compactOpenAIRetryPrompt(prompt), compactRetry: true)
            if response.needsCompactRetry {
                throw AnalysisError.requestFailed(.truncated)
            }
        }
        guard let text = response.text else { throw AnalysisError.invalidResponse }
        return text
    }

    // MARK: - Anthropic Format

    struct AnthropicTextResponse {
        let text: String?
        let stopReason: String?

        var wasTruncated: Bool { stopReason == "max_tokens" }
    }

    static func parseAnthropicTextResponse(from data: Data) throws -> AnthropicTextResponse {
        guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let content = json["content"] as? [[String: Any]]
        else { throw AnalysisError.invalidResponse }

        let text = content
            .filter { ($0["type"] as? String) == "text" }
            .compactMap { ($0["text"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: "\n")

        return AnthropicTextResponse(
            text: text.isEmpty ? nil : text,
            stopReason: json["stop_reason"] as? String
        )
    }

    private static func compactAnthropicRetryPrompt(_ prompt: String) -> String {
        """
        \(prompt)

        IMPORTANT: The previous response was truncated. Return only the requested compact JSON object, with no reasoning, explanation, or markdown. Keep the complete response under \(AIProviderSettings.maxResponseTokens) tokens.
        """
    }

    private static func callAnthropic(baseURL: String, model: String, apiKey: String, prompt: String, imageDataList: [Data], userContext: String?) async throws -> String {
        guard let url = URL(string: "\(baseURL)/messages") else {
            throw AnalysisError.requestFailed(.invalidURL)
        }

        let headers = [
            "Content-Type": "application/json",
            "x-api-key": apiKey,
            "anthropic-version": "2023-06-01",
        ]

        func request(_ requestPrompt: String) async throws -> AnthropicTextResponse {
            var content: [[String: Any]] = imageDataList.map { imageData in
                [
                    "type": "image",
                    "source": [
                        "type": "base64",
                        "media_type": "image/jpeg",
                        "data": imageData.base64EncodedString(),
                    ],
                ]
            }
            content.append(["type": "text", "text": requestPrompt])

            var body: [String: Any] = [
                "model": model,
                "max_tokens": AIProvider.anthropic.outputTokenLimit(for: model),
                "messages": [["role": "user", "content": content]],
            ]
            body.merge(AIProvider.anthropicExtraBody(model: model)) { current, _ in current }
            if let userContext {
                body["system"] = userContext
            }
            let data = try await makeRequest(url: url, headers: headers, body: body, provider: .anthropic)
            return try parseAnthropicTextResponse(from: data)
        }

        var response = try await request(prompt)
        if response.wasTruncated {
            response = try await request(compactAnthropicRetryPrompt(prompt))
            if response.wasTruncated {
                throw AnalysisError.requestFailed(.truncated)
            }
        }
        guard let text = response.text else { throw AnalysisError.invalidResponse }
        return text
    }

    // MARK: - Network

    static let defaultRetryDelaysNs: [UInt64] = [1_000_000_000, 2_000_000_000, 4_000_000_000]

    static func makeRequest(
        url: URL,
        headers: [String: String],
        body: [String: Any],
        provider: AIProvider,
        session: URLSession = .shared,
        retryDelaysNs: [UInt64] = GeminiService.defaultRetryDelaysNs
    ) async throws -> Data {
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        if let timeout = AIProviderSettings.requestTimeout(for: provider) {
            request.timeoutInterval = timeout
        }
        for (key, value) in headers {
            request.setValue(value, forHTTPHeaderField: key)
        }
        request.httpBody = try JSONSerialization.data(withJSONObject: body)

        // Retry transient overload responses (503/429/529) with exponential backoff (default 1s, 2s, 4s).
        // The "model is currently experiencing high demand" message is Google's global throttle on
        // the Gemini model, not a per-key rate limit, so a quick retry usually succeeds.
        var lastError: AnalysisError = .apiError("Request failed")

        for attempt in 0...retryDelaysNs.count {
            let (data, response): (Data, URLResponse)
            do {
                (data, response) = try await session.data(for: request)
            } catch is CancellationError {
                throw CancellationError()
            } catch let error as URLError where error.code == .cancelled {
                throw CancellationError()
            } catch {
                throw AnalysisError.networkError(error)
            }

            guard let httpResponse = response as? HTTPURLResponse else { return data }

            if httpResponse.statusCode == 200 {
                return data
            }

            // Parse the API's error message once so we can surface the friendliest version.
            // Fall back to a status-code-only message when parsing finds nothing OR when the
            // parsed value is empty (some providers return `{"error": {"message": ""}}`,
            // which used to slip through as a literal blank "API error: " alert).
            let parsed = parseErrorMessage(from: data) ?? ""
            let parsedMessage = parsed.isEmpty ? "HTTP \(httpResponse.statusCode)" : parsed
            lastError = .requestFailed(AIErrorKind.classify(status: httpResponse.statusCode, raw: parsedMessage + "\n" + (String(data: data, encoding: .utf8) ?? "")))

            let isRetryable = httpResponse.statusCode == 503
                           || httpResponse.statusCode == 529
                           || httpResponse.statusCode == 429
            if isRetryable && attempt < retryDelaysNs.count {
                try await Task.sleep(nanoseconds: retryDelaysNs[attempt])
                continue
            }
            throw lastError
        }
        throw lastError
    }

    private static func parseErrorMessage(from data: Data) -> String? {
        guard let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        if let error = json["error"] as? [String: Any], let message = error["message"] as? String {
            return message
        }
        if let message = json["error"] as? String {
            return message
        }
        return nil
    }

    // MARK: - Parsing (unchanged)

    static func extractJSON(from text: String) -> String {
        var cleaned = text.trimmingCharacters(in: .whitespacesAndNewlines)

        if let openFence = cleaned.range(of: "```json", options: .caseInsensitive)
            ?? cleaned.range(of: "```") {
            cleaned = String(cleaned[openFence.upperBound...])
            if let closeFence = cleaned.range(of: "```", options: .backwards) {
                cleaned = String(cleaned[..<closeFence.lowerBound])
            }
        }
        cleaned = cleaned.trimmingCharacters(in: .whitespacesAndNewlines)

        guard let firstBrace = cleaned.firstIndex(of: "{") else { return cleaned }
        var depth = 0
        var inString = false
        var escape = false
        var endIndex: String.Index?
        for idx in cleaned[firstBrace...].indices {
            let ch = cleaned[idx]
            if escape { escape = false; continue }
            if ch == "\\" { escape = true; continue }
            if ch == "\"" { inString.toggle(); continue }
            if inString { continue }
            if ch == "{" { depth += 1 }
            else if ch == "}" {
                depth -= 1
                if depth == 0 {
                    endIndex = cleaned.index(after: idx)
                    break
                }
            }
        }
        if let end = endIndex {
            return String(cleaned[firstBrace..<end])
        }
        return cleaned
    }

    /// `referenceFoods` is the USDA catalog while that setting is on (#762); nil leaves
    /// the model's numbers alone.
    static func parseFoodAnalysis(
        from text: String,
        referenceFoods: ReferenceFoodCatalog? = ReferenceFoodSettings.activeCatalog
    ) throws -> FoodAnalysis {
        let jsonString = extractJSON(from: text)
        guard let data = jsonString.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let name = json["name"] as? String,
              let calories = (json["calories"] as? NSNumber)?.intValue,
              let protein = (json["protein"] as? NSNumber)?.doubleValue,
              let carbs = (json["carbs"] as? NSNumber)?.doubleValue,
              let fat = (json["fat"] as? NSNumber)?.doubleValue
        else { throw AnalysisError.invalidResponse }
        let responseServingSizeGrams = (json["serving_size_grams"] as? NSNumber)?.doubleValue
        let servingSizeGrams = responseServingSizeGrams ?? 1
        let parsedUnitOptions = parseInitialServingUnitOptions(
            from: json,
            servingSizeGrams: responseServingSizeGrams
        )
        let selectedOption = parsedUnitOptions.options.first
        func double(_ key: String) -> Double? {
            (json[key] as? NSNumber)?.doubleValue
        }
        let ingredients = parseIngredientBreakdown(
            json["ingredients"],
            mealCalories: calories,
            mealGrams: responseServingSizeGrams
        )
        let analysis = FoodAnalysis(
            name: name, calories: calories, protein: protein, carbs: carbs, fat: fat,
            servingSizeGrams: servingSizeGrams,
            emoji: json["emoji"] as? String,
            sugar: double("sugar"),
            addedSugar: double("added_sugar"),
            fiber: double("fiber"),
            saturatedFat: double("saturated_fat"),
            monounsaturatedFat: double("monounsaturated_fat"),
            polyunsaturatedFat: double("polyunsaturated_fat"),
            cholesterol: double("cholesterol"),
            caffeine: double("caffeine"),
            supplementalNutrients: nutrientMap(from: json, limitGrams: responseServingSizeGrams),
            sodium: double("sodium"),
            potassium: double("potassium"),
            transFat: double("trans_fat"),
            calcium: double("calcium"),
            iron: double("iron"),
            magnesium: double("magnesium"),
            zinc: double("zinc"),
            vitaminA: double("vitamin_a"),
            vitaminC: double("vitamin_c"),
            vitaminD: double("vitamin_d"),
            vitaminB12: double("vitamin_b12"),
            vitaminE: double("vitamin_e"),
            vitaminK: double("vitamin_k"),
            folate: double("folate"),
            omega3: double("omega_3"),
            servingUnitOptions: parsedUnitOptions.options,
            selectedServingUnit: responseServingSizeGrams == nil ? "serving" : selectedOption?.unit,
            selectedServingQuantity: responseServingSizeGrams == nil ? 1 : selectedOption?.quantity(for: servingSizeGrams),
            servingSizeIsKnown: responseServingSizeGrams != nil,
            requiresServingUnitFallback: parsedUnitOptions.requiresFallback,
            ingredients: ingredients,
            aiAllergens: allergenIDs(from: json["allergens"])
        )
        guard let referenceFoods else { return analysis.withIngredientMacroTotals() }
        return applyingReferenceFoods(
            referenceFoods,
            to: analysis,
            json: json,
            servingSizeGrams: responseServingSizeGrams
        ).withIngredientMacroTotals()
    }

    /// Every nutrient of the answer without a field of its own, for `supplementalNutrients`.
    private static func nutrientMap(
        from json: [String: Any], keySuffix: String = "", limitGrams: Double?
    ) -> [String: Double] {
        var map = LabelNutrient.parse(json["other_nutrients" + keySuffix])
        for nutrient in SupplementalNutrient.allCases {
            map[nutrient.rawValue] = (json[nutrient.jsonKey + keySuffix] as? NSNumber)?.doubleValue
        }
        for nutrients in [NutrientMap.parse(json, keySuffix: keySuffix),
                          AminoAcidEstimates.parse(json, keySuffix: keySuffix, limitGrams: limitGrams)] {
            map.merge(nutrients) { current, _ in current }
        }
        return map
    }

    /// The prompts ask for at most this many entries; a longer list is dropped, never truncated.
    private static let maxIngredientCount = 20
    /// Pure fat; a repaired weight that implies more energy per gram is not a real food.
    private static let maxIngredientCaloriesPerGram = 9.0
    /// A list covering less than this share of the meal calories is missing dishes.
    private static let minIngredientCalorieCoverage = 0.5
    /// A list adding up to more than this share also counts something twice, such as a total row.
    private static let maxIngredientCalorieCoverage = 1.5
    /// No single ingredient comes near this; a larger number is malformed and would overflow Int.
    private static let maxIngredientValue = 100_000.0

    /// The breakdown replaces the meal macros, so it must be complete or absent (#343):
    /// any entry that cannot be kept or repaired drops the whole list and the model's
    /// meal totals stay. Missing ingredient weights (common for screenshots of meal lists
    /// that only show calories) are estimated from the meal weight left after the listed
    /// weights instead of dropping the dish. Mirrors Android FoodJsonParser.parseIngredients.
    private static func parseIngredientBreakdown(
        _ raw: Any?,
        mealCalories: Int,
        mealGrams: Double?
    ) -> [MealIngredient] {
        guard let items = raw as? [Any], !items.isEmpty, items.count <= maxIngredientCount else { return [] }
        struct Draft {
            var name: String
            var grams: Double?
            var calories: Double
            var protein: Double
            var carbs: Double
            var fat: Double
            var aiAllergens: [String]
        }
        var drafts: [Draft] = []
        for item in items {
            guard let item = item as? [String: Any],
                  let name = (item["name"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
                  !name.isEmpty,
                  let calories = ingredientNumber(item["calories"]),
                  let protein = ingredientNumber(item["protein"]),
                  let carbs = ingredientNumber(item["carbs"]),
                  let fat = ingredientNumber(item["fat"]),
                  [calories, protein, carbs, fat].allSatisfy({ $0 >= 0 && $0 <= maxIngredientValue })
            else { return [] }
            let listedGrams = ingredientNumber(item["grams"])
            // 0 is the prompt's placeholder for an unknown weight; a negative weight is malformed.
            if let listedGrams, listedGrams < 0 || listedGrams > maxIngredientValue { return [] }
            let grams = listedGrams.flatMap { $0 > 0 ? $0 : nil }
            // Without a weight or calories there is nothing to estimate the weight from.
            if grams == nil && calories <= 0 { return [] }
            drafts.append(Draft(name: name, grams: grams, calories: calories, protein: protein, carbs: carbs, fat: fat,
                                aiAllergens: allergenIDs(from: item["allergens"])))
        }

        var gramsPerMissingCalorie = 0.0
        let missingCalories = drafts.filter { $0.grams == nil }.reduce(0) { $0 + $1.calories }
        if missingCalories > 0 {
            guard let mealGrams, mealGrams > 0 else { return [] }
            let remainingGrams = mealGrams - drafts.compactMap(\.grams).reduce(0, +)
            // The repaired weights must fit in the meal: when the listed weights leave no room
            // for the missing dishes, the numbers disagree and no repair is reliable.
            guard remainingGrams > 0, missingCalories / remainingGrams <= maxIngredientCaloriesPerGram else { return [] }
            gramsPerMissingCalorie = remainingGrams / missingCalories
        }

        let ingredients = drafts.map { draft in
            MealIngredient(
                name: draft.name,
                grams: draft.grams ?? (draft.calories * gramsPerMissingCalorie * 10).rounded() / 10,
                calories: Int(round(draft.calories)),
                protein: draft.protein,
                carbs: draft.carbs,
                fat: draft.fat,
                aiAllergens: draft.aiAllergens
            )
        }
        if mealCalories > 0 {
            let coverage = Double(ingredients.ingredientTotals.calories) / Double(mealCalories)
            guard coverage >= minIngredientCalorieCoverage, coverage <= maxIngredientCalorieCoverage else { return [] }
        }
        return ingredients
    }

    /// Ingredient numbers as JSON numbers or numeric strings ("156"), like Android's jsonNumber,
    /// so one quoted value does not drop the whole breakdown.
    static func ingredientNumber(_ value: Any?) -> Double? {
        NutrientMap.number(value)
    }

    private static func allergenIDs(from value: Any?) -> [String] {
        CanonicalFoodAllergens.clean((value as? [Any] ?? []).compactMap { $0 as? String })
    }

    static func parseAllergensFromLabReport(from text: String) throws -> [String] {
        let jsonString = extractJSON(from: text)
        guard let data = jsonString.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let raw = json["allergens"] as? [Any]
        else { throw AnalysisError.invalidResponse }

        var seen = Set<String>()
        return raw.compactMap { item -> String? in
            let name: String
            if let string = item as? String {
                name = string
            } else if let number = item as? NSNumber {
                name = number.stringValue
            } else {
                return nil
            }
            let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty, seen.insert(trimmed.lowercased()).inserted else { return nil }
            return trimmed
        }
    }

    static func parseNutritionLabel(from text: String) throws -> NutritionLabelAnalysis {
        let jsonString = extractJSON(from: text)
        guard let data = jsonString.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let name = json["name"] as? String,
              let caloriesPer100g = (json["calories_per_100g"] as? NSNumber)?.doubleValue,
              let proteinPer100g = (json["protein_per_100g"] as? NSNumber)?.doubleValue,
              let carbsPer100g = (json["carbs_per_100g"] as? NSNumber)?.doubleValue,
              let fatPer100g = (json["fat_per_100g"] as? NSNumber)?.doubleValue
        else { throw AnalysisError.invalidResponse }
        let servingSizeGrams = (json["serving_size_grams"] as? NSNumber)?.doubleValue
        let parsedUnitOptions = parseInitialServingUnitOptions(
            from: json,
            servingSizeGrams: servingSizeGrams
        )
        func double(_ key: String) -> Double? {
            (json[key] as? NSNumber)?.doubleValue
        }
        return NutritionLabelAnalysis(
            name: name, caloriesPer100g: caloriesPer100g, proteinPer100g: proteinPer100g,
            carbsPer100g: carbsPer100g, fatPer100g: fatPer100g,
            servingSizeGrams: servingSizeGrams,
            sugarPer100g: double("sugar_per_100g"),
            addedSugarPer100g: double("added_sugar_per_100g"),
            fiberPer100g: double("fiber_per_100g"),
            saturatedFatPer100g: double("saturated_fat_per_100g"),
            monounsaturatedFatPer100g: double("monounsaturated_fat_per_100g"),
            polyunsaturatedFatPer100g: double("polyunsaturated_fat_per_100g"),
            cholesterolPer100g: double("cholesterol_per_100g"),
            caffeinePer100g: double("caffeine_per_100g"),
            supplementalNutrientsPer100g: nutrientMap(from: json, keySuffix: "_per_100g", limitGrams: 100),
            sodiumPer100g: double("sodium_per_100g"),
            potassiumPer100g: double("potassium_per_100g"),
            transFatPer100g: double("trans_fat_per_100g"),
            calciumPer100g: double("calcium_per_100g"),
            ironPer100g: double("iron_per_100g"),
            magnesiumPer100g: double("magnesium_per_100g"),
            zincPer100g: double("zinc_per_100g"),
            vitaminAPer100g: double("vitamin_a_per_100g"),
            vitaminCPer100g: double("vitamin_c_per_100g"),
            vitaminDPer100g: double("vitamin_d_per_100g"),
            vitaminB12Per100g: double("vitamin_b12_per_100g"),
            vitaminEPer100g: double("vitamin_e_per_100g"),
            vitaminKPer100g: double("vitamin_k_per_100g"),
            folatePer100g: double("folate_per_100g"),
            omega3Per100g: double("omega_3_per_100g"),
            servingUnitOptions: parsedUnitOptions.options,
            requiresServingUnitFallback: parsedUnitOptions.requiresFallback,
            aiAllergens: allergenIDs(from: json["allergens"])
        )
    }

    /// - Parameters:
    ///   - learned: maintenance from the user's own logs, when there is enough of them. The
    ///     AI may place it within the margin, but not override it.
    ///   - measuredTdee: Energy Burn. Without enough logs the AI stays within 12% of it, or of the
    ///     profile formula when it can't be used (shared/nutrition-goals).
    static func parseGoalCalculation(
        from text: String, profile: UserProfile? = nil, combined: Bool = false, learned: EmpiricalMaintenance? = nil,
        measuredTdee: Int? = nil
    ) throws -> GoalCalculation {
        let jsonString = extractJSON(from: text)
        guard let data = jsonString.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let rawCalories = strictJSONNumber(json["calories"]),
              let rawProtein = strictJSONNumber(json["protein"]),
              let rawCarbs = strictJSONNumber(json["carbs"]),
              let rawFat = strictJSONNumber(json["fat"])
        else { throw AnalysisError.invalidResponse }

        var maintenance: Int?
        var pulledIn = false
        var nutrients: OptionalNutrientGoals?
        var calories = Int(min(6000, max(800, rawCalories)).rounded())
        if combined {
            guard let profile, let value = strictJSONNumber(json["maintenance"]),
                  (800...6000).contains(value), (0.5...2).contains(value / profile.tdee),
                  let targets = json["nutrients"] as? [String: Any]
            else { throw AnalysisError.invalidResponse }
            let stated = Int(value.rounded())
            let statedCalories = min(6000, max(800, stated + profile.calorieAdjustment))
            guard abs(Double(statedCalories) - rawCalories) <= 10 else { throw AnalysisError.invalidResponse }
            let anchor = learned?.calories ?? GoalCalculation.ownMaintenance(profile: profile, measured: measuredTdee)
            let margin = learned?.margin ?? Int((Double(anchor) * EmpiricalMaintenance.formulaSpread).rounded())
            let settled = min(anchor + margin, max(anchor - margin, stated))
            maintenance = settled
            pulledIn = settled != stated
            calories = min(6000, max(800, settled + profile.calorieAdjustment))
            var goals = OptionalNutrientGoals.defaults
            for nutrient in OptionalNutrient.allCases where nutrient.hasAIGoal {
                let lower: Double = switch nutrient {
                case .sugar, .addedSugar, .caffeine, .saturatedFat, .cholesterol: 0
                default: Double(nutrient.defaultGoal) * 0.25
                }
                guard let number = strictJSONNumber(targets[nutrient.jsonKey]),
                      number.rounded() == number, (lower...Double(nutrient.defaultGoal * 2)).contains(number)
                else { throw AnalysisError.invalidResponse }
                goals.setGoal(Int(number), for: nutrient)
            }
            nutrients = goals
        }

        guard (800...6_000).contains(rawCalories),
              (10...500).contains(rawProtein),
              (0...1_500).contains(rawCarbs),
              (10...400).contains(rawFat)
        else { throw AnalysisError.invalidResponse }
        let reportedMacroCalories = rawProtein * 4 + rawCarbs * 4 + rawFat * 9
        let allowedMismatch = max(100, rawCalories * 0.15)
        guard abs(reportedMacroCalories - rawCalories) <= allowedMismatch else {
            throw AnalysisError.invalidResponse
        }

        var protein = min(Int(rawProtein.rounded()), calories / 4)

        // Exact 4/4/9 consistency requires fat grams to have the same modulo-4
        // remainder as calories (9 kcal/g is congruent to 1 modulo 4). If an AI
        // returns impossible P/F values, preserve protein first, reduce it only
        // enough to leave room for a valid fat value, then choose the closest
        // safe fat amount and derive carbs from the remaining calories.
        let requiredFatRemainder = calories % 4
        while protein > 0, (calories - protein * 4) / 9 < requiredFatRemainder {
            protein -= 1
        }
        let maximumFat = min(400, max(0, (calories - protein * 4) / 9))
        let requestedFat = min(Int(rawFat.rounded()), maximumFat)
        let fat = closestFat(
            to: requestedFat,
            maximum: maximumFat,
            requiredRemainder: requiredFatRemainder
        )
        let carbs = max(0, (calories - protein * 4 - fat * 9) / 4)
        guard protein >= 10, fat >= 10 else { throw AnalysisError.invalidResponse }
        if let profile {
            let proteinReference = max(10, profile.proteinGoal)
            let fatReference = max(10, profile.fatGoal)
            guard protein >= Int((Double(proteinReference) * 0.70).rounded()),
                  protein <= Int((Double(proteinReference) * 1.30).rounded()),
                  fat >= Int((Double(fatReference) * 0.50).rounded()),
                  fat <= Int((Double(fatReference) * 1.50).rounded())
            else { throw AnalysisError.invalidResponse }
            let calorieReference = min(max(profile.dailyCalories, 800), 6_000)
            guard calories >= max(800, Int((Double(calorieReference) * 0.50).rounded())),
                  calories <= min(6_000, Int((Double(calorieReference) * 2.00).rounded()))
            else { throw AnalysisError.invalidResponse }
        }

        return GoalCalculation(
            calories: calories,
            protein: protein,
            // With calories clamped to 6,000 this is inherently 0...1,500.
            // Do not apply a lower independent cap: that would break 4/4/9 equality.
            carbs: carbs,
            fat: fat,
            // It may name the AI's own number, which is no longer the goal.
            reason: pulledIn ? nil : json["reason"] as? String,
            maintenance: maintenance, nutrients: nutrients, fromLogs: learned != nil
        )
    }

    private static func closestFat(to requested: Int, maximum: Int, requiredRemainder: Int) -> Int {
        guard maximum >= requiredRemainder else { return 0 }
        let lower: Int
        if requested >= requiredRemainder {
            lower = requiredRemainder + ((requested - requiredRemainder) / 4) * 4
        } else {
            lower = requiredRemainder
        }
        let upper = lower + 4
        if upper <= maximum, abs(upper - requested) < abs(lower - requested) {
            return upper
        }
        return min(lower, maximum)
    }

    private static func addingFallbackServingUnits(
        to analysis: FoodAnalysis,
        image: UIImage?,
        description: String?,
        progress: AnalysisProgressReporter? = nil
    ) async -> FoodAnalysis {
        var updated = analysis
        updated.requiresServingUnitFallback = false
        guard ServingUnitRepairPolicy.shouldRepair(analysis) else { return updated }
        // The repair is a second request, and one scan never costs two free scans.
        guard !(await AIGate.hostedNeedsPlan) else { return updated }
        guard let options = try? await inferServingUnitOptions(
            name: analysis.name,
            servingSizeGrams: analysis.servingSizeGrams,
            image: image,
            description: description,
            progress: progress
        ), !options.isEmpty else {
            return updated
        }

        updated.servingUnitOptions = options
        updated.selectedServingUnit = options.first?.unit
        updated.selectedServingQuantity = options.first?.quantity(for: analysis.servingSizeGrams)
        return updated
    }

    private static func addingFallbackServingUnits(
        to analysis: NutritionLabelAnalysis,
        image: UIImage,
        progress: AnalysisProgressReporter? = nil
    ) async -> NutritionLabelAnalysis {
        var updated = analysis
        updated.requiresServingUnitFallback = false
        guard ServingUnitRepairPolicy.shouldRepair(analysis) else { return updated }
        // The repair is a second request, and one scan never costs two free scans.
        guard !(await AIGate.hostedNeedsPlan) else { return updated }
        guard let servingSizeGrams = analysis.servingSizeGrams,
              let options = try? await inferServingUnitOptions(
                name: analysis.name,
                servingSizeGrams: servingSizeGrams,
                image: image,
                description: nil,
                progress: progress
              ), !options.isEmpty else {
            return updated
        }

        updated.servingUnitOptions = options
        return updated
    }

    private static func inferServingUnitOptions(
        name: String,
        servingSizeGrams: Double,
        image: UIImage?,
        description: String?,
        progress: AnalysisProgressReporter? = nil
    ) async throws -> [ServingUnitOption] {
        let context = description?.trimmingCharacters(in: .whitespacesAndNewlines)
        let contextLine = context.map { "\n" + AIPrompts.text("food.serving_units_repair_context", ["description": $0]) }
        let prompt = AIPrompts.text("food.serving_units_repair", [
            "name": name,
            "grams": String(format: "%.1f", servingSizeGrams),
            "context": contextLine ?? "",
        ])

        let text = try await callAI(prompt: prompt, image: image, progress: progress)
        return try parseServingUnitOptions(from: text, servingSizeGrams: servingSizeGrams)
    }

    private struct ParsedInitialServingUnitOptions {
        var options: [ServingUnitOption]
        var requiresFallback: Bool
    }

    private static func parseInitialServingUnitOptions(
        from json: [String: Any],
        servingSizeGrams: Double?
    ) -> ParsedInitialServingUnitOptions {
        guard let rawValue = json["unit_options"] ?? json["serving_unit_options"] else {
            return ParsedInitialServingUnitOptions(options: [], requiresFallback: true)
        }
        guard let rawOptions = rawValue as? [Any] else {
            return ParsedInitialServingUnitOptions(options: [], requiresFallback: true)
        }
        guard !rawOptions.isEmpty else {
            return ParsedInitialServingUnitOptions(options: [], requiresFallback: false)
        }

        var seen = Set<String>()
        var options: [ServingUnitOption] = []
        for rawValue in rawOptions {
            guard let raw = rawValue as? [String: Any],
                  let unit = raw["unit"] as? String,
                  let quantity = strictJSONNumber(raw["quantity"]),
                  let gramsPerUnit = strictJSONNumber(raw["grams_per_unit"] ?? raw["gramsPerUnit"]),
                  quantity > 0,
                  gramsPerUnit > 0
            else {
                return ParsedInitialServingUnitOptions(options: [], requiresFallback: true)
            }

            let option = ServingUnitOption(
                unit: unit,
                gramsPerUnit: gramsPerUnit,
                quantity: quantity
            )
            guard option.isValid,
                  !option.isGramUnit,
                  servingUnitTotalIsConsistent(
                    quantity: quantity,
                    gramsPerUnit: gramsPerUnit,
                    servingSizeGrams: servingSizeGrams
                  )
            else {
                return ParsedInitialServingUnitOptions(options: [], requiresFallback: true)
            }

            if !seen.contains(option.id) {
                seen.insert(option.id)
                options.append(option)
            }
        }

        return ParsedInitialServingUnitOptions(
            options: Array(options.prefix(4)),
            requiresFallback: false
        )
    }

    private static func strictJSONNumber(_ value: Any?) -> Double? {
        guard let number = value as? NSNumber,
              CFGetTypeID(number) != CFBooleanGetTypeID()
        else { return nil }
        let result = number.doubleValue
        return result.isFinite ? result : nil
    }

    private static func servingUnitTotalIsConsistent(
        quantity: Double,
        gramsPerUnit: Double,
        servingSizeGrams: Double?
    ) -> Bool {
        guard let servingSizeGrams, servingSizeGrams > 0 else { return true }
        let representedGrams = quantity * gramsPerUnit
        let tolerance = max(5, servingSizeGrams * 0.15)
        return abs(representedGrams - servingSizeGrams) <= tolerance
    }

    private static func parseServingUnitOptions(from text: String, servingSizeGrams: Double?) throws -> [ServingUnitOption] {
        let jsonString = extractJSON(from: text)
        guard let data = jsonString.data(using: .utf8),
              let json = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { throw AnalysisError.invalidResponse }
        let parsed = parseInitialServingUnitOptions(
            from: json,
            servingSizeGrams: servingSizeGrams
        )
        return parsed.requiresFallback ? [] : parsed.options
    }
}
