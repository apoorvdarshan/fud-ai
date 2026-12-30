package com.apoorvdarshan.calorietracker.services.ai

import com.apoorvdarshan.calorietracker.models.FoodNutrient
import com.apoorvdarshan.calorietracker.services.SecureHttpClient
import com.apoorvdarshan.calorietracker.data.AiModelConfig
import com.apoorvdarshan.calorietracker.data.AiModelSettings
import com.apoorvdarshan.calorietracker.data.AnalysisDurationEstimate
import com.apoorvdarshan.calorietracker.data.KeyStore
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.AiBackupPlan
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
import com.apoorvdarshan.calorietracker.services.signin.AiSignIn
import com.apoorvdarshan.calorietracker.services.signin.requestWithKey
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
    private val appLanguage: () -> String = { "en" },
    private val signIn: AiSignIn? = null
) {

    suspend fun analyzeWorkout(
        description: String,
        date: java.time.LocalDate,
        unit: com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit,
        library: List<com.apoorvdarshan.calorietracker.data.ExerciseItem>
    ): com.apoorvdarshan.calorietracker.models.WorkoutTextDraft = AiSession.run {
        require(description.isNotBlank() && description.length <= 16000)
        val searchResponse = callAi(com.apoorvdarshan.calorietracker.models.WorkoutTextDraft.searchPrompt(description), emptyList()) { it }
        val queries = com.apoorvdarshan.calorietracker.models.WorkoutTextDraft.searchQueries(searchResponse, description)
        val prompt = com.apoorvdarshan.calorietracker.models.WorkoutTextDraft.prompt(description, date, unit, library, queries)
        callAi(prompt, emptyList()) { com.apoorvdarshan.calorietracker.models.WorkoutTextDraft.parse(it, library) }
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
        return callAi(prompt, emptyList(), read = FoodJsonParser::parseHealthEnergyGoalSuggestion)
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
            callAi(prompt, emptyList(), automatic = automatic) {
                FoodJsonParser.parseGoalCalculation(it, profile, combined = true, learned = learned, measuredTdee = measuredTdee)
            }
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
        return callAi(prompt, emptyList(), jsonResponse = false) { it }.trim()
    }

    suspend fun analyzeText(
        description: String,
        progress: AnalysisProgressReporter? = null
    ): FoodAnalysis = AiSession.run {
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
        analysis
    }

    suspend fun analyzeAuto(
        imageBytes: ByteArray,
        progress: AnalysisProgressReporter? = null
    ): FoodAnalysis = AiSession.run {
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
        analysis
    }

    suspend fun analyzeFood(
        imageBytes: ByteArray,
        description: String? = null,
        progress: AnalysisProgressReporter? = null
    ): FoodAnalysis = AiSession.run {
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
        analysis
    }

    suspend fun analyzeFood(
        imageBytesList: List<ByteArray>,
        description: String? = null,
        progressiveMeal: Boolean = false,
        progress: AnalysisProgressReporter? = null
    ): FoodAnalysis = AiSession.run {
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
        analysis
    }

    suspend fun analyzeNutritionLabel(imageBytes: ByteArray, servingGrams: Double): FoodAnalysis = AiSession.run {
        val parsed = callAi(
            withFoodRules(AiPrompts.text("label.per_100g"), appLanguage()),
            listOf(imageBytes),
            aminoAcidInstruction = AminoAcidEstimates.labelPromptInstruction,
            read = FoodJsonParser::parseLabelResponse
        )
        addingFallbackServingUnits(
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
        return callAi(prompt, images, read = FoodJsonParser::parseAllergensFromLabReport)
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
        return callAi(UserExerciseAiFill.prompt(options), listOf(imageBytes)) { UserExerciseAiFill.parse(it, options) }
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
        return callAi(
            withFoodRules(prompt, appLanguage()),
            images,
            aminoAcidInstruction = AminoAcidEstimates.foodPromptInstruction,
            referenceFoodRequest = referenceFoodRequest,
            progress = progress,
            kind = kind
        ) { text ->
            // A catalog that cannot be read is null here: the analysis then stays the model's own.
            val catalog = if (referenceFoodRequest.asked) referenceFoods?.catalog() else null
            FoodJsonParser.parseFoodResponse(text, catalog)
        }
    }

    /**
     * @param jsonResponse true for the (default) prompts that demand a JSON object; providers that
     * support structured output are asked for `application/json` so they cannot wander off into
     * prose. Pass false for the few plain-language prompts.
     * @param aminoAcidInstruction food analyses pass the amino acid keys to request; they are
     * added only while the opt-in setting is on (#491), read in the same settings snapshot.
     * @param referenceFoodRequest food analyses that can use USDA values pass one; the "usda"
     * instruction is added only while that opt-in setting is on (#762), read in the same
     * settings snapshot, and the request is told so it parses the reply to match.
     * @param automatic true for a request the user did not start themselves. Hosted AI does
     * not spend a free action on one: for someone without a plan it fails before any network
     * call (see [HostedAiAccess.requireEntitlement]).
     * @param read turns an answer into the result, or throws when it can't be used. Every model's
     * answer gets this same check, so one that fails it moves on to the next backup.
     */
    private suspend fun <Answer> callAi(
        prompt: String,
        imageBytesList: List<ByteArray>,
        jsonResponse: Boolean = true,
        aminoAcidInstruction: String? = null,
        referenceFoodRequest: ReferenceFoodRequest? = null,
        progress: AnalysisProgressReporter? = null,
        kind: AnalysisDurationEstimate.Kind = AnalysisDurationEstimate.Kind.TEXT,
        automatic: Boolean = false,
        read: suspend (String) -> Answer
    ): Answer {
        // Load settings + preprocess images in parallel. A chain of DataStore `.first()` calls
        // used to queue behind cold-start migrations and stall the analyzing overlay before any
        // HTTP went out — especially the first scan after opening the app.
        val (settings, uploadImages) = coroutineScope {
            val settingsDeferred = async { prefs.foodAiCallSettings() }
            val imagesDeferred = async(Dispatchers.IO) {
                imageBytesList.map(FoodImagePreprocessor::prepareForUpload)
            }
            settingsDeferred.await() to imagesDeferred.await()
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
            // No BYOK key, backups, or on-device model is involved.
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
            return read(hostedText)
        }
        // BYOK: the provider and the model are known here, so the progress UI can name
        // them and show the usual duration of this combination from the local history.
        val finalPrompt = if (settings.userContext.isNotBlank()) {
            "User context (apply to every analysis): ${settings.userContext}\n\n$requestPrompt"
        } else {
            requestPrompt
        }
        return AiSession.run {
            askModels(settings.models, imageBytesList.size, progress, kind) { config ->
                suspend fun ask(prompt: String) = read(dispatch(
                    config.provider,
                    config.model,
                    config.baseUrl,
                    config.apiKey,
                    prompt,
                    uploadImages,
                    settings.maxTokens,
                    if (config.provider == AIProvider.GEMINI) settings.geminiTimeoutSeconds else settings.requestTimeoutSeconds,
                    jsonResponse,
                    settings.openRouterReasoningEffort
                ))
                if (config.provider.localModelId != null && jsonResponse) askLocalModel(finalPrompt, ::ask) else ask(finalPrompt)
            }
        }
    }

    /**
     * Asks the primary and then its backups, in order, and names each one in the progress. [ask]
     * also reads the answer, so one that can't be used moves on like a failed request.
     */
    private suspend fun <Answer> askModels(
        settings: AiModelSettings,
        photos: Int,
        progress: AnalysisProgressReporter?,
        kind: AnalysisDurationEstimate.Kind,
        ask: suspend (AiModelConfig) -> Answer
    ): Answer {
        val models = settings.requestModels(photos, keyStore::apiKey, prefs::runsHere)
        if (models.isEmpty()) {
            // Some models accept fewer photos than the app's picker allows (Groq's Qwen models take
            // three). Never analyze a silently truncated set.
            val primary = settings.primary(settings.group(photos))
            throw AiError.PhotoLimit(AIProvider.requestImageLimit(primary.provider, primary.model) ?: 0)
        }
        try {
            // A photo that can't be read stays unreadable for the next model.
            return AiBackupPlan.run(models, stops = { it === AiError.ImageConversionFailed }) { index, config ->
                val attempt = index + 1
                progress?.onProgress(
                    AnalysisProgressUpdate(
                        stage = if (index == 0) AnalysisStage.REQUESTING else AnalysisStage.FALLBACK,
                        attempt = attempt.takeIf { index > 0 },
                        provider = config.provider,
                        model = config.model,
                        estimateSeconds = prefs.analysisDurationEstimate(config.provider, config.model, kind)
                    )
                )
                val answer = ask(config)
                progress?.onProgress(
                    AnalysisProgressUpdate(
                        stage = AnalysisStage.RESPONDING,
                        attempt = attempt.takeIf { index > 0 },
                        provider = config.provider,
                        model = config.model
                    )
                )
                answer
            }
        } catch (failed: AiBackupPlan.AllFailed) {
            throw AiError.afterAll(failed.errors, models.map { it.provider })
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
        // A follow-up the user did not ask for (`automatic`): on the free scans it is left out
        // rather than cost a second one.
        return callAi(prompt, listOfNotNull(imageBytes), progress = progress, kind = kind, automatic = true) {
            FoodJsonParser.parseServingUnitOptions(it, servingSizeGrams)
        }
    }

    /**
     * Fills in what a food's label or barcode doesn't list, for the amount [food] describes. It
     * goes through the same access and quota checks as any other request the user starts.
     */
    suspend fun estimateMissingNutrients(food: MissingNutrients): Map<FoodNutrient, Double> =
        callAi(food.prompt(), emptyList()) { food.parse(it) }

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

    /**
     * Asks for the emoji of a food that was just logged: one try of the text model alone, with
     * nothing but the food's name. Null on hosted AI, which is never asked, as every request to
     * it uses one of the user's actions.
     */
    suspend fun foodEmoji(name: String): String? {
        val settings = prefs.foodAiCallSettings()
        if (settings.accessMode == AiAccessMode.HOSTED) return null
        val model = settings.models.primary(settings.models.group(photos = 0))
        return withContext(AiBackupPlan.OneTry) {
            AiSession.run {
                dispatch(
                    model.provider, model.model, settings.models.server(model.provider), keyStore.apiKey(model.provider),
                    AiPrompts.text("food.logged_emoji", "name" to name), emptyList(), settings.maxTokens,
                    settings.requestTimeoutSeconds, jsonResponse = false, settings.openRouterReasoningEffort
                )
            }
        }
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
        val requestClient = CustomHeaders.client(
            clientForProvider(okHttp, provider, requestTimeoutSeconds), provider, baseUrl, keyStore
        )
        return when (provider.apiFormat) {
            AIProvider.ApiFormat.GEMINI ->
                GeminiClient.analyze(
                    requestClient, baseUrl, model, apiKey!!, prompt, imageBytesList,
                    generationConfig = GeminiClient.GenerationConfig.forFoodAnalysis(model, maxTokens, jsonResponse),
                    retryDelays = RetryPolicy.interactiveDelays
                )
            AIProvider.ApiFormat.ANTHROPIC ->
                AnthropicClient.analyze(requestClient, baseUrl, model, apiKey!!, prompt, imageBytesList, maxTokens)
            AIProvider.ApiFormat.OPENAI_COMPATIBLE -> signIn.requestWithKey(provider, apiKey) { key ->
                OpenAICompatibleClient.analyze(
                    requestClient, baseUrl, model, key, prompt, imageBytesList, provider, maxTokens,
                    openRouterReasoningEffort, structuredOutput = jsonResponse
                )
            }
            AIProvider.ApiFormat.LOCAL -> error("Local inference must be dispatched before network setup.")
        }
    }

    companion object {
        /**
         * The small models on the phone sometimes break off or malform their JSON, so an answer
         * that can't be read is asked for once more, shorter. Mirrors iOS `localGemmaResponse`.
         */
        internal suspend fun <Answer> askLocalModel(prompt: String, ask: suspend (String) -> Answer): Answer = try {
            ask(prompt)
        } catch (_: AiError.InvalidResponse) {
            ask(
                "$prompt\n\nReturn one compact JSON object only, without Markdown or explanation. " +
                    "Do not invent values. Omit unavailable optional fields."
            )
        }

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
