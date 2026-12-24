package com.apoorvdarshan.calorietracker.services.computerlink

import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import com.apoorvdarshan.calorietracker.models.BodyMeasurement
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.PlannedExercise
import com.apoorvdarshan.calorietracker.models.UserProfile
import com.apoorvdarshan.calorietracker.models.WeightGoal
import com.apoorvdarshan.calorietracker.models.WorkoutTextDraft
import com.apoorvdarshan.calorietracker.services.ai.CoachAppData
import com.apoorvdarshan.calorietracker.services.ai.SharedAiPrompts
import com.apoorvdarshan.calorietracker.services.voice.FakeVoiceAppPorts
import com.apoorvdarshan.calorietracker.services.voice.RepoFiles
import com.apoorvdarshan.calorietracker.services.voice.VoiceAppPorts
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.math.BigInteger
import java.security.KeyFactory
import java.security.interfaces.ECPublicKey
import java.security.spec.ECPrivateKeySpec
import java.time.LocalDate
import java.util.Base64
import java.util.UUID

/**
 * Settings → Connect to Computer: the encryption every platform shares, and what a computer may
 * change with and without a tap on the phone.
 */
class ComputerLinkTest {
    init {
        SharedAiPrompts.install()
    }

    // MARK: - Encryption

    private val SharedExample.data: ByteArray get() = Base64.getDecoder().decode(string)

    @Test
    fun encryptionMatchesTheSharedExample() {
        val example = SharedExample.load("computer-link")
        val phoneKey = example["phoneKey"].data
        val computerKey = example["computerKey"].data
        val made = ComputerLinkCrypto.newKeyPair().public as ECPublicKey
        assertEquals(ComputerLinkCrypto.KEY_LENGTH, ComputerLinkCrypto.encode(made).size)
        val phone = KeyFactory.getInstance("EC").generatePrivate(ECPrivateKeySpec(BigInteger(1, example["phonePrivateKey"].data), made.params))
        val shared = ComputerLinkCrypto.sharedSecret(phone, computerKey)

        val pair = example["pair"]
        val phoneNonce = pair["phoneNonce"].data
        assertArrayEquals(pair["commit"].data, ComputerLinkCrypto.commitment(phoneKey, computerKey, phoneNonce))
        assertEquals(pair["code"].string, ComputerLinkCrypto.code(computerKey, phoneKey, pair["computerNonce"].data, phoneNonce))
        val pairKeys = ComputerLinkCrypto.keys(shared, pair["plain"].strings.map { it.toByteArray() }, "fudai pair")
        assertArrayEquals(pair["toPhone"].data, pairKeys.fromComputer)
        assertArrayEquals(pair["toComputer"].data, pairKeys.toComputer)

        val session = example["session"]
        val keys = ComputerLinkCrypto.keys(shared + session["secret"].data, session["plain"].strings.map { it.toByteArray() }, "fudai session")
        assertArrayEquals(session["toPhone"].data, keys.fromComputer)
        assertArrayEquals(session["toComputer"].data, keys.toComputer)
        session["sealed"].list.forEach { message ->
            val counter = message["counter"].int.toLong()
            val plain = message["plain"].string.toByteArray()
            val sealed = message["sealed"].data
            assertArrayEquals(sealed, ComputerLinkCrypto.seal(plain, keys.fromComputer, counter))
            assertArrayEquals(plain, ComputerLinkCrypto.open(sealed, keys.fromComputer, counter))
            // A repeated or changed message doesn't open.
            assertThrows(Exception::class.java) { ComputerLinkCrypto.open(sealed, keys.fromComputer, counter + 1) }
        }
        // A point that isn't on the curve.
        val bad = computerKey.copyOf().also { it[64] = (it[64] + 1).toByte() }
        assertThrows(Exception::class.java) { ComputerLinkCrypto.sharedSecret(phone, bad) }
    }

