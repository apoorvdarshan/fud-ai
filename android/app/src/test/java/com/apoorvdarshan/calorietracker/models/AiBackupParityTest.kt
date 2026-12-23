package com.apoorvdarshan.calorietracker.models

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.apoorvdarshan.calorietracker.SharedExample
import com.apoorvdarshan.calorietracker.data.AiModelGroup
import com.apoorvdarshan.calorietracker.data.AiModelSettings
import com.apoorvdarshan.calorietracker.rows
import com.apoorvdarshan.calorietracker.services.ai.AiError
import com.apoorvdarshan.calorietracker.services.ai.AiErrorKind
import com.apoorvdarshan.calorietracker.services.ai.AiLimitHelp
import com.apoorvdarshan.calorietracker.sharedName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** shared/ai-backups/examples.json, for the rules in its README. */
class AiBackupParityTest {
    private val shared = SharedExample.load("ai-backups")

    private fun SharedExample.backup() = AiBackup(this[0].string, this[1].string, this[2].string)
    private fun SharedExample.ids(key: String) = optional(key)?.strings.orEmpty()

    @Test
    fun plansMatchSharedExamples() {
        for (row in shared.rows("plans")) {
            fun candidate(model: SharedExample): AiBackupPlan.Candidate {
                val provider = model[0].string
                val onPhone = provider in row.ids("notHere")
                return AiBackupPlan.Candidate(
                    provider, model[1].string, model[2].string,
                    isKnown = provider !in row.ids("unknown"), hasKey = provider !in row.ids("noKey"),
                    runsHere = !onPhone, needsServer = !onPhone, photoLimit = row.optional("limits")?.optional(provider)?.int
                )
            }
            val name = row["name"].string
            val primary = candidate(row["primary"])
            val backups = row["backups"].list.map(::candidate)
            val photos = row["photos"].int
            assertEquals(name, row["skipped"].list.map { it.orNull?.string }, AiBackupPlan.skips(primary, backups, photos).map { it?.sharedName })
            assertEquals(name, row["tries"].list.map { it.int }, AiBackupPlan.tries(primary, backups, photos))
        }
        for (row in shared.rows("photoLimits")) {
            assertEquals("$row", row["limit"].int, AiBackupPlan.photoLimit(row["primary"].orNull?.int, row["backups"].list.map { it.orNull?.int }))
        }
    }

    @Test
    fun retriesMatchSharedExamples() {
        for (row in shared.rows("retries")) {
            val waits = row["waits"].list.map { it.int.toLong() }.toLongArray()
            assertEquals(
                "$row", row["wait"].orNull?.int?.toLong(),
                AiBackupPlan.retryWait(row["status"].int, row["attempt"].int, row["moreLeft"].bool, waits)
            )
        }
    }

    @Test
    fun runsMatchSharedExamples() = runBlocking {
        class UnreadablePhoto : Exception()
        for (row in shared.rows("runs")) {
            val name = row["name"].string
            val answers = row["answers"].strings
            val moreLeft = mutableListOf<Boolean>()
            val result = try {
                AiBackupPlan.run(answers, stops = { it is UnreadablePhoto }) { index, answer ->
                    assertEquals(name, moreLeft.size, index)
                    moreLeft += AiBackupPlan.moreLeft()
                    when (answer) {
                        "good" -> answer
                        "cancel" -> throw CancellationException()
                        "photo" -> throw UnreadablePhoto()
                        else -> error(answer)
                    }
                }
            } catch (error: AiBackupPlan.AllFailed) {
                assertEquals(name, answers.size, error.errors.size)
                "failed"
            } catch (_: CancellationException) {
                "cancelled"
            } catch (_: UnreadablePhoto) {
                "photo"
            }
            assertEquals(name, row["result"].string, result)
            assertEquals(name, row["tried"].int, moreLeft.size)
            assertEquals(name, moreLeft.indices.map { it < answers.lastIndex }, moreLeft)
        }
        for (row in shared.rows("reasons")) {
            assertEquals("$row", row["shown"].int, AiBackupPlan.reasonToShow(row["vague"].list.map { it.bool }, row["onPhone"].bool))
        }
    }

