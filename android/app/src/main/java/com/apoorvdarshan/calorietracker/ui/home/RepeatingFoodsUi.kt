package com.apoorvdarshan.calorietracker.ui.home

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.FoodEntry
import com.apoorvdarshan.calorietracker.models.MealType
import com.apoorvdarshan.calorietracker.models.RepeatingFood
import com.apoorvdarshan.calorietracker.models.RepeatingFoodRules
import com.apoorvdarshan.calorietracker.services.FoodImageStore
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.components.GlassSwitch
import com.apoorvdarshan.calorietracker.ui.components.OnCalorie
import com.apoorvdarshan.calorietracker.ui.components.UnitToggle
import com.apoorvdarshan.calorietracker.ui.components.energyText
import com.apoorvdarshan.calorietracker.ui.components.rememberFoodThumbnail
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import com.apoorvdarshan.calorietracker.ui.util.clockTimePattern
import com.apoorvdarshan.calorietracker.ui.util.shortWeekdayMonthDayFormatter
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Words for a repeating food's schedule (#805). Pure, so the wording is tested without the UI. */
object RepeatingFoodText {
    /** [days] in the order the user's week runs. */
    fun orderedDays(days: Set<DayOfWeek>, weekStartsOnMonday: Boolean): List<DayOfWeek> {
        val first = if (weekStartsOnMonday) DayOfWeek.MONDAY else DayOfWeek.SUNDAY
        return (0L until 7L).map { first.plus(it) }.filter { it in days }
    }

    /** "Every day", or the chosen days by short name: "Mon, Wed, Fri". */
    fun days(days: Set<DayOfWeek>, everyDay: String, separator: String, locale: Locale, weekStartsOnMonday: Boolean): String {
        val scheduled = RepeatingFoodRules.daysOfWeek(days.map { it.value })
        if (scheduled.size == 7) return everyDay
        return orderedDays(scheduled, weekStartsOnMonday).joinToString(separator) { it.getDisplayName(TextStyle.SHORT, locale) }
    }

    fun time(minuteOfDay: Int, pattern: String, locale: Locale): String =
        RepeatingFoodRules.timeOfDay(minuteOfDay).format(DateTimeFormatter.ofPattern(pattern, locale))
}

@Composable
private fun scheduleText(days: Set<DayOfWeek>, minuteOfDay: Int, weekStartsOnMonday: Boolean): String {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val dayText = RepeatingFoodText.days(
        days,
        stringResource(R.string.repeating_every_day),
        stringResource(R.string.repeating_day_separator),
        locale,
        weekStartsOnMonday
    )
    return stringResource(
        R.string.repeating_schedule_format,
        dayText,
        RepeatingFoodText.time(minuteOfDay, clockTimePattern(context), locale)
    )
}

/**
 * "Repeat…" in a logged food's actions: opens the schedule editor, then starts repeating
 * the food as [current] shows it, unsaved edits included. [addedPhoto] was added on the edit
 * page and has no file yet.
 */
@Composable
fun RepeatFoodActionRow(container: AppContainer, addedPhoto: ByteArray?, current: () -> FoodEntry) {
    var editing by remember { mutableStateOf<FoodEntry?>(null) }
    val weekStartsOnMonday by container.prefs.weekStartsOnMonday.collectAsState(initial = true)
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    SheetActionRow(stringResource(R.string.repeating_action_repeat), Icons.Filled.Repeat) { editing = current() }
    editing?.let { food ->
        val savedMessage = stringResource(R.string.repeating_saved)
        RepeatFoodEditorDialog(
            initialDays = RepeatingFoodRules.daysOfWeek(RepeatingFoodRules.EVERY_DAY),
            initialMinuteOfDay = RepeatingFoodRules.minuteOfDay(food.timestamp.atZone(zone).toLocalTime()),
            initialMeal = food.mealType,
            weekStartsOnMonday = weekStartsOnMonday,
            onSave = { days, minute, meal ->
                editing = null
                container.repeatingFoods.launch {
                    val filename = addedPhoto?.let {
                        withContext(Dispatchers.IO) { container.imageStore.storeBytes(it, UUID.randomUUID()) }
                    }
                    repeat(if (filename == null) food else food.copy(imageFilename = filename), days, minute, meal)
                }
                Toast.makeText(context, savedMessage, Toast.LENGTH_SHORT).show()
            },
            onDismiss = { editing = null }
        )
    }
}

