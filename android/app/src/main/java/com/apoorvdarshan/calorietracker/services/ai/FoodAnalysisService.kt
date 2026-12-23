package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import com.apoorvdarshan.calorietracker.data.AnalysisDurationEstimate
import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AminoAcidEstimates
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.services.EmpiricalMaintenance
import com.apoorvdarshan.calorietracker.services.GoalEvidence
import com.apoorvdarshan.calorietracker.services.health.HealthEnergySummary
import com.apoorvdarshan.calorietracker.services.hosted.AiAccessMode
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiAccess
import com.apoorvdarshan.calorietracker.services.hosted.HostedAiClient
import com.apoorvdarshan.calorietracker.services.ondevice.LocalGemmaRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import com.apoorvdarshan.calorietracker.models.OpenRouterReasoningEffort
import com.apoorvdarshan.calorietracker.models.CanonicalFoodAllergens

internal fun multiPhotoAnalysisPrompt(
    progressiveMeal: Boolean,
    description: String? = null
): String = AiPrompts.joined(
    AiPrompts.text(if (progressiveMeal) "food.photos_progressive" else "food.photos"),
    mealNote(description)
)

/** What the user typed about their photos, or null when they typed nothing. */
private fun mealNote(description: String?): String? =
    description?.takeIf { it.isNotBlank() }?.let { AiPrompts.text("food.note", "description" to it) }

/** Food names follow the app's own language, not the one the food was described in. */
internal fun foodNameInstruction(languageTag: String): String = AiPrompts.text(
    "food.language",
    "language" to Locale.forLanguageTag(languageTag).getDisplayName(Locale.ENGLISH),
    "language_code" to languageTag
)

/** The rules every food and label request ends with, whichever prompt it starts from. */
internal fun withFoodRules(prompt: String, languageTag: String): String =
    AiPrompts.joined(prompt, foodNameInstruction(languageTag), CanonicalFoodAllergens.prompt)

private data class MacroTotals(val calories: Int, val protein: Double, val carbs: Double, val fat: Double) {
    operator fun plus(other: MacroTotals) =
        MacroTotals(calories + other.calories, protein + other.protein, carbs + other.carbs, fat + other.fat)

    operator fun minus(other: MacroTotals) =
        MacroTotals(calories - other.calories, protein - other.protein, carbs - other.carbs, fat - other.fat)

    /** As the AI reads it. */
    override fun toString(): String =
        "$calories kcal, ${grams(protein)} protein, ${grams(carbs)} carbs, ${grams(fat)} fat"

    private fun grams(value: Double): String = String.format(Locale.US, "%.1f", value).removeSuffix(".0") + "g"

    companion object {
        fun of(entries: List<FoodEntry>) = MacroTotals(
            calories = entries.sumOf { it.calories },
            protein = entries.sumOf { it.protein },
            carbs = entries.sumOf { it.carbs },
            fat = entries.sumOf { it.fat }
        )
    }
}

/**
 * Single-shot food / text / nutrition-label analysis. Port of iOS GeminiService.
 * Routes the call to the right per-format client based on the user's selected provider.
 */
