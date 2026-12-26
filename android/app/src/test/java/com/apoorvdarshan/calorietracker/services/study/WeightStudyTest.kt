package com.apoorvdarshan.calorietracker.services.study

import com.apoorvdarshan.calorietracker.models.ActivityLevel
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.Gender
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.models.WeightEntry
import com.apoorvdarshan.calorietracker.models.WeightGoal
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

class WeightStudyTest {
    private val zone = ZoneId.systemDefault()
    private fun date(offset: Int): LocalDate = LocalDate.of(2026, 12, 1).plusDays(offset.toLong())
    private fun at(offset: Int, hour: Int = 8): Instant = date(offset).atTime(hour, 30).atZone(zone).toInstant()

    private fun food(calories: Int, at: Instant, source: FoodSource = FoodSource.MANUAL, sodium: Double? = null) = FoodEntry(
        name = "Secret pizza", calories = calories, protein = 10.0, carbs = 20.0, fat = 5.0,
        timestamp = at, source = source, mealType = MealType.LUNCH, sodium = sodium
    )

    private val profile = UserProfile(
        gender = Gender.MALE, birthday = Instant.now().minusSeconds(30L * 366 * 86_400), heightCm = 180.0, weightKg = 80.0,
        activityLevel = ActivityLevel.MODERATE, goal = WeightGoal.LOSE
    )

    @Test
    fun itIsClosedUntilEthicsApproval() = assertFalse(WeightStudy.IS_OPEN)

    @Test
    fun daysAreNumberedAndMissingValuesStayMissing() {
        val days = WeightStudy.days(
            date(0), date(3), date(0),
            WeightStudyLogs(
                foods = listOf(food(500, at(0), FoodSource.SNAP_FOOD), food(700, at(0, 20), sodium = 300.0)),
                weights = listOf(WeightEntry(date = at(2, 21), weightKg = 81.0), WeightEntry(date = at(2), weightKg = 80.123)),
                water = listOf(WaterEntry(date = at(0), milliliters = 250))
            )
        )
        assertEquals(
            listOf(
                WeightStudyDay(
                    0, calories = 1200, proteinG = 20.0, carbsG = 40.0, fatG = 10.0, sodiumMg = 300.0, waterMl = 250,
                    foodLogs = 2, estimatedLogs = 1
                ),
                WeightStudyDay(2, weightKg = 80.12, weighMinute = 510)
            ),
            days
        )
        val sent = Json { explicitNulls = false }.encodeToString(days)
        assertFalse("pizza" in sent || "2026" in sent || "null" in sent)
    }

    @Test
    fun weightsFromHealthConnectStayOut() {
        val typed = WeightEntry(date = at(0), weightKg = 80.0)
        assertTrue(WeightStudy.canShare(typed))
        assertFalse(WeightStudy.canShare(typed.copy(source = WeightEntry.HEALTH_SOURCE)))
        // Imported before weights were marked.
        assertFalse(WeightStudy.canShare(typed.copy(id = UUID.nameUUIDFromBytes("record".toByteArray()))))
    }

    @Test
    fun aDayWithAnotherAppsWaterSendsNoWater() {
        val own = WaterEntry(date = at(0), milliliters = 250)
        val imported = WaterEntry(date = at(1), milliliters = 500, source = "Bottle")
        val days = WeightStudy.days(
            date(0), date(2), date(0),
            WeightStudyLogs(
                foods = listOf(food(500, at(1))),
                water = listOf(own, own.copy(date = at(1)), imported, imported.copy(date = at(2)))
            )
        )
        // The last day has nothing else, so it isn't sent at all.
        assertEquals(listOf(0 to 250, 1 to null), days.map { it.day to it.waterMl })
    }

    @Test
    fun onlyAdultsAreAsked() {
        assertNull(WeightStudy.ageRange(17))
        assertEquals("18-24", WeightStudy.ageRange(18))
        assertEquals("65+", WeightStudy.ageRange(65))
    }

    /** Answers like the server, or fails like a phone without a connection. */
    private class Server : WeightStudyTransport {
        val calls = mutableListOf<String>()
        val bodies = mutableListOf<String>()
        val sentDays = mutableListOf<Int>()
        var isOffline = false

        override suspend fun send(method: String, path: String, token: String?, body: String?): String {
            if (isOffline) throw IOException("offline")
            calls += "$method $path"
            body?.let(bodies::add)
            if (method == "PUT") {
                sentDays += Json.parseToJsonElement(body!!).jsonObject["days"]!!.jsonArray
                    .map { it.jsonObject["day"]!!.jsonPrimitive.int }
            }
            return """{"token":"abc","open":true,"people":3}"""
        }
    }

    private var saved: String? = null

    private fun store(server: Server, isPreview: Boolean = false) = WeightStudyStore(
        logs = { WeightStudyLogs(foods = (0..<10).map { food(2000, at(it)) }) },
        load = { saved }, save = { saved = it }, isPreview = isPreview, transport = server
    )

    @Test
    fun pastLogsGoOnceThenWeeklyAndTodayWaits() = runBlocking {
        val server = Server()
        val store = store(server)
        assertTrue(store.start(includesPast = true, profile = profile, today = date(9)))
        assertEquals((0..8).toList(), server.sentDays)
        assertTrue("\"isAdult\":true" in server.bodies.first())
        store.sync(date(12))
        assertEquals(listOf("POST participants", "PUT days"), server.calls)
        store.sync(date(17))
        assertEquals("PUT days", server.calls.last())
        assertEquals(9, server.sentDays.last())
        // Remembered after the app closes.
        assertTrue(store(server).state.value.isSharing)
    }

    @Test
    fun onlyFromTodayLeavesThePastOut() = runBlocking {
        val server = Server()
        val store = store(server)
        assertTrue(store.start(includesPast = false, profile = profile, today = date(5)))
        assertTrue(server.sentDays.isEmpty())
        store.sync(date(13))
        assertEquals((0..4).toList(), server.sentDays)
    }

    @Test
    fun turningItOffStopsSendingAndTellsTheServerLater() = runBlocking {
        val server = Server()
        val store = store(server)
        store.start(includesPast = true, profile = profile, today = date(3))
        server.isOffline = true
        store.stop()
        assertFalse(store.state.value.isSharing)
        assertTrue(store.state.value.hasShared)
        server.isOffline = false
        server.sentDays.clear()
        store.sync(date(20))
        assertEquals("PATCH participants/me", server.calls.last())
        assertTrue(server.sentDays.isEmpty())
        // On again: the days in between stay on the phone.
        assertTrue(store.start(includesPast = false, profile = profile, today = date(8)))
        store.sync(date(21))
        assertEquals(listOf(8, 9), server.sentDays)
    }

    @Test
    fun aDeletionWithoutAConnectionIsTriedAgain() = runBlocking {
        val server = Server()
        val store = store(server)
        store.start(includesPast = true, profile = profile, today = date(3))
        server.isOffline = true
        assertFalse(store.deleteShared())
        assertFalse(store.state.value.hasShared)
        server.isOffline = false
        store.sync(date(4))
        assertEquals("DELETE participants/me", server.calls.last())
        assertNull(store.state.value.participation)
        assertNull(saved)
    }

    @Test
    fun aPreviewSendsNothing() = runBlocking {
        val server = Server()
        val store = store(server, isPreview = true)
        assertTrue(store.start(includesPast = true, profile = profile, today = date(9)))
        store.sync(date(20))
        store.stop()
        store.deleteShared()
        assertTrue(server.calls.isEmpty())
    }
}