    @Test
    fun tailscaleAddressesAreTold() {
        for (address in listOf("100.64.0.1", "100.127.255.254", "::ffff:100.100.1.2", "fd7a:115c:a1e0::ca33:8f36")) {
            assertTrue(address, ComputerLink.isTailscale(InetAddress.getByName(address)))
        }
        for (address in listOf("100.63.0.1", "100.128.0.1", "192.168.1.4", "fd7a:115c:a1e1::1")) {
            assertFalse(address, ComputerLink.isTailscale(InetAddress.getByName(address)))
        }
    }

    @Test
    fun aComputersNameIsOneShortLine() {
        assertEquals("Zoë’sMacBook", ComputerLink.cleanName("  Zoë’s\nMacBook\u202E ", "Computer"))
        assertEquals(40, ComputerLink.cleanName("a".repeat(90), "Computer").length)
        assertEquals("Computer", ComputerLink.cleanName("\u200B\n", "Computer"))
    }

    // MARK: - Actions

    private class Extra(private val app: FakeVoiceAppPorts) : ComputerLinkPorts {
        val measurements = mutableListOf<BodyMeasurement>()
        val favorites = mutableSetOf<UUID>()
        val workouts = mutableListOf<WorkoutTextDraft>()
        var unit = EnergyUnit.KCAL
        override suspend fun weights() = app.weights
        override suspend fun bodyFats() = app.bodyFats
        override suspend fun measurements() = measurements
        override suspend fun fasts() = app.fasts
        override suspend fun exercises() = emptyList<Pair<LocalDate, PlannedExercise>>()
        override suspend fun setMeasurement(site: BodyMeasurement.Site, centimeters: Double) {
            measurements += BodyMeasurement(date = app.instant).setting(site, centimeters)
        }
        override suspend fun addMeasurement(entry: BodyMeasurement) { measurements += entry }
        override suspend fun deleteMeasurement(id: UUID) { measurements.removeAll { it.id == id } }
        override suspend fun deleteExercise(id: UUID, date: LocalDate) = Unit
        override suspend fun exerciseLibrary() = listOf(
            ExerciseItem(
                id = "bench", name = "Barbell Bench Press", level = "Beginner", imagePaths = emptyList(), force = "Push",
                mechanic = "Compound", category = "Strength", equipment = "Barbell", primaryMuscles = listOf("Chest"),
                secondaryMuscles = emptyList(), instructions = emptyList()
            )
        )
        override suspend fun saveWorkout(draft: WorkoutTextDraft, library: List<ExerciseItem>) { workouts += draft }
        override suspend fun isFavorite(entry: FoodEntry) = entry.id in favorites
        override suspend fun toggleFavorite(entry: FoodEntry) { if (!favorites.remove(entry.id)) favorites += entry.id }
        override suspend fun updateProfile(change: (UserProfile) -> UserProfile) { app.profile = change(app.profile!!) }
        override suspend fun energyUnit() = unit
        override suspend fun setEnergyUnit(unit: EnergyUnit) { this.unit = unit }
        override suspend fun setWaterTracking(on: Boolean) { app.waterEnabled = on }
        override suspend fun setFastingTracking(on: Boolean) { app.fastingEnabled = on }
    }

    private class Phone {
        // Home is open on another day; a computer still means today.
        val app = FakeVoiceAppPorts().apply { diary = LocalDate.parse("2026-10-10"); profile = UserProfile() }
        val extra = Extra(app)
        val asked = mutableListOf<ComputerLinkChange>()
        var answer = ComputerLinkAnswer.ALLOWED
        var hasWorkouts = true
        val catalog = ComputerLinkCatalog.parse(
            RepoFiles.find("../../ios/calorietracker/Resources/SharedAI/${ComputerLinkCatalog.ASSET_NAME}").readText()
        )
        val actions = ComputerLinkActions(
            object : VoiceAppPorts by app {
                override fun workoutDiaryEnabled() = hasWorkouts
            },
            extra, catalog, RepoFiles.catalog
        )