class FoodAnalysisService(
    private val prefs: PreferencesStore,
    private val keyStore: KeyStore,
    private val okHttp: OkHttpClient = defaultClient,
    private val localGemma: LocalGemmaRuntime? = null,
    private val hosted: HostedAiAccess? = null,
    /** The bundled USDA catalog (#762); null leaves every analysis the model's own. */
    private val referenceFoods: ReferenceFoodCatalogLoader? = null,
    /** The language the app is shown in, which food names are written in. */
    private val appLanguage: () -> String = { "en" }
) {

    suspend fun analyzeWorkout(
        description: String,
        date: java.time.LocalDate,
        unit: com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit,
        library: List<com.apoorvdarshan.calorietracker.data.ExerciseItem>
    ): com.apoorvdarshan.calorietracker.models.WorkoutTextDraft {
        require(description.isNotBlank() && description.length <= 16000)
        val searchResponse = callAi(com.apoorvdarshan.calorietracker.models.WorkoutTextDraft.searchPrompt(description), emptyList())
        val queries = com.apoorvdarshan.calorietracker.models.WorkoutTextDraft.searchQueries(searchResponse, description)
        val prompt = com.apoorvdarshan.calorietracker.models.WorkoutTextDraft.prompt(description, date, unit, library, queries)
        return com.apoorvdarshan.calorietracker.models.WorkoutTextDraft.parse(callAi(prompt, emptyList()), library)
    }

    suspend fun suggestHealthEnergyGoals(
        profile: UserProfile,
        energy: HealthEnergySummary,
        heightMetric: Boolean,
        weightMetric: Boolean
    ): HealthEnergyGoalSuggestion {
        val weight = if (weightMetric) {
            String.format(java.util.Locale.US, "%.1f kg", profile.weightKg)
        } else {
            String.format(java.util.Locale.US, "%.1f lb", profile.weightKg * 2.20462)
        }
        val height = if (heightMetric) {
            String.format(java.util.Locale.US, "%.0f cm", profile.heightCm)
        } else {
            String.format(java.util.Locale.US, "%.1f in", profile.heightCm / 2.54)
        }
        val bodyFat = profile.bodyFatPercentage
            ?.let { "${(it * 100).toInt()}%" }
            ?: "not set"
        val goalWeight = profile.goalWeightKg?.let { kg ->
            if (weightMetric) String.format(java.util.Locale.US, "%.1f kg", kg)
            else String.format(java.util.Locale.US, "%.1f lb", kg * 2.20462)
        } ?: "not set"
        val healthTotalLine = energy.totalAverageCalories
            ?.let { "$it kcal/day from active + basal energy" }
            ?: "total energy unavailable; estimate total burn from app BMR + Health Connect active energy"

        val prompt = """
            You are setting a daily calorie target for a food tracking app.
            Return ONLY valid JSON with these exact keys:
            {"calories":2000,"reason":"Short reason under 100 characters"}

            Use Health Connect energy as the primary activity signal, but keep the app's existing formula as a sanity check.
            If Health Connect total energy is unavailable, estimate total daily burn from app BMR plus Health Connect active energy.
            Apply the user's weight goal and weekly change preference to choose the calorie target.
            Keep calories practical for a consumer food tracker: 800-6000 kcal.
            Do not set protein, carbs, or fat; the app keeps macros unlocked on auto-balance unless the user manually locks them.
            Use integers only for calories. Do not include any other keys.

            User profile:
            - Sex: ${profile.gender.name.lowercase()}
            - Age: ${profile.age}
            - Height: $height
            - Weight: $weight
            - Activity level setting: ${profile.activityLevel.name.lowercase()}
            - Weight goal: ${profile.goal.name.lowercase()}
            - Weekly change preference: ${profile.weeklyChangeKg?.let { String.format(java.util.Locale.US, "%.2f kg/week", it) } ?: "maintain"}
            - Goal weight: $goalWeight
            - Body fat: $bodyFat

            Existing app formula:
            - BMR: ${profile.bmr.toInt()} kcal/day
            - TDEE: ${profile.tdee.toInt()} kcal/day
            - Formula calorie target: ${profile.dailyCalories} kcal/day

            Health Connect energy from ${energy.daysUsed} of the last ${energy.requestedDays} completed days:
            - Active energy average: ${energy.activeAverageCalories} kcal/day
            - Basal energy average: ${energy.basalAverageCalories?.let { "$it kcal/day" } ?: "not available"}
            - Health total: $healthTotalLine
        """.trimIndent()
        return FoodJsonParser.parseHealthEnergyGoalSuggestion(callAi(prompt, imageBytes = null))
    }

    /**
     * AI-driven daily target calculation (port of iOS GeminiService.calculateGoals). Sends the
     * app's formulas, the profile, and a completeness-aware privacy-safe evidence pack so the
     * model can use longer-term real signals without treating partial diary days as true intake.
     * Use the local estimate after the configured providers have been exhausted.
     *
     * @param automatic true for a run the user did not start themselves (Adaptive Goals,
     *   onboarding's plan): Hosted AI then does not spend a free action on it, and for
     *   someone without a plan the run fails here like any unavailable provider. False for
     *   Recalculate.
     */
    suspend fun calculateGoals(
        profile: UserProfile,
        heightMetric: Boolean,
        weightMetric: Boolean,
        automatic: Boolean,
        measuredTdee: Int? = null,
        measurement: BodyMeasurement? = null,
        evidence: GoalEvidence? = null
    ): GoalCalculation {
        val weight = if (weightMetric) String.format(Locale.US, "%.1f kg", profile.weightKg)
            else String.format(Locale.US, "%.1f lb", profile.weightKg * 2.20462)
        val height = if (heightMetric) String.format(Locale.US, "%.0f cm", profile.heightCm)
            else String.format(Locale.US, "%.1f in", profile.heightCm / 2.54)
        val canonicalWeight = String.format(Locale.US, "%.1f kg", profile.weightKg)
        val canonicalHeight = String.format(Locale.US, "%.1f cm", profile.heightCm)
        val bodyFat = profile.bodyFatPercentage?.let {
            String.format(Locale.US, "%.0f%% (fraction %.3f)", it * 100, it)
        } ?: "not set"
        val goalWeight = profile.goalWeightKg?.let { kg ->
            val preferred = if (weightMetric) String.format(Locale.US, "%.1f kg", kg)
                else String.format(Locale.US, "%.1f lb", kg * 2.20462)
            "${String.format(Locale.US, "%.1f kg", kg)} (preferred display: $preferred)"
        } ?: "not set"
        val weekly = profile.weeklyChangeKg?.let { String.format(Locale.US, "%.2f kg/week", it) } ?: "not set (maintain)"
        val bmrMethod = if (profile.usesBodyFatForBMR) "Katch-McArdle (automatic because body fat is known)" else "Mifflin-St Jeor"

        // Maintenance worked out from the user's own diary and scale. It is arithmetic on the
        // evidence pack, done here so the model starts from the figure instead of redoing it.
        val learned = evidence?.let { EmpiricalMaintenance.estimate(it, profile.tdee) }
        val learnedSection = learned?.let {
            AiPrompts.text(
                "goals.learned_maintenance",
                "calories" to it.calories,
                "margin" to it.margin,
                "window_days" to it.windowDays,
                "complete_days" to it.completeDays,
                "weekly_change" to String.format(Locale.US, "%+.2f", it.weeklyChangeKg),
                "weigh_in_days" to it.weighInDays,
                "data_only_calories" to it.caloriesFromDataAlone
            )
        }

        // Energy Burn toggle: until there are enough logs, the maintenance their phone or watch
        // measured replaces the formula TDEE as the calorie anchor.
        val measuredSection = profile.startingEnergyBurn(measuredTdee)?.takeIf { learned == null }?.let {
            AiPrompts.text("goals.energy_burn", "calories" to it, "health_source" to "Health Connect")
        }

        val trainsElsewhereSection = if (profile.trainsOutsideApp) AiPrompts.text("goals.trains_elsewhere") else null

        // Optional tape-measure circumferences + derived metrics. Extra signal only — never overrides
        // the formulas. A shrinking waist alongside flat/declining weight implies recomposition.
        val measurementsSection = if (evidence == null) {
            measurement?.promptSummary(profile.gender, profile.heightCm)
                ?.let { AiPrompts.text("goals.measurements", "measurements" to it) }
        } else null

        val evidenceSection = evidence?.let {
            AiPrompts.text("goals.evidence", "evidence" to it.promptSection(profile))
        }

        val prompt = AiPrompts.joined(
            AiPrompts.text(
                "goals.calculate",
                "bmr_method" to bmrMethod,
                "calorie_adjustment" to profile.calorieAdjustment,
                "sex" to profile.gender.name.lowercase(),
                "age" to profile.age,
                "height" to "$canonicalHeight (preferred display: $height)",
                "weight" to "$canonicalWeight (preferred display: $weight)",
                "body_fat" to bodyFat,
                "activity" to CoachContext.activityEnglish(profile.activityLevel),
                "goal" to CoachContext.goalEnglish(profile.goal),
                "weekly_change" to weekly,
                "goal_weight" to goalWeight,
                "bmr" to profile.bmr.toInt(),
                "tdee" to profile.tdee.toInt(),
                "formula_calories" to profile.dailyCalories,
                "formula_protein" to profile.proteinGoal,
                "formula_carbs" to profile.carbsGoal,
                "formula_fat" to profile.fatGoal,
                "saved_calories" to profile.effectiveCalories,
                "saved_protein" to profile.effectiveProtein,
                "saved_carbs" to profile.effectiveCarbs,
                "saved_fat" to profile.effectiveFat
            ),
            measuredSection,
            learnedSection,
            trainsElsewhereSection,
            measurementsSection,
            evidenceSection
        )
        return try {
            val text = callAi(prompt, emptyList(), automatic = automatic, validatePrimary = {
                FoodJsonParser.parseGoalCalculation(it, profile, combined = true, learned = learned, measuredTdee = measuredTdee)
            })
            FoodJsonParser.parseGoalCalculation(text, profile, combined = true, learned = learned, measuredTdee = measuredTdee)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            GoalCalculation.local(profile, measuredTdee, learned?.calories)
        }
    }

    suspend fun suggestMealWhatIf(
        entry: FoodEntry,
        dayEntries: List<FoodEntry>,
        profile: UserProfile,
        weightMetric: Boolean
    ): String {
        val logged = MacroTotals.of(dayEntries)
        val meal = MacroTotals.of(listOf(entry))
        val after = logged + meal
        val targets = MacroTotals(
            calories = profile.effectiveCalories,
            protein = profile.effectiveProtein.toDouble(),
            carbs = profile.effectiveCarbs.toDouble(),
            fat = profile.effectiveFat.toDouble()
        )
        val weight = if (weightMetric) {
            String.format(Locale.US, "%.1f kg", profile.weightKg)
        } else {
            String.format(Locale.US, "%.1f lb", profile.weightKg * 2.20462)
        }
        val existingMeals = dayEntries.take(12).joinToString("\n") { "- ${it.name}: ${MacroTotals.of(listOf(it))}" }
        val prompt = AiPrompts.joined(
            AiPrompts.text(
                "what_if.meal",
                "goal" to CoachContext.goalEnglish(profile.goal),
                "activity" to CoachContext.activityEnglish(profile.activityLevel),
                "weight" to weight,
                "body_fat" to (profile.bodyFatPercentage?.let { "${(it * 100).roundToInt()}%" } ?: "not set"),
                "targets" to targets,
                "logged" to logged,
                "meal_name" to entry.name,
                "meal" to meal,
                "after" to after,
                "remaining" to targets - after,
                "existing_meals" to existingMeals.ifEmpty { AiPrompts.text("what_if.no_meals") }
            ),
            // Null for kcal users, so their prompt is unchanged.
            prefs.energyUnit.first().aiReplyInstruction()
        )
        return callAi(prompt, imageBytesList = emptyList(), jsonResponse = false).trim()
    }

    suspend fun analyzeText(
        description: String,
        progress: AnalysisProgressReporter? = null
    ): FoodAnalysis {
        val prompt = AiPrompts.text("food.text", "description" to description)
        progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.PREPARING))
        val parsed = requestFoodAnalysis(prompt, emptyList(), progress, AnalysisDurationEstimate.Kind.TEXT)
        val analysis = addingFallbackServingUnits(
            analysis = parsed.analysis,
            imageBytes = null,
            description = description,
            shouldRequestFallback = parsed.shouldRequestServingUnitFallback,
            progress = progress,
            kind = AnalysisDurationEstimate.Kind.TEXT
        )
        // The repair request may hit the provider again. Only call the result
        // "validating" after it has actually answered.
        progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.VALIDATING))
        return analysis
    }

    suspend fun analyzeAuto(
        imageBytes: ByteArray,
        progress: AnalysisProgressReporter? = null
    ): FoodAnalysis {
        val prompt = AiPrompts.text("food.photo_or_label")
        progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.PREPARING))
        val parsed = requestFoodAnalysis(prompt, listOf(imageBytes), progress, AnalysisDurationEstimate.Kind.IMAGE)
        val analysis = addingFallbackServingUnits(
            analysis = parsed.analysis,
            imageBytes = imageBytes,
            description = null,
            shouldRequestFallback = parsed.shouldRequestServingUnitFallback,
            progress = progress,
            kind = AnalysisDurationEstimate.Kind.IMAGE
        )
        progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.VALIDATING))
        return analysis
    }

    suspend fun analyzeFood(
        imageBytes: ByteArray,
        description: String? = null,
        progress: AnalysisProgressReporter? = null
    ): FoodAnalysis {
        val prompt = AiPrompts.joined(AiPrompts.text("food.photo"), mealNote(description))
        progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.PREPARING))
        val parsed = requestFoodAnalysis(prompt, listOf(imageBytes), progress, AnalysisDurationEstimate.Kind.IMAGE)
        val analysis = addingFallbackServingUnits(
            analysis = parsed.analysis,
            imageBytes = imageBytes,
            description = description,
            shouldRequestFallback = parsed.shouldRequestServingUnitFallback,
            progress = progress,
            kind = AnalysisDurationEstimate.Kind.IMAGE
        )
        progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.VALIDATING))
        return analysis
    }

    suspend fun analyzeFood(
        imageBytesList: List<ByteArray>,
        description: String? = null,
        progressiveMeal: Boolean = false,
        progress: AnalysisProgressReporter? = null
    ): FoodAnalysis {
        val prompt = multiPhotoAnalysisPrompt(progressiveMeal, description)
        val images = imageBytesList.filter { it.isNotEmpty() }
        if (images.isEmpty()) throw AiError.InvalidResponse
        progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.PREPARING))
        val parsed = requestFoodAnalysis(prompt, images, progress, AnalysisDurationEstimate.Kind.IMAGE)
        val analysis = addingFallbackServingUnits(
            analysis = parsed.analysis,
            imageBytes = images.first(),
            description = description,
            shouldRequestFallback = parsed.shouldRequestServingUnitFallback,
            progress = progress,
            kind = AnalysisDurationEstimate.Kind.IMAGE
        ).copy(progressiveMeal = progressiveMeal)
        progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.VALIDATING))
        return analysis
    }

    suspend fun analyzeNutritionLabel(imageBytes: ByteArray, servingGrams: Double): FoodAnalysis {
        val parsed = FoodJsonParser.parseLabelResponse(
            callAi(
                withFoodRules(AiPrompts.text("label.per_100g"), appLanguage()),
                imageBytes,
                aminoAcidInstruction = AminoAcidEstimates.labelPromptInstruction
            )
        )
        return addingFallbackServingUnits(
            analysis = parsed.analysis,
            imageBytes = imageBytes,
            shouldRequestFallback = parsed.shouldRequestServingUnitFallback
        ).scaled(servingGrams)
    }

    suspend fun extractAllergensFromLabReport(imageBytes: ByteArray): List<String> {
        return extractAllergensFromLabReport(listOf(imageBytes))
    }

    suspend fun extractAllergensFromLabReport(imageBytesList: List<ByteArray>): List<String> {
        val images = imageBytesList.filter { it.isNotEmpty() }
        if (images.isEmpty()) throw AiError.InvalidResponse
        val prompt = AiPrompts.text("lab_report.allergens")
        return FoodJsonParser.parseAllergensFromLabReport(callAi(prompt, images))
    }

    /**
     * Identifies the exercise in a custom-exercise photo. Metadata is limited to [options];
     * the result only prefills the editor and is never saved here.
     */
    suspend fun suggestUserExercise(
        imageBytes: ByteArray,
        options: UserExerciseAiFill.Options
    ): UserExerciseAiFill.Suggestion {
        if (imageBytes.isEmpty()) throw AiError.ImageConversionFailed
        return UserExerciseAiFill.parse(callAi(UserExerciseAiFill.prompt(options), imageBytes), options)
    }

    // -- Internal dispatch ------------------------------------------------

    /** Set by [callAi] when the request asked the model for USDA names (#762). */
    private class ReferenceFoodRequest {
        var asked = false
    }

    /**
     * One standard food-JSON request (text, photo, photos, auto). The language and allergen
     * instructions are always added; the amino acid and USDA ones only while their opt-in
     * settings are on. The reply is matched against the USDA catalog only when this request
     * asked for the names, so the prompt and the parse always agree.
     */
    private suspend fun requestFoodAnalysis(
        prompt: String,
        images: List<ByteArray>,
        progress: AnalysisProgressReporter?,
        kind: AnalysisDurationEstimate.Kind
    ): ParsedFoodResponse {
        val referenceFoodRequest = ReferenceFoodRequest()
        val text = callAi(
            withFoodRules(prompt, appLanguage()),
            images,
            aminoAcidInstruction = AminoAcidEstimates.foodPromptInstruction,
            referenceFoodRequest = referenceFoodRequest,
            progress = progress,
            kind = kind
        )
        // A catalog that cannot be read is null here: the analysis then stays the model's own.
        val catalog = if (referenceFoodRequest.asked) referenceFoods?.catalog() else null
        return FoodJsonParser.parseFoodResponse(text, catalog)
    }

    private suspend fun callAi(
        prompt: String,
        imageBytes: ByteArray?,
        aminoAcidInstruction: String? = null,
        progress: AnalysisProgressReporter? = null,
        kind: AnalysisDurationEstimate.Kind = AnalysisDurationEstimate.Kind.TEXT,
        automatic: Boolean = false
    ): String {
        return callAi(
            prompt,
            imageBytes?.let { listOf(it) }.orEmpty(),
            aminoAcidInstruction = aminoAcidInstruction,
            progress = progress,
            kind = kind,
            automatic = automatic
        )
    }

    /**
     * @param jsonResponse true for the (default) prompts that demand a JSON object; providers that
     * support structured output are asked for `application/json` so they cannot wander off into
     * prose. Pass false for the few plain-English prompts.
     * @param aminoAcidInstruction food analyses pass the amino acid keys to request; they are
     * added only while the opt-in setting is on (#491), read in the same settings snapshot.
     * @param referenceFoodRequest food analyses that can use USDA values pass one; the "usda"
     * instruction is added only while that opt-in setting is on (#762), read in the same
     * settings snapshot, and the request is told so it parses the reply to match.
     * @param automatic true for a request the user did not start themselves. Hosted AI does
     * not spend a free action on one: for someone without a plan it fails before any network
     * call (see [HostedAiAccess.requireEntitlement]).
     */
    private suspend fun callAi(
        prompt: String,
        imageBytesList: List<ByteArray>,
        jsonResponse: Boolean = true,
        aminoAcidInstruction: String? = null,
        referenceFoodRequest: ReferenceFoodRequest? = null,
        validatePrimary: ((String) -> Unit)? = null,
        progress: AnalysisProgressReporter? = null,
        kind: AnalysisDurationEstimate.Kind = AnalysisDurationEstimate.Kind.TEXT,
        automatic: Boolean = false
    ): String {
        // Load settings + preprocess images in parallel. A chain of DataStore `.first()` calls
        // used to queue behind cold-start migrations and stall the analyzing overlay before any
        // HTTP went out — especially the first scan after opening the app.
        val (settings, uploadImages, estimate) = coroutineScope {
            val settingsDeferred = async { prefs.foodAiCallSettings(forImages = imageBytesList.isNotEmpty()) }
            val imagesDeferred = async(Dispatchers.IO) {
                imageBytesList.map(FoodImagePreprocessor::prepareForUpload)
            }
            // The optional estimate is another DataStore read. Read it beside the images
            // instead of adding a second sequential wait before the request starts.
            val estimateDeferred = async {
                val loaded = settingsDeferred.await()
                if (progress == null || loaded.accessMode == AiAccessMode.HOSTED) {
                    null
                } else {
                    prefs.analysisDurationEstimate(loaded.provider, loaded.model, kind)
                }
            }
            Triple(settingsDeferred.await(), imagesDeferred.await(), estimateDeferred.await())
        }
        val asksForUsdaNames = referenceFoodRequest != null && settings.usdaReferenceValues &&
            referenceFoods != null && !referenceFoods.isUnavailable
        if (asksForUsdaNames) {
            referenceFoodRequest.asked = true
            // Reading the catalog takes a moment; do it while the provider is answering.
            referenceFoods.preload()
        }
        val requestPrompt = AminoAcidEstimates.prompt(
            ReferenceFoodSettings.prompt(prompt, asksForUsdaNames),
            aminoAcidInstruction,
            settings.aminoAcidEstimates
        )
        if (settings.accessMode == AiAccessMode.HOSTED && hosted != null) {
            // Hosted AI (Plus/Pro): the Worker picks the model and meters the call.
            // No BYOK key, fallback chain, or on-device model is involved.
            hosted.requireEntitlement(automatic)
            // The plan's limit (3 on the free scans, 10 with a plan); the Worker rejects more.
            val maxImages = hosted.maxImages()
            if (uploadImages.size > maxImages) throw HostedAiClient.tooManyImagesError(maxImages)
            // The Worker chooses the model, so there is no BYOK provider or model to name
            // and no local history for one: the progress stays generic and honest.
            progress?.onProgress(
                AnalysisProgressUpdate(stage = AnalysisStage.REQUESTING)
            )
            val hostedText = hosted.client.generate(
                prompt = requestPrompt,
                jpegImages = uploadImages,
                systemInstruction = settings.userContext.takeIf { it.isNotBlank() }
                    ?.let { "User context (apply to every analysis): $it" },
                jsonResponse = jsonResponse,
                maxImages = maxImages
            )
            progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.RESPONDING))
            return hostedText
        }
        // BYOK: the provider and the model are known here, so the progress UI can name
        // them and show the usual duration of this combination from the local history.
        val finalPrompt = if (settings.userContext.isNotBlank()) {
            "User context (apply to every analysis): ${settings.userContext}\n\n$requestPrompt"
        } else {
            requestPrompt
        }
        val primaryKey = keyStore.apiKey(settings.provider)
        if (validatePrimary == null && settings.provider.requiresApiKey && primaryKey.isNullOrEmpty()) throw AiError.NoApiKey

        progress?.onProgress(
            AnalysisProgressUpdate(
                stage = AnalysisStage.REQUESTING,
                provider = settings.provider,
                model = settings.model,
                estimateSeconds = estimate
            )
        )
        // Some BYOK models accept fewer images than the app's picker allows (Groq's
        // Qwen models take three). Never analyze a silently truncated set: route to a
        // capable fallback with the full set, or reject with the provider's limit.
        val primaryLimit = AIProvider.requestImageLimit(settings.provider, settings.model)
        if (primaryLimit != null && imageBytesList.size > primaryLimit) {
            val fallback = currentImageFallbackConfig(settings.provider, settings.model, settings.baseUrl)
            if (fallback != null && AIProvider.requestImageLimit(fallback.provider, fallback.model) == null) {
                // Gemini honors its own longer opt-in timeout, like the normal dispatch paths.
                val fallbackTimeout = if (fallback.provider == AIProvider.GEMINI) {
                    settings.geminiTimeoutSeconds
                } else {
                    settings.requestTimeoutSeconds
                }
                progress?.onProgress(
                    AnalysisProgressUpdate(
                        stage = AnalysisStage.FALLBACK,
                        attempt = 1,
                        provider = fallback.provider,
                        model = fallback.model,
                        estimateSeconds = prefs.analysisDurationEstimate(fallback.provider, fallback.model, kind)
                    )
                )
                return dispatch(
                    fallback.provider, fallback.model, fallback.baseUrl, fallback.apiKey,
                    finalPrompt, uploadImages, settings.maxTokens, fallbackTimeout,
                    jsonResponse, settings.openRouterReasoningEffort
                )
            }
            throw AiError.PhotoLimit(primaryLimit)
        }
        return try {
            if (settings.provider.requiresApiKey && primaryKey.isNullOrEmpty()) throw AiError.NoApiKey
            val text = dispatch(
                settings.provider,
                settings.model,
                settings.baseUrl,
                primaryKey,
                finalPrompt,
                uploadImages,
                settings.maxTokens,
                if (settings.provider == AIProvider.GEMINI) settings.geminiTimeoutSeconds else settings.requestTimeoutSeconds,
                jsonResponse,
                settings.openRouterReasoningEffort
            )
            validatePrimary?.invoke(text)
            progress?.onProgress(AnalysisProgressUpdate(AnalysisStage.RESPONDING))
            text
        } catch (primaryError: Throwable) {
            if (primaryError is kotlinx.coroutines.CancellationException) throw primaryError
            val fallback = if (imageBytesList.isEmpty()) {
                currentTextFallbackConfig(settings.provider, settings.model, settings.baseUrl)
            } else {
                currentImageFallbackConfig(settings.provider, settings.model, settings.baseUrl)
            } ?: throw primaryError
            // The primary request failed: say so plainly instead of looking stuck.
            if (progress != null) {
                progress.onProgress(
                    AnalysisProgressUpdate(
                        stage = AnalysisStage.FALLBACK,
                        attempt = 2,
                        provider = fallback.provider,
                        model = fallback.model,
                        estimateSeconds = prefs.analysisDurationEstimate(fallback.provider, fallback.model, kind)
                    )
                )
            }
            try {
                // A fallback that cannot take the full photo set is no help: surface
                // the original error rather than analyzing a truncated set.
                if (AIProvider.requestImageLimit(fallback.provider, fallback.model)
                        ?.let { imageBytesList.size > it } == true) {
                    throw primaryError
                }
                val text = dispatch(
                    fallback.provider,
                    fallback.model,
                    fallback.baseUrl,
                    fallback.apiKey,
                    finalPrompt,
                    uploadImages,
                    settings.maxTokens,
                    if (fallback.provider == AIProvider.GEMINI) settings.geminiTimeoutSeconds else settings.requestTimeoutSeconds,
                    jsonResponse,
                    settings.openRouterReasoningEffort
                )
                progress?.onProgress(
                    AnalysisProgressUpdate(
                        stage = AnalysisStage.RESPONDING,
                        attempt = 2,
                        provider = fallback.provider,
                        model = fallback.model
                    )
                )
                text
            } catch (fallbackError: Throwable) {
                if (fallbackError is kotlinx.coroutines.CancellationException) throw fallbackError
                throw AiError.BothProvidersFailed(settings.provider, fallback.provider, fallbackError)
            }
        }
    }

    private suspend fun addingFallbackServingUnits(
        analysis: FoodAnalysis,
        imageBytes: ByteArray?,
        description: String?,
        shouldRequestFallback: Boolean,
        progress: AnalysisProgressReporter?,
        kind: AnalysisDurationEstimate.Kind
    ): FoodAnalysis {
        if (!ServingUnitRepairPolicy.shouldRepair(analysis, shouldRequestFallback)) return analysis
        val options = runCatching {
            inferServingUnitOptions(
                name = analysis.name,
                servingSizeGrams = analysis.servingSizeGrams,
                imageBytes = imageBytes,
                description = description,
                progress = progress,
                kind = kind
            )
        }.getOrDefault(emptyList())
        if (options.isEmpty()) return analysis
        val selected = options.first()
        return analysis.copy(
            servingUnitOptions = options,
            selectedServingUnit = selected.unit,
            selectedServingQuantity = selected.quantityFor(analysis.servingSizeGrams)
        )
    }

    private suspend fun addingFallbackServingUnits(
        analysis: NutritionLabelAnalysis,
        imageBytes: ByteArray,
        shouldRequestFallback: Boolean,
        progress: AnalysisProgressReporter? = null,
        kind: AnalysisDurationEstimate.Kind = AnalysisDurationEstimate.Kind.IMAGE
    ): NutritionLabelAnalysis {
        if (!ServingUnitRepairPolicy.shouldRepair(analysis, shouldRequestFallback)) return analysis
        val servingSizeGrams = analysis.servingSizeGrams ?: return analysis
        val options = runCatching {
            inferServingUnitOptions(
                name = analysis.name,
                servingSizeGrams = servingSizeGrams,
                imageBytes = imageBytes,
                description = null,
                progress = progress,
                kind = kind
            )
        }.getOrDefault(emptyList())
        if (options.isEmpty()) return analysis
        return analysis.copy(servingUnitOptions = options)
    }

    private suspend fun inferServingUnitOptions(
        name: String,
        servingSizeGrams: Double,
        imageBytes: ByteArray?,
        description: String?,
        progress: AnalysisProgressReporter?,
        kind: AnalysisDurationEstimate.Kind
    ): List<com.apoorvdarshan.calorietracker.models.ServingUnitOption> {
        val context = description?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { "\n" + AiPrompts.text("food.serving_units_repair_context", "description" to it) }
        val prompt = AiPrompts.text(
            "food.serving_units_repair",
            "name" to name,
            "grams" to String.format(Locale.US, "%.1f", servingSizeGrams),
            "context" to context.orEmpty()
        )
        return FoodJsonParser.parseServingUnitOptions(
            // A follow-up the user did not ask for: on the free scans it is left out rather
            // than cost a second one.
            callAi(prompt, imageBytes, progress = progress, kind = kind, automatic = true),
            servingSizeGrams
        )
    }

    /**
     * Fills in what a food's label or barcode doesn't list, for the amount [food] describes. It
     * goes through the same access and quota checks as any other request the user starts.
     */
    suspend fun estimateMissingNutrients(food: MissingNutrients): Map<FoodNutrient, Double> =
        food.parse(callAi(food.prompt(), emptyList(), validatePrimary = { food.parse(it) }))

    /** A direct, user-initiated probe. Never include user context, diary data or a fallback. */
    suspend fun testConnection(provider: AIProvider, model: String, baseUrl: String, key: String?, photo: Boolean) {
        val images = if (photo) {
            val sample = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
            sample.eraseColor(android.graphics.Color.RED)
            val output = java.io.ByteArrayOutputStream()
            if (!sample.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, output)) throw AiError.ImageConversionFailed
            listOf(output.toByteArray())
        } else emptyList()
        val reply = dispatch(
            provider, model, baseUrl, key, "Reply with OK.", images, prefs.maxResponseTokens.first(),
            prefs.aiRequestTimeoutSeconds.first(), false, prefs.openRouterReasoningEffort.first()
        )
        if (reply.isBlank()) throw AiError.InvalidResponse
    }

    private suspend fun dispatch(
        provider: AIProvider,
        model: String,
        baseUrl: String,
        apiKey: String?,
        prompt: String,
        imageBytesList: List<ByteArray>,
        maxTokens: Int,
        requestTimeoutSeconds: Int,
        jsonResponse: Boolean,
        openRouterReasoningEffort: OpenRouterReasoningEffort = OpenRouterReasoningEffort.AUTO
    ): String {
        provider.localModelId?.let { id ->
            return localGemma?.generate(
                id = id,
                prompt = prompt,
                images = imageBytesList,
                maxOutputTokens = maxTokens
            ) ?: throw AiError.Failure(AiErrorKind.LOCAL_UNAVAILABLE)
        }
        if (baseUrl.isEmpty()) throw AiError.InvalidUrl(baseUrl)
        if (provider.requiresApiKey && apiKey.isNullOrEmpty()) throw AiError.NoApiKey
        val requestClient = clientForProvider(okHttp, provider, requestTimeoutSeconds)
        return when (provider.apiFormat) {
            AIProvider.ApiFormat.GEMINI ->
                GeminiClient.analyze(
                    requestClient, baseUrl, model, apiKey!!, prompt, imageBytesList,
                    generationConfig = GeminiClient.GenerationConfig.forFoodAnalysis(model, maxTokens, jsonResponse),
                    retryDelays = RetryPolicy.interactiveDelays
                )
            AIProvider.ApiFormat.ANTHROPIC ->
                AnthropicClient.analyze(requestClient, baseUrl, model, apiKey!!, prompt, imageBytesList, maxTokens)
            AIProvider.ApiFormat.OPENAI_COMPATIBLE ->
                OpenAICompatibleClient.analyze(
                    requestClient, baseUrl, model, apiKey, prompt, imageBytesList, provider, maxTokens,
                    openRouterReasoningEffort, structuredOutput = jsonResponse
                )
            AIProvider.ApiFormat.LOCAL -> error("Local inference must be dispatched before network setup.")
        }
    }

    private suspend fun currentImageFallbackConfig(
        primary: AIProvider,
        primaryModel: String,
        primaryBaseUrl: String
    ): FallbackConfig? {
        prefs.migrateFallbackBaseUrls()
        if (!prefs.fallbackEnabled.first()) return null
        val provider = prefs.selectedFallbackProvider.first()
        val model = provider.supportedModelOrDefault(prefs.selectedFallbackModel.first())
        val baseUrl = prefs.fallbackCustomBaseUrl(provider).first()?.takeIf { it.isNotEmpty() } ?: provider.baseUrl
        // Fallback identical to primary would be a pointless retry of the same call.
        // The same provider and model on a *different* server is a legitimate config.
        if (provider == primary && model == primaryModel && baseUrl == primaryBaseUrl) return null
        val key = keyStore.apiKey(provider)
        if (provider.requiresApiKey && key.isNullOrEmpty()) return null
        if (provider.localModelId == null && baseUrl.isEmpty()) return null
        return FallbackConfig(provider, model, baseUrl, key)
    }

    private suspend fun currentTextFallbackConfig(
        primary: AIProvider,
        primaryModel: String,
        primaryBaseUrl: String
    ): FallbackConfig? {
        prefs.migrateFallbackBaseUrls()
        if (!prefs.textFallbackEnabled.first()) return null
        val provider = prefs.selectedTextFallbackProvider.first()
        val model = provider.supportedTextModelOrDefault(prefs.selectedTextFallbackModel.first())
        val baseUrl = prefs.fallbackCustomBaseUrl(provider).first()?.takeIf { it.isNotEmpty() } ?: provider.baseUrl
        if (provider == primary && model == primaryModel && baseUrl == primaryBaseUrl) return null
        val key = keyStore.apiKey(provider)
        if (provider.requiresApiKey && key.isNullOrEmpty()) return null
        if (provider.localModelId == null && baseUrl.isEmpty()) return null
        return FallbackConfig(provider, model, baseUrl, key)
    }

    private data class FallbackConfig(
        val provider: AIProvider,
        val model: String,
        val baseUrl: String,
        val apiKey: String?
    )

    companion object {
        internal fun clientForProvider(
            client: OkHttpClient,
            provider: AIProvider,
            requestTimeoutSeconds: Int
        ): OkHttpClient {
            if (provider == AIProvider.GEMINI) {
                if (requestTimeoutSeconds !in 120..600) return client
                return client.newBuilder()
                    .callTimeout(requestTimeoutSeconds.toLong(), TimeUnit.SECONDS)
                    .readTimeout(requestTimeoutSeconds.toLong(), TimeUnit.SECONDS)
                    .build()
            }
            if (!provider.usesConfigurableRequestTimeout) return client
            val seconds = AIProvider.normalizedRequestTimeoutSeconds(requestTimeoutSeconds).toLong()
            return client.newBuilder()
                // Override the cloud interactive callTimeout so local/custom endpoints honor
                // the user-configured 30–600s budget instead of inheriting the 75s food-scan cap.
                .callTimeout(seconds, TimeUnit.SECONDS)
                .readTimeout(seconds, TimeUnit.SECONDS)
                .writeTimeout(seconds, TimeUnit.SECONDS)
                .build()
        }

        internal val defaultClient: OkHttpClient by lazy {
            SecureHttpClient.builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                // Hard cap so a stalled Gemini/vision call cannot hold the analyzing overlay
                // for the full read timeout with no way to progress (#357 first-scan hang).
                .callTimeout(75, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}
