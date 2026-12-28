package com.apoorvdarshan.calorietracker.services.computerlink

import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import com.apoorvdarshan.calorietracker.data.ExerciseRepository
import com.apoorvdarshan.calorietracker.models.BodyFatEntry
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.PlannedExercise
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WorkoutTextDraft
import com.apoorvdarshan.calorietracker.services.voice.BarcodeOutcome
import com.apoorvdarshan.calorietracker.services.voice.CameraOutcome
import com.apoorvdarshan.calorietracker.services.voice.PhotoOutcome
import com.apoorvdarshan.calorietracker.services.voice.PickOutcome
import com.apoorvdarshan.calorietracker.services.voice.VoiceAppPorts
import com.apoorvdarshan.calorietracker.services.voice.VoiceCameraMode
import com.apoorvdarshan.calorietracker.services.voice.VoiceUiBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

/** What only a computer needs from the app; everything else goes through [VoiceAppPorts]. */
internal interface ComputerLinkPorts {
    suspend fun weights(): List<WeightEntry>
    suspend fun bodyFats(): List<BodyFatEntry>
    suspend fun measurements(): List<BodyMeasurement>
    suspend fun fasts(): List<FastingSession>
    suspend fun exercises(): List<Pair<LocalDate, PlannedExercise>>

    /** Today's snapshot, carrying the other sites forward, as in Settings. */
    suspend fun setMeasurement(site: BodyMeasurement.Site, centimeters: Double)
    suspend fun addMeasurement(entry: BodyMeasurement)
    suspend fun deleteMeasurement(id: UUID)
    suspend fun deleteExercise(id: UUID, date: LocalDate)

    suspend fun exerciseLibrary(): List<ExerciseItem>
    suspend fun saveWorkout(draft: WorkoutTextDraft, library: List<ExerciseItem>)

    suspend fun isFavorite(entry: FoodEntry): Boolean
    suspend fun toggleFavorite(entry: FoodEntry)

    suspend fun updateProfile(change: (UserProfile) -> UserProfile)
    suspend fun energyUnit(): EnergyUnit
    suspend fun setEnergyUnit(unit: EnergyUnit)
    suspend fun setWaterTracking(on: Boolean)
    suspend fun setFastingTracking(on: Boolean)
}

internal class AndroidComputerLinkPorts(private val container: AppContainer) : ComputerLinkPorts {
    override suspend fun weights() = container.weightRepository.entries.first()
    override suspend fun bodyFats() = container.bodyFatRepository.entries.first()
    override suspend fun measurements() = container.bodyMeasurementRepository.entries.first()
    override suspend fun fasts() = container.fastingRepository.sessions.first()
    override suspend fun exercises() = container.workoutRepository.snapshot().dayPlans.flatMap { (key, plan) ->
        val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@flatMap emptyList()
        plan.exercises.map { date to it }
    }

    override suspend fun setMeasurement(site: BodyMeasurement.Site, centimeters: Double) =
        container.bodyMeasurementRepository.setValue(site, centimeters)
    override suspend fun addMeasurement(entry: BodyMeasurement) = container.bodyMeasurementRepository.addEntry(entry)
    override suspend fun deleteMeasurement(id: UUID) = container.bodyMeasurementRepository.deleteEntry(id)
    override suspend fun deleteExercise(id: UUID, date: LocalDate) =
        container.workoutRepository.removeExercise(id, date, container.imageStore)

    /** The library with the person's own activities, as `search_exercise_library` lists it. */
    override suspend fun exerciseLibrary(): List<ExerciseItem> {
        val workouts = container.workoutRepository.snapshot()
        return withContext(Dispatchers.IO) {
            ExerciseRepository.get(container.appContext)
                .includingActivities(workouts.customActivities + workouts.userExercises).exercises
        }
    }

    override suspend fun saveWorkout(draft: WorkoutTextDraft, library: List<ExerciseItem>) =
        container.workoutRepository.addTextWorkout(draft, library)

    override suspend fun isFavorite(entry: FoodEntry) = container.foodRepository.isFavorite(entry)
    override suspend fun toggleFavorite(entry: FoodEntry) = container.foodRepository.toggleFavorite(entry)

    override suspend fun updateProfile(change: (UserProfile) -> UserProfile) = container.prefs.updateUserProfile(change)
    override suspend fun energyUnit() = container.prefs.energyUnit.first()
    override suspend fun setEnergyUnit(unit: EnergyUnit) = container.prefs.setEnergyUnit(unit)
    override suspend fun setWaterTracking(on: Boolean) = container.setWaterTracking(on)
    override suspend fun setFastingTracking(on: Boolean) = container.setFastingTracking(on)
}

/** The voice assistant's view of the app, where a day left out means today. */
internal class ComputerLinkAppPorts(private val app: VoiceAppPorts) : VoiceAppPorts by app {
    override fun diaryDate(): LocalDate = app.foodToday()
    override fun workoutDiaryDate(): LocalDate? = app.today()
}

/** A computer has no camera or photo picker, and no overlay to move aside. */
internal object NoVoiceUi : VoiceUiBridge {
    override fun collapseForNavigation() = Unit
    override fun cameraMode(): VoiceCameraMode? = null
    override suspend fun openCamera(mode: VoiceCameraMode): CameraOutcome = CameraOutcome.Unavailable
    override fun closeCamera() = Unit
    override suspend fun takePhoto(): PhotoOutcome = PhotoOutcome.NotOpen
    override suspend fun scanBarcode(): BarcodeOutcome = BarcodeOutcome.Unavailable
    override suspend fun pickPhotos(maxCount: Int): PickOutcome = PickOutcome.Cancelled
}
