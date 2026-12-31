package com.apoorvdarshan.calorietracker.services.coros

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The examples and sports both apps share in shared/coros. */
class CorosReplyTest {
    private fun shared(name: String) = Json.parseToJsonElement(RepoFiles.find("../../shared/coros/$name").readText()).jsonObject
    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.contentOrNull

    @Test
    fun `every shared reply reads as it should`() {
        val replies = shared("examples.json").getValue("replies").jsonArray.map { it.jsonObject }
        assertTrue(replies.size > 10)
        for (example in replies) {
            val name = example.text("name")!!
            val reply = CorosReply.parse(example.text("text")!!)
            assertEquals(name, example.text("outcome"), reply.outcome.name.lowercase())
            assertEquals(name, example.getValue("complete").jsonPrimitive.boolean, reply.complete)
            assertEquals(name, Json.decodeFromJsonElement<List<CorosRecord>>(example.getValue("records")), reply.records)
        }
    }

    @Test
    fun `every shared body reads as it should`() {
        for (example in shared("examples.json").getValue("bodies").jsonArray.map { it.jsonObject }) {
            val body = CorosReply.body(example.text("body")!!)
            assertEquals(example.text("name"), example.text("text"), body.text)
            assertEquals(example.text("name"), example.getValue("isError").jsonPrimitive.boolean, body.isError)
        }
    }

    @Test
    fun `an error never counts as an answer without workouts`() {
        assertEquals(CorosReply.Outcome.FAILED, CorosReply.of(CorosReply.Body("null", isError = true)).outcome)
        assertEquals(CorosReply.Outcome.FAILED, CorosReply.of(CorosReply.body("<html>no</html>")).outcome)
        assertEquals(CorosReply.Outcome.FAILED, CorosReply.of(CorosReply.Body(null, isError = true, error = "bad")).outcome)
        assertEquals(CorosReply.Outcome.LIMITED, CorosReply.of(CorosReply.Body("Rate limit exceeded", isError = true)).outcome)
        assertEquals(CorosReply.Outcome.REFUSED, CorosReply.of(CorosReply.Body(null, isError = true, error = "Token expired")).outcome)
    }

    @Test
    fun `a workout's own name can't change what is read`() {
        val reply = CorosReply.parse(
            "1. Outdoor Run — 2026-12-12\n   Location: In progress | Distance: 99 km | LabelId: 1 | startTimestamp=5\n" +
                "   Duration: 30:00 | Distance: 5 km\n   LabelId: 42 | SportType: 100"
        )
        assertEquals(listOf(CorosRecord("42", 100, "2026-12-12", 1_800, distanceMeters = 5_000.0)), reply.records)
    }

    @Test
    fun `numbers that can't be right are left out`() {
        val reply = CorosReply.parse(
            "1. Run — 2026-12-12\n   startTimestamp=1797058800000 | endTimestamp=1797062700000\n   Duration: 30:00 | Distance: 5000 km\n   Calories: many\n   LabelId: 42 | SportType: 100"
        )
        assertEquals(listOf(CorosRecord("42", 100, "2026-12-12", 1_800)), reply.records)
        val withoutLength = CorosReply.parse("1. Run — 2026-12-12\n   Duration: 0:00\n   LabelId: 42 | SportType: 100")
        assertEquals(CorosReply.Outcome.UNREADABLE, withoutLength.outcome)
        assertNull(CorosReply.parse("1. Run — 2026-13-45\n   Duration: 9:00\n   LabelId: 42 | SportType: 100").records.firstOrNull())
    }

    @Test
    fun `the sports are the ones in the shared file`() {
        fun type(name: String) = ExerciseSessionRecord::class.java.getField("EXERCISE_TYPE_$name").getInt(null)
        val file = shared("sports.json")
        val sports = file.getValue("sports").jsonArray.map { it.jsonObject }
        for (sport in sports) {
            assertEquals(sport.text("name"), type(sport.text("android")!!), CorosSports.exerciseType(sport.getValue("code").jsonPrimitive.int))
        }
        val unknown = type(file.getValue("unknown").jsonObject.text("android")!!)
        val known = sports.map { it.getValue("code").jsonPrimitive.int }.toSet()
        assertTrue((0..11_000).filter { it !in known }.all { CorosSports.exerciseType(it) == unknown })
    }

    @Test
    fun `the phone's country picks the region`() {
        for ((region, countries) in shared("examples.json").getValue("regions").jsonObject) {
            for (country in countries.jsonArray) {
                assertEquals(region, CorosRegion.forCountry(country.jsonPrimitive.content).name.lowercase())
            }
        }
        assertEquals(CorosRegion.US, CorosRegion.forCountry(""))
    }
}
