package com.apoorvdarshan.calorietracker.ui.workouts

import android.content.res.Configuration
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.data.ExerciseItem
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class ExerciseLabelsTest {
    @Test fun localizedResourcesRankChineseNamesAndMetadata() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun labels(locale: Locale): ExerciseLabels {
            val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
            return ExerciseLabels.load(context.createConfigurationContext(config).resources)
        }
        val item = ExerciseItem("JM_Press", "JM Press", "Intermediate", emptyList(), "Push", "Compound",
            "Strength", "Barbell", listOf("Triceps"), emptyList(), emptyList())
        val chinese = labels(Locale.SIMPLIFIED_CHINESE)
        assertEquals("JM 推举", chinese.name(item.id, item.name))
        assertEquals(0, chinese.searchRank(item, "jm 推举"))
        assertEquals(4, chinese.searchRank(item, "杠铃"))
        assertEquals(item.name, labels(Locale.ENGLISH).name(item.id, item.name))
    }
}