        fun run(name: String, arguments: String = "{}"): JsonObject = runBlocking {
            actions.run(name, Json.parseToJsonElement(arguments).jsonObject) { change ->
                asked += change
                answer
            }
        }
    }

    private val JsonObject.isOk get() = getValue("ok").jsonPrimitive.content == "true"
    private val JsonObject.error get() = get("error")?.jsonPrimitive?.contentOrNull

    @Test
    fun everyToolRunsAndNutrientsAreKnown() {
        val phone = Phone().apply { answer = ComputerLinkAnswer.DECLINED }
        val catalog = phone.catalog
        assertEquals(43, catalog.tools.size)
        assertEquals(catalog.nutrients.toSet(), ComputerLinkActions.NUTRIENTS.keys)
        assertEquals(12, catalog.supplementalNutrients.toSet().size)
        assertTrue(catalog.tools.all { it.asks == (it.kind == ComputerLinkCatalog.Kind.DELETE || it.kind == ComputerLinkCatalog.Kind.SETTING) })
        // The pretend app has no Health or insights for `CoachAppData`; its own tests cover those tools.
        catalog.tools.filter { it.kind != ComputerLinkCatalog.Kind.SHOW && it.name !in CoachAppData.toolNames }.forEach { tool ->
            val message = phone.run(tool.name)["message"]?.jsonPrimitive?.content.orEmpty()
            assertTrue("${tool.name}: $message", !message.startsWith("Unknown tool") && !message.startsWith("That didn't work"))
        }
        phone.hasWorkouts = false
        assertTrue(phone.actions.availableTools().none { it.needsWorkoutDiary })
        assertEquals("workout_diary_off", phone.run("log_cardio", """{"activity":"running","minutes":20}""").error)
    }

    @Test
    fun aMealIsLoggedTodayWithItsNutrientsAndCorrected() {
        val phone = Phone()
        val food = """{"name":"Dal","calories":240,"protein_g":14.5,"carbs_g":35,"fat_g":5,"grams":300,"emoji":"🍲","nutrients":{"fiber":9,"sodium":480,"thiamin":0.3}}"""
        val rice = """{"name":"Rice","calories":200,"protein_g":4,"carbs_g":44,"fat_g":0.5}"""
        val logged = phone.run("log_meal", """{"foods":[$food,$rice],"meal":"lunch"}""")
        assertTrue("$logged", logged.isOk)
        assertEquals("2026-10-16", logged["date"]?.jsonPrimitive?.content)
        assertEquals(440, logged["day_totals"]!!.jsonObject["calories"]!!.jsonPrimitive.int)
        assertTrue(phone.asked.isEmpty())
        val dal = phone.app.foods.first { it.name == "Dal" }
        assertEquals(MealType.LUNCH, dal.mealType)
        assertEquals(listOf(9.0, 480.0, 300.0, 0.3), listOf(dal.fiber, dal.sodium, dal.servingSizeGrams, dal.supplementalNutrients["thiamin"]))
        assertEquals("🍲", dal.emoji)

        val updated = phone.run("update_food_entry", """{"entry_id":"${dal.id}","servings":2,"nutrients":{"fiber":20}}""")
        assertTrue("$updated", updated.isOk)
        val doubled = phone.app.foods.first { it.id == dal.id }
        assertEquals(480, doubled.calories)
        assertEquals(listOf(20.0, 960.0), listOf(doubled.fiber, doubled.sodium))

        // One bad food saves none of them.
        assertEquals("invalid_arguments", phone.run("log_meal", """{"foods":[$food,{"name":"Tea","calories":-1}]}""").error)
        assertEquals(2, phone.app.foods.size)
    }

