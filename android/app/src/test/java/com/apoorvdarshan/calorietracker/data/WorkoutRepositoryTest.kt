package com.apoorvdarshan.calorietracker.data

import com.apoorvdarshan.calorietracker.models.CompletedExercise
import com.apoorvdarshan.calorietracker.models.CompletedSet
import com.apoorvdarshan.calorietracker.models.ExerciseTimerAction
import com.apoorvdarshan.calorietracker.models.WorkoutBurnEstimator
import com.apoorvdarshan.calorietracker.models.WorkoutIntensity
import com.apoorvdarshan.calorietracker.models.PlannedSet
import com.apoorvdarshan.calorietracker.models.WorkoutDayPlan
import com.apoorvdarshan.calorietracker.models.WorkoutPersistedState
import com.apoorvdarshan.calorietracker.models.WorkoutPreferences
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import com.apoorvdarshan.calorietracker.models.WorkoutTabMode
import com.apoorvdarshan.calorietracker.models.WorkoutWeightUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class WorkoutRepositoryTest {
    @Test
    fun voiceUndoRestoresTheOriginalBurnAndQueuesItsHealthWrite() = runBlocking {
        val previous = burnSession().copy(caloriesBurned = 713)
        val store = FakeWorkoutStateStore(WorkoutPersistedState(completedSessions = listOf(previous)))
        val repository = WorkoutRepository(store)
        val day = LocalDate.parse(previous.diaryDateKey)
        val beforePlan = repository.planNow(day)
        val draft = com.apoorvdarshan.calorietracker.models.WorkoutTextDraft(day.toString(), listOf(
            com.apoorvdarshan.calorietracker.models.WorkoutTextExercise(exerciseId = null, name = "Soccer", minutes = "20")
        ))
        repository.addTextWorkout(draft, emptyList())
        val added = repository.planNow(day).exercises.single()
        repository.upsertCalculatedWorkout(day, 100, WorkoutWeightUnit.KG)
        repository.removeExercise(added.id, day)

        assertTrue(repository.restoreBurnAfterUndo(previous, beforePlan))
        val state = repository.snapshot()
        val restored = state.completedSessions.single()
        assertEquals(previous.copy(healthSyncVersion = 2), restored)
        assertEquals(713, restored.caloriesBurned)
        assertFalse(previous.id.toString() in state.healthDeletionTombstones)
        assertTrue(previous.id.toString() in state.pendingHealthUpsertIds)
        assertEquals(beforePlan, repository.planNow(day))
    }

    @Test
    fun voiceUndoDoesNotRestoreOldCaloriesOverALaterPlanEdit() = runBlocking {
        val previous = burnSession()
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val day = LocalDate.parse(previous.diaryDateKey)
        val before = repository.planNow(day)
        repository.toggleExercise(exerciseItem(), day)
        val changed = repository.snapshot()
        assertFalse(repository.restoreBurnAfterUndo(previous, before))
        assertEquals(changed, repository.snapshot())
    }

    @Test
    fun customActivityRemainsAvailableAfterItsSourceEntryIsDeleted() = runBlocking {
        val store = FakeWorkoutStateStore()
        val repository = WorkoutRepository(store)
        val day = LocalDate.of(2026, 9, 9)
        val draft = com.apoorvdarshan.calorietracker.models.WorkoutTextDraft(day.toString(), listOf(
            com.apoorvdarshan.calorietracker.models.WorkoutTextExercise(exerciseId = null, name = "Soccer", minutes = "20")
        ))
        repository.addTextWorkout(draft, emptyList())
        repository.addTextWorkout(draft, emptyList())
        val entry = repository.planNow(day).exercises.single()
        repository.toggleSaved(entry.itemId)
        repository.removeExercise(entry.id, day)
        val state = repository.snapshot()
        assertEquals(1, state.customActivities.size)
        assertEquals("Soccer", state.customActivities.single().asExerciseItem().name)
        assertNull(state.customActivities.single().timer)
        assertTrue(entry.itemId in state.savedExerciseIds)
    }

    @Test
    fun reviewedTextWorkoutAppendsAtomicallyAndRetriesDoNotDuplicate() = runBlocking {
        val store = FakeWorkoutStateStore()
        val repository = WorkoutRepository(store)
        val day = LocalDate.of(2026, 9, 9)
        val item = exerciseItem()
        repository.toggleExercise(item, day)
        val original = repository.planNow(day).exercises.single()
        val draft = com.apoorvdarshan.calorietracker.models.WorkoutTextDraft(day.toString(), listOf(
            com.apoorvdarshan.calorietracker.models.WorkoutTextExercise(exerciseId = item.id, name = item.name,
                unit = "kg", sets = listOf(com.apoorvdarshan.calorietracker.models.WorkoutTextSet(weight = "40", reps = "10")))
        ))
        repository.addTextWorkout(draft, listOf(item))
        repository.addTextWorkout(draft, listOf(item))
        assertEquals(2, repository.planNow(day).exercises.size)
        assertEquals(original, repository.planNow(day).exercises.first())
        val invalid = draft.copy(exercises = listOf(draft.exercises.single().copy(minutes = "-1")))
        assertTrue(runCatching { repository.addTextWorkout(invalid, listOf(item)) }.isFailure)
        assertEquals(2, repository.planNow(day).exercises.size)
    }

    @Test
    fun planEditingSanitizesInputsAddsBlankSetsAndCopiesWithoutDuplicates() = runBlocking {
        val store = FakeWorkoutStateStore()
        val repository = WorkoutRepository(store)
        val source = LocalDate.of(2026, 7, 18)
        val target = LocalDate.of(2026, 7, 19)
        val item = exerciseItem()

        repository.toggleExercise(item, source)
        val sourceExercise = repository.planNow(source).exercises.single()
        val firstSet = sourceExercise.sets.single()
        repository.updateSet(
            exerciseId = sourceExercise.id,
            setId = firstSet.id,
            date = source,
            weight = "82,5 kg",
            weightUnit = WorkoutWeightUnit.KG,
            reps = "8 reps",
            rpe = "7.5"
        )
        repository.setSetCount(99, sourceExercise.id, source)

        val edited = repository.planNow(source).exercises.single()
        assertEquals(12, edited.sets.size)
        assertEquals("82.5", edited.sets.first().weight)
        assertEquals("8", edited.sets.first().reps)
        assertEquals("7.5", edited.sets.first().rpe)
        assertTrue(edited.sets.drop(1).all {
            it.weight == "82.5" && it.weightUnit == WorkoutWeightUnit.KG && it.reps == "8" &&
                it.rpe.isEmpty() && it.rpeScale == null
        })

        repository.toggleExercise(item, target)
        repository.copyPlan(source, target)
        repository.copyPlan(source, target)
        val copied = repository.planNow(target).exercises

        assertEquals(1, copied.size)
        assertNotEquals(edited.id, copied.single().id)
        assertEquals(1, copied.single().sets.size)
        assertEquals("", copied.single().sets.single().weight)
        assertEquals("", copied.single().sets.single().reps)
        assertEquals("", copied.single().sets.single().rpe)
    }

    @Test
    fun steppingUpAfterALoggedSetRestsThatSetEachTime() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val today = LocalDate.of(2026, 10, 18)
        repository.toggleExercise(exerciseItem(), today)
        val exercise = repository.planNow(today).exercises.single()
        repository.updateSet(exercise.id, exercise.sets.single().id, today, "60", WorkoutWeightUnit.KG, "8")

        // What the workout log does when + is tapped: compare the sets before and after.
        suspend fun restAfterAddingSet(): UUID? {
            val before = repository.planNow(today).exercises.single().sets
            repository.setSetCount(before.size + 1, exercise.id, today)
            val after = repository.planNow(today).exercises.single().sets
            return com.apoorvdarshan.calorietracker.models.WorkoutRestTimer.setFinishedByAddingSets(
                before, after, restSeconds = 90, isToday = true, running = null
            )
        }

        val first = repository.planNow(today).exercises.single().sets.single()
        assertEquals(first.id, restAfterAddingSet())
        // Set 2 arrived with set 1's reps, so adding set 3 finishes set 2 without any typing.
        val second = repository.planNow(today).exercises.single().sets[1]
        assertEquals("8", second.reps)
        assertEquals(second.id, restAfterAddingSet())
        assertEquals(3, repository.planNow(today).exercises.single().sets.size)
    }

    @Test
    fun copyPlanCanCarrySetDetailsWhenRequested() = runBlocking {
        val store = FakeWorkoutStateStore()
        val repository = WorkoutRepository(store)
        val source = LocalDate.of(2026, 7, 18)
        val target = LocalDate.of(2026, 7, 19)
        val item = exerciseItem()
        repository.toggleExercise(item, source)
        val exercise = repository.planNow(source).exercises.single()
        val set = exercise.sets.single()
        repository.updateSet(exercise.id, set.id, source, "40", WorkoutWeightUnit.KG, "10", "8")
        repository.setSetCount(2, exercise.id, source)

        repository.copyPlan(source, target, includeSetDetails = true)

        val copied = repository.planNow(target).exercises.single()
        assertEquals(2, copied.sets.size)
        assertEquals("40", copied.sets.first().weight)
        assertEquals("10", copied.sets.first().reps)
        assertEquals("8", copied.sets.first().rpe)
        assertNotEquals(exercise.id, copied.id)
        assertNotEquals(set.id, copied.sets.first().id)
    }

    @Test
    fun calculatedBurnUpsertsOneStableDailyVersionedSnapshot() = runBlocking {
        val store = FakeWorkoutStateStore()
        val repository = WorkoutRepository(store)
        val date = LocalDate.of(2026, 7, 19)
        val item = exerciseItem()
        repository.toggleExercise(item, date)
        val exercise = repository.planNow(date).exercises.single()
        repository.updateSet(
            exerciseId = exercise.id,
            setId = exercise.sets.single().id,
            date = date,
            weight = "100",
            weightUnit = WorkoutWeightUnit.KG,
            reps = "8",
            rpe = "8"
        )

        val first = repository.upsertCalculatedWorkout(date, 180, WorkoutWeightUnit.KG)!!
        val second = repository.upsertCalculatedWorkout(date, 225, WorkoutWeightUnit.KG)!!
        val current = repository.snapshot()

        assertEquals(first.id, second.id)
        assertEquals(1, first.healthSyncVersion)
        assertEquals(2, second.healthSyncVersion)
        assertEquals(225, second.caloriesBurned)
        assertEquals(1, current.completedSessions.count { it.caloriesBurned != null })
        assertEquals(1, current.dayPlans.getValue(date.toString()).exercises.size)
    }

    @Test
    fun failedHealthDeleteLeavesTombstoneAndBlocksRestore() = runBlocking {
        val session = burnSession()
        val store = FakeWorkoutStateStore(
            WorkoutPersistedState(completedSessions = listOf(session))
        )
        val health = FakeWorkoutHealthSync(deleteSucceeds = false)
        val repository = WorkoutRepository(store, health)

        repository.deleteSession(session.id)
        repository.importWorkoutBurnSessions(listOf(session.copy(healthSyncVersion = 2)))
        val current = repository.snapshot()

        assertTrue(current.completedSessions.isEmpty())
        assertEquals(session.diaryDateKey, current.healthDeletionTombstones[session.id.toString()])
        assertEquals(listOf(session.id to session.diaryDateKey), health.deleted)
    }

    @Test
    fun reconcileCannotResurrectARecordDeletedDuringStaleHealthRead() = runBlocking {
        val session = burnSession()
        val store = FakeWorkoutStateStore(
            WorkoutPersistedState(completedSessions = listOf(session))
        )
        val readStarted = CompletableDeferred<Unit>()
        val releaseRead = CompletableDeferred<Unit>()
        val health = FakeWorkoutHealthSync(
            owned = listOf(session),
            readStarted = readStarted,
            releaseRead = releaseRead
        )
        val repository = WorkoutRepository(store, health)

        val reconcile = async(Dispatchers.Default) { repository.synchronizeWithHealth() }
        readStarted.await()
        val deletion = async(Dispatchers.Default) { repository.deleteSession(session.id) }
        while (repository.snapshot().healthDeletionTombstones.isEmpty()) {
            kotlinx.coroutines.yield()
        }
        releaseRead.complete(Unit)
        reconcile.await()
        deletion.await()

        val current = repository.snapshot()
        assertTrue(current.completedSessions.isEmpty())
        assertFalse(session.id.toString() in current.pendingHealthUpsertIds)
        assertEquals(listOf(session.id to session.diaryDateKey), health.deleted)
    }

    @Test
    fun newUsersDefaultToDiaryAndLaterLaunchesRestoreTheLastWorkoutView() = runBlocking {
        val store = FakeWorkoutStateStore()
        val firstLaunch = WorkoutRepository(store)

        assertEquals(WorkoutTabMode.LOG, firstLaunch.snapshot().mode)

        firstLaunch.setMode(WorkoutTabMode.LIBRARY)
        val secondLaunch = WorkoutRepository(store)
        assertEquals(WorkoutTabMode.LIBRARY, secondLaunch.snapshot().mode)

        secondLaunch.setMode(WorkoutTabMode.LOG)
        val thirdLaunch = WorkoutRepository(store)
        assertEquals(WorkoutTabMode.LOG, thirdLaunch.snapshot().mode)
    }

    @Test
    fun modeAndSavedIdsPersistInTheSameState() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        repository.setMode(WorkoutTabMode.LIBRARY)
        repository.toggleSaved("bench")

        val current = repository.snapshot()
        assertEquals(WorkoutTabMode.LIBRARY, current.mode)
        assertEquals(setOf("bench"), current.savedExerciseIds)
        assertNull(current.completedSessions.firstOrNull())
    }

    @Test
    fun exerciseTimersRemainIndependentAcrossExerciseDayAndRepositoryRestart() = runBlocking {
        val store = FakeWorkoutStateStore()
        var repository = WorkoutRepository(store)
        val date = LocalDate.of(2026, 9, 8)
        val previous = date.minusDays(1)
        val item = exerciseItem()
        repository.toggleExercise(item, date)
        repository.toggleExercise(item.copy(id = "run", name = "Running", category = "cardio"), date)
        repository.toggleExercise(item, previous)
        val exercises = repository.planNow(date).exercises
        val startedAt = Instant.parse("2026-09-08T10:00:00Z")
        repository.updateTimer(exercises[0].id, date, ExerciseTimerAction.START, startedAt)
        repository.updateTimer(exercises[1].id, date, ExerciseTimerAction.START, startedAt.plusSeconds(30))
        repository = WorkoutRepository(store)
        repository.updateTimer(exercises[0].id, date, ExerciseTimerAction.PAUSE, startedAt.plusSeconds(60))
        assertEquals(60.0, repository.planNow(date).exercises[0].timer!!.elapsedSeconds(startedAt.plusSeconds(300)), 0.001)
        assertEquals(270.0, repository.planNow(date).exercises[1].timer!!.elapsedSeconds(startedAt.plusSeconds(300)), 0.001)
        assertNull(repository.planNow(previous).exercises.single().timer)
        repository.updateTimer(exercises[0].id, date, ExerciseTimerAction.RESUME, startedAt.plusSeconds(300))
        repository.updateTimer(exercises[0].id, date, ExerciseTimerAction.STOP, startedAt.plusSeconds(360))
        repository.copyPlan(date, date.plusDays(1))
        assertTrue(repository.planNow(date.plusDays(1)).exercises.all { it.timer == null })
        assertEquals(120.0, repository.planNow(date).exercises[0].timer!!.savedSeconds, 0.001)
        repository.updateTimer(exercises[0].id, date, ExerciseTimerAction.DISCARD)
        assertNull(repository.planNow(date).exercises[0].timer)
        assertTrue(repository.planNow(date).exercises[1].timer!!.isRunning)
        assertEquals(2, repository.planNow(date).exercises.size)
    }

    @Test
    fun logQuickCardioAppendsSavedTimedEntry() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val date = LocalDate.of(2026, 9, 8)
        repository.logQuickCardio(
            exerciseItem().copy(id = "Running_Outdoor", name = "Running", category = "cardio"),
            minutes = 45,
            date = date
        )
        val exercise = repository.planNow(date).exercises.single()
        assertEquals("Running_Outdoor", exercise.itemId)
        assertEquals(2_700.0, exercise.timer!!.savedSeconds, 0.001)
        assertEquals(WorkoutIntensity.MODERATE, exercise.timer!!.intensity)
        assertTrue(exercise.sets.isEmpty())

        // The quick Walking/Running sheet passes the chosen effort, and it drives the burn.
        repository.logQuickCardio(
            exerciseItem().copy(id = "Walking_Outdoor", name = "Walking", category = "cardio"),
            minutes = 94,
            date = date.plusDays(1),
            intensity = WorkoutIntensity.LIGHT
        )
        val walk = repository.planNow(date.plusDays(1)).exercises.single()
        assertEquals(WorkoutIntensity.LIGHT, walk.timer!!.intensity)
        assertEquals(269, repository.calculateBurn(date.plusDays(1), 90.7, WorkoutWeightUnit.LBS)!!.caloriesBurned)
    }

    @Test
    fun choosingEffortBeforeStartingKeepsTheTimerIdleUntilStarted() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val date = LocalDate.of(2026, 9, 8)
        val start = Instant.parse("2026-09-08T10:00:00Z")
        repository.toggleExercise(exerciseItem().copy(id = "Walking_Treadmill", category = "cardio"), date)
        val exercise = repository.planNow(date).exercises.single()

        repository.setTimerIntensity(exercise.id, date, WorkoutIntensity.VIGOROUS)
        val idle = repository.planNow(date).exercises.single().timer!!
        assertFalse(idle.hasStarted)
        assertFalse(repository.planNow(date).exercises.single().hasCalculableWork)

        repository.updateTimer(exercise.id, date, ExerciseTimerAction.START, start)
        repository.updateTimer(exercise.id, date, ExerciseTimerAction.STOP, start.plusSeconds(600))
        val saved = repository.planNow(date).exercises.single().timer!!
        assertTrue(saved.hasStarted)
        assertEquals(WorkoutIntensity.VIGOROUS, saved.intensity)
        // (4.8 - 1) MET × 3.5 × 70 kg / 200 × 10 min.
        assertEquals(47, repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!.caloriesBurned)
    }

    @Test
    fun choosingCardioEffortReplacesHiddenSetRpeButKeepsStrengthRpe() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val date = LocalDate.of(2026, 9, 8)
        val rpeScale = WorkoutPreferences().rpeScale
        repository.toggleExercise(exerciseItem().copy(id = "Running_Treadmill", category = "cardio"), date)
        repository.toggleExercise(exerciseItem(), date)
        val (cardio, strength) = repository.planNow(date).exercises
        // Cardio cards show no set fields, so this RPE (e.g. from a text log) is invisible there.
        repository.updateSet(cardio.id, cardio.sets.single().id, date, rpe = "10")
        repository.updateSet(strength.id, strength.sets.single().id, date, reps = "8", rpe = "10")
        suspend fun current(id: UUID) = repository.planNow(date).exercises.single { it.id == id }
        assertEquals(WorkoutIntensity.VIGOROUS, WorkoutBurnEstimator.timerIntensity(current(cardio.id), rpeScale))

        // The chosen effort is what the card then shows and what the burn uses.
        repository.setTimerIntensity(cardio.id, date, WorkoutIntensity.LIGHT)
        assertEquals("", current(cardio.id).sets.single().rpe)
        assertNull(current(cardio.id).sets.single().rpeScale)
        assertEquals(WorkoutIntensity.LIGHT, WorkoutBurnEstimator.timerIntensity(current(cardio.id), rpeScale))

        repository.setTimerIntensity(strength.id, date, WorkoutIntensity.LIGHT)
        assertEquals("10", current(strength.id).sets.single().rpe)
        assertEquals(WorkoutIntensity.VIGOROUS, WorkoutBurnEstimator.timerIntensity(current(strength.id), rpeScale))
    }

    @Test
    fun moveExerciseReordersOneDayClampsAtEndsAndPersistsWithoutClearingTheBurn() = runBlocking {
        val store = FakeWorkoutStateStore()
        val repository = WorkoutRepository(store)
        val date = LocalDate.of(2026, 9, 8)
        val otherDay = date.plusDays(1)
        repository.toggleExercise(exerciseItem(), date)
        repository.toggleExercise(exerciseItem().copy(id = "row", name = "Barbell Row"), date)
        repository.logQuickCardio(
            exerciseItem().copy(id = "Walking_Outdoor", name = "Walking", category = "cardio"),
            minutes = 30,
            date = date
        )
        repository.toggleExercise(exerciseItem(), otherDay)
        val burn = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!
        val (bench, row, walk) = repository.planNow(date).exercises.map { it.id }

        repository.moveExercise(walk, date, -1)
        assertEquals(listOf(bench, walk, row), repository.planNow(date).exercises.map { it.id })
        repository.moveExercise(walk, date, -5)
        assertEquals(listOf(walk, bench, row), repository.planNow(date).exercises.map { it.id })

        // Moving past either end, by zero, or an unknown id changes nothing and writes nothing.
        val writes = store.writes
        repository.moveExercise(walk, date, -1)
        repository.moveExercise(row, date, 1)
        repository.moveExercise(bench, date, 0)
        repository.moveExercise(UUID.randomUUID(), date, 1)
        assertEquals(writes, store.writes)

        // Order is persisted and a reorder keeps the day's calculated burn.
        assertEquals(listOf(walk, bench, row), WorkoutRepository(store).planNow(date).exercises.map { it.id })
        assertEquals(burn, repository.snapshot().completedSessions.single())
        assertEquals(1, repository.planNow(otherDay).exercises.size)

        // New exercises still append after the user's order.
        repository.toggleExercise(exerciseItem().copy(id = "squat", name = "Squat"), date)
        val exercises = repository.planNow(date).exercises
        assertEquals(listOf(walk, bench, row), exercises.take(3).map { it.id })
        assertEquals("squat", exercises.last().itemId)
    }

    @Test
    fun savedTimerBurnUpsertsOneDailySnapshotWithDurationAndSurvivesHealthRestore() = runBlocking {
        val store = FakeWorkoutStateStore()
        val repository = WorkoutRepository(store)
        val date = LocalDate.of(2026, 9, 8)
        val startedAt = Instant.parse("2026-09-08T10:00:00Z")
        repository.toggleExercise(exerciseItem().copy(id = "Running_Treadmill", category = "cardio"), date)
        val exercise = repository.planNow(date).exercises.single()
        repository.updateTimer(exercise.id, date, ExerciseTimerAction.START, startedAt)
        assertNull(repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG))
        repository.updateTimer(exercise.id, date, ExerciseTimerAction.STOP, startedAt.plusSeconds(1_800))
        val first = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG, startedAt.plusSeconds(1_800))!!
        val repeated = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG, startedAt.plusSeconds(1_801))!!
        assertEquals(first.id, repeated.id)
        repository.setTimerIntensity(exercise.id, date, WorkoutIntensity.VIGOROUS)
        assertTrue(repository.snapshot().completedSessions.isEmpty())
        val second = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG, startedAt.plusSeconds(1_801))!!
        assertNotEquals(first.id, second.id)
        assertEquals(1, repository.snapshot().completedSessions.size)
        assertEquals(0, second.durationSeconds)
        assertEquals(1_800.0, second.exercises.single().durationSeconds!!, 0.001)
        assertEquals(WorkoutIntensity.VIGOROUS, second.exercises.single().intensity)
        assertTrue(second.caloriesBurned!! > first.caloriesBurned!!)
        repository.importWorkoutBurnSessions(listOf(second.copy(exercises = emptyList(), durationSeconds = 0, healthSyncVersion = 3)))
        val restored = repository.snapshot().completedSessions.single()
        assertEquals(0, restored.durationSeconds)
        assertEquals(1_800.0, restored.exercises.single().durationSeconds!!, 0.001)
    }

    @Test
    fun discardingSavedTimerInvalidatesOnlyThatDaysBurnAndQueuesHealthDeletion() = runBlocking {
        val date = LocalDate.of(2026, 9, 8)
        val previousBurn = burnSession()
        val legacySession = burnSession().copy(diaryDateKey = date.toString(), caloriesBurned = null)
        val store = FakeWorkoutStateStore(WorkoutPersistedState(completedSessions = listOf(previousBurn, legacySession)))
        val health = FakeWorkoutHealthSync(deleteSucceeds = false)
        val repository = WorkoutRepository(store, health)
        repository.toggleExercise(exerciseItem().copy(id = "Running_Treadmill", category = "cardio"), date)
        val exercise = repository.planNow(date).exercises.single()
        val start = Instant.parse("2026-09-08T10:00:00Z")
        repository.updateTimer(exercise.id, date, ExerciseTimerAction.START, start)
        repository.updateTimer(exercise.id, date, ExerciseTimerAction.STOP, start.plusSeconds(600))
        val calculated = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!
        repository.updateTimer(exercise.id, date, ExerciseTimerAction.DISCARD)
        val state = repository.snapshot()
        assertEquals(setOf(previousBurn.id, legacySession.id), state.completedSessions.map { it.id }.toSet())
        assertEquals(date.toString(), state.healthDeletionTombstones[calculated.id.toString()])
        assertTrue(calculated.id.toString() in state.pendingHealthDeleteIds)
        assertTrue(calculated.id.toString() !in state.pendingHealthUpsertIds)
        assertEquals(listOf(calculated.id to date.toString()), health.deleted)
        assertNull(repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG))
    }

    @Test
    fun unsavedTimerTransitionsPreserveStrengthBurnAndSavedTimerRemovalInvalidatesIt() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val date = LocalDate.of(2026, 9, 8)
        repository.toggleExercise(exerciseItem(), date)
        val strength = repository.planNow(date).exercises.single()
        repository.updateSet(strength.id, strength.sets.single().id, date, reps = "10")
        val strengthBurn = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!
        repository.toggleExercise(exerciseItem().copy(id = "Running_Treadmill", category = "cardio"), date)
        val cardio = repository.planNow(date).exercises.last()
        val start = Instant.parse("2026-09-08T10:00:00Z")
        repository.updateTimer(cardio.id, date, ExerciseTimerAction.START, start)
        repository.updateTimer(cardio.id, date, ExerciseTimerAction.PAUSE, start.plusSeconds(30))
        repository.setTimerIntensity(cardio.id, date, WorkoutIntensity.VIGOROUS)
        repository.updateTimer(cardio.id, date, ExerciseTimerAction.RESUME, start.plusSeconds(60))
        assertEquals(strengthBurn.id, repository.snapshot().completedSessions.single().id)
        repository.updateTimer(cardio.id, date, ExerciseTimerAction.STOP, start.plusSeconds(90))
        assertTrue(repository.snapshot().completedSessions.isEmpty())
        val mixedBurn = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!
        repository.removeExercise(cardio.id, date)
        assertTrue(repository.snapshot().completedSessions.isEmpty())
        assertTrue(mixedBurn.id.toString() in repository.snapshot().pendingHealthDeleteIds)
        assertEquals(strengthBurn.caloriesBurned, repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!.caloriesBurned)
    }

    @Test
    fun editingTimedRpeInvalidatesBurnAndLogsDerivedEffort() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val date = LocalDate.of(2026, 9, 8)
        val start = Instant.parse("2026-09-08T10:00:00Z")
        repository.toggleExercise(exerciseItem(), date)
        val exercise = repository.planNow(date).exercises.single()
        repository.updateTimer(exercise.id, date, ExerciseTimerAction.START, start)
        repository.updateTimer(exercise.id, date, ExerciseTimerAction.STOP, start.plusSeconds(600))
        repository.updateSet(exercise.id, exercise.sets[0].id, date, rpe = "3")
        val light = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!
        repository.updateSet(exercise.id, exercise.sets[0].id, date, rpe = "9")
        assertTrue(repository.snapshot().completedSessions.isEmpty())
        val hard = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!
        assertTrue(hard.caloriesBurned!! > light.caloriesBurned!!)
        assertEquals(WorkoutIntensity.VIGOROUS, hard.exercises.single().intensity)
        assertEquals(600.0, hard.exercises.single().durationSeconds!!, 0.001)
    }

    @Test
    fun distanceAndTypedTimeSaveKeepTheBurnAndReachTheCompletedWorkout() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val date = LocalDate.of(2026, 9, 8)
        val run = exerciseItem().copy(id = "Running_Outdoor", name = "Running", category = "cardio")
        repository.logQuickCardio(run, minutes = 45, date = date, intensity = WorkoutIntensity.VIGOROUS)
        repository.logQuickCardio(run, minutes = 20, date = date)
        val second = repository.planNow(date).exercises.last()

        repository.setTimerSeconds(second.id, date, 1_530.0)
        val timer = repository.planNow(date).exercises.last().timer!!
        assertTrue(timer.isSaved)
        assertEquals(1_530.0, timer.savedSeconds, 0.0)

        val burn = repository.calculateBurn(date, 70.0, WorkoutWeightUnit.KG)!!
        repository.setDistance(second.id, date, 5_250.0)
        val session = repository.snapshot().completedSessions.single()
        assertEquals(burn.id, session.id)
        assertEquals(burn.caloriesBurned, session.caloriesBurned)
        assertEquals(listOf(null, 5_250.0), session.exercises.map { it.distance })
        assertEquals(listOf(null, 5_250.0), repository.planNow(date).exercises.map { it.distance })

        for (bad in listOf(0.0, -5.0, Double.NaN, Double.POSITIVE_INFINITY, 1_000_001.0, null)) {
            repository.setDistance(second.id, date, 5_250.0)
            repository.setDistance(second.id, date, bad)
            assertNull("$bad", repository.planNow(date).exercises.last().distanceMeters)
        }

        // Clearing the time keeps the effort for the next one.
        val first = repository.planNow(date).exercises.first()
        repository.setTimerSeconds(first.id, date, null)
        val cleared = repository.planNow(date).exercises.first().timer!!
        assertFalse(cleared.isSaved)
        assertEquals(WorkoutIntensity.VIGOROUS, cleared.intensity)
    }

    @Test
    fun copyingADayCarriesTheDistanceOnlyWithItsDetails() = runBlocking {
        val repository = WorkoutRepository(FakeWorkoutStateStore())
        val date = LocalDate.of(2026, 9, 8)
        repository.logQuickCardio(exerciseItem().copy(id = "Bicycling", category = "cardio"), minutes = 60, date = date)
        repository.setDistance(repository.planNow(date).exercises.single().id, date, 24_000.0)

        repository.copyPlan(date, date.plusDays(1), includeSetDetails = true)
        repository.copyPlan(date, date.plusDays(2), includeSetDetails = false)

        assertEquals(24_000.0, repository.planNow(date.plusDays(1)).exercises.single().distance!!, 0.0)
        assertNull(repository.planNow(date.plusDays(2)).exercises.single().distance)
    }

    private fun exerciseItem() = ExerciseItem(
        id = "bench",
        name = "Bench Press",
        level = "Intermediate",
        imagePaths = emptyList(),
        force = "Push",
        mechanic = "Compound",
        category = "Strength",
        equipment = "Barbell",
        primaryMuscles = listOf("Chest"),
        secondaryMuscles = listOf("Triceps"),
        instructions = listOf("Control the repetition.")
    )

    private fun burnSession(): WorkoutSession {
        val instant = Instant.parse("2026-07-19T12:00:00Z")
        return WorkoutSession(
            diaryDateKey = "2026-07-19",
            startedAt = instant,
            completedAt = instant,
            exercises = listOf(
                CompletedExercise(
                    itemId = "bench",
                    name = "Bench Press",
                    targetMuscles = listOf("Chest"),
                    equipment = "Barbell",
                    sets = listOf(
                        CompletedSet(
                            setNumber = 1,
                            weight = "100",
                            weightUnit = WorkoutWeightUnit.KG,
                            reps = "5",
                            rpe = "8"
                        )
                    )
                )
            ),
            caloriesBurned = 200,
            healthSyncVersion = 1
        )
    }
}

