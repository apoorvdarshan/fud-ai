package com.apoorvdarshan.calorietracker.models

import java.text.Normalizer
import java.util.Locale
import kotlinx.serialization.Serializable

/** A private weekly leaderboard the person is in. See shared/challenge/GROUPS.md. */
@Serializable
data class ChallengeGroup(
    val groupId: String,
    val name: String,
    val code: String,
    val memberCount: Int = 1,
    val isOwner: Boolean = false,
    val joinedAt: String = "",
    /** The person's place in the current week; null with no points. */
    val viewerRank: Int? = null
)

@Serializable
data class ChallengeGroupMember(
    val participantId: String,
    val displayName: String,
    val isViewer: Boolean = false,
    val isOwner: Boolean = false,
    /** Null with no points. */
    val rank: Int? = null,
    val totalPoints: Int = 0,
    val points: WeeklyChallengePoints = WeeklyChallengePoints()
) {
    /** The same row as on the public leaderboard, which also says what a report is about. */
    fun row(): WeeklyChallengeLeaderboardRow = WeeklyChallengeLeaderboardRow(
        rank = rank, participantId = participantId, displayName = displayName,
        score = totalPoints, overallPoints = totalPoints,
        activityDays = 0, nutritionDays = 0, consistencyDays = 0, hydrationDays = 0, activityKcal = 0,
        isViewer = isViewer, points = points, totalPoints = totalPoints
    )
}

@Serializable
data class ChallengeGroupLeaderboard(
    val group: ChallengeGroup,
    val weekStart: String,
    val updatedAt: String = "",
    val members: List<ChallengeGroupMember> = emptyList()
)

/** What a code leads to, before joining. */
@Serializable
data class ChallengeGroupPreview(
    val name: String,
    val memberCount: Int = 1,
    val alreadyMember: Boolean = false
)

object ChallengeGroupName {
    const val MAX_LENGTH = 40

    private val whitespace = Regex("[\\p{Z}\\s]+")

    /** What to send, or null when it is empty or too long. The server decides about everything else. */
    fun normalized(value: String): String? =
        Normalizer.normalize(value, Normalizer.Form.NFKC).replace(whitespace, " ").trim()
            .takeIf { it.codePointCount(0, it.length) in 1..MAX_LENGTH }
}

/** Invite codes and the links that carry them. */
object ChallengeGroupInvite {
    const val HOST = "www.fud-ai.app"
    const val PATH = "/join-challenge"
    private const val APP_HOST = "join-challenge"
    private val code = Regex("[ABCDEFGHJKMNPQRSTVWXYZ23456789]{10}")
    private val dropped = Regex("[\\s\\p{Z}\\p{Pd}]+")
    private val linkInText = Regex("join-challenge/?#([^\\s]+)", RegexOption.IGNORE_CASE)

    /** The code as the server wants it, or null when [input] isn't one. */
    fun normalizedCode(input: String): String? =
        input.replace(dropped, "").uppercase(Locale.ROOT).takeIf(code::matches)

    /** ABCDE-FGHJK, as people read it. */
    fun shown(code: String): String = if (code.length == 10) "${code.take(5)}-${code.drop(5)}" else code

    /** The code is in the fragment, which browsers keep to themselves. */
    fun link(code: String): String = "https://$HOST$PATH#$code"

    /**
     * The code in a link that opened the app, or null when the link isn't an invite. A missing or
     * malformed code is empty, which opens the empty join screen.
     */
    fun codeFrom(scheme: String?, host: String?, path: String?, fragment: String?): String? {
        val isInvite = when (scheme) {
            "https" -> (host == HOST || host == "fud-ai.app") && path?.removeSuffix("/") == PATH
            "fudai" -> host == APP_HOST
            else -> false
        }
        return if (isInvite) fragment?.let(::normalizedCode).orEmpty() else null
    }

    /** A pasted invite leaves only its code in the field. */
    fun typed(input: String): String =
        linkInText.find(input)?.let { normalizedCode(it.groupValues[1]) }?.let(::shown) ?: input
}