    /** A request that ignored the cancel and failed some other way must not start the next backup. */
    @Test
    fun cancelStopsEvenWhenTheRequestFailsDifferently() = runBlocking {
        var tried = 0
        coroutineScope {
            launch {
                AiBackupPlan.run(listOf(1, 2, 3)) { _, _ ->
                    tried++
                    this@launch.cancel()
                    withContext(NonCancellable) { error("failed anyway") }
                }
            }
        }
        assertEquals(1, tried)
    }

    @Test
    fun savedListsMatchSharedExamples() {
        for (row in shared.rows("saved")) {
            val name = row["name"].string
            val list = AiBackupList.decode(row["text"].orNull?.string)
            assertEquals(name, row["list"].orNull?.list?.map { it.backup() }, list)
            if (list != null) assertEquals(name, list, AiBackupList.decode(AiBackupList.encode(list)))
        }
        val ids = mapOf("gemini" to AIProvider.GEMINI.name)
        for (row in shared.rows("moves")) {
            val list = AiBackupList.moved(
                row["on"].bool, row["provider"].orNull?.string?.let { ids[it] ?: it }, row["model"].orNull?.string,
                row["server"].orNull?.string, row["sharedServer"].orNull?.string
            )
            assertEquals(row["name"].string, row["list"].list.map { it.backup() }.map { it.copy(provider = ids[it.provider] ?: it.provider) }, list)
        }
        for (row in shared.rows("cleaned")) {
            val list = AiBackupList.cleaned(row["list"].list.map { it.backup() }) { entry ->
                entry.copy(model = row["replace"].optional(entry.model)?.string ?: entry.model).takeIf { it.provider !in row["remove"].strings }
            }
            assertEquals(row["name"].string, row["result"].list.map { it.backup() }, list)
        }
        for (row in shared.rows("orders")) {
            fun entries(key: String) = row[key].strings.map { AiBackup(it, "") }
            val list = AiBackupList.replacingShown(entries("list"), entries("shown")) { it.provider in row["unknown"].strings }
            assertEquals("$row", entries("result"), list)
        }
    }

    @Test
    fun textMatchesSharedExamples() {
        for (row in shared.rows("texts")) {
            val prefs = mutablePreferencesOf(
                booleanPreferencesKey("separateTextProviderEnabled") to row["ownMain"].bool,
                booleanPreferencesKey("textAIFallbackEnabled") to row["ownBackup"].bool
            )
            if (row["savedList"].bool) prefs[stringPreferencesKey("textAIBackups")] = "[]"
            assertEquals(row["name"].string, row["same"].bool, AiModelSettings.textUsesPhotoModels(prefs))
            AiModelSettings.moveBackupsToLists(prefs) { true }
            assertEquals(row["name"].string, row["same"].bool, AiModelSettings.textUsesPhotoModels(prefs))
        }
    }

    @Test
    fun limitsMatchSharedExamples() {
        for (row in shared.rows("limits")) {
            val kind = AiErrorKind.valueOf(row["reason"].string.uppercase())
            for (group in AiModelGroup.entries) {
                val help = AiLimitHelp.ways(AiError.Failure(kind), group, row["hosted"].bool, row["plan"].bool, row["canBuy"].bool)
                assertEquals("$row", row["offers"].strings, help?.let { listOfNotNull("backup", it.hosted?.sharedName) }.orEmpty())
                if (help != null) assertEquals(group, help.group)
            }
        }
        // Fud AI's own limits have their own screens.
        for (kind in listOf(AiErrorKind.HOSTED_QUOTA_EXCEEDED, AiErrorKind.HOSTED_RATE_LIMITED)) {
            assertNull(AiLimitHelp.ways(AiError.Hosted(kind), AiModelGroup.PHOTOS, isHosted = false, hasPlan = false, canBuyPlans = true))
        }
    }
}
