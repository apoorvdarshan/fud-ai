package com.apoorvdarshan.calorietracker.ui.home

import android.Manifest
import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.FoodSource
import com.apoorvdarshan.calorietracker.testing.FudAITestApplication
import com.apoorvdarshan.calorietracker.testing.FudAITestState
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on the disposable emulator configured by scripts/ci/run_food_camera_tests.sh. */
@RunWith(AndroidJUnit4::class)
class FoodCameraRegressionTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as FudAITestApplication
    private val prefs = app.container.prefs

    @Before fun reset() = FudAITestState.reset()

    @Test fun cameraReadsTheSameEanInManualAndAutomaticModes() {
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.CAMERA)
        runBlocking { prefs.setFudCameraBarcodeTipSeen() }
        val open = mutableStateOf(false)
        val scans = CopyOnWriteArrayList<String>()
        compose.setContent {
            if (open.value) {
                FoodCameraDialog(
                    prefs, barcodeAvailable = true,
                    onCapture = { error("Unexpected photo") },
                    onBarcode = { scans.add(it) },
                    onDismiss = { error("Unexpected dismissal") }
                )
            }
        }
        val barcode = app.getString(R.string.fud_camera_mode_barcode)
        compose.runOnIdle { open.value = true }
        compose.waitUntil(10_000) { compose.onAllNodesWithText(barcode).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(app.getString(R.string.fud_camera_mode_photo)).assertIsSelected()
        compose.runOnIdle { assertTrue(scans.isEmpty()) }
        compose.onNodeWithText(barcode).performClick()
        compose.waitUntil(30_000) { scans.isNotEmpty() }
        compose.runOnIdle {
            assertEquals(listOf("3017620422003"), scans)
            open.value = false
        }
        compose.waitForIdle()
        runBlocking { prefs.setAutoDetectBarcodes(true) }
        compose.runOnIdle { open.value = true }
        compose.waitUntil(30_000) { scans.size >= 2 }
        compose.onNodeWithText(barcode).assertDoesNotExist()
        compose.runOnIdle { assertEquals(listOf("3017620422003", "3017620422003"), scans) }
    }

    @Test fun largeDiaryAndPhotoCanBeAnalyzedAndLoggedOn128MiBHeap() {
        assertEquals(128L * 1024 * 1024, Runtime.getRuntime().maxMemory())
        MockWebServer().use { server ->
            val meal = """{"name":"Oats","calories":240,"protein":8,"carbs":43,"fat":4,"serving_size_grams":200,"ingredients":[],"unit_options":[]}"""
            server.enqueue(MockResponse().setBody(
                """{"choices":[{"finish_reason":"stop","message":{"content":${JSONObject.quote(meal)}}}]}"""
            ))
            server.start(java.net.InetAddress.getByName("127.0.0.1"), 0)
            runBlocking {
                prefs.switchPrimaryAIProvider(AIProvider.OLLAMA)
                prefs.setCustomBaseUrl(AIProvider.OLLAMA, "http://127.0.0.1:${server.port}/v1")
                prefs.setFoodEntries(List(2_200) { index ->
                    FoodEntry(
                        name = "Meal $index", calories = 360, protein = 5.0, carbs = 58.0, fat = 12.0,
                        timestamp = Instant.EPOCH.plusSeconds(index * 3600L), source = FoodSource.TEXT_INPUT,
                        customNote = "Oats, milk, almonds and banana. ".repeat(10)
                    )
                })
                val home = withContext(Dispatchers.Main) { HomeViewModel(app.container) }
                try {
                    withTimeout(60_000) {
                        // Keep screen and worker subscriptions alive across the draft and diary writes.
                        val readers = List(32) { PreferencesStore(app).foodEntries.stateIn(home.viewModelScope) }
                        val diary = prefs.foodEntries.first()
                        assertEquals(2_200, diary.size)
                        readers.forEach { assertSame(diary, it.value) }
                        val photo = largeJpeg()
                        withContext(Dispatchers.Main) { home.analyzePhotos(listOf(photo)) }
                        val review = home.ui.first { it.error != null || it.pendingDraftImageFilename != null }
                        assertNull(review.error)
                        assertEquals("Oats", review.pendingAnalysis?.name)
                        val request = requireNotNull(server.takeRequest(2, TimeUnit.SECONDS))
                        assertEquals("/v1/chat/completions", request.path)
                        val image = JSONObject(request.body.readUtf8()).getJSONArray("messages")
                            .getJSONObject(0).getJSONArray("content").getJSONObject(0)
                            .getJSONObject("image_url").getString("url")
                        assertTrue(image.startsWith("data:image/jpeg;base64,/9j/"))
                        withContext(Dispatchers.Main) { home.saveAnalysis() }
                        val saved = home.ui.first { !it.foodSaveInProgress }
                        assertNull(saved.error)
                        assertNull(saved.pendingAnalysis)
                        assertNull(prefs.pendingFoodAnalysisDraft.first())
                        val entries = prefs.foodEntries.first()
                        assertEquals(diary.size + 1, entries.size)
                        val logged = entries.single { it.name == "Oats" }
                        assertEquals(240, logged.calories)
                        assertEquals(FoodSource.SNAP_FOOD, logged.source)
                        assertEquals(review.pendingDraftImageFilename, logged.imageFilename)
                        assertTrue(app.container.imageStore.file(requireNotNull(logged.imageFilename)).length() > 0)
                        readers.forEach { assertSame(entries, it.first { list -> list.size == entries.size }) }
                    }
                } finally {
                    home.viewModelScope.cancel()
                    app.container.imageStore.clearAll()
                    prefs.clearAll()
                }
            }
        }
    }

    // Deterministic high-detail pixels keep the JPEG large without checking in a multi-MB file.
    private fun largeJpeg(): ByteArray {
        val image = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888)
        try {
            val random = Random(829)
            val row = IntArray(image.width)
            repeat(image.height) { y ->
                for (x in row.indices) row[x] = random.nextInt() or 0xff000000.toInt()
                image.setPixels(row, 0, row.size, 0, y, row.size, 1)
            }
            val bytes = ByteArrayOutputStream()
            check(image.compress(Bitmap.CompressFormat.JPEG, 75, bytes))
            check(bytes.size() >= 6_700_000)
            return bytes.toByteArray()
        } finally {
            image.recycle()
        }
    }
}