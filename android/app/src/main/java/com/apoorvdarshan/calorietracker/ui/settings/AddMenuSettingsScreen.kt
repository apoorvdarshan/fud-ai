package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AddMenuConfig
import com.apoorvdarshan.calorietracker.models.AddMenuGroupConfig
import com.apoorvdarshan.calorietracker.models.FoodLogMethod
import com.apoorvdarshan.calorietracker.models.defaultGroupNameRes
import com.apoorvdarshan.calorietracker.models.displayName
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialog
import com.apoorvdarshan.calorietracker.ui.components.FudGlassDialogActions
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
fun AddMenuSettingsScreen(
    vm: SettingsViewModel,
    onBack: () -> Unit
) {
    val ui by vm.ui.collectAsState()
    val shortcuts by vm.container.prefs.homeFoodShortcuts.collectAsState(initial = com.apoorvdarshan.calorietracker.models.HomeFoodShortcuts.Default)
    // The editor keeps empty groups, which the saved menu drops, so it only adopts
    // the saved menu when that changed elsewhere (first load, reset).
    var draft by remember { mutableStateOf(ui.addMenuConfig) }
    LaunchedEffect(ui.addMenuConfig) {
        if (ui.addMenuConfig != draft.sanitized()) draft = ui.addMenuConfig
    }
    // null = closed; -1 = standalone methods; >= 0 = that group.
    var addMethodTarget by remember { mutableStateOf<Int?>(null) }

    fun persist(updated: AddMenuConfig) {
        if (!ui.addMenuLoaded) return
        draft = updated.sanitized(forEditor = true)
        vm.setAddMenuConfig(draft)
    }

    val hiddenMethods = remember(draft) {
        val visible = draft.visibleMethods().toSet()
        FoodLogMethod.AddMenuCases.filterNot { it in visible }
    }

    SettingsSubPage(stringResource(R.string.settings_add_menu_title), onBack) {
        if (!ui.addMenuLoaded) {
            item {
                Box(Modifier.fillMaxWidth().padding(top = 160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = AppColors.Calorie)
                }
            }
            return@SettingsSubPage
        }
        item {
            SectionCard(title = stringResource(R.string.settings_home_food_shortcuts)) {
                shortcuts.methods.forEachIndexed { slot, current ->
                    if (slot > 0) SettingsDivider()
                    SettingChoiceRow(
                        stringResource(R.string.settings_home_food_shortcut, slot + 1),
                        current,
                        listOf(null) + FoodLogMethod.AddMenuCases,
                        icon = current?.icon ?: Icons.Outlined.DoNotDisturbOn,
                        color = if (current == null) settingsGrey else AppColors.Calorie,
                        optionLabel = { stringResource(it?.titleRes ?: R.string.voice_off) }
                    ) { vm.setHomeFoodShortcut(slot, it) }
                }
            }
        }
        item {
            SectionCard(title = stringResource(R.string.settings_add_menu_food_section)) {
                SettingRowFrame(stringResource(R.string.settings_add_menu_groups), icon = Icons.Outlined.Layers) {
                    SmallAction(Icons.Filled.Remove, stringResource(R.string.action_remove), AppColors.Calorie, draft.groups.isNotEmpty()) {
                        persist(updateGroupCount(draft, (draft.groups.size - 1).coerceAtLeast(0)))
                    }
                    Text(
                        draft.groups.size.toString(),
                        modifier = Modifier.widthIn(min = 28.dp),
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.SemiBold
                    )
                    SmallAction(Icons.Filled.Add, stringResource(R.string.cd_add_food), AppColors.Calorie, draft.groups.size < 3) {
                        persist(updateGroupCount(draft, draft.groups.size + 1))
                    }
                }
            }
        }

        itemsIndexed(draft.groups) { index, group ->
            GroupEditor(
                groupIndex = index,
                group = group,
                groupCount = draft.groups.size,
                hiddenMethods = hiddenMethods,
                onMoveGroup = { direction ->
                    val groups = draft.groups.toMutableList()
                    val target = index + direction
                    if (index in groups.indices && target in groups.indices) {
                        val item = groups.removeAt(index)
                        groups.add(target, item)
                        persist(draft.copy(groups = groups))
                    }
                },
                onNameChange = { name ->
                    val groups = draft.groups.toMutableList()
                    groups[index] = groups[index].copy(name = name)
                    persist(draft.copy(groups = groups))
                },
                onMoveMethod = { methodIndex, direction ->
                    val groups = draft.groups.toMutableList()
                    val methods = groups[index].methods.toMutableList()
                    val target = methodIndex + direction
                    if (methodIndex in methods.indices && target in methods.indices) {
                        val item = methods.removeAt(methodIndex)
                        methods.add(target, item)
                        groups[index] = groups[index].copy(methods = methods)
                        persist(draft.copy(groups = groups))
                    }
                },
                onRemoveMethod = { method ->
                    val groups = draft.groups.toMutableList()
                    groups[index] = groups[index].copy(
                        methods = groups[index].methods.filterNot { it == method.storageKey }
                    )
                    persist(draft.copy(groups = groups))
                },
                onAddMethodClick = { addMethodTarget = index }
            )
        }

        if (draft.flatMethods.isNotEmpty() || hiddenMethods.isNotEmpty()) {
            item {
                StandaloneMethodsEditor(
                    methods = draft.resolvedFlatMethods(),
                    hiddenMethods = hiddenMethods,
                    onReorder = { from, to ->
                        val methods = draft.resolvedFlatMethods().toMutableList()
                        if (from in methods.indices && to in methods.indices) {
                            val item = methods.removeAt(from)
                            methods.add(to, item)
                            persist(
                                draft.copy(
                                    flatMethods = methods.map { it.storageKey }
                                )
                            )
                        }
                    },
                    onRemove = { method ->
                        persist(
                            draft.copy(
                                flatMethods = draft.flatMethods.filterNot { it == method.storageKey }
                            )
                        )
                    },
                    onAddMethodClick = { addMethodTarget = -1 }
                )
            }
        }

        if (hiddenMethods.isNotEmpty()) {
            item {
                SectionCard(title = stringResource(R.string.settings_add_menu_hidden)) {
                    hiddenMethods.forEachIndexed { idx, method ->
                        val label = stringResource(method.titleRes)
                        SettingRowFrame(
                            label,
                            Modifier.clickable { persist(draft.withRestoredMethod(method)) },
                            icon = method.icon,
                            color = settingsGrey
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = stringResource(R.string.settings_add_menu_restore_a11y, label),
                                tint = AppColors.Calorie,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (idx < hiddenMethods.lastIndex) SettingsDivider()
                    }
                }
            }
        }

        item {
            SettingsFootnote(stringResource(R.string.settings_add_menu_footer))
            SettingsTextButton(stringResource(R.string.settings_add_menu_reset), MaterialTheme.colorScheme.error) {
                vm.resetAddMenuConfig()
            }
        }
    }

    val addTarget = addMethodTarget
    if (addTarget != null && hiddenMethods.isNotEmpty()) {
        FudGlassDialog(onDismissRequest = { addMethodTarget = null }) {
            AppSectionTitle(stringResource(R.string.settings_add_menu_add_method))
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                hiddenMethods.forEachIndexed { idx, method ->
                    val label = stringResource(method.titleRes)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                persist(
                                    draft.withRestoredMethod(
                                        method,
                                        groupIndex = addTarget.takeIf { it >= 0 },
                                        standalone = addTarget < 0
                                    )
                                )
                                addMethodTarget = null
                            }
                            .heightIn(min = 52.dp)
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(method.icon, contentDescription = null, tint = AppColors.Calorie)
                        Spacer(Modifier.width(12.dp))
                        Text(label, modifier = Modifier.weight(1f))
                    }
                    if (idx < hiddenMethods.lastIndex) SettingsDivider(inset = 44.dp)
                }
            }
            FudGlassDialogActions(
                primaryText = stringResource(R.string.action_cancel),
                onPrimary = { addMethodTarget = null }
            )
        }
    }
}