/** Small "Repeats" caption on an entry a repeating food logged. */
@Composable
fun RepeatsCaption(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Filled.Repeat, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(14.dp))
        Text(
            stringResource(R.string.repeating_caption),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Days, time and meal of a repeating food. */
@Composable
fun RepeatFoodEditorDialog(
    initialDays: Set<DayOfWeek>,
    initialMinuteOfDay: Int,
    initialMeal: MealType,
    weekStartsOnMonday: Boolean,
    onSave: (days: Set<DayOfWeek>, minuteOfDay: Int, meal: MealType) -> Unit,
    onDismiss: () -> Unit
) {
    val startsEveryDay = initialDays.size == 7
    var everyDay by remember { mutableStateOf(startsEveryDay) }
    var chosen by remember { mutableStateOf(if (startsEveryDay) emptySet() else initialDays) }
    var minute by remember { mutableIntStateOf(initialMinuteOfDay) }
    var meal by remember { mutableStateOf(initialMeal) }
    var showTime by remember { mutableStateOf(false) }
    var mealMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val canSave = everyDay || chosen.isNotEmpty()

    FudGlassDialog(onDismissRequest = onDismiss) {
        Text(stringResource(R.string.repeating_editor_title), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            EditorLabel(stringResource(R.string.repeating_days))
            UnitToggle(
                leftLabel = stringResource(R.string.repeating_every_day),
                rightLabel = stringResource(R.string.repeating_chosen_days),
                isLeft = everyDay,
                onSelect = { everyDay = it },
                modifier = Modifier.fillMaxWidth()
            )
            if (!everyDay) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    for (day in RepeatingFoodText.orderedDays(DayOfWeek.entries.toSet(), weekStartsOnMonday)) {
                        val selected = day in chosen
                        val fullName = day.getDisplayName(TextStyle.FULL, locale)
                        Box(
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (selected) AppColors.Calorie
                                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                                )
                                .toggleable(value = selected, role = Role.Checkbox) {
                                    chosen = if (selected) chosen - day else chosen + day
                                }
                                .semantics { contentDescription = fullName },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                day.getDisplayName(TextStyle.NARROW, locale),
                                color = if (selected) AppColors.OnCalorie else MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
                if (chosen.isEmpty()) {
                    Text(
                        stringResource(R.string.repeating_pick_days),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        EditorValueRow(
            label = stringResource(R.string.label_time),
            value = RepeatingFoodText.time(minute, clockTimePattern(context), locale),
            onClick = { showTime = true }
        )
        Box {
            EditorValueRow(
                label = stringResource(R.string.sheet_meal),
                value = stringResource(meal.displayNameRes),
                onClick = { mealMenu = true }
            )
            SheetGlassDropdownMenu(expanded = mealMenu, onDismissRequest = { mealMenu = false }, menuWidth = 184.dp) {
                for (option in MealType.entries) {
                    SheetGlassDropdownMenuItem(
                        label = stringResource(option.displayNameRes),
                        leadingIcon = sheetMealIcon(option),
                        selected = option == meal,
                        onClick = {
                            meal = option
                            mealMenu = false
                        }
                    )
                }
            }
        }
        FudGlassDialogActions(
            primaryText = stringResource(R.string.action_save),
            onPrimary = {
                if (canSave) onSave(if (everyDay) DayOfWeek.entries.toSet() else chosen, minute, meal)
            },
            dismissText = stringResource(R.string.action_cancel),
            onDismiss = onDismiss,
            primaryEnabled = canSave
        )
    }
    if (showTime) {
        SheetTimePickerDialog(
            initialTime = RepeatingFoodRules.timeOfDay(minute),
            onConfirm = {
                minute = RepeatingFoodRules.minuteOfDay(it)
                showTime = false
            },
            onDismiss = { showTime = false }
        )
    }
}

@Composable
private fun EditorLabel(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun EditorValueRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppLayout.FieldCorner))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text(value, fontSize = 16.sp, color = AppColors.Calorie, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(4.dp))
        Icon(Icons.Filled.UnfoldMore, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(18.dp))
    }
}

/** The "Repeating" row under the saved meals search: how many there are, and the list they open. */
@Composable
fun RepeatingFoodsEntryRow(container: AppContainer) {
    val foods by container.repeatingFoods.foods.collectAsState(initial = emptyList())
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppLayout.CardCorner))
            .background(MaterialTheme.colorScheme.surface)
            .clickable { open = true }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Repeat, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.repeating_title), fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        if (foods.isNotEmpty()) {
            Text(
                foods.size.toString(),
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(4.dp))
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
        )
    }
    if (open) RepeatingFoodsSheet(container = container, onDismiss = { open = false })
}

