package com.apoorvdarshan.calorietracker.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.FoodImageDecoder
import com.apoorvdarshan.calorietracker.services.ai.AnalysisProgressState
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.WaitingFactCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun AnalyzingOverlay(
    imageBytes: ByteArray? = null,
    progress: AnalysisProgressState? = null,
    onCancel: (() -> Unit)? = null
) {
    // Match iOS: an opaque analysis surface with progress, a fact, and Cancel.
    val bitmap by produceState<android.graphics.Bitmap?>(initialValue = null, imageBytes) {
        value = withContext(Dispatchers.IO) {
            // Skip overlay decode for huge cold-start imports so analysis isn't fighting the UI
            // for memory/CPU on the first scan after open.
            imageBytes?.takeIf { it.size <= 3_000_000 }?.let { FoodImageDecoder.decode(it, 720) }
        }
    }
    val context = LocalContext.current
    // Read the system animation setting once per overlay instead of on every tick.
    val animationsEnabled = remember(context) { systemAnimationsEnabled(context) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            // The overlay is a modal surface: a tap on an invisible part must not reach
            // the "+" button behind it and start a second analysis.
            .pointerInput(Unit) { detectTapGestures(onTap = {}) }
    ) {
        val previewSize = minOf(200.dp, maxHeight * 0.27f, (maxWidth - 48.dp).coerceAtLeast(0.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            // Keep the content centred while it fits and Cancel reachable by
            // scrolling when a photo or large text needs more space.
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 18.dp)
        ) {
            bitmap?.let { bmp ->
                androidx.compose.foundation.Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                    modifier = Modifier
                        .size(previewSize)
                        .clip(RoundedCornerShape(AppLayout.CardCorner))
                )
            }
            // A static icon replaces the spinner when the system turned animations off.
            AnalysisProgressIndicator(animate = animationsEnabled)
            // The stage line replaces the old static copy: it names what is happening
            // now (preparing, waiting for the provider, reading the response, checking
            // the data, or retrying with the backup model) and adds the elapsed time.
            if (progress != null) {
                AnalysisProgressView(progress)
            } else {
                // iOS uses two different copies depending on the input mode — photo flows
                // say "Analyzing your food..." while text/voice flows say
                // "Looking up nutrition..." (see ContentView.swift cases .analyzing /
                // .analyzingText). pendingImageBytes is the discriminator.
                Text(
                    if (imageBytes != null) stringResource(R.string.home_analyzing_food) else stringResource(R.string.home_looking_up_nutrition),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }
            WaitingFactCard()
            // A slow or stalled provider used to leave this screen up with no way out (#357).
            onCancel?.let { cancel ->
                SheetCancelButton(cancel)
            }
        }
    }
}
