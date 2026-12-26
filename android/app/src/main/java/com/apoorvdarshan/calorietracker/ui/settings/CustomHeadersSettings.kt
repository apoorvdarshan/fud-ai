package com.apoorvdarshan.calorietracker.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.AIProvider
import com.apoorvdarshan.calorietracker.services.ai.CustomHeader
import com.apoorvdarshan.calorietracker.services.ai.CustomHeaders
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppPrimaryButton
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/** Opens the extra headers of the custom provider, and says how many there are. Other providers have none. */
@Composable
internal fun CustomHeadersRow(provider: AIProvider, vm: SettingsViewModel, keyRevision: Int) {
    if (provider != AIProvider.CUSTOM_OPENAI) return
    var isOpen by remember { mutableStateOf(false) }
    val count = remember(keyRevision) { vm.container.keyStore.customHeaders().size }
    SettingRow(
        stringResource(R.string.custom_headers_title), if (count > 0) count.toString() else "", Icons.Outlined.DataObject,
        modifier = Modifier.testTag("settings.ai.headers")
    ) { isOpen = true }
    if (isOpen) CustomHeadersSheet(vm) { isOpen = false }
}

@Composable
private fun CustomHeadersSheet(vm: SettingsViewModel, onDismiss: () -> Unit) {
    val headers = remember {
        mutableStateListOf<CustomHeader>().apply { addAll(vm.container.keyStore.customHeaders().ifEmpty { listOf(CustomHeader()) }) }
    }
    // Shown after Save was tapped, until something changes.
    var problem by remember { mutableStateOf<Pair<Int, CustomHeaders.Problem>?>(null) }
    var failed by remember { mutableStateOf(false) }
    fun change(index: Int, header: CustomHeader) {
        headers[index] = header
        problem = null
    }
    fun save() {
        // Rows that stay empty go away first, so the places match what is checked.
        val cleaned = CustomHeaders.cleaned(headers)
        headers.clear()
        headers.addAll(cleaned)
        problem = cleaned.indices.firstNotNullOfOrNull { index -> CustomHeaders.problem(cleaned, index)?.let { index to it } }
        if (problem != null) return
        failed = runCatching { vm.saveCustomHeaders(cleaned) }.isFailure
        if (!failed) onDismiss()
    }
    SettingsSheetFrame(onDismiss) {
        AppSectionTitle(stringResource(R.string.custom_headers_title))
        SettingsFootnote(stringResource(R.string.custom_headers_help))
        headers.forEachIndexed { index, header ->
            SectionCard {
                HeaderFields(header, problem?.takeIf { it.first == index }?.second, change = { change(index, it) }) {
                    headers.removeAt(index)
                    problem = null
                }
            }
        }
        if (headers.size < CustomHeaders.MAX_COUNT) SectionCard {
            SettingRow(
                stringResource(R.string.custom_headers_add), "", Icons.Filled.Add, labelColor = AppColors.Calorie, showArrow = false
            ) { headers.add(CustomHeader()) }
        }
        SettingsFootnote(stringResource(R.string.custom_headers_session))
        if (failed) SettingsNotice(stringResource(R.string.coach_proposal_save_failed), color = MaterialTheme.colorScheme.error)
        AppPrimaryButton(stringResource(R.string.action_save), onClick = ::save)
    }
}

@Composable
private fun HeaderFields(
    header: CustomHeader, problem: CustomHeaders.Problem?, change: (CustomHeader) -> Unit, remove: () -> Unit
) = Column(
    Modifier.padding(start = AppLayout.CardPadding, end = 4.dp, top = 8.dp, bottom = 12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp)
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        HeaderField(R.string.custom_headers_name, header.name, Modifier.weight(1f)) { change(header.copy(name = it)) }
        IconButton(onClick = remove) {
            Icon(Icons.Outlined.Delete, stringResource(R.string.action_remove), tint = settingsGrey)
        }
    }
    HeaderField(R.string.custom_headers_value, header.value, Modifier.fillMaxWidth().padding(end = AppLayout.CardPadding - 4.dp)) {
        change(header.copy(value = it))
    }
    if (problem != null) SettingsNotice(stringResource(problem.message), color = MaterialTheme.colorScheme.error)
}

/** The password keyboard keeps a secret out of the keyboard's suggestions; the text itself stays readable. */
@Composable
private fun HeaderField(@StringRes label: Int, text: String, modifier: Modifier, edit: (String) -> Unit) {
    val name = stringResource(label)
    FudGlassTextField(
        text, edit, modifier.semantics { contentDescription = name }, name,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password)
    )
}

@get:StringRes
private val CustomHeaders.Problem.message: Int
    get() = when (this) {
        CustomHeaders.Problem.NAME -> R.string.custom_headers_problem_name
        CustomHeaders.Problem.NOT_ALLOWED -> R.string.custom_headers_problem_not_allowed
        CustomHeaders.Problem.REPEATED -> R.string.custom_headers_problem_repeated
        CustomHeaders.Problem.VALUE -> R.string.custom_headers_problem_value
        CustomHeaders.Problem.TOO_LONG -> R.string.custom_headers_problem_too_long
    }
