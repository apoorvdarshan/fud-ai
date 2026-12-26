package com.apoorvdarshan.calorietracker.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.lifecycleScope
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.data.PreferencesStore
import com.apoorvdarshan.calorietracker.models.FoodLogMethod
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.theme.AppThemeColor
import com.apoorvdarshan.calorietracker.ui.theme.FudAITheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Asks which way of logging a Log Food widget opens, when it is added and when it is edited. */
class LogFoodWidgetActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        // Leaving without a choice adds no widget.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        val owner = AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider
        if (owner?.packageName != packageName || owner.className != LogFoodWidgetReceiver::class.java.name) {
            finish()
            return
        }
        enableEdgeToEdge()
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@LogFoodWidgetActivity).getGlanceIdBy(widgetId)
            val prefs = PreferencesStore(applicationContext)
            val appearance = prefs.appearanceMode.first()
            val themeColor = AppThemeColor.fromKey(prefs.appThemeColor.first())
            val stored = getAppWidgetState(this@LogFoodWidgetActivity, PreferencesGlanceStateDefinition, glanceId)[
                LogFoodAppWidget.METHOD_KEY
            ]
            setContent {
                val dark = when (appearance) {
                    "light" -> false
                    "dark", "darkGray" -> true
                    else -> isSystemInDarkTheme()
                }
                FudAITheme(darkTheme = dark, themeColor = themeColor, grayDarkTheme = appearance == "darkGray") {
                    MethodList(selected = stored?.let(LogFoodAppWidget::method)) { save(widgetId, glanceId, it) }
                }
            }
        }
    }

    private fun save(widgetId: Int, glanceId: GlanceId, method: FoodLogMethod) {
        lifecycleScope.launch {
            updateAppWidgetState(this@LogFoodWidgetActivity, glanceId) {
                it[LogFoodAppWidget.METHOD_KEY] = method.storageKey
            }
            LogFoodAppWidget().update(this@LogFoodWidgetActivity, glanceId)
            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        }
    }
}

@Composable
private fun MethodList(selected: FoodLogMethod?, onSelect: (FoodLogMethod) -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            Text(stringResource(R.string.widget_log_food_label), fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
            Text(
                stringResource(R.string.widget_log_food_choose),
                Modifier.padding(top = 6.dp, bottom = 14.dp),
                fontSize = 15.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LogFoodAppWidget.METHODS.forEach { method ->
                Row(
                    Modifier.fillMaxWidth()
                        .semantics { this.selected = method == selected }
                        .clickable(role = Role.Button) { onSelect(method) }
                        .heightIn(min = 56.dp).padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(method.icon, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(24.dp))
                    Text(stringResource(method.titleRes), Modifier.weight(1f), fontSize = 17.sp, lineHeight = 22.sp)
                    if (method == selected) Icon(Icons.Filled.Check, contentDescription = null, tint = AppColors.Calorie)
                }
            }
        }
    }
}