private class FakeWorkoutStateStore(initial: WorkoutPersistedState = WorkoutPersistedState()) : WorkoutStateStore {
    private val mutable = MutableStateFlow(initial)
    override val workoutState: Flow<WorkoutPersistedState> = mutable
    var writes = 0
        private set

    override suspend fun setWorkoutState(state: WorkoutPersistedState) {
        writes += 1
        mutable.value = state
    }

    override suspend fun clearWorkoutState() {
        mutable.value = WorkoutPersistedState()
    }
}

private class FakeWorkoutHealthSync(
    private val deleteSucceeds: Boolean = true,
    private val owned: List<WorkoutSession>? = emptyList(),
    private val readStarted: CompletableDeferred<Unit>? = null,
    private val releaseRead: CompletableDeferred<Unit>? = null
) : WorkoutHealthSync {
    val deleted = mutableListOf<Pair<UUID, String>>()

    override suspend fun upsertBurn(session: WorkoutSession): Boolean = true

    override suspend fun deleteBurn(sessionId: UUID, diaryDateKey: String): Boolean {
        deleted += sessionId to diaryDateKey
        return deleteSucceeds
    }

    override suspend fun readOwnedBurns(): List<WorkoutSession>? {
        readStarted?.complete(Unit)
        releaseRead?.await()
        return owned
    }
}
