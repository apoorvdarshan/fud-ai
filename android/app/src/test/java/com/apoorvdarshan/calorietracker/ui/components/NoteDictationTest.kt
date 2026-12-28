package com.apoorvdarshan.calorietracker.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class NoteDictationTest {
    @Test
    fun `an empty box gets just the words`() =
        assertEquals("half the rice", appendDictation("", " half the rice\n"))

    @Test
    fun `words follow the text after one space`() =
        assertEquals("No sauce, half the rice", appendDictation("No sauce,", "half the rice"))

    @Test
    fun `no second space after one that is already there`() =
        assertEquals("No sauce, half the rice", appendDictation("No sauce, ", "half the rice"))

    @Test
    fun `a new line stays the start of the line`() =
        assertEquals("No sauce\nhalf the rice", appendDictation("No sauce\n", "half the rice"))

    @Test
    fun `nothing heard leaves the text alone`() =
        assertEquals("No sauce ", appendDictation("No sauce ", "  "))

    @Test
    fun `long text is kept whole`() {
        val note = "a".repeat(20_000)
        assertEquals("$note rice", appendDictation(note, "rice"))
    }
}
