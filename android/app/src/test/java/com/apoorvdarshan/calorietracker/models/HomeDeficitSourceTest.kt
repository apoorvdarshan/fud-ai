package com.apoorvdarshan.calorietracker.models

import com.apoorvdarshan.calorietracker.backup.CloudBackupPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeDeficitSourceTest {
    @Test
    fun `the stored values are the iPhone's, ours first`() {
        assertEquals(listOf("estimated", "burned", "hidden"), HomeDeficitSource.entries.map { it.storageValue })
        for (source in HomeDeficitSource.entries) assertEquals(source, HomeDeficitSource.fromStorage(source.storageValue))
    }

    @Test
    fun `a missing or unknown value is the estimate`() {
        for (value in listOf(null, "", "Burned", "measured")) {
            assertEquals(HomeDeficitSource.ESTIMATED, HomeDeficitSource.fromStorage(value))
        }
    }

    @Test
    fun `the choice is part of a cloud backup`() {
        assertFalse("homeDeficitSource" in CloudBackupPolicy.excludedKeys)
    }
}
