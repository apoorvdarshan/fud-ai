package com.apoorvdarshan.calorietracker.debug

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.models.ChallengeGroup
import com.apoorvdarshan.calorietracker.models.ChallengeGroupLeaderboard
import com.apoorvdarshan.calorietracker.models.ChallengeGroupMember
import com.apoorvdarshan.calorietracker.models.ChallengeGroupPreview
import com.apoorvdarshan.calorietracker.models.EnergyUnit
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeAggregate
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeCategory
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboard
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeLeaderboardRow
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePoints
import com.apoorvdarshan.calorietracker.models.WeeklyChallengePublicProfile
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeSocialPlatform
import com.apoorvdarshan.calorietracker.models.WeeklyChallengeWeek
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeAggregator
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeDayScore
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeInputs
import com.apoorvdarshan.calorietracker.services.challenge.WeeklyChallengeWeekScore
import com.apoorvdarshan.calorietracker.ui.components.LocalEnergyUnit
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeGroupDialog
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeGroupDialogActions
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeGroupDialogs
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeGroupsActions
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeGroupsError
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeGroupsUiState
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeProfileDialog
import com.apoorvdarshan.calorietracker.ui.progress.ChallengeSide
import com.apoorvdarshan.calorietracker.ui.progress.WeeklyChallengeActions
import com.apoorvdarshan.calorietracker.ui.progress.WeeklyChallengePage
import com.apoorvdarshan.calorietracker.ui.progress.WeeklyChallengeUiError
import com.apoorvdarshan.calorietracker.ui.progress.WeeklyChallengeUiState
import com.apoorvdarshan.calorietracker.ui.theme.FudAITheme
import java.time.LocalDate

/**
 * ADB-only: the Weekly Challenge page with sample people, all made up. Draws the page from a fixed
 * state, so nothing is read from or written to the device, and nothing reaches the server. Compiled
 * into the debug APK only, absent from release builds.
 *
 *   adb shell am start -n com.apoorvdarshan.calorietracker.debug/com.apoorvdarshan.calorietracker.debug.ChallengePreviewActivity --es state fourth
 *
 * state: fourth (4th of 26), first, page2 (23rd of 26, second page), unranked, lastweek, join,
 * monday (nobody ranked yet), offline, deleting, notpublic, signup (from Groups); --ez kj true shows kJ
 * Private groups: groups (the list), nogroups, group (as its owner), member, groupoffline, and a dialog
 * on the group: create, joincode, joinfound, codeerror, leavegroup, removemember
 */
class ChallengePreviewActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val state = intent.getStringExtra("state") ?: "fourth"
        val energy = if (intent.getBooleanExtra("kj", false)) EnergyUnit.KJ else EnergyUnit.KCAL
        setContent {
            FudAITheme {
                CompositionLocalProvider(LocalEnergyUnit provides energy) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        var lastWeek by remember { mutableStateOf(state == "lastweek") }
                        var category by remember { mutableStateOf(WeeklyChallengeCategory.OVERALL) }
                        var page by remember { mutableStateOf(if (state == "page2") 1 else 0) }
                        var explains by remember { mutableStateOf(false) }
                        var countsHealth by remember { mutableStateOf(false) }
                        var joining by remember { mutableStateOf(state == "signup") }
                        val sampleGroups = remember { sampleGroups(state) }
                        var side by remember {
                            mutableStateOf(if (sampleGroups == null) ChallengeSide.PUBLIC else ChallengeSide.GROUPS)
                        }
                        var groups by remember { mutableStateOf(sampleGroups ?: ChallengeGroupsUiState(loaded = true)) }
                        WeeklyChallengePage(
                            ui = sample(state, lastWeek, category, page).let {
                                it.copy(
                                    explainsPoints = explains,
                                    inputs = it.inputs.copy(countHealthWorkouts = countsHealth)
                                )
                            },
                            actions = WeeklyChallengeActions(
                                showLastWeek = { lastWeek = it; page = 0 },
                                selectCategory = { category = it; page = 0 },
                                selectPage = { page = it },
                                togglePoints = { explains = !explains },
                                countHealthWorkouts = { countsHealth = it },
                                join = { joining = true }
                            ),
                            topInset = 40.dp,
                            side = side,
                            onSide = { side = it },
                            groups = groups,
                            groupsActions = ChallengeGroupsActions(
                                open = { groups = groups.copy(openGroupId = it) },
                                close = { groups = groups.copy(openGroupId = null) },
                                showLastWeek = { groups = groups.copy(showsLastWeek = it) },
                                show = { groups = groups.copy(dialog = it, dialogError = null) }
                            )
                        )
                        ChallengeGroupDialogs(
                            groups,
                            ChallengeGroupDialogActions(dismiss = { groups = groups.copy(dialog = null) })
                        )
                        if (joining) {
                            ChallengeProfileDialog(
                                null, false, null, publicByDefault = state != "signup", onDismiss = { joining = false }, onSubmit = { _, _, _, _, _, _ -> joining = false }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun sample(state: String, lastWeek: Boolean, category: WeeklyChallengeCategory, page: Int): WeeklyChallengeUiState {
        val monday = WeeklyChallengeWeek.startFor(LocalDate.now())
        val today = if (state == "monday") monday else monday.plusDays(3)
        val nothing = state == "unranked" || state == "notpublic" || state == "monday"
        val week = week(monday, when {
            nothing -> emptyList()
            state == "page2" -> listOf(day(0, 0, 0, false, 0), day(0, 0, 0, false, 0), day(0, 0, 0, false, 0), day(2, 1_640, 82, false, 1_200))
            else -> listOf(day(2, 2_010, 118, true, 2_000), day(4, 2_190, 126, true, 1_500), day(3, 1_960, 104, true, 2_100), day(2, 1_640, 82, false, 1_200))
        })
        val before = week(monday.minusWeeks(1), List(7) { day(it % 4, 1_500 + it * 130, 60 + it * 12, it % 3 == 0, 700 + it * 260) })
        val viewerRank = when {
            nothing && !lastWeek -> null
            lastWeek -> 5
            state == "first" -> 1
            state == "page2" -> 23
            else -> 4
        }
        val people = if (state == "monday" && !lastWeek) emptyList() else people(viewerRank, category, lastWeek, (if (lastWeek) before else week).points)
        val viewer = people.firstOrNull { it.isViewer }
        fun board(page: Int) = WeeklyChallengeLeaderboard(
            weekStart = monday.toString(), category = category, updatedAt = "", scoring = WeeklyChallengeLeaderboard.POINTS,
            rankings = people.drop(page * 20).take(20), viewer = viewer, offset = page * 20, totalCount = people.size,
            ahead = viewer?.rank?.let { people.getOrNull(it - 2) }, behind = viewer?.rank?.let { people.getOrNull(it) }
        )
        return WeeklyChallengeUiState(
            loaded = true, today = today, showsLastWeek = lastWeek, category = category,
            inputs = WeeklyChallengeInputs(
                healthConnected = true, calorieGoal = 2_000, proteinGoal = 120,
                waterTrackingEnabled = state != "first", waterGoalMl = 2_000
            ),
            thisWeek = week, lastWeek = before,
            profile = if (state == "join" || state == "deleting") null else WeeklyChallengePublicProfile("sample-viewer", "Sam Sample", publicLeaderboard = state != "notpublic"),
            overall = board(0), firstPage = board(0), board = board(page), page = page,
            blockedParticipants = if (state == "first") mapOf("sample-blocked" to "Blocked Sample") else emptyMap(),
            lastUpdatedEpochMillis = System.currentTimeMillis(),
            isOffline = state == "offline", error = if (state == "offline") WeeklyChallengeUiError.NETWORK else null,
            pendingRemoteDeletion = state == "deleting"
        )
    }

    /** Null for the states of the public side. */
    private fun sampleGroups(state: String): ChallengeGroupsUiState? {
        if (state !in setOf(
                "groups", "nogroups", "group", "member", "groupoffline", "create", "joincode", "joinfound", "codeerror",
                "leavegroup", "removemember"
            )
        ) return null
        val owns = state != "member"
        val family = ChallengeGroup("sample-1", "Family 💪", "ABCDEFGHJK", memberCount = 5, isOwner = owns, viewerRank = 2)
        val groups = listOf(
            family,
            ChallengeGroup("sample-2", "Lunch & learn at the Kreuzberg office", "KMNPQRSTVW", memberCount = 50, viewerRank = 31),
            ChallengeGroup("sample-3", "Just me", "XYZ2345678", isOwner = true)
        )
        fun member(id: String, name: String, rank: Int?, points: Int, owner: Boolean = false) = ChallengeGroupMember(
            id, name, isViewer = id == "sample-viewer", isOwner = owner, rank = rank, totalPoints = points,
            points = WeeklyChallengePoints(nutrition = points)
        )
        val members = listOf(
            member("sample-a", "Theo K.", 1, 412, owner = !owns),
            member("sample-viewer", "Sam Sample", 2, 388, owner = owns),
            member("sample-b", "Alexandria Isabella Montgomery-Fairweather", 3, 240),
            member("sample-c", "Noor", 4, 96),
            member("sample-d", "Wren", null, 0)
        )
        val monday = WeeklyChallengeWeek.startFor(LocalDate.now())
        val opens = state !in setOf("groups", "nogroups", "create", "joincode", "joinfound", "codeerror")
        return ChallengeGroupsUiState(
            loaded = true, isJoined = true, today = monday.plusDays(3), hasList = true,
            groups = if (state == "nogroups") emptyList() else groups,
            openGroupId = "sample-1".takeIf { opens },
            board = ChallengeGroupLeaderboard(family, monday.toString(), members = members).takeIf { opens },
            isOffline = state == "groupoffline",
            dialog = when (state) {
                "create" -> ChallengeGroupDialog.Create
                "joincode" -> ChallengeGroupDialog.Join()
                "joinfound", "codeerror" -> ChallengeGroupDialog.Join("ABCDEFGHJK")
                "leavegroup" -> ChallengeGroupDialog.Leave(family)
                "removemember" -> ChallengeGroupDialog.Remove(family, members[3])
                else -> null
            },
            dialogError = if (state == "codeerror") ChallengeGroupsError.CODE else null,
            preview = if (state == "joinfound") "ABCDEFGHJK" to ChallengeGroupPreview("Family 💪", 5) else null
        )
    }

    private fun day(foods: Int, kcal: Long, protein: Long, workout: Boolean, water: Long) = WeeklyChallengeDayScore(
        date = LocalDate.EPOCH, foodsLogged = foods, calories = if (foods == 0) 0 else kcal,
        protein = if (foods == 0) 0 else protein, workedOut = workout, waterMl = water,
        points = WeeklyChallengeAggregator.dayPoints(foods, kcal, 2_000, protein, 120, workout, water, 2_000)
    )

    private fun day(foods: Int, kcal: Int, protein: Int, workout: Boolean, water: Int) =
        day(foods, kcal.toLong(), protein.toLong(), workout, water.toLong())

    private fun week(monday: LocalDate, logged: List<WeeklyChallengeDayScore>): WeeklyChallengeWeekScore {
        val days = (0..6).map { (logged.getOrNull(it) ?: WeeklyChallengeDayScore(monday)).copy(date = monday.plusDays(it.toLong())) }
        return WeeklyChallengeWeekScore(
            days,
            WeeklyChallengeAggregate.empty(monday).copy(points = days.fold(WeeklyChallengePoints()) { sum, day -> sum + day.points })
        )
    }

    private fun people(
        viewerRank: Int?, category: WeeklyChallengeCategory, lastWeek: Boolean, own: WeeklyChallengePoints
    ): List<WeeklyChallengeLeaderboardRow> {
        val names = listOf(
            "Anna", "Theo K.", "Marisol", "Ines Bergström", "Noor", "Alexandria Isabella Montgomery-Fairweather", "Jonas",
            "Priya S.", "Wren", "Olu A.", "Mika", "Dario", "Lotte van D.", "Ravi", "Suki", "Emre", "Halima", "Piet", "Yara",
            "Colm", "Fern", "Teo", "Bo", "Agnes", "Ikram", "Zed"
        )
        fun made(index: Int): WeeklyChallengePoints {
            val food = (4 - index / 7).coerceAtLeast(1)
            return WeeklyChallengePoints(
                activity = (3 - index / 6).coerceAtLeast(0) * 25,
                nutrition = (food * 39 - index * 3).coerceAtLeast(6),
                consistency = food * 20,
                hydration = (56 - index * 5).coerceAtLeast(0)
            )
        }
        // The others are moved up or down so the device's own week fits its place.
        val shift = if (viewerRank == null) 0 else own.total - made(viewerRank - 1).total
        return List(26) { index ->
            val rank = index + 1
            val food = (4 - index / 7).coerceAtLeast(1)
            val isViewer = rank == viewerRank
            val points = if (isViewer) own else made(index).let { it.copy(nutrition = (it.nutrition + shift).coerceAtLeast(1)) }
            WeeklyChallengeLeaderboardRow(
                rank = rank, participantId = if (isViewer) "sample-viewer" else "sample-$rank",
                displayName = if (isViewer) "Sam Sample" else names[index],
                socialPlatform = when { isViewer || index % 3 != 0 -> null; index % 2 == 0 -> WeeklyChallengeSocialPlatform.X; else -> WeeklyChallengeSocialPlatform.INSTAGRAM },
                socialHandle = if (isViewer || index % 3 != 0) null else "sample_${names[index].take(5).trim().lowercase()}",
                score = points.of(category), overallPoints = points.total, activityDays = points.activity / 25, nutritionDays = food,
                consistencyDays = food, hydrationDays = 0, activityKcal = 0, isViewer = isViewer, points = points,
                totalPoints = points.total,
                previousRank = if (category == WeeklyChallengeCategory.OVERALL && !lastWeek) rank + listOf(2, 0, 1, 2, -1, 0, -3)[index % 7] else null
            )
        }.filter { it.score > 0 }
    }
}
