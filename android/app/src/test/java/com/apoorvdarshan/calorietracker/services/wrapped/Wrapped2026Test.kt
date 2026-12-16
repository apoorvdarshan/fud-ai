package com.apoorvdarshan.calorietracker.services.wrapped

import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.ImportedHealthWorkout
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId

class Wrapped2026Test {
    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")
    private val now: Instant = at(2026, 12, 16, 10)

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Instant =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone).toInstant()

    private fun food(
        name: String = "Oats",
        time: Instant,
        calories: Int = 500,
        protein: Double = 20.0,
        meal: MealType = MealType.BREAKFAST
    ) = FoodEntry(name = name, calories = calories, protein = protein, carbs = 0.0, fat = 0.0, timestamp = time, source = FoodSource.MANUAL, mealType = meal)

    /** One entry a day at [hour] on each of the given days of January. */
    private fun januaryDays(vararg days: Int, hour: Int = 8) = days.map { food(time = at(2026, 1, it, hour)) }

    private fun compute(input: WrappedInput, at: Instant = now) = Wrapped2026.compute(input, at, zone)

    // Season and eligibility

    @Test
    fun seasonRunsFromDecemberFirstToJanuaryLast() {
        assertFalse(Wrapped2026.isInSeason(LocalDate.of(2026, 11, 30)))
        assertTrue(Wrapped2026.isInSeason(LocalDate.of(2026, 12, 1)))
        assertTrue(Wrapped2026.isInSeason(LocalDate.of(2026, 12, 31)))
        assertTrue(Wrapped2026.isInSeason(LocalDate.of(2027, 1, 31)))
        assertFalse(Wrapped2026.isInSeason(LocalDate.of(2027, 2, 1)))
    }

    @Test
    fun eligibilityNeedsOnboardingAndSevenDays() {
        assertFalse(Wrapped2026.isEligible(onboarded = true, daysLogged = 6))
        assertTrue(Wrapped2026.isEligible(onboarded = true, daysLogged = 7))
        assertFalse(Wrapped2026.isEligible(onboarded = false, daysLogged = 300))
    }

    @Test
    fun showsAutomaticallyOnlyUntilCompletedAndInSeason() {
        val today = LocalDate.of(2026, 12, 16)
        assertTrue(Wrapped2026.shouldShowAutomatically(today, onboarded = true, completed = false, daysLogged = 7))
        assertFalse(Wrapped2026.shouldShowAutomatically(today, onboarded = true, completed = true, daysLogged = 7))
        assertFalse(Wrapped2026.shouldShowAutomatically(LocalDate.of(2027, 2, 1), true, false, 7))
        assertFalse(Wrapped2026.shouldShowAutomatically(today, onboarded = true, completed = false, daysLogged = 6))
    }

    @Test
    fun yearEndsNowOrAtTheEndOfTheYear() {
        assertEquals(now, Wrapped2026.yearEnd(now, zone))
        val january = at(2027, 1, 10, 9)
        assertEquals(LocalDateTime.of(2026, 12, 31, 23, 59, 59, 999_999_999).atZone(zone).toInstant(), Wrapped2026.yearEnd(january, zone))
    }

    @Test
    fun onlyEntriesOf2026CountInLocalTime() {
        val foods = listOf(
            food(time = at(2025, 12, 31, 23, 59)),
            food(time = at(2026, 1, 1, 0, 0)),
            food(time = at(2026, 12, 16, 9)),
            food(time = at(2026, 12, 16, 11)) // after "now"
        )
        val stats = compute(WrappedInput(foods))
        assertEquals(2, stats.meals)
        assertEquals(2, stats.daysLogged)
        // Opened in January 2027: everything of 2026, nothing of 2027.
        val later = compute(WrappedInput(foods + food(time = at(2027, 1, 2, 8))), at(2027, 1, 5, 8))
        assertEquals(3, later.meals)
    }

    // Days logged

    @Test
    fun daysMealsAndPercentOfDaysElapsed() {
        val foods = januaryDays(1, 2, 3) + food(time = at(2026, 1, 3, 13))
        // 10 January: 10 days elapsed, 3 logged = 30 %.
        val stats = compute(WrappedInput(foods), at(2026, 1, 10, 12))
        assertEquals(3, stats.daysLogged)
        assertEquals(4, stats.meals)
        assertEquals(10, stats.daysElapsed)
        assertEquals(30, stats.percentOfDays)
        assertEquals(3, stats.daysPerMonth[0])
        assertEquals(0, stats.daysPerMonth[11])
    }

    @Test
    fun percentRounds() {
        // 2 of 3 days = 66.7 % -> 67.
        val stats = compute(WrappedInput(januaryDays(1, 2)), at(2026, 1, 3, 12))
        assertEquals(67, stats.percentOfDays)
        assertEquals(365, compute(WrappedInput(januaryDays(1)), at(2027, 1, 3, 12)).daysElapsed)
    }

    // Energy

    @Test
    fun energyTotalsAndPizzas() {
        val stats = compute(WrappedInput(listOf(food(time = at(2026, 2, 1, 8), calories = 2_400), food(time = at(2026, 2, 2, 8), calories = 2_700))))
        assertEquals(5_100L, stats.totalKcal)
        assertEquals(3L, stats.pizzas) // 2.55 -> 3
        val tiny = compute(WrappedInput(listOf(food(time = at(2026, 2, 1, 8), calories = 100))))
        assertEquals(1L, tiny.pizzas) // at least one
        val down = compute(WrappedInput(listOf(food(time = at(2026, 2, 1, 8), calories = 4_900))))
        assertEquals(2L, down.pizzas) // 2.45 -> 2
    }

    // Top foods

    @Test
    fun topFoodsMergeSpellingAndShowTheNewestOne() {
        val foods = listOf(
            food("banana", at(2026, 3, 1, 8)),
            food("  Banana ", at(2026, 3, 2, 8)),
            food("BANANA", at(2026, 3, 3, 8)),
            food("Eggs", at(2026, 3, 1, 9)),
            food("Rice", at(2026, 3, 1, 10))
        )
        val stats = compute(WrappedInput(foods))
        assertEquals(TopFood("BANANA", 3), stats.topFoods.first())
        assertEquals(3, stats.distinctFoods)
    }

    @Test
    fun topFoodTiesGoToTheMostRecentlyLogged() {
        val foods = listOf(
            food("Eggs", at(2026, 3, 1, 8)), food("Eggs", at(2026, 3, 2, 8)),
            food("Rice", at(2026, 3, 1, 9)), food("Rice", at(2026, 3, 5, 9)),
            food("Tea", at(2026, 3, 1, 10)), food("Tea", at(2026, 3, 3, 10))
        )
        assertEquals(listOf("Rice", "Tea", "Eggs"), compute(WrappedInput(foods)).topFoods.map { it.name })
    }

    @Test
    fun topFoodsKeepFiveAndNeedThreeDistinctFoods() {
        val many = (1..7).flatMap { index -> List(index) { food("Food $index", at(2026, 4, index, 8 + it)) } }
        val stats = compute(WrappedInput(many))
        assertEquals(5, stats.topFoods.size)
        assertEquals(TopFood("Food 7", 7), stats.topFoods.first())
        assertTrue(WrappedCard.TOP_FOODS in stats.cards)
        val two = compute(WrappedInput(listOf(food("A", at(2026, 4, 1, 8)), food("B", at(2026, 4, 2, 8)))))
        assertFalse(WrappedCard.TOP_FOODS in two.cards)
    }

    // Rhythm

    @Test
    fun favoriteMealAndFirstLogHourWithTies() {
        val foods = listOf(
            food(time = at(2026, 5, 1, 7), meal = MealType.SNACK),
            food(time = at(2026, 5, 1, 13), meal = MealType.LUNCH),
            food(time = at(2026, 5, 2, 10), meal = MealType.LUNCH),
            food(time = at(2026, 5, 2, 15), meal = MealType.SNACK),
            food(time = at(2026, 5, 3, 7, 30), meal = MealType.DINNER),
            food(time = at(2026, 5, 4, 10, 45), meal = MealType.DINNER)
        )
        val stats = compute(WrappedInput(foods))
        // Lunch, snack and dinner have two each: the earlier meal type wins.
        assertEquals(MealType.LUNCH, stats.favoriteMeal)
        // First hours 7, 10, 7, 10: a tie, the earlier hour wins.
        assertEquals(7, stats.firstLogHour)
        assertEquals(RhythmBadge.EARLY_BIRD, stats.badge)
    }

    @Test
    fun rhythmBadgeBoundaries() {
        assertEquals(RhythmBadge.EARLY_BIRD, RhythmBadge.forHour(8))
        assertEquals(RhythmBadge.ON_TIME, RhythmBadge.forHour(9))
        assertEquals(RhythmBadge.ON_TIME, RhythmBadge.forHour(11))
        assertEquals(RhythmBadge.LATE_STARTER, RhythmBadge.forHour(12))
        assertEquals(RhythmBadge.EARLY_BIRD, RhythmBadge.forHour(0))
    }

    // Protein

    @Test
    fun proteinTotalAndAveragePerLoggedDay() {
        val foods = listOf(
            food(time = at(2026, 6, 1, 8), protein = 30.4),
            food(time = at(2026, 6, 1, 12), protein = 50.0),
            food(time = at(2026, 6, 2, 8), protein = 40.0),
            food(time = at(2026, 6, 3, 8), protein = 80.0)
        )
        val stats = compute(WrappedInput(foods))
        assertEquals(200L, stats.totalProteinGrams)
        assertEquals(67, stats.averageProteinGrams) // 200.4 g over 3 logged days
    }

    @Test
    fun whatYouAteCardNeedsEnergyOrProtein() {
        val nothing = compute(WrappedInput(listOf(food(time = at(2026, 6, 1, 8), calories = 0, protein = 0.0))))
        assertFalse(WrappedCard.FOOD in nothing.cards)
        val proteinOnly = compute(WrappedInput(listOf(food(time = at(2026, 6, 1, 8), calories = 0, protein = 10.0))))
        assertTrue(WrappedCard.FOOD in proteinOnly.cards)
        assertTrue(WrappedCard.FOOD in compute(WrappedInput(listOf(food(time = at(2026, 6, 1, 8), protein = 0.0)))).cards)
    }

    // Streak

    @Test
    fun longestStreakAndItsRange() {
        val stats = compute(WrappedInput(januaryDays(1, 2, 3, 5, 6, 7, 8, 10)))
        assertEquals(Streak(4, LocalDate.of(2026, 1, 5), LocalDate.of(2026, 1, 8)), stats.longestStreak)
        assertTrue(stats.showsStreak)
    }

    @Test
    fun streakTiesGoToTheLaterRunAndOneDayIsSkipped() {
        assertEquals(LocalDate.of(2026, 1, 5), compute(WrappedInput(januaryDays(1, 2, 5, 6))).longestStreak?.start)
        val single = compute(WrappedInput(januaryDays(1, 3, 5)))
        assertEquals(1, single.longestStreak?.days)
        assertFalse(single.showsStreak)
    }

    @Test
    fun streakCrossesMonths() {
        val foods = listOf(food(time = at(2026, 1, 31, 8)), food(time = at(2026, 2, 1, 8)), food(time = at(2026, 2, 1, 20)))
        assertEquals(2, compute(WrappedInput(foods)).longestStreak?.days)
    }

    // Busiest month and weekday

    @Test
    fun busiestMonthTiesGoToTheLaterMonth() {
        val foods = listOf(food(time = at(2026, 2, 3, 8)), food(time = at(2026, 2, 4, 8)), food(time = at(2026, 7, 1, 8)), food(time = at(2026, 7, 2, 8)))
        val stats = compute(WrappedInput(foods))
        assertEquals(Month.JULY, stats.busiestMonth)
        assertEquals(2, stats.busiestMonthEntries)
    }

    // Water

    @Test
    fun waterNeedsTrackingOnAndWaterLogged() {
        val water = listOf(
            WaterEntry(date = at(2026, 8, 1, 9), milliliters = 1_500),
            WaterEntry(date = at(2026, 8, 1, 15), milliliters = 600),
            WaterEntry(date = at(2026, 8, 2, 9), milliliters = 900),
            WaterEntry(date = at(2025, 8, 2, 9), milliliters = 9_000)
        )
        val foods = januaryDays(1)
        val on = compute(WrappedInput(foods, water = water, waterTrackingEnabled = true, waterGoalMl = 2_000))
        assertEquals(WaterStats(3_000, daysGoalReached = 1, daysWithWater = 2), on.water)
        assertTrue(WrappedCard.BEYOND in on.cards)
        // Tracking turned off now: the water logged earlier is not shown.
        assertNull(compute(WrappedInput(foods, water = water, waterTrackingEnabled = false)).water)
        assertNull(compute(WrappedInput(foods, water = emptyList(), waterTrackingEnabled = true)).water)
        assertFalse(WrappedCard.BEYOND in compute(WrappedInput(foods, water = water, waterTrackingEnabled = false)).cards)
    }

    // Weight

    @Test
    fun weightNeedsTwoWeighInsAndUsesFirstAndLast() {
        val weights = listOf(
            WeightEntry(date = at(2026, 1, 5, 7), weightKg = 82.0),
            WeightEntry(date = at(2026, 6, 5, 7), weightKg = 80.0),
            WeightEntry(date = at(2026, 12, 1, 7), weightKg = 78.5)
        )
        val stats = compute(WrappedInput(januaryDays(1), weights = weights, weightGoal = WeightGoal.LOSE))
        assertEquals(WeightStats(82.0, 78.5, 3, WeightTrend.TOWARDS_GOAL), stats.weight)
        assertEquals(3.5, stats.weight!!.changeKg, 1e-9)
        assertNull(compute(WrappedInput(januaryDays(1), weights = weights.take(1))).weight)
    }

    @Test
    fun weightWordingIsNeverNegative() {
        // Losing while the goal is to gain, gaining while losing, maintaining: no number.
        assertEquals(WeightTrend.NEUTRAL, Wrapped2026.weightTrend(70.0, 68.0, WeightGoal.GAIN, null))
        assertEquals(WeightTrend.NEUTRAL, Wrapped2026.weightTrend(70.0, 72.0, WeightGoal.LOSE, null))
        assertEquals(WeightTrend.NEUTRAL, Wrapped2026.weightTrend(70.0, 71.0, WeightGoal.MAINTAIN, null))
        assertEquals(WeightTrend.NEUTRAL, Wrapped2026.weightTrend(70.0, 70.0, WeightGoal.LOSE, null))
        assertEquals(WeightTrend.TOWARDS_GOAL, Wrapped2026.weightTrend(60.0, 62.0, WeightGoal.GAIN, null))
        // A goal weight decides the direction over the lose / gain goal.
        assertEquals(WeightTrend.TOWARDS_GOAL, Wrapped2026.weightTrend(70.0, 72.0, WeightGoal.MAINTAIN, goalWeightKg = 75.0))
        assertEquals(WeightTrend.NEUTRAL, Wrapped2026.weightTrend(70.0, 68.0, WeightGoal.LOSE, goalWeightKg = 75.0))
    }

    // Workouts

    @Test
    fun workoutsCountInAppAndImportedSessions() {
        val session = WorkoutSession(diaryDateKey = "2026-09-01", startedAt = at(2026, 9, 1, 18), completedAt = at(2026, 9, 1, 19), durationSeconds = 45 * 60, exercises = emptyList())
        val old = session.copy(diaryDateKey = "2025-09-01", startedAt = at(2025, 9, 1, 18))
        val imported = ImportedHealthWorkout(
            id = "run", exerciseType = 56, startedAt = at(2026, 10, 1, 7), endedAt = at(2026, 10, 1, 7, 30),
            durationSeconds = 30 * 60, sourcePackage = "com.example", diaryDateKey = "2026-10-01"
        )
        val stats = compute(WrappedInput(januaryDays(1), workoutSessions = listOf(session, old), importedWorkouts = listOf(imported)))
        assertEquals(WorkoutStats(sessions = 2, minutes = 75), stats.workouts)
        val onlyImported = compute(WrappedInput(januaryDays(1), importedWorkouts = listOf(imported)))
        assertEquals(1, onlyImported.workouts?.sessions)
        assertNull(compute(WrappedInput(januaryDays(1))).workouts)
        assertTrue(WrappedCard.BEYOND in onlyImported.cards)
    }

    @Test
    fun workoutsCountOnTheirDiaryDayNotWhenTheyWereSaved() {
        // A workout calculated in January 2027 for 31 December 2026 belongs to 2026...
        val lateCalc = WorkoutSession(diaryDateKey = "2026-12-31", startedAt = at(2027, 1, 2, 9), completedAt = at(2027, 1, 2, 9), durationSeconds = 20 * 60, exercises = emptyList())
        // ...and one calculated in 2026 for a 2025 day does not.
        val backfilled = lateCalc.copy(diaryDateKey = "2025-12-30", startedAt = at(2026, 1, 3, 9))
        val imported = ImportedHealthWorkout(
            id = "late", exerciseType = 56, startedAt = at(2025, 12, 31, 23, 50), endedAt = at(2026, 1, 1, 0, 20),
            durationSeconds = 30 * 60, sourcePackage = "com.example", diaryDateKey = "2026-01-01"
        )
        val stats = Wrapped2026.compute(
            WrappedInput(januaryDays(1), workoutSessions = listOf(lateCalc, backfilled), importedWorkouts = listOf(imported)),
            at(2027, 1, 5, 12), zone
        )
        assertEquals(WorkoutStats(sessions = 2, minutes = 50), stats.workouts)
        // Before the year is over, a diary day after today is not counted yet.
        val midYear = Wrapped2026.compute(WrappedInput(januaryDays(1), workoutSessions = listOf(lateCalc)), at(2026, 12, 20, 12), zone)
        assertNull(midYear.workouts)
    }

    @Test
    fun weightRuleVectorsSharedWithIos() {
        fun t(first: Double, last: Double, goal: WeightGoal, target: Double?) = Wrapped2026.weightTrend(first, last, goal, target)
        assertEquals(WeightTrend.NEUTRAL, t(80.0, 75.0, WeightGoal.MAINTAIN, 78.0))
        // An overshoot that ends farther from the target than it started.
        assertEquals(WeightTrend.NEUTRAL, t(70.0, 49.0, WeightGoal.LOSE, 60.0))
        assertEquals(WeightTrend.TOWARDS_GOAL, t(80.0, 76.0, WeightGoal.LOSE, 70.0))
        assertEquals(WeightTrend.TOWARDS_GOAL, t(80.0, 65.0, WeightGoal.LOSE, 70.0))
        assertEquals(WeightTrend.NEUTRAL, t(80.0, 79.98, WeightGoal.LOSE, null))
        assertEquals(WeightTrend.TOWARDS_GOAL, t(60.0, 63.0, WeightGoal.GAIN, null))
        // Target equal to the first weigh-in: the direction rule decides.
        assertEquals(WeightTrend.TOWARDS_GOAL, t(80.0, 78.0, WeightGoal.LOSE, 80.0))
        assertEquals(WeightTrend.NEUTRAL, t(75.0, 77.0, WeightGoal.MAINTAIN, 75.0))
        // The amount shown is always the plain change.
        assertEquals(15.0, WeightStats(80.0, 65.0, 2, WeightTrend.TOWARDS_GOAL).changeKg, 1e-9)
    }

    // Personality: the first rule that matches

    @Test
    fun streakMasterComesFirst() {
        val days = (1..30).toList().toIntArray()
        val stats = compute(WrappedInput(januaryDays(*days, hour = 7), proteinGoal = 1))
        assertEquals(Personality.STREAK_MASTER, stats.personality)
    }

    @Test
    fun proteinProWhenTheAverageDayMeetsTheGoal() {
        val foods = januaryDays(1, 2, 3, hour = 7) // 20 g a day
        assertEquals(Personality.PROTEIN_PRO, compute(WrappedInput(foods, proteinGoal = 20)).personality)
        assertEquals(Personality.EARLY_BIRD, compute(WrappedInput(foods, proteinGoal = 21)).personality)
        assertEquals(Personality.EARLY_BIRD, compute(WrappedInput(foods, proteinGoal = null)).personality)
        // No protein logged at all: the rule is skipped.
        val noProtein = januaryDays(1, 2, 3, hour = 7).map { it.copy(protein = 0.0) }
        assertEquals(Personality.EARLY_BIRD, compute(WrappedInput(noProtein, proteinGoal = 0)).personality)
    }

    @Test
    fun hydrationHeroAtHalfTheWaterDays() {
        val water = listOf(
            WaterEntry(date = at(2026, 1, 1, 9), milliliters = 2_000),
            WaterEntry(date = at(2026, 1, 2, 9), milliliters = 500)
        )
        val foods = januaryDays(1, 2, 3, hour = 7)
        assertEquals(Personality.HYDRATION_HERO, compute(WrappedInput(foods, water = water, waterTrackingEnabled = true, proteinGoal = 500)).personality)
        val dry = water.map { it.copy(milliliters = 100) }
        assertEquals(Personality.EARLY_BIRD, compute(WrappedInput(foods, water = dry, waterTrackingEnabled = true)).personality)
        // Water tracking off: the rule is skipped even with the goal reached every day.
        assertEquals(Personality.EARLY_BIRD, compute(WrappedInput(foods, water = water, waterTrackingEnabled = false)).personality)
    }

    @Test
    fun explorerAndCuriousFoodie() {
        val foods = (0 until 100).map { food("Food $it", at(2026, 2, 1 + it % 28, 10)) }
        assertEquals(Personality.EXPLORER, compute(WrappedInput(foods)).personality)
        assertEquals(Personality.CURIOUS_FOODIE, compute(WrappedInput(foods.take(99))).personality)
    }

    // Cards

    @Test
    fun cardsKeepTheFixedOrderAndSkipMissingData() {
        val minimal = compute(WrappedInput(listOf(food("A", at(2026, 1, 1, 8)), food("A", at(2026, 1, 3, 8)))))
        assertEquals(
            listOf(WrappedCard.INTRO, WrappedCard.LOGS, WrappedCard.FOOD, WrappedCard.RHYTHM, WrappedCard.PERSONALITY, WrappedCard.SUMMARY),
            minimal.cards
        )
        val foods = januaryDays(1, 2, 3) + listOf(food("B", at(2026, 1, 4, 8)), food("C", at(2026, 1, 5, 8)))
        val full = compute(
            WrappedInput(
                foods,
                water = listOf(WaterEntry(date = at(2026, 1, 1, 9), milliliters = 300)),
                waterTrackingEnabled = true,
                weights = listOf(WeightEntry(date = at(2026, 1, 1, 7), weightKg = 80.0), WeightEntry(date = at(2026, 1, 9, 7), weightKg = 81.0)),
                workoutSessions = listOf(WorkoutSession(diaryDateKey = "2026-01-02", startedAt = at(2026, 1, 2, 18), completedAt = at(2026, 1, 2, 19), durationSeconds = 600, exercises = emptyList()))
            )
        )
        assertEquals(WrappedCard.entries.toList(), full.cards)
        assertTrue(full.cards.size <= 8)
    }
    @Test
    fun hiddenStopsTheAutomaticShowingAndTheBanner() {
        val day = LocalDate.of(2026, 12, 10)
        assertTrue(Wrapped2026.shouldShowAutomatically(day, onboarded = true, completed = false, daysLogged = 7, hidden = false))
        assertFalse(Wrapped2026.shouldShowAutomatically(day, onboarded = true, completed = false, daysLogged = 7, hidden = true))
        assertTrue(Wrapped2026.showsBanner(day, onboarded = true, daysLogged = 7, hidden = false))
        assertFalse(Wrapped2026.showsBanner(day, onboarded = true, daysLogged = 7, hidden = true))
    }

    @Test
    fun showingAgainBringsBackTheBannerButNotACompletedShowing() {
        val day = LocalDate.of(2027, 1, 5)
        assertTrue(Wrapped2026.showsBanner(day, onboarded = true, daysLogged = 30, hidden = false))
        assertFalse(Wrapped2026.shouldShowAutomatically(day, onboarded = true, completed = true, daysLogged = 30, hidden = false))
        // The banner still follows the season and eligibility.
        assertFalse(Wrapped2026.showsBanner(LocalDate.of(2027, 2, 1), onboarded = true, daysLogged = 30, hidden = false))
        assertFalse(Wrapped2026.showsBanner(day, onboarded = true, daysLogged = 6, hidden = false))
    }
}