package com.apoorvdarshan.calorietracker.models

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChallengeGroupInviteTest {
    private fun code(link: String): String? = URI(link).let {
        ChallengeGroupInvite.codeFrom(it.scheme, it.host, it.path, it.fragment)
    }

    @Test
    fun aCodeIsReadHoweverItIsTyped() {
        for (typed in listOf("ABCDEFGHJK", "abcde-fghjk", " ABCDE FGHJK ", "ab-cd ef–gh\u00A0jk")) {
            assertEquals(typed, "ABCDEFGHJK", ChallengeGroupInvite.normalizedCode(typed))
        }
        // Too short, too long, and the letters and numbers codes never have.
        for (typed in listOf("", "ABCDE", "ABCDEFGHJKM", "ABCDEFGHJ0", "ABCDEFGHJ1", "ABCDEFGHJI", "ABCDEFGHJL", "ABCDEFGHJO", "ÄBCDEFGHJK")) {
            assertNull(typed, ChallengeGroupInvite.normalizedCode(typed))
        }
        assertEquals("ABCDE-FGHJK", ChallengeGroupInvite.shown("ABCDEFGHJK"))
    }

    @Test
    fun inviteLinksOpenTheJoinScreenWithTheirCode() {
        assertEquals("https://www.fud-ai.app/join-challenge#ABCDEFGHJK", ChallengeGroupInvite.link("ABCDEFGHJK"))
        assertEquals("ABCDEFGHJK", code(ChallengeGroupInvite.link("ABCDEFGHJK")))
        assertEquals("ABCDEFGHJK", code("https://www.fud-ai.app/join-challenge/#abcde-fghjk"))
        assertEquals("ABCDEFGHJK", code("fudai://join-challenge#ABCDEFGHJK"))
        // Without a whole code the join screen is empty.
        for (link in listOf(
            "https://www.fud-ai.app/join-challenge",
            "https://www.fud-ai.app/join-challenge#",
            "https://www.fud-ai.app/join-challenge#ABC",
            "https://www.fud-ai.app/join-challenge?code=ABCDEFGHJK",
            "fudai://join-challenge",
            "fudai://join-challenge#ABCDEFGHJ0"
        )) assertEquals(link, "", code(link))
        for (link in listOf(
            "https://www.fud-ai.app/join-challenges#ABCDEFGHJK",
            "https://www.fud-ai.app/add-meal#ABCDEFGHJK",
            "https://example.com/join-challenge#ABCDEFGHJK",
            "http://www.fud-ai.app/join-challenge#ABCDEFGHJK",
            "fudai://add-meal#ABCDEFGHJK"
        )) assertNull(link, code(link))
    }

    @Test
    fun aPastedInviteLeavesItsCode() {
        val shared = "Join my group “Family” in Fud AI:\nhttps://www.fud-ai.app/join-challenge#ABCDEFGHJK\n\nOr enter this code: ABCDE-FGHJK"
        assertEquals("ABCDE-FGHJK", ChallengeGroupInvite.typed(shared))
        assertEquals("abcde", ChallengeGroupInvite.typed("abcde"))
        assertEquals("join-challenge#nope", ChallengeGroupInvite.typed("join-challenge#nope"))
    }

    @Test
    fun aNameIsOneToFortyCharacters() {
        assertEquals("Family", ChallengeGroupName.normalized("  Family "))
        assertEquals("🙂".repeat(40), ChallengeGroupName.normalized("🙂".repeat(40)))
        // Counted as the server does, which also decides about the words.
        assertEquals("Mum & Dad 💪", ChallengeGroupName.normalized("Mum  &\u00A0Dad 💪"))
        assertEquals("a".repeat(20) + " " + "b".repeat(19), ChallengeGroupName.normalized("a".repeat(20) + "   " + "b".repeat(19)))
        for (name in listOf("", "   ", "a".repeat(41))) assertNull(name, ChallengeGroupName.normalized(name))
    }
}
