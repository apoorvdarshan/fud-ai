package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.data.AiModelGroup
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsAnchorTest {
    @get:Rule val compose = createComposeRule()

    private fun open(target: SettingsTarget) = compose.setContent {
        CompositionLocalProvider(LocalSettingsTarget provides target) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                repeat(20) { Text("Backup $it", Modifier.height(72.dp)) }
                Text(
                    "Add Backup",
                    Modifier.height(56.dp).settingsAnchor(
                        AiModelGroup.PHOTOS.backupsTarget, below = (LocalConfiguration.current.screenHeightDp / 2).dp
                    )
                )
                repeat(20) { Text("Row $it", Modifier.height(72.dp)) }
            }
        }
    }

    @Test
    fun aRowFarDownThePageOpensNearTheMiddle() {
        open(SettingsTarget.PHOTO_BACKUPS)
        val row = compose.onNodeWithText("Add Backup").assertIsDisplayed().getUnclippedBoundsInRoot()
        val middle = (row.top + row.bottom) / 2 / compose.onRoot().getUnclippedBoundsInRoot().bottom
        assertTrue("$middle", middle in 0.25f..0.65f)
    }

    @Test
    fun anyOtherWayThePageStartsAtTheTop() {
        open(SettingsTarget.TOP)
        compose.onNodeWithText("Backup 0").assertIsDisplayed()
    }
}
