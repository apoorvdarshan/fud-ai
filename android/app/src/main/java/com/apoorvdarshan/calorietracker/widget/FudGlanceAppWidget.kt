package com.apoorvdarshan.calorietracker.widget

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.WidgetSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first

/** Shared error handling for every Fud AI home-screen widget. */
abstract class FudGlanceAppWidget : GlanceAppWidget(R.layout.widget_initial_fallback) {
    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable
    ) {
        Log.e(TAG, "Widget composition failed for appWidgetId=$appWidgetId", throwable)
        super.onCompositionError(context, glanceId, appWidgetId, throwable)
    }

    /** The snapshot the app last wrote; null when there is none or it can't be read. */
    protected fun storedSnapshots(context: Context): Flow<WidgetSnapshot?> =
        PreferencesStore(context).widgetSnapshot.catch { emit(null) }

    /** Read before the first frame. A failed read must not leave the widget on its loading layout. */
    protected suspend fun Flow<WidgetSnapshot?>.current(): WidgetSnapshot? = runCatching { first() }.getOrNull()

    /**
     * Glance keeps a widget's session for a while and only recomposes it on an update, so a
     * snapshot written in that time has to be followed here to show at once.
     */
    @Composable
    protected fun Flow<WidgetSnapshot?>.latest(initial: WidgetSnapshot?): WidgetSnapshot? {
        val snapshots = remember { this }
        return snapshots.collectAsState(initial).value
    }

    private companion object {
        const val TAG = "FudAIWidget"
    }
}