@Composable
private fun StandaloneMethodsEditor(
    methods: List<FoodLogMethod>,
    hiddenMethods: List<FoodLogMethod>,
    onReorder: (Int, Int) -> Unit,
    onRemove: (FoodLogMethod) -> Unit,
    onAddMethodClick: () -> Unit
) {
    SectionCard(
        title = stringResource(R.string.settings_add_menu_standalone),
        footer = stringResource(R.string.settings_add_menu_standalone_footer)
    ) {
        methods.forEachIndexed { index, method ->
            MethodRow(
                label = stringResource(method.titleRes),
                icon = method.icon,
                canMoveUp = index > 0,
                canMoveDown = index < methods.lastIndex,
                onMoveUp = { onReorder(index, index - 1) },
                onMoveDown = { onReorder(index, index + 1) },
                onRemove = { onRemove(method) }
            )
            if (index < methods.lastIndex) SettingsDivider()
        }
        if (hiddenMethods.isNotEmpty()) {
            if (methods.isNotEmpty()) SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_add_menu_add_method),
                "",
                icon = Icons.Filled.Add,
                labelColor = AppColors.Calorie,
                showArrow = false,
                onClick = onAddMethodClick
            )
        }
    }
}

@Composable
private fun GroupEditor(
    groupIndex: Int,
    group: AddMenuGroupConfig,
    groupCount: Int,
    hiddenMethods: List<FoodLogMethod>,
    onMoveGroup: (Int) -> Unit,
    onNameChange: (String) -> Unit,
    onMoveMethod: (Int, Int) -> Unit,
    onRemoveMethod: (FoodLogMethod) -> Unit,
    onAddMethodClick: () -> Unit
) {
    val methods = group.methods.mapNotNull(FoodLogMethod::fromStorage)
    SectionCard(title = group.displayName()) {
        val isDefaultName = defaultGroupNameRes(group.name) != null
        Row(
            Modifier.fillMaxWidth().padding(horizontal = AppLayout.CardPadding).padding(top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = if (isDefaultName) "" else group.name,
                onValueChange = onNameChange,
                placeholder = { Text(group.displayName()) },
                label = { Text(stringResource(R.string.settings_add_menu_group_name)) },
                modifier = Modifier.weight(1f).padding(end = 8.dp),
                shape = RoundedCornerShape(AppLayout.FieldCorner),
                singleLine = true
            )
            if (groupIndex > 0) MoveUp { onMoveGroup(-1) }
            if (groupIndex < groupCount - 1) MoveDown { onMoveGroup(1) }
        }
        methods.forEachIndexed { index, method ->
            MethodRow(
                label = stringResource(method.titleRes),
                icon = method.icon,
                canMoveUp = index > 0,
                canMoveDown = index < methods.lastIndex,
                onMoveUp = { onMoveMethod(index, -1) },
                onMoveDown = { onMoveMethod(index, 1) },
                onRemove = { onRemoveMethod(method) }
            )
            if (index < methods.lastIndex) SettingsDivider()
        }
        if (hiddenMethods.isNotEmpty()) {
            if (methods.isNotEmpty()) SettingsDivider()
            SettingRow(
                stringResource(R.string.settings_add_menu_add_method),
                "",
                icon = Icons.Filled.Add,
                labelColor = AppColors.Calorie,
                showArrow = false,
                onClick = onAddMethodClick
            )
        }
    }
}

