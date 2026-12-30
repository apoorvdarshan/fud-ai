package com.apoorvdarshan.calorietracker.services.chatgptlink

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.models.FastingSession
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.OptionalNutrientGoals
import com.apoorvdarshan.calorietracker.models.WaterEntry
import com.apoorvdarshan.calorietracker.services.ai.SharedAiPrompts
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkActions
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkCatalog
import com.apoorvdarshan.calorietracker.services.computerlink.ComputerLinkPorts
import com.apoorvdarshan.calorietracker.services.voice.FakeVoiceAppPorts
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.time.Instant
import java.time.ZoneOffset
import java.util.Base64
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** Settings → Connect to ChatGPT: the shared encryption, what is copied, and the changes that come back. */
class ChatGptLinkTest {
    init {
        SharedAiPrompts.install()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val app = FakeVoiceAppPorts()
    private val today = app.instant.atZone(ZoneOffset.UTC).toLocalDate()

    @After
    fun stop() = scope.cancel()

    // MARK: - Encryption

    @Test
    fun encryptionMatchesTheSharedExampleBothWays() {
        val example = SharedExample.load("chatgpt-link")
        val key = Base64.getDecoder().decode(example["key"].string)
        val link = example["link"].string
        assertEquals(3, example["blobs"].list.size)
        for (blob in example["blobs"].list) {
            val kind = blob["kind"].string
            val text = blob["text"].string
            val sealed = blob["blob"].string
            assertEquals(text, ChatGptLinkCrypto.open(sealed, key, link, kind))
            val nonce = Base64.getDecoder().decode(sealed).copyOf(12)
            assertEquals(sealed, ChatGptLinkCrypto.seal(text, key, link, kind, nonce))
            // Another day's or link's blob can't stand in for this one.
            assertThrows(Exception::class.java) { ChatGptLinkCrypto.open(sealed, key, link, "$kind!") }
            assertThrows(Exception::class.java) { ChatGptLinkCrypto.open(sealed, key, "${link}1", kind) }
        }
    }

    // MARK: - What is copied

    private fun food(name: String, at: String, id: UUID = UUID.randomUUID()) = FoodEntry(
        id = id, name = name, calories = 410, protein = 14.5, carbs = 62.0, fat = 11.254, timestamp = Instant.parse(at),
        source = FoodSource.MANUAL, mealType = MealType.BREAKFAST
    )

    private fun snapshot(foods: List<FoodEntry> = app.foods.toList(), water: List<WaterEntry>? = app.water.toList(), dayStartMinutes: Int = 0) =
        ChatGptLinkSnapshot(
            foods, water, app.profile, OptionalNutrientGoals.Default, waterGoalMl = 2500, dayStartMinutes = dayStartMinutes,
            appVersion = "9.7.0", now = app.instant, zone = ZoneOffset.UTC
        )

    @Test
    fun aDayHasTheFoodAndWaterOfTheContractAndNothingElse() {
        val id = UUID.fromString("0b1f6c1e-3c55-4a53-9d0f-0c7a5f1b2d3e")
        val porridge = food("Porridge", "2026-10-16T08:15:00Z", id).copy(
            servingSizeGrams = 320.0, fiber = 8.1, sodium = 120.0, vitaminC = null, customNote = "secret note", imageFilename = "photo.jpg",
            supplementalNutrients = mapOf("selenium" to 3.0, "creatine" to 5.0)
        )
        val imported = food("From another app", "2026-10-16T09:00:00Z").copy(healthConnectOrigin = "com.other.app")
        val water = listOf(
            WaterEntry(date = Instant.parse("2026-10-16T10:00:00Z"), milliliters = 500),
            WaterEntry(date = Instant.parse("2026-10-16T11:00:00Z"), milliliters = 250),
            WaterEntry(date = Instant.parse("2026-10-16T12:00:00Z"), milliliters = 900, source = "com.other.app")
        )
        val days = ChatGptLinkContents.days(snapshot(listOf(porridge, imported), water))
        assertEquals(
            """{"foods":[{"id":"$id","name":"Porridge","meal":"breakfast","time":"08:15","grams":320,"calories":410,""" +
                """"protein_g":14.5,"carbs_g":62,"fat_g":11.25,"nutrients":{"fiber":8.1,"sodium":120,"selenium":3}}],"water_ml":750}""",
            days["2026-10-16"]
        )
        assertEquals(90, days.size)
        assertEquals("2026-07-19", days.keys.min())
        assertEquals("""{"foods":[]}""", days["2026-10-15"])
        assertFalse(ChatGptLinkContents.days(snapshot(listOf(porridge), null)).getValue("2026-10-16").contains("water_ml"))
        // The names of log_meal: 23 with a field of their own and the supplemental ones.
        val allowed = ComputerLinkActions.NUTRIENTS.keys + catalog.supplementalNutrients
        assertEquals(allowed, ChatGptLinkContents.nutrients.map { it.storageKey }.toSet())
    }

    @Test
    fun theLastDayIsTheDiarysOwnToday() {
        app.instant = Instant.parse("2026-10-17T02:00:00Z")
        assertEquals("2026-10-17", ChatGptLinkContents.days(snapshot()).keys.max())
        assertEquals("2026-10-16", ChatGptLinkContents.days(snapshot(dayStartMinutes = 240)).keys.max())
        val state = Json.parseToJsonElement(ChatGptLinkContents.state(snapshot(water = null), writes = false)).jsonObject
        assertEquals("android", state.getValue("platform").jsonPrimitive.content)
        assertEquals("false", state.getValue("writes").jsonPrimitive.content)
        assertNull(state["water"])
    }

    // MARK: - The link

    private val catalog = ComputerLinkCatalog.parse(
        RepoFiles.find("../../ios/calorietracker/Resources/SharedAI/${ComputerLinkCatalog.ASSET_NAME}").readText()
    )

    /** A small stand-in for services/connect that keeps what it was sent. */
    private inner class Server : ChatGptLinkTransport {
        var isOffline = false
        var isGone = false
        val calls = mutableListOf<String>()
        val days = mutableMapOf<String, String>()
        val applied = mutableListOf<Long>()
        val waiting = mutableListOf<ChatGptLinkServer.Op>()
        var key = ByteArray(0)

        override suspend fun send(method: String, path: String, token: String?, body: String?): String {
            if (isOffline) throw IOException("offline")
            calls += "$method $path"
            if (isGone) throw ChatGptLinkHttpException(401)
            if (path != "links") assertEquals("token", token)
            val json = body?.let { Json.parseToJsonElement(it).jsonObject }
            return when {
                path == "links" -> """{"link":"lnk_1","token":"token"}"""
                path.endsWith("/code") -> {
                    key = Base64.getDecoder().decode(json!!.getValue("key").jsonPrimitive.content)
                    """{"code":"K7MP4QXR","expires_at":"2099-01-01T00:00:00Z"}"""
                }
                path.endsWith("/sync") -> {
                    val sent = json!!["days"]?.jsonArray.orEmpty()
                    assertTrue(sent.size <= 31)
                    sent.forEach { days[it.jsonObject.getValue("day").jsonPrimitive.content] = it.jsonObject.getValue("blob").jsonPrimitive.content }
                    json["applied"]?.jsonPrimitive?.long?.let { number ->
                        applied += number
                        waiting.removeAll { it.seq <= number }
                    }
                    // Out of order on purpose.
                    val ops = waiting.reversed().joinToString(",") { """{"seq":${it.seq},"blob":"${it.blob}"}""" }
                    """{"ops":[$ops],"connected":false}"""
                }
                method == "DELETE" -> ""
                else -> """{"connected":true}"""
            }
        }

        fun day(day: String) = ChatGptLinkCrypto.open(days.getValue(day), key, "lnk_1", "day:$day")
        fun ask(seq: Long, call: String) {
            waiting += ChatGptLinkServer.Op(seq, ChatGptLinkCrypto.seal(call, key, "lnk_1", "op:$seq"))
        }
    }

    private class Schedule : ChatGptLinkSchedule {
        val calls = CopyOnWriteArrayList<String>()
        override fun start() { calls += "start" }
        override fun stop() { calls += "stop" }
        override fun soon(delaySeconds: Long) { calls += "soon" }
    }

    private val server = Server()
    private val schedule = Schedule()
    @Volatile private var stored: String? = null

    private fun link(): ChatGptLink {
        // Only food and water are ever changed.
        val extra = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ComputerLinkPorts::class.java)) { _, method, _ -> error(method.name) }
        val ports = ChatGptLinkAppPorts(app) { app.foods.add(it) }
        return ChatGptLink(
            scope = scope, load = { stored }, save = { stored = it }, diary = { snapshot() }, diaryChanges = MutableSharedFlow<Unit>(),
            foods = ports::foodEntries,
            makeActions = { ComputerLinkActions(ports, extra as ComputerLinkPorts, catalog, RepoFiles.catalog) },
            schedule = schedule, server = ChatGptLinkServer(server), now = { app.instant }
        )
    }

    private fun run(test: suspend () -> Unit) = runBlocking { withTimeout(20_000) { test() } }

    @Test
    fun turningOnSendsNinetyDaysAndLaterOnlyWhatChanged() = run {
        app.foods += food("Porridge", "2026-10-16T08:15:00Z")
        val link = link()
        link.turnOn().join()
        assertEquals("K7MP4QXR", link.state.value.code?.code)
        assertTrue(link.state.value.isOn)
        assertEquals(90, server.days.size)
        assertTrue(server.day("2026-10-16").contains("Porridge"))
        // Only after the last day.
        assertEquals(listOf(0L), server.applied)
        assertEquals(3, server.calls.count { it.endsWith("/sync") })

        server.days.clear()
        assertTrue(link.sync())
        assertEquals("nothing changed", 3, server.calls.count { it.endsWith("/sync") })
        app.foods += food("Lunch", "2026-10-14T12:00:00Z")
        assertTrue(link.sync())
        assertEquals(setOf("2026-10-14"), server.days.keys)
    }

    @Test
    fun changesRunOnceInOrderAndKeepTheirIdsAlsoDuringAFast() = run {
        val link = link()
        link.turnOn().join()
        app.fasts += FastingSession(startedAt = app.instant.minusSeconds(3600), goalMinutes = 960)
        val eggs = UUID.randomUUID()
        val water = UUID.randomUUID()
        server.ask(1, """{"name":"log_meal","arguments":{"foods":[{"name":"Two eggs","calories":155,"protein_g":12.6,"carbs_g":1.1,"fat_g":10.6}],"meal":"breakfast","date":"2026-10-16","time":"08:15","entry_ids":["$eggs"]},"at":"2026-10-16T08:16:00Z"}""")
        server.ask(2, """{"name":"update_food_entry","arguments":{"entry_id":"$eggs","calories":160},"at":"2026-10-16T08:17:00Z"}""")
        server.ask(3, """{"name":"log_water","arguments":{"amount":300,"unit":"ml","date":"2026-10-15","time":"09:30","entry_id":"$water"},"at":"2026-10-16T08:18:00Z"}""")
        server.ask(4, """{"name":"delete_food_entry","arguments":{"entry_id":"${UUID.randomUUID()}"},"at":"2026-10-16T08:19:00Z"}""")
        server.ask(5, """{"name":"update_profile","arguments":{"field":"name","value":"X"},"at":"2026-10-16T08:20:00Z"}""")
        assertTrue(link.sync(gettingChanges = true))

        assertEquals(listOf(eggs), app.foods.map { it.id })
        assertEquals(160, app.foods.single().calories)
        assertEquals(Instant.parse("2026-10-16T08:15:00Z"), app.foods.single().timestamp)
        assertEquals(listOf(water to Instant.parse("2026-10-15T09:30:00Z")), app.water.map { it.id to it.date })
        assertEquals(5L, server.applied.last())
        assertTrue(server.day("2026-10-16").contains("$eggs"))
        assertEquals(
            listOf(ChatGptLinkChange.Kind.WATER, ChatGptLinkChange.Kind.UPDATED, ChatGptLinkChange.Kind.LOGGED),
            link.state.value.changes.map { it.kind }
        )

        // The same change under a new number, as after a crash before its number was saved.
        server.ask(6, """{"name":"log_meal","arguments":{"foods":[{"name":"Two eggs","calories":155,"protein_g":12.6,"carbs_g":1.1,"fat_g":10.6}],"date":"2026-10-16","time":"08:15","entry_ids":["$eggs"]},"at":"2026-10-16T08:16:00Z"}""")
        server.ask(7, """{"name":"log_water","arguments":{"amount":300,"unit":"ml","date":"2026-10-15","time":"09:30","entry_id":"$water"},"at":"2026-10-16T08:18:00Z"}""")
        assertTrue(link.sync(gettingChanges = true))
        assertEquals(1, app.foods.size)
        assertEquals(1, app.water.size)
        assertEquals(3, link.state.value.changes.size)

        // Deleted here since: a change that was applied never comes back.
        app.foods.clear()
        server.ask(1, """{"name":"log_meal","arguments":{}}""")
        val again = link()
        assertTrue(again.catchUp())
        assertTrue(app.foods.isEmpty())
        assertEquals(7L, server.applied.last())
    }

    @Test
    fun changesAreDroppedWhileTheyAreNotAllowed() = run {
        val link = link()
        link.turnOn().join()
        link.setWrites(false).join()
        server.ask(1, """{"name":"log_water","arguments":{"amount":300,"unit":"ml","date":"2026-10-16","time":"09:30","entry_id":"${UUID.randomUUID()}"}}""")
        assertTrue(link.sync(gettingChanges = true))
        assertTrue(app.water.isEmpty())
        assertEquals(1L, server.applied.last())
    }

    @Test
    fun turningOffOfflineIsImmediateAndTheDeletionIsRetried() = run {
        val link = link()
        link.turnOn().join()
        server.isOffline = true
        link.turnOff().join()
        assertFalse(link.state.value.isOn)
        assertTrue(schedule.calls.contains("stop"))
        assertFalse(link.catchUp())

        // Delete All Data empties the key store.
        stored = null
        link.saveAgain()
        val afterRestart = link()
        afterRestart.start()
        assertFalse(afterRestart.state.value.isOn)
        assertFalse(afterRestart.catchUp())
        server.isOffline = false
        server.calls.clear()
        assertTrue(afterRestart.catchUp())
        assertEquals(listOf("DELETE links/lnk_1"), server.calls)
        assertNull(stored)
        assertTrue(afterRestart.catchUp())
        assertEquals("nothing is left to do", 1, server.calls.size)
    }

    @Test
    fun itTurnsOffWhenTheServerNoLongerHasTheLink() = run {
        val link = link()
        link.turnOn().join()
        server.isGone = true
        assertTrue(link.sync(gettingChanges = true))
        assertFalse(link.state.value.isOn)
        assertNull(stored)
    }

    @Test
    fun nothingRunsWhileItIsOff() = run {
        val link = link()
        link.setOnScreen(true)
        link.state.first { it.isLoaded }
        link.setOnScreen(false)
        assertTrue(link.sync(gettingChanges = true))
        assertTrue(server.calls.isEmpty() && schedule.calls.isEmpty())

        server.isOffline = true
        link.turnOn().join()
        assertFalse(link.state.value.isOn)
        assertTrue(link.state.value.couldNotConnect)
        assertNull(stored)
    }
}
