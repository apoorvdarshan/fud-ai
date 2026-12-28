package com.apoorvdarshan.calorietracker.widget

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.apoorvdarshan.calorietracker.AppLocalization
import com.apoorvdarshan.calorietracker.MainActivity
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.HomeTopNutrient
import com.apoorvdarshan.calorietracker.models.WidgetNutrient
import com.apoorvdarshan.calorietracker.models.WidgetSnapshot
import com.apoorvdarshan.calorietracker.ui.util.valueWithUnit
import kotlin.math.ceil

/** Up to 8 nutrients picked in Nutrition Details, as a list. Mirrors iOS `NutrientsWidget`. */
class NutrientsAppWidget : FudGlanceAppWidget() {

    // Exact so LocalSize reports the real widget dimensions (see CalorieAppWidget).
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshots = storedSnapshots(context)
        val initial = snapshots.current()
        provideContent {
            GlanceTheme {
                val stored = snapshots.latest(initial)
                // A new day starts at 0 with the same nutrients, before the app wrote it.
                NutrientsWidgetContent(
                    stored?.let { if (it.isStale) it.emptyForToday() else it } ?: WidgetSnapshot.empty()
                )
            }
        }
    }
}

class NutrientsWidgetReceiver : FudGlanceAppWidgetReceiver() {
    override val glanceAppWidget = NutrientsAppWidget()
}

@Composable
internal fun NutrientsWidgetContent(snapshot: WidgetSnapshot) {
    val context = LocalContext.current
    val localized = AppLocalization.context(context)
    val size = LocalSize.current
    val rows = snapshot.listedNutrients.map { nutrient ->
        NutrientLine(
            nutrient = nutrient,
            // In the language of today, also when the snapshot was written in another one.
            name = HomeTopNutrient.fromStorageKey(nutrient.id)?.let { localized.getString(it.displayNameRes) } ?: nutrient.label,
            amount = nutrient.amountText(nutrient.value),
            rest = if (nutrient.goal > 0) {
                " / " + localized.valueWithUnit(nutrient.amountText(nutrient.goal), nutrient.unit)
            } else {
                // Only the unit, with the space the language puts before it.
                localized.valueWithUnit("", nutrient.unit).ifBlank { nutrient.unit }
            }
        )
    }
    val title = localized.getString(R.string.widget_nutrients_label)
    val plan = NutrientsWidgetLayout.plan(
        widthDp = size.width.value - 2 * PADDING,
        heightDp = size.height.value - 2 * PADDING,
        lines = rows,
        title = title,
        text = WidgetTextMeasure(context.resources)
    )

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(WidgetTheme.backgroundProvider)
            .cornerRadius(22.dp)
            .padding(PADDING.dp)
            .clickable(actionStartActivity<MainActivity>()),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            if (plan.showsTitle) {
                Text(
                    text = title,
                    style = TextStyle(
                        color = WidgetTheme.secondaryTextProvider,
                        fontWeight = FontWeight.Medium,
                        fontSize = NutrientsWidgetLayout.TITLE_SP.sp
                    ),
                    maxLines = 1
                )
            }
            rows.take(plan.count).chunked(plan.columns).forEachIndexed { index, pair ->
                // Glance keeps at most ten children of a column, so the space between is padding.
                val above = if (index > 0) plan.gapDp else if (plan.showsTitle) NutrientsWidgetLayout.TITLE_GAP else 0f
                Row(modifier = GlanceModifier.fillMaxWidth().padding(top = above.dp)) {
                    pair.forEachIndexed { column, line ->
                        if (column > 0) Spacer(modifier = GlanceModifier.width(NutrientsWidgetLayout.COLUMN_GAP.dp))
                        Box(modifier = GlanceModifier.defaultWeight()) { NutrientLineCell(line, snapshot, plan) }
                    }
                    repeat(plan.columns - pair.size) {
                        Spacer(modifier = GlanceModifier.width(NutrientsWidgetLayout.COLUMN_GAP.dp))
                        Box(modifier = GlanceModifier.defaultWeight()) {}
                    }
                }
            }
        }
    }
}

/** Name, amount of goal, and a thin bar. Without a goal the bar's space stays empty. */
@Composable
private fun NutrientLineCell(line: NutrientLine, snapshot: WidgetSnapshot, plan: NutrientsWidgetLayout) {
    val nutrient = line.nutrient
    Column(modifier = GlanceModifier.fillMaxWidth()) {
        val name = @Composable { modifier: GlanceModifier ->
            Text(
                text = line.name,
                style = TextStyle(
                    color = WidgetTheme.primaryTextProvider,
                    fontWeight = FontWeight.Medium,
                    fontSize = plan.nameSp.sp
                ),
                maxLines = 1,
                modifier = modifier
            )
        }
        val amount = @Composable {
            Text(
                text = line.amount,
                style = TextStyle(
                    color = WidgetTheme.primaryTextProvider,
                    fontWeight = FontWeight.Bold,
                    fontSize = plan.textSp.sp
                ),
                maxLines = 1
            )
            Text(
                text = line.rest,
                style = TextStyle(color = WidgetTheme.secondaryTextProvider, fontSize = plan.restSp.sp),
                maxLines = 1
            )
        }
        if (plan.stacked) {
            name(GlanceModifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.Bottom) { amount() }
        } else {
            Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                name(GlanceModifier.defaultWeight())
                amount()
            }
        }
        Spacer(modifier = GlanceModifier.height(NutrientsWidgetLayout.BAR_GAP.dp))
        if (nutrient.goal > 0) {
            val density = Resources.getSystem().displayMetrics.density
            Image(
                provider = ImageProvider(
                    slantedBarBitmap(
                        widthPx = (plan.cellWidthDp * density).toInt(),
                        heightPx = (NutrientsWidgetLayout.BAR_HEIGHT * density).toInt(),
                        progress = nutrient.progress.toFloat(),
                        startRgb = WidgetTheme.themeStart(nutrient.colorStartHex ?: snapshot.themeStartHex),
                        endRgb = WidgetTheme.themeEnd(nutrient.colorEndHex ?: snapshot.themeEndHex),
                        count = if (plan.cellWidthDp >= 180) 20 else 10,
                        gapPx = 2 * density
                    )
                ),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier.fillMaxWidth().height(NutrientsWidgetLayout.BAR_HEIGHT.dp)
            )
        } else {
            Spacer(modifier = GlanceModifier.height(NutrientsWidgetLayout.BAR_HEIGHT.dp))
        }
    }
}

private const val PADDING = 14f

/** One nutrient's texts: "Protein", "84" and " / 150g". */
internal data class NutrientLine(val nutrient: WidgetNutrient, val name: String, val amount: String, val rest: String)

/** Sizes of a line of text in dp at a font size in sp, with the user's text size applied. */
internal interface WidgetText {
    fun width(text: String, sp: Int, bold: Boolean): Float
    fun height(text: String, sp: Int, bold: Boolean): Float
}

private class WidgetTextMeasure(resources: Resources) : WidgetText {
    private val metrics = resources.displayMetrics

    private fun paint(sp: Int, bold: Boolean) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp.toFloat(), metrics)
        // Medium names are measured as bold, which is never narrower.
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    override fun width(text: String, sp: Int, bold: Boolean): Float = ceil(paint(sp, bold).measureText(text)) / metrics.density

    /** Through a layout like the launcher's text view, because Hindi and Arabic letters are taller. */
    override fun height(text: String, sp: Int, bold: Boolean): Float =
        StaticLayout.Builder.obtain(text, 0, text.length, paint(sp, bold), Int.MAX_VALUE / 2)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(true)
            .apply { if (android.os.Build.VERSION.SDK_INT >= 28) setUseLineSpacingFromFallbacks(true) }
            .build().height / metrics.density
}

/**
 * How the widget lists its nutrients: as many as fit, in order, without cutting a text. Two columns
 * when the widget is wide, one when it is narrow or tall. For long names the text gets smaller, then
 * every amount moves below its name. All names have one size, so the rows line up.
 */
internal data class NutrientsWidgetLayout(
    val columns: Int,
    val count: Int,
    val stacked: Boolean,
    val textSp: Int,
    val nameSp: Int,
    val cellWidthDp: Float,
    val gapDp: Float,
    val showsTitle: Boolean
) {
    val restSp: Int get() = restSp(textSp)

    companion object {
        const val COLUMN_GAP = 14f
        const val BAR_GAP = 3f
        const val BAR_HEIGHT = 5f
        const val TITLE_SP = 12
        const val TITLE_GAP = 8f
        private const val WIDE = 220f
        private const val TALL = 210f
        private const val MIN_GAP = 5f
        private const val MAX_GAP = 14f
        /** Between a name and its amount on one line. */
        private const val NAME_GAP = 6f
        private const val SMALLEST_NAME_SP = 9
        /** How much smaller than usual the names may be next to their amounts. */
        private const val NAME_SHRINK_SP = 2
        private val TEXT_SIZES = listOf(15, 14, 13, 12, 11)

        private fun nameSp(textSp: Int) = textSp - 1
        private fun restSp(textSp: Int) = (textSp - 3).coerceAtLeast(9)

        /** [widthDp] and [heightDp] are the space inside the widget's padding. */
        fun plan(widthDp: Float, heightDp: Float, lines: List<NutrientLine>, title: String, text: WidgetText): NutrientsWidgetLayout {
            val prefersTwo = widthDp >= WIDE && heightDp < TALL
            val columnChoices = when {
                widthDp < WIDE -> listOf(1)
                prefersTwo -> listOf(2, 1)
                else -> listOf(1, 2)
            }
            // Most nutrients first; between equals the earlier choice, so the better looking one.
            val choices = columnChoices.flatMap { columns ->
                listOf(false, true).flatMap { stacked ->
                    TEXT_SIZES.mapNotNull { size -> choice(columns, stacked, size, widthDp, heightDp, lines, text) }
                }
            }
            val best = choices.maxByOrNull { it.count }
                // Smaller than any launcher allows, or enormous text: show the first one anyway.
                ?: NutrientsWidgetLayout(1, 1, true, TEXT_SIZES.last(), SMALLEST_NAME_SP, widthDp, 0f, false)
            return best.spread(heightDp, lines, title, text)
        }

        private fun choice(
            columns: Int, stacked: Boolean, textSp: Int, widthDp: Float, heightDp: Float,
            lines: List<NutrientLine>, text: WidgetText
        ): NutrientsWidgetLayout? {
            val cell = (widthDp - (columns - 1) * COLUMN_GAP) / columns
            val rowHeight = rowHeight(lines, stacked, textSp, text)
            val rows = ((heightDp + MIN_GAP) / (rowHeight + MIN_GAP)).toInt()
            val count = minOf(lines.size, rows * columns)
            if (count == 0) return null
            var nameSp = nameSp(textSp)
            val smallest = (nameSp - NAME_SHRINK_SP).coerceAtLeast(SMALLEST_NAME_SP)
            for (line in lines.take(count)) {
                val amount = text.width(line.amount, textSp, bold = true) + text.width(line.rest, restSp(textSp), bold = false)
                val room = if (stacked) cell else cell - amount - NAME_GAP
                if (amount > cell) return null
                nameSp = (nameSp downTo smallest).firstOrNull { text.width(line.name, it, bold = true) <= room } ?: return null
            }
            return NutrientsWidgetLayout(columns, count, stacked, textSp, nameSp, cell, MIN_GAP, false)
        }

        private fun rowHeight(lines: List<NutrientLine>, stacked: Boolean, textSp: Int, text: WidgetText): Float {
            val name = lines.maxOf { text.height(it.name, nameSp(textSp), bold = true) }
            val amount = lines.maxOf { text.height(it.amount + it.rest, textSp, bold = true) }
            return (if (stacked) name + amount else maxOf(name, amount)) + BAR_GAP + BAR_HEIGHT
        }

        /** The title of a one-column list where there is room for it, and the rest between the rows. */
        private fun NutrientsWidgetLayout.spread(
            heightDp: Float, lines: List<NutrientLine>, title: String, text: WidgetText
        ): NutrientsWidgetLayout {
            val rows = (count + columns - 1) / columns
            val left = heightDp - rows * rowHeight(lines, stacked, textSp, text)
            val header = text.height(title, TITLE_SP, bold = true) + TITLE_GAP
            val titled = columns == 1 && heightDp >= TALL && left - header >= (rows - 1) * MIN_GAP &&
                text.width(title, TITLE_SP, bold = true) <= cellWidthDp
            val gap = if (rows > 1) (left - (if (titled) header else 0f)) / (rows - 1) else 0f
            return copy(gapDp = gap.coerceIn(0f, MAX_GAP), showsTitle = titled)
        }
    }
}
