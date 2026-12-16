package com.apoorvdarshan.calorietracker.ui.wrapped

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Constraints
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.services.wrapped.Personality
import com.apoorvdarshan.calorietracker.services.wrapped.RhythmBadge
import com.apoorvdarshan.calorietracker.services.wrapped.WeightTrend
import com.apoorvdarshan.calorietracker.services.wrapped.Wrapped2026
import com.apoorvdarshan.calorietracker.services.wrapped.WrappedCard
import kotlinx.coroutines.delay
import java.time.Month
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToLong
import kotlin.math.sin

private val White80 = Color.White.copy(alpha = 0.8f)
private val White65 = Color.White.copy(alpha = 0.65f)

private val Headline = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp)
private val Title = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 27.sp)
private val Body = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 23.sp)
private val Small = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 19.sp)

/**
 * One Wrapped card, full bleed. In [export] it is drawn for the saved image: no motion, and the
 * "Fud AI Wrapped 2026 · fud-ai.app" footer at the bottom instead of the story buttons.
 */
@Composable
internal fun WrappedCardView(
    card: WrappedCard,
    data: WrappedData,
    animate: Boolean,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    export: Boolean = false
) {
    val palette = WrappedPalettes.forCard(card)
    Box(modifier.fillMaxSize().background(palette.base)) {
        WrappedBackdrop(palette, animate)
        CardDecor(card, palette, animate)
        if (card == WrappedCard.SUMMARY) Confetti(animate, count = 44)
        BoxWithConstraints(Modifier.fillMaxSize().padding(contentPadding)) {
            val minHeight = maxHeight
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState(), enabled = !export)) {
                Column(
                    Modifier.fillMaxWidth().heightIn(min = minHeight).padding(horizontal = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CardContent(card, data, animate, export, palette)
                }
            }
        }
        if (export && card != WrappedCard.SUMMARY) ExportFooter(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp))
    }
}

@Composable
private fun ExportFooter(modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Image(
            painter = painterResource(R.drawable.ic_logo),
            contentDescription = null,
            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(6.dp))
        )
        BasicText(
            stringResource(R.string.wrapped_footer),
            style = TextStyle(color = White80, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.5.sp)
        )
    }
}

@Composable
private fun BoxScope.CardDecor(card: WrappedCard, palette: WrappedPalette, animate: Boolean) {
    when (card) {
        WrappedCard.INTRO -> BasicText(
            "2026",
            modifier = Modifier.align(Alignment.Center).graphicsLayer { rotationZ = -14f; alpha = 0.09f },
            style = TextStyle(color = Color.White, fontWeight = FontWeight.Black, fontSize = 190.sp, letterSpacing = (-8).sp),
            maxLines = 1,
            softWrap = false
        )
        WrappedCard.FOOD -> FloatingEmojis(listOf("🍕", "🥑", "🍜", "🍓", "🥐", "🍕"), animate)
        WrappedCard.TOP_FOODS -> FloatingEmojis(listOf("⭐", "✨", "⭐", "✨"), animate, alpha = 0.16f)
        WrappedCard.BEYOND -> Waves(palette, animate, Modifier.align(Alignment.BottomCenter))
        WrappedCard.PERSONALITY -> FloatingEmojis(listOf("✨", "💫", "✨", "⭐", "💫"), animate, alpha = 0.16f)
        else -> Unit
    }
}

@Composable
private fun ColumnScope.CardContent(card: WrappedCard, data: WrappedData, animate: Boolean, export: Boolean, palette: WrappedPalette) {
    val format = rememberWrappedFormat()
    val stats = data.stats
    val accent = Brush.linearGradient(listOf(Color.White, palette.first.mixWithWhite(0.35f)))
    val energySymbol = stringResource(data.energyUnit.symbolRes)
    when (card) {
        WrappedCard.INTRO -> {
            Reveal(0, animate) { Kicker(stringResource(R.string.wrapped_intro_kicker)) }
            BouncingMascot(animate, 190.dp)
            Reveal(1, animate) { FitText(stringResource(R.string.wrapped_intro_title).replace("Fud AI", "Fud\u00A0AI"), Headline.copy(fontSize = 40.sp, lineHeight = 44.sp), maxLines = 3) }
            Reveal(2, animate) { FitText(stringResource(R.string.wrapped_intro_body), Title, color = White80) }
            if (!export) Reveal(4, animate) { TapHint(animate) }
        }

        WrappedCard.LOGS -> {
            Reveal(0, animate) { Kicker(stringResource(R.string.wrapped_logs_kicker)) }
            val days = rememberCountUp(stats.daysLogged.toLong(), animate)
            Reveal(1, animate) { BigNumber(format.int(days), brush = accent, maxSize = 128.sp) }
            Reveal(2, animate) { FitText(pluralStringResource(R.plurals.wrapped_days_unit, stats.daysLogged), Headline) }
            Reveal(3, animate) { Pill(pluralStringResource(R.plurals.wrapped_meals_logged, stats.meals, format.int(stats.meals))) }
            Reveal(4, animate) { MonthBars(stats.daysPerMonth, palette, animate, format) }
            Reveal(5, animate) {
                FitText(stringResource(R.string.wrapped_days_percent, format.percent(stats.percentOfDays)), Body, color = White80, maxLines = 3)
            }
            val streak = stats.longestStreak
            if (stats.showsStreak && streak != null) {
                Reveal(6, animate, Modifier.fillMaxWidth()) {
                    FactTile(
                        emoji = "🔥",
                        title = pluralStringResource(R.plurals.wrapped_streak_days, streak.days, format.int(streak.days)),
                        detail = stringResource(R.string.wrapped_streak_title) + " · " +
                            stringResource(R.string.wrapped_date_range, format.date(streak.start), format.date(streak.end))
                    )
                }
            }
        }

        WrappedCard.FOOD -> {
            Reveal(0, animate) { Kicker(stringResource(R.string.wrapped_food_kicker)) }
            val proteinTotal = stats.totalProteinGrams
            if (stats.totalKcal > 0) {
                val displayed = data.energyUnit.displayAmount(stats.totalKcal.toDouble()).roundToLong()
                val value = rememberCountUp(displayed, animate)
                Reveal(1, animate) { BigNumber(format.int(value), brush = accent) }
                Reveal(2, animate) { FitText(energySymbol, Headline.copy(fontSize = 34.sp)) }
                Reveal(3, animate) { PizzaRow(stats.pizzas, animate) }
                Reveal(4, animate) {
                    val pizzas = stats.pizzas.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    FitText(pluralStringResource(R.plurals.wrapped_energy_pizzas, pizzas, format.int(stats.pizzas)), Title, maxLines = 3)
                }
                Reveal(5, animate) {
                    val perPizza = data.energyUnit.displayAmount(Wrapped2026.KCAL_PER_PIZZA.toDouble()).roundToLong()
                    FitText(stringResource(R.string.wrapped_energy_pizza_note, format.int(perPizza) + " " + energySymbol), Small, color = White65)
                }
                if (proteinTotal > 0) {
                    Reveal(6, animate, Modifier.fillMaxWidth()) {
                        FactTile(
                            emoji = "💪",
                            title = stringResource(R.string.wrapped_protein_total, format.int(proteinTotal)),
                            detail = stringResource(R.string.wrapped_protein_average, format.int(stats.averageProteinGrams))
                        )
                    }
                }
            } else {
                val grams = rememberCountUp(proteinTotal, animate)
                Reveal(1, animate) { BasicText("💪", style = TextStyle(fontSize = 54.sp)) }
                Reveal(2, animate) { BigNumber(stringResource(R.string.wrapped_grams, format.int(grams)), brush = accent) }
                Reveal(3, animate) { FitText(stringResource(R.string.wrapped_protein_average, format.int(stats.averageProteinGrams)), Title) }
            }
        }

        WrappedCard.TOP_FOODS -> {
            Reveal(0, animate) { Kicker(stringResource(R.string.wrapped_top_kicker)) }
            Reveal(1, animate) { FitText(stringResource(R.string.wrapped_top_title), Headline.copy(fontSize = 44.sp, lineHeight = 48.sp), maxLines = 1) }
            val top = stats.topFoods
            val max = top.maxOfOrNull { it.count } ?: 1
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                top.forEachIndexed { index, food ->
                    Reveal(2 + index, animate, Modifier.fillMaxWidth()) {
                        TopFoodRow(
                            rank = index + 1,
                            name = food.name,
                            count = stringResource(R.string.wrapped_top_count, format.int(food.count)),
                            share = food.count / max.toFloat(),
                            palette = palette,
                            animate = animate,
                            index = index
                        )
                    }
                }
            }
        }

        WrappedCard.RHYTHM -> {
            val hour = stats.firstLogHour ?: 8
            Reveal(0, animate) { Kicker(stringResource(R.string.wrapped_rhythm_kicker)) }
            Reveal(1, animate) { SunArc(hour, palette, animate) }
            Reveal(2, animate) { BigNumber(format.hour(hour), brush = accent, maxSize = 84.sp) }
            Reveal(3, animate) { FitText(stringResource(R.string.wrapped_rhythm_start, format.hour(hour)), Title, maxLines = 3) }
            Reveal(4, animate) { Badge(stats.badge ?: RhythmBadge.ON_TIME) }
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                stats.favoriteMeal?.let { meal ->
                    Reveal(5, animate, Modifier.weight(1f).fillMaxHeight()) {
                        InfoTile("🍽️", stringResource(R.string.wrapped_rhythm_favorite), stringResource(meal.displayNameRes))
                    }
                }
                stats.busiestMonth?.let { month ->
                    Reveal(6, animate, Modifier.weight(1f).fillMaxHeight()) {
                        InfoTile(
                            "🗓️", stringResource(R.string.wrapped_busiest_month), format.month(month),
                            pluralStringResource(R.plurals.wrapped_entries, stats.busiestMonthEntries, format.int(stats.busiestMonthEntries))
                        )
                    }
                }
            }
        }

        WrappedCard.BEYOND -> {
            Reveal(0, animate) { Kicker(stringResource(R.string.wrapped_beyond_kicker)) }
            Reveal(1, animate) { FitText(stringResource(R.string.wrapped_beyond_title), Headline.copy(fontSize = 36.sp, lineHeight = 40.sp), maxLines = 2) }
            var step = 2
            stats.water?.let { water ->
                val ml = rememberCountUp(water.totalMilliliters.toDouble(), animate)
                Reveal(step++, animate, Modifier.fillMaxWidth()) {
                    BeyondTile(
                        emoji = "💧",
                        label = stringResource(R.string.wrapped_water_title),
                        value = format.water(ml, data.waterUnit),
                        detail = water.daysGoalReached.takeIf { it > 0 }?.let {
                            pluralStringResource(R.plurals.wrapped_water_goal_days, it, format.int(it))
                        }
                    )
                }
            }
            stats.weight?.let { weight ->
                Reveal(step++, animate, Modifier.fillMaxWidth()) {
                    if (weight.trend == WeightTrend.TOWARDS_GOAL) {
                        BeyondTile(
                            emoji = "🎯",
                            label = stringResource(R.string.wrapped_weight_title),
                            value = format.weight(weight.changeKg, data.weightMetric),
                            detail = stringResource(R.string.wrapped_weight_towards, format.weight(weight.changeKg, data.weightMetric))
                        )
                    } else {
                        BeyondTile(
                            emoji = "⚖️",
                            label = stringResource(R.string.wrapped_weight_title),
                            value = format.int(weight.weighIns),
                            detail = pluralStringResource(R.plurals.wrapped_weigh_ins, weight.weighIns, format.int(weight.weighIns))
                        )
                    }
                }
            }
            stats.workouts?.let { workouts ->
                val sessions = rememberCountUp(workouts.sessions.toLong(), animate)
                Reveal(step, animate, Modifier.fillMaxWidth()) {
                    BeyondTile(
                        emoji = "🏃",
                        label = stringResource(R.string.wrapped_workouts_title),
                        value = format.int(sessions),
                        detail = listOfNotNull(
                            pluralStringResource(R.plurals.wrapped_workouts_count, workouts.sessions, format.int(workouts.sessions)),
                            workouts.minutes.takeIf { it > 0 }?.let {
                                pluralStringResource(R.plurals.wrapped_workouts_minutes, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), format.int(it))
                            }
                        ).joinToString(" · ")
                    )
                }
            }
        }

        WrappedCard.PERSONALITY -> {
            Reveal(0, animate) { Kicker(stringResource(R.string.wrapped_personality_kicker)) }
            Reveal(1, animate) { PersonalityBadge(stats.personality, palette, animate) }
            Reveal(2, animate) { FitText(stringResource(stats.personality.nameRes), Headline.copy(fontSize = 40.sp, lineHeight = 44.sp), maxLines = 2) }
            Reveal(3, animate) {
                FitText(stringResource(stats.personality.bodyRes), Title.copy(fontWeight = FontWeight.SemiBold), color = White80, maxLines = 4)
            }
        }

        WrappedCard.SUMMARY -> SharePoster(data, animate, palette, format, energySymbol)
    }
}

/** "Your 2026, all in one": the whole year as a dense grid of tiles, made to be shared. */
@Composable
private fun SharePoster(data: WrappedData, animate: Boolean, palette: WrappedPalette, format: WrappedFormat, energySymbol: String) {
    val stats = data.stats
    val gap = 8.dp
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        Reveal(0, animate, Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BouncingMascot(animate, 64.dp)
                Column(Modifier.weight(1f)) {
                    FitText(stringResource(R.string.wrapped_poster_kicker), Small.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = White80, maxLines = 1, textAlign = TextAlign.Start, minSize = 10.sp)
                    FitText(
                        stats.personality.emoji + " " + stringResource(stats.personality.nameRes),
                        Headline.copy(fontSize = 28.sp, lineHeight = 31.sp),
                        maxLines = 1,
                        textAlign = TextAlign.Start,
                        minSize = 14.sp
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            Reveal(1, animate, Modifier.weight(1f).fillMaxHeight()) {
                PosterTile(stringResource(R.string.wrapped_summary_days), format.int(stats.daysLogged), stringResource(R.string.wrapped_poster_percent, format.percent(stats.percentOfDays)))
            }
            Reveal(2, animate, Modifier.weight(1f).fillMaxHeight()) {
                PosterTile(stringResource(R.string.wrapped_summary_meals), format.int(stats.meals))
            }
            val streak = stats.longestStreak
            if (stats.showsStreak && streak != null) {
                Reveal(3, animate, Modifier.weight(1f).fillMaxHeight()) {
                    PosterTile(stringResource(R.string.wrapped_streak_title), "🔥" + format.int(streak.days), pluralStringResource(R.plurals.wrapped_poster_days, streak.days))
                }
            }
        }
        if (stats.totalKcal > 0 || stats.totalProteinGrams > 0) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                if (stats.totalKcal > 0) {
                    Reveal(4, animate, Modifier.weight(1.3f).fillMaxHeight()) {
                        val pizzas = stats.pizzas.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        PosterTile(
                            stringResource(R.string.wrapped_summary_energy),
                            format.int(data.energyUnit.displayAmount(stats.totalKcal.toDouble()).roundToLong()) + " " + energySymbol,
                            pluralStringResource(R.plurals.wrapped_poster_pizzas, pizzas, format.int(stats.pizzas))
                        )
                    }
                }
                if (stats.totalProteinGrams > 0) {
                    Reveal(5, animate, Modifier.weight(1f).fillMaxHeight()) {
                        PosterTile(
                            stringResource(R.string.wrapped_summary_protein),
                            stringResource(R.string.wrapped_grams, format.int(stats.totalProteinGrams)),
                            stringResource(R.string.wrapped_poster_per_day, stringResource(R.string.wrapped_grams, format.int(stats.averageProteinGrams)))
                        )
                    }
                }
            }
        }
        if (stats.topFoods.isNotEmpty()) {
            Reveal(6, animate, Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().glassTile(18.dp).padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    TileLabel(stringResource(R.string.wrapped_summary_top_foods))
                    stats.topFoods.take(3).forEachIndexed { index, food ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(listOf("🥇", "🥈", "🥉")[index], style = TextStyle(fontSize = 16.sp))
                            Spacer(Modifier.width(8.dp))
                            BasicText(
                                food.name,
                                modifier = Modifier.weight(1f),
                                style = TextStyle(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            BasicText(
                                stringResource(R.string.wrapped_top_count, format.int(food.count)),
                                style = TextStyle(color = White80, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            )
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            stats.favoriteMeal?.let { meal ->
                Reveal(7, animate, Modifier.weight(1f).fillMaxHeight()) { PosterTile(stringResource(R.string.wrapped_rhythm_favorite), stringResource(meal.displayNameRes)) }
            }
            stats.badge?.let { badge ->
                Reveal(8, animate, Modifier.weight(1f).fillMaxHeight()) {
                    PosterTile(stringResource(R.string.wrapped_poster_day_starts), badge.emoji + " " + stringResource(badge.labelRes), stats.firstLogHour?.let { format.hour(it) })
                }
            }
            stats.busiestMonth?.let { month ->
                Reveal(9, animate, Modifier.weight(1f).fillMaxHeight()) { PosterTile(stringResource(R.string.wrapped_busiest_month), format.month(month)) }
            }
        }
        if (stats.water != null || stats.weight != null || stats.workouts != null) {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
                stats.water?.let { water ->
                    Reveal(10, animate, Modifier.weight(1f).fillMaxHeight()) {
                        PosterTile(
                            "💧 " + stringResource(R.string.wrapped_water_title),
                            format.water(water.totalMilliliters.toDouble(), data.waterUnit),
                            water.daysGoalReached.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.wrapped_poster_goal_days, it, format.int(it)) }
                        )
                    }
                }
                stats.weight?.let { weight ->
                    Reveal(11, animate, Modifier.weight(1f).fillMaxHeight()) {
                        if (weight.trend == WeightTrend.TOWARDS_GOAL) {
                            PosterTile("🎯 " + stringResource(R.string.wrapped_weight_title), format.weight(weight.changeKg, data.weightMetric), stringResource(R.string.wrapped_poster_towards_goal))
                        } else {
                            PosterTile("⚖️ " + stringResource(R.string.wrapped_weight_title), format.int(weight.weighIns), pluralStringResource(R.plurals.wrapped_poster_weigh_ins, weight.weighIns))
                        }
                    }
                }
                stats.workouts?.let { workouts ->
                    Reveal(12, animate, Modifier.weight(1f).fillMaxHeight()) {
                        PosterTile(
                            "🏃 " + stringResource(R.string.wrapped_workouts_title),
                            format.int(workouts.sessions),
                            workouts.minutes.takeIf { it > 0 }?.let {
                                pluralStringResource(R.plurals.wrapped_workouts_minutes, it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), format.int(it))
                            }
                        )
                    }
                }
            }
        }
        Reveal(13, animate, Modifier.fillMaxWidth().padding(top = 2.dp)) { PosterFooter() }
    }
}

@Composable
private fun TileLabel(text: String) {
    BasicText(
        text.uppercase(rememberWrappedFormat().locale),
        style = TextStyle(
            color = White80,
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            letterSpacing = 0.6.sp,
            hyphens = Hyphens.Auto,
            lineBreak = LineBreak.Paragraph
        ),
        maxLines = 2,
        autoSize = OneLineFirst
    )
}

/**
 * Tile labels: one line if it fits at 9 sp or more, else two lines (hyphenating long words such
 * as German "Lieblingsmahlzeit"), shrinking only as far as needed. Works under intrinsic sizing.
 */
private object OneLineFirst : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(constraints: Constraints, text: AnnotatedString): TextUnit {
        for (size in 11 downTo 9) {
            val layout = performLayout(constraints, text, size.sp)
            if (layout.lineCount == 1 && !layout.hasVisualOverflow) return size.sp
        }
        for (half in 22 downTo 16) {
            val size = (half / 2f).sp
            if (!performLayout(constraints, text, size).hasVisualOverflow) return size
        }
        return 8.sp
    }

    override fun equals(other: Any?): Boolean = other === this

    override fun hashCode(): Int = 0x0C1F
}

@Composable
private fun PosterTile(label: String, value: String, detail: String? = null) {
    Column(Modifier.fillMaxSize().glassTile(18.dp).padding(horizontal = 12.dp, vertical = 10.dp)) {
        TileLabel(label)
        BasicText(
            value,
            style = TextStyle(color = Color.White, fontWeight = FontWeight.Black, fontSize = 22.sp, lineHeight = 26.sp),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(11.sp, 22.sp, 1.sp)
        )
        if (detail != null) {
            BasicText(
                detail,
                style = TextStyle(color = White80, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp),
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(8.sp, 12.sp, 0.5.sp)
            )
        }
    }
}
@Composable
private fun PosterFooter() {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        Image(
            painter = painterResource(R.drawable.ic_logo),
            contentDescription = null,
            modifier = Modifier.size(20.dp).clip(RoundedCornerShape(5.dp))
        )
        BasicText(
            stringResource(R.string.wrapped_footer),
            style = TextStyle(color = White80, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 0.5.sp)
        )
    }
}

private val RhythmBadge.emoji: String
    get() = when (this) {
        RhythmBadge.EARLY_BIRD -> "🐦"
        RhythmBadge.ON_TIME -> "⏰"
        RhythmBadge.LATE_STARTER -> "🌙"
    }

private val RhythmBadge.labelRes: Int
    get() = when (this) {
        RhythmBadge.EARLY_BIRD -> R.string.wrapped_badge_early_bird
        RhythmBadge.ON_TIME -> R.string.wrapped_badge_on_time
        RhythmBadge.LATE_STARTER -> R.string.wrapped_badge_late_starter
    }

@Composable
private fun InfoTile(emoji: String, label: String, value: String, detail: String? = null) {
    Column(
        Modifier.fillMaxSize().glassTile(22.dp).padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
    ) {
        BasicText(emoji, style = TextStyle(fontSize = 24.sp))
        FitText(label, Small.copy(fontWeight = FontWeight.Bold), color = White80, maxLines = 2, minSize = 10.sp)
        FitText(value, TextStyle(fontWeight = FontWeight.Black, fontSize = 24.sp, lineHeight = 28.sp), maxLines = 1, minSize = 12.sp)
        if (detail != null) FitText(detail, Small.copy(fontSize = 12.sp), color = White65, maxLines = 1, minSize = 9.sp)
    }
}

@Composable
private fun BeyondTile(emoji: String, label: String, value: String, detail: String?) {
    Row(
        Modifier.fillMaxWidth().glassTile(24.dp).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            BasicText(emoji, style = TextStyle(fontSize = 28.sp))
        }
        Column(Modifier.weight(1f)) {
            TileLabel(label)
            BigNumber(value, maxSize = 34.sp, minSize = 16.sp, textAlign = TextAlign.Start)
            if (detail != null) FitText(detail, Small, color = White80, maxLines = 2, minSize = 10.sp, textAlign = TextAlign.Start)
        }
    }
}
private fun Color.mixWithWhite(amount: Float): Color = Color(
    red = red + (1f - red) * amount,
    green = green + (1f - green) * amount,
    blue = blue + (1f - blue) * amount,
    alpha = alpha
)

internal val Personality.nameRes: Int
    get() = when (this) {
        Personality.STREAK_MASTER -> R.string.wrapped_personality_streak_master
        Personality.PROTEIN_PRO -> R.string.wrapped_personality_protein_pro
        Personality.HYDRATION_HERO -> R.string.wrapped_personality_hydration_hero
        Personality.EARLY_BIRD -> R.string.wrapped_personality_early_bird
        Personality.EXPLORER -> R.string.wrapped_personality_explorer
        Personality.CURIOUS_FOODIE -> R.string.wrapped_personality_curious_foodie
    }

private val Personality.bodyRes: Int
    get() = when (this) {
        Personality.STREAK_MASTER -> R.string.wrapped_personality_streak_master_body
        Personality.PROTEIN_PRO -> R.string.wrapped_personality_protein_pro_body
        Personality.HYDRATION_HERO -> R.string.wrapped_personality_hydration_hero_body
        Personality.EARLY_BIRD -> R.string.wrapped_personality_early_bird_body
        Personality.EXPLORER -> R.string.wrapped_personality_explorer_body
        Personality.CURIOUS_FOODIE -> R.string.wrapped_personality_curious_foodie_body
    }

private val Personality.emoji: String
    get() = when (this) {
        Personality.STREAK_MASTER -> "🔥"
        Personality.PROTEIN_PRO -> "💪"
        Personality.HYDRATION_HERO -> "💧"
        Personality.EARLY_BIRD -> "🌅"
        Personality.EXPLORER -> "🧭"
        Personality.CURIOUS_FOODIE -> "🍽️"
    }

@Composable
private fun TapHint(animate: Boolean) {
    val pulse = if (animate) {
        val transition = rememberInfiniteTransition(label = "hint")
        val value by transition.animateFloat(0.55f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
        value
    } else 1f
    BasicText(
        stringResource(R.string.wrapped_intro_hint),
        modifier = Modifier
            .graphicsLayer { alpha = pulse }
            .clip(RoundedCornerShape(50))
            .background(Color.White)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        style = TextStyle(color = Color(0xFF14081A), fontWeight = FontWeight.Bold, fontSize = 15.sp)
    )
}

@Composable
private fun Pill(text: String) {
    FitText(text, Body, modifier = Modifier.glassTile(50.dp).padding(horizontal = 18.dp, vertical = 10.dp), maxLines = 3)
}




@Composable
private fun Badge(badge: RhythmBadge) {
    val emoji = badge.emoji
    val label = badge.labelRes
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BasicText(emoji, style = TextStyle(fontSize = 22.sp))
        BasicText(stringResource(label), style = TextStyle(color = Color(0xFF080A1E), fontWeight = FontWeight.ExtraBold, fontSize = 18.sp))
    }
}

@Composable
private fun FactTile(emoji: String, title: String, detail: String) {
    Row(
        Modifier.fillMaxWidth().glassTile().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        BasicText(emoji, style = TextStyle(fontSize = 28.sp))
        Column(Modifier.weight(1f)) {
            FitText(title, Title, maxLines = 1, minSize = 14.sp, textAlign = TextAlign.Start)
            FitText(detail, Small, color = White80, maxLines = 2, minSize = 10.sp, textAlign = TextAlign.Start)
        }
    }
}

@Composable
private fun TopFoodRow(rank: Int, name: String, count: String, share: Float, palette: WrappedPalette, animate: Boolean, index: Int) {
    val fill = remember { Animatable(if (animate) 0f else share) }
    LaunchedEffect(share) {
        if (!animate) return@LaunchedEffect
        delay(400L + index * 120L)
        fill.animateTo(share, tween(900))
    }
    Box(Modifier.fillMaxWidth().height(58.dp).glassTile(18.dp)) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fill.value.coerceIn(0.02f, 1f))
                .background(Brush.horizontalGradient(listOf(palette.first.copy(alpha = 0.55f), palette.second.copy(alpha = 0.25f))))
        )
        Row(
            Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            BasicText(
                rank.toString(),
                modifier = Modifier.width(28.dp),
                style = TextStyle(color = Color.White, fontWeight = FontWeight.Black, fontSize = if (rank == 1) 30.sp else 24.sp)
            )
            BasicText(
                name,
                modifier = Modifier.weight(1f),
                style = TextStyle(color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            BasicText(
                count,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White).padding(horizontal = 10.dp, vertical = 4.dp),
                style = TextStyle(color = Color(0xFF041612), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            )
        }
    }
}

/** Twelve bars, one per month, for how many of its days had food logged. */
@Composable
private fun MonthBars(daysPerMonth: List<Int>, palette: WrappedPalette, animate: Boolean, format: WrappedFormat) {
    val grow = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!animate) return@LaunchedEffect
        delay(650)
        grow.animateTo(1f, tween(1_100))
    }
    Row(Modifier.fillMaxWidth().height(92.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
        Month.entries.forEachIndexed { index, month ->
            val days = daysPerMonth.getOrElse(index) { 0 }
            val share = days / month.length(false).toFloat()
            val grown = (grow.value * 1.4f - index * 0.03f).coerceIn(0f, 1f)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(70.dp), contentAlignment = Alignment.BottomCenter) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .fillMaxHeight((share * grown).coerceAtLeast(0.04f))
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                            .background(Brush.verticalGradient(listOf(Color.White, palette.first)))
                    )
                }
                Spacer(Modifier.height(6.dp))
                BasicText(format.monthInitial(month), style = TextStyle(color = White65, fontWeight = FontWeight.Bold, fontSize = 11.sp))
            }
        }
    }
}

/** A sun on its arc, at the hour the day usually starts. */
@Composable
private fun SunArc(hour: Int, palette: WrappedPalette, animate: Boolean) {
    val target = hour.coerceIn(0, 23) / 23f
    val position = remember { Animatable(if (animate) 0f else target) }
    LaunchedEffect(target) {
        if (!animate) return@LaunchedEffect
        delay(350)
        position.animateTo(target, tween(1_400))
    }
    Canvas(Modifier.fillMaxWidth().height(110.dp)) {
        val radius = minOf(size.width / 2f, size.height) * 0.92f
        val base = Offset(size.width / 2f, size.height)
        drawArc(
            color = Color.White.copy(alpha = 0.35f),
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(base.x - radius, base.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 14f)))
        )
        drawLine(
            Color.White.copy(alpha = 0.25f),
            Offset(base.x - radius - 12.dp.toPx(), base.y - 1.dp.toPx()),
            Offset(base.x + radius + 12.dp.toPx(), base.y - 1.dp.toPx()),
            2.dp.toPx()
        )
        val angle = PI * (1.0 - position.value)
        val sun = Offset(base.x + (radius * cos(angle)).toFloat(), base.y - (radius * sin(angle)).toFloat())
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE07A).copy(alpha = 0.8f), Color.Transparent), sun, 46.dp.toPx()), 46.dp.toPx(), sun)
        drawCircle(Brush.linearGradient(listOf(Color(0xFFFFF1B8), Color(0xFFFFB627)), Offset(sun.x - 16.dp.toPx(), sun.y - 16.dp.toPx()), Offset(sun.x + 16.dp.toPx(), sun.y + 16.dp.toPx())), 16.dp.toPx(), sun)
    }
}

@Composable
private fun PizzaRow(pizzas: Long, animate: Boolean) {
    val shown = pizzas.coerceIn(1, 8).toInt()
    Row(horizontalArrangement = Arrangement.spacedBy((-6).dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(shown) { index ->
            val pop = remember { Animatable(if (animate) 0f else 1f) }
            LaunchedEffect(Unit) {
                if (!animate) return@LaunchedEffect
                delay(700L + index * 90L)
                pop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 400f))
            }
            BasicText(
                "🍕",
                modifier = Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; rotationZ = (index % 3 - 1) * 12f },
                style = TextStyle(fontSize = 34.sp)
            )
        }
        if (pizzas > shown) {
            BasicText("+", modifier = Modifier.padding(start = 10.dp), style = TextStyle(color = Color.White, fontWeight = FontWeight.Black, fontSize = 30.sp))
        }
    }
}


@Composable
private fun PersonalityBadge(personality: Personality, palette: WrappedPalette, animate: Boolean) {
    val spin = if (animate) {
        val transition = rememberInfiniteTransition(label = "personality")
        val value by transition.animateFloat(0f, 360f, infiniteRepeatable(tween(12_000, easing = LinearEasing)), label = "spin")
        value
    } else 20f
    Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().graphicsLayer { rotationZ = spin }) {
            drawCircle(Brush.sweepGradient(listOf(palette.first, palette.second, Color.White, palette.first)), style = Stroke(width = 6.dp.toPx()))
            for (i in 0 until 8) {
                val a = i * PI / 4
                val r = size.minDimension / 2f
                drawCircle(Color.White, 4.dp.toPx(), Offset(center.x + (r * cos(a)).toFloat(), center.y + (r * sin(a)).toFloat()))
            }
        }
        Box(
            Modifier
                .size(140.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(palette.first.copy(alpha = 0.9f), palette.second.copy(alpha = 0.6f)))),
            contentAlignment = Alignment.Center
        ) {
            BasicText(personality.emoji, style = TextStyle(fontSize = 72.sp))
        }
    }
}

@Composable
private fun BoxScope.FloatingEmojis(emojis: List<String>, animate: Boolean, alpha: Float = 0.22f) {
    val time = if (animate) {
        val transition = rememberInfiniteTransition(label = "emojis")
        val value by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing)), label = "time")
        value
    } else 0.3f
    BoxWithConstraints(Modifier.matchParentSize()) {
        val w = maxWidth
        val h = maxHeight
        emojis.forEachIndexed { index, emoji ->
            val lane = (index + 0.5f) / emojis.size
            val progress = (time * (0.7f + index % 3 * 0.15f) + index * 0.21f) % 1f
            val x = w * (lane + 0.06f * sin((progress * 8 + index).toDouble()).toFloat()) - 24.dp
            val y = h * (1.05f - progress * 1.2f)
            BasicText(
                emoji,
                modifier = Modifier.offset(x, y).graphicsLayer { this.alpha = alpha; rotationZ = progress * 60f - 30f },
                style = TextStyle(fontSize = (34 + index % 3 * 10).sp)
            )
        }
    }
}

@Composable
private fun Waves(palette: WrappedPalette, animate: Boolean, modifier: Modifier) {
    val phase = if (animate) {
        val transition = rememberInfiniteTransition(label = "waves")
        val value by transition.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(5_000, easing = LinearEasing)), label = "phase")
        value
    } else 1f
    Canvas(modifier.fillMaxWidth().fillMaxHeight(0.3f)) {
        fun wave(amplitude: Float, offset: Float, color: Color, shift: Float) {
            val path = Path()
            path.moveTo(0f, size.height)
            val steps = 48
            for (i in 0..steps) {
                val x = size.width * i / steps
                val y = offset + amplitude * sin((i / steps.toFloat()) * 2 * PI.toFloat() * 1.5f + phase + shift)
                path.lineTo(x, y)
            }
            path.lineTo(size.width, size.height)
            path.close()
            drawPath(path, color)
        }
        wave(14.dp.toPx(), size.height * 0.25f, palette.second.copy(alpha = 0.35f), 0f)
        wave(18.dp.toPx(), size.height * 0.42f, palette.first.copy(alpha = 0.45f), 2f)
    }
}