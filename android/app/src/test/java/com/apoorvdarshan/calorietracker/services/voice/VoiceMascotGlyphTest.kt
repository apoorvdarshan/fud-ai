package com.apoorvdarshan.calorietracker.services.voice

import com.apoorvdarshan.calorietracker.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceMascotGlyphTest {
    @Test
    fun everyMascotHasItsOwnTileGlyphAndTheOrbKeepsItsOwn() {
        assertEquals(R.drawable.ic_voice_orb, VoiceMascot.ORB.glyph)
        val glyphs = VoiceMascot.entries.filter { it != VoiceMascot.ORB }.map { it.glyph }
        assertTrue(glyphs.none { it == 0 || it == R.drawable.ic_voice_orb })
        assertEquals(glyphs.size, glyphs.toSet().size)
    }

    @Test
    fun theTileStartsAsBruleeWhichIsTheDefaultMascot() {
        assertEquals(VoiceMascot.BRULEE, VoiceMascotPreferences().selected)
        assertEquals(R.drawable.ic_tile_mascot_brulee, VoiceMascotPreferences().selected.glyph)
    }
}
