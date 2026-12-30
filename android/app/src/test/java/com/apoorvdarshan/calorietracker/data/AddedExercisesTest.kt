package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.ExerciseTimer
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.PlannedExercise
import com.apoorvdarshan.calorietracker.models.WorkoutBurnEstimator
import com.apoorvdarshan.calorietracker.models.WorkoutIntensity
import com.apoorvdarshan.calorietracker.models.WorkoutRpeScale
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import com.apoorvdarshan.calorietracker.services.voice.AndroidVoiceAppPorts
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Bird Dog and Diaphragmatic Breathing (#865), Hiking and Swimming. */
class AddedExercisesTest {
    private val root = generateSequence(File(checkNotNull(System.getProperty("user.dir"))).absoluteFile) { it.parentFile }
        .first { File(it, "shared/workout-vectors").isDirectory }
    private val library: List<ExerciseItem> = Gson().fromJson<List<ExerciseRecord>>(
        File(root, "ios/calorietracker/Resources/FreeExerciseDB/dist/exercises.json").readText(),
        object : TypeToken<List<ExerciseRecord>>() {}.type
    ).mapNotNull { ExerciseItem.from(it) }
    private val ids = listOf("Bird_Dog", "Diaphragmatic_Breathing", "Hiking", "Swimming")

    private fun item(id: String) = library.single { it.id == id }

    @Test
    fun theLibraryHasThemOnceWithInstructions() {
        assertEquals(881, library.size)
        assertEquals(library.size, library.distinctBy { it.id }.size)
        assertEquals(listOf("Strength", "Stretching", "Cardio", "Cardio"), ids.map { item(it).category })
        ids.forEach {
            assertTrue(item(it).instructions.size >= 3)
            assertTrue(item(it).primaryMuscles.isNotEmpty())
        }
        assertEquals("Body Only", item("Bird_Dog").equipment)
        assertEquals("Body Only", item("Diaphragmatic_Breathing").equipment)
    }

    @Test
    fun everyExerciseHasAChineseName() {
        val labels = File(root, "ios/calorietracker/Resources/ExerciseLabels/raw-zh-rCN/exercise_labels.json").readText()
        val names = JsonParser.parseString(labels).asJsonObject.getAsJsonObject("names")
        assertEquals(library.map { it.id }.toSet(), names.keySet())
        assertEquals("游泳", names["Swimming"].asString)
    }

    @Test
    fun theyUseTheirOwnPictures() {
        val manifest = ExerciseVisualResolver.parseManifest(
            File(root, "shared/workout-vectors/exercise-visual-manifest.json").readText(), packagedAssetNames = null
        )
        assertEquals(879, manifest.size)
        ids.forEach { id ->
            mapOf(Gender.MALE to "male", Gender.FEMALE to "female").forEach { (gender, word) ->
                val visual = ExerciseVisualResolver.resolve(item(id), gender, manifest)
                assertEquals(ExerciseVisualFormat.PNG, visual.format)
                assertEquals(4, visual.framePaths.size)
                visual.framePaths.forEachIndexed { index, path -> assertTrue(path, path.contains("${id}_${word}_v2_$index")) }
                assertTrue(visual.frameDigests.size == 4 && visual.frameDigests.all { it != null })
            }
        }
    }

    @Test
    fun everydayWordsFindThem() {
        listOf(
            "birddog" to "Bird_Dog", "belly breathing" to "Diaphragmatic_Breathing",
            "hike" to "Hiking", "swim" to "Swimming", "front crawl" to "Swimming"
        ).forEach { (query, id) -> assertTrue(query, ExerciseSearch.matches(item(id), query)) }
        listOf("hike" to "Hiking", "Hiking" to "Hiking", "swim" to "Swimming", "swimming" to "Swimming").forEach { (activity, id) ->
            assertEquals(id, AndroidVoiceAppPorts.cardioMatch(activity, library)?.id)
        }
    }

    @Test
    fun caloriesUseTheirOwnCompendiumValues() {
        fun calories(id: String, minutes: Int, intensity: WorkoutIntensity): Int {
            val seconds = minutes * 60.0
            val exercise = PlannedExercise.from(item(id)).copy(
                timer = ExerciseTimer(accumulatedSeconds = seconds, savedDurationSeconds = seconds, intensity = intensity)
            )
            return WorkoutBurnEstimator.estimate(listOf(exercise), 70.0, WorkoutWeightUnit.KG, WorkoutRpeScale.STRENGTH)!!.calories
        }
        assertEquals(listOf(206, 316, 500), WorkoutIntensity.entries.map { calories("Hiking", 60, it) })
        assertEquals(listOf(279, 353, 647), WorkoutIntensity.entries.map { calories("Swimming", 60, it) })
        assertEquals(12, calories("Diaphragmatic_Breathing", 10, WorkoutIntensity.VIGOROUS))
    }
}