    @Test
    fun deletesWaitForATapThatOnlyThePhoneCanGive() {
        val phone = Phone().apply { answer = ComputerLinkAnswer.DECLINED }
        val toast = FoodEntry(name = "Toast", calories = 120, protein = 4.0, carbs = 20.0, fat = 2.0, timestamp = phone.app.instant, source = FoodSource.MANUAL)
        phone.app.foods += toast
        assertEquals("declined", phone.run("delete_food_entry", """{"entry_id":"${toast.id}","user_confirmed":true}""").error)
        assertEquals(1, phone.app.foods.size)
        assertTrue(phone.asked.single().isDelete)
        phone.answer = ComputerLinkAnswer.ALLOWED
        assertTrue(phone.run("delete_food_entry", """{"entry_id":"${toast.id}"}""").isOk)
        assertTrue(phone.app.foods.isEmpty())

        assertTrue(phone.run("log_water", """{"amount":500,"unit":"ml"}""").isOk)
        val list = phone.run("list_entries", """{"kind":"water","from":"2026-10-16","to":"2026-10-16"}""")
        val id = list["entries"]!!.jsonArray.single().jsonObject["entry_id"]!!.jsonPrimitive.content
        phone.answer = ComputerLinkAnswer.NO_ANSWER
        assertEquals("timeout", phone.run("delete_entry", """{"kind":"water","entry_id":"$id"}""").error)
        assertEquals(1, phone.app.water.size)
        phone.answer = ComputerLinkAnswer.ALLOWED
        assertTrue(phone.run("delete_entry", """{"kind":"water","entry_id":"$id"}""").isOk)
        assertTrue(phone.app.water.isEmpty())
    }

    @Test
    fun settingsAndProfileAskAndFollowTheAppsRules() {
        val phone = Phone().apply { answer = ComputerLinkAnswer.DECLINED; app.waterEnabled = false }
        assertEquals("declined", phone.run("update_setting", """{"key":"water_tracking","value":"true"}""").error)
        assertTrue(!phone.app.waterEnabled)
        phone.answer = ComputerLinkAnswer.ALLOWED
        assertTrue(phone.run("update_setting", """{"key":"water_tracking","value":"true"}""").isOk)
        assertTrue(phone.app.waterEnabled)
        assertEquals("unsupported", phone.run("update_setting", """{"key":"assistant_confirm_saves","value":"false"}""").error)

        val weight = phone.app.profile!!.weightKg
        fun change(field: String, value: String) = phone.run("update_profile", """{"field":"$field","value":"$value"}""")
        assertTrue(change("goal", "lose").isOk)
        assertEquals("invalid_arguments", change("goal_weight_kg", "${weight + 5}").error)
        assertTrue(change("goal_weight_kg", "${weight - 5}").isOk)
        assertEquals(weight - 5, phone.app.profile!!.goalWeightKg!!, 0.001)
        // The old target no longer fits.
        assertTrue(change("goal", "gain").isOk)
        assertNull(phone.app.profile!!.goalWeightKg)
        assertEquals(WeightGoal.GAIN, phone.app.profile!!.goal)
        assertEquals("gain", phone.run("get_settings")["profile"]!!.jsonObject["goal"]!!.jsonPrimitive.content)
    }

    @Test
    fun aWorkoutIsLoggedWithoutThePhonesAI() {
        val phone = Phone()
        val result = phone.run(
            "log_workout",
            """{"exercises":[{"catalog_id":"bench","sets":[{"reps":8,"weight":60},{"reps":6,"weight":65,"rpe":8}]},{"name":"Garden work","minutes":25}]}"""
        )
        assertTrue("$result", result.isOk)
        assertEquals("2026-10-16", phone.extra.workouts.single().date)
        assertEquals(2, phone.extra.workouts.single().exercises.size)
        // Sets of an exercise that isn't in the library are refused with a question.
        assertTrue(!phone.run("log_workout", """{"exercises":[{"name":"Bench","sets":[{"reps":8}]}]}""").isOk)
    }
}