@Composable
private fun MethodRow(
    label: String,
    icon: ImageVector,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    SettingRowFrame(label, icon = icon) {
        if (canMoveUp) MoveUp(onMoveUp)
        if (canMoveDown) MoveDown(onMoveDown)
        SmallAction(
            Icons.Filled.Delete,
            stringResource(R.string.action_remove),
            MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
            onClick = onRemove
        )
    }
}

@Composable
internal fun MoveUp(onClick: () -> Unit) =
    SmallAction(Icons.Filled.ArrowUpward, stringResource(R.string.cd_move_up), settingsGrey, onClick = onClick)

@Composable
internal fun MoveDown(onClick: () -> Unit) =
    SmallAction(Icons.Filled.ArrowDownward, stringResource(R.string.cd_move_down), settingsGrey, onClick = onClick)

/** A small round icon button at the end of a row. */
@Composable
private fun SmallAction(
    icon: ImageVector,
    description: String,
    tint: Color,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, Modifier.size(20.dp), tint = if (enabled) tint else tint.copy(alpha = 0.3f))
    }
}

internal fun updateGroupCount(config: AddMenuConfig, count: Int): AddMenuConfig {
    if (count == 0) {
        return config.copy(
            groups = emptyList(),
            flatMethods = config.visibleMethods().map { it.storageKey }
        )
    }

    var groups = config.groups.toMutableList()
    var standalone = config.flatMethods
    if (groups.isEmpty()) {
        val flat = config.resolvedFlatMethods()
        groups = if (flat.isEmpty()) {
            AddMenuConfig.Default.groups.toMutableList()
        } else {
            standalone = emptyList()
            mutableListOf(
                AddMenuGroupConfig(
                    name = AddMenuConfig.DEFAULT_GROUP_FALLBACK_NAME,
                    methods = flat.map { it.storageKey }
                )
            )
        }
    }
    while (groups.size < count) {
        groups += AddMenuGroupConfig(
            name = AddMenuConfig.DEFAULT_GROUP_FALLBACK_NAME,
            methods = emptyList()
        )
    }
    while (groups.size > count) {
        groups.removeAt(groups.lastIndex)
    }
    return config.copy(groups = groups, flatMethods = standalone)
}