/** Every repeating food, with its pause switch, skip, edit and stop. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepeatingFoodsSheet(container: AppContainer, onDismiss: () -> Unit) {
    val foods by container.repeatingFoods.foods.collectAsState(initial = emptyList())
    val weekStartsOnMonday by container.prefs.weekStartsOnMonday.collectAsState(initial = true)
    var editing by remember { mutableStateOf<RepeatingFood?>(null) }
    val repository = container.repeatingFoods
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
            Text(
                stringResource(R.string.repeating_title),
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 12.dp)
            )
            if (foods.isEmpty()) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AppIconTile(Icons.Filled.Repeat, color = AppMeaning.Food, size = 56.dp)
                    Text(
                        stringResource(R.string.repeating_empty),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val now = remember(foods) { Instant.now() }
                val zone = remember { ZoneId.systemDefault() }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(foods, key = { it.id }) { food ->
                        RepeatingFoodRow(
                            food = food,
                            imageStore = container.imageStore,
                            schedule = scheduleText(food.scheduledDays, food.minuteOfDay, weekStartsOnMonday),
                            pendingSkip = RepeatingFoodRules.pendingSkip(food, now, zone)
                                ?.let { stringResource(R.string.repeating_skips_format, it.format(shortWeekdayMonthDayFormatter())) },
                            onPausedChange = { paused -> repository.launch { setPaused(food.id, paused) } },
                            onSkip = { repository.launch { skipNext(food.id) } },
                            onUndo = { repository.launch { undoSkip(food.id) } },
                            onEdit = { editing = food },
                            onStop = { repository.launch { stop(food.id) } }
                        )
                    }
                }
            }
        }
    }
    editing?.let { food ->
        RepeatFoodEditorDialog(
            initialDays = food.scheduledDays,
            initialMinuteOfDay = food.minuteOfDay,
            initialMeal = food.mealType,
            weekStartsOnMonday = weekStartsOnMonday,
            onSave = { days, minute, meal ->
                editing = null
                repository.launch { reschedule(food.id, days, minute, meal) }
            },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun RepeatingFoodRow(
    food: RepeatingFood,
    imageStore: FoodImageStore,
    schedule: String,
    pendingSkip: String?,
    onPausedChange: (Boolean) -> Unit,
    onSkip: () -> Unit,
    onUndo: () -> Unit,
    onEdit: () -> Unit,
    onStop: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val switchLabel = stringResource(R.string.repeating_switch_label, food.food.name)
    val moreLabel = stringResource(R.string.repeating_more_actions, food.food.name)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppLayout.CardCorner))
            .background(MaterialTheme.colorScheme.surface)
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val photo = rememberFoodThumbnail(imageStore, food.food.thumbnailImageFilenames)
        if (photo != null) {
            Image(
                bitmap = photo.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(44.dp).clip(SheetFieldShape)
            )
        } else {
            Text(food.food.emoji ?: "🍽", fontSize = 26.sp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(food.food.name, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2)
            Text(energyText(food.food.calories), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Calorie)
            Text(
                when {
                    food.paused -> stringResource(R.string.repeating_paused)
                    pendingSkip != null -> pendingSkip
                    else -> schedule
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!food.paused && pendingSkip != null) {
                Text(
                    stringResource(R.string.repeating_undo),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Calorie,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onUndo)
                        .padding(vertical = 4.dp)
                )
            }
        }
        GlassSwitch(
            checked = !food.paused,
            onCheckedChange = { on -> onPausedChange(!on) },
            modifier = Modifier.semantics { contentDescription = switchLabel }
        )
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Filled.MoreVert, contentDescription = moreLabel)
            }
            SheetGlassDropdownMenu(expanded = menu, onDismissRequest = { menu = false }, menuWidth = 220.dp) {
                if (!food.paused && pendingSkip == null) {
                    SheetGlassDropdownMenuItem(label = stringResource(R.string.repeating_skip_next)) {
                        menu = false
                        onSkip()
                    }
                }
                SheetGlassDropdownMenuItem(label = stringResource(R.string.repeating_edit)) {
                    menu = false
                    onEdit()
                }
                SheetGlassDropdownMenuItem(label = stringResource(R.string.repeating_stop)) {
                    menu = false
                    onStop()
                }
            }
        }
    }
}