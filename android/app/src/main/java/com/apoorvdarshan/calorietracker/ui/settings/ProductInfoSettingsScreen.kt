package com.apoorvdarshan.calorietracker.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.apoorvdarshan.calorietracker.AppContainer
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.models.ProductInfoField
import com.apoorvdarshan.calorietracker.services.FoodDataCentralService
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.FudGlassTextField
import com.apoorvdarshan.calorietracker.ui.theme.AppColors
import kotlinx.coroutines.launch

/**
 * Settings → App Preferences → Product information (#427), the Android port of iOS
 * ProductInfoSettingsView: turn off the barcode product details block or choose which
 * Open Food Facts fields it shows. Allergen check is not one of these fields. Also holds the
 * opt-in USDA reference values for AI estimates (#762) and the optional USDA FoodData Central
 * key for barcodes Open Food Facts cannot use (#533).
 */
@Composable
fun ProductInfoSettingsScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    // null until DataStore answers, so a disabled block never flashes as enabled.
    val shown by container.prefs.productInfoShown.collectAsState<Boolean, Boolean?>(initial = null)
    val hidden by container.prefs.productInfoHiddenFields.collectAsState(initial = emptySet())
    val usdaReferenceValues by container.prefs.usdaReferenceValuesEnabled.collectAsState<Boolean, Boolean?>(initial = null)
    val scope = rememberCoroutineScope()

    SettingsSubPage(stringResource(R.string.product_information), onBack) {
        val isShown = shown ?: return@SettingsSubPage
        item {
            SectionCard(footer = stringResource(R.string.product_info_settings_footer)) {
                ToggleRow(
                    label = stringResource(R.string.product_info_settings_show),
                    checked = isShown,
                    onChange = { value -> scope.launch { container.prefs.setProductInfoShown(value) } }
                )
            }
        }
        if (isShown) {
            item {
                SectionCard(title = stringResource(R.string.product_info_settings_fields)) {
                    ProductInfoField.entries.forEachIndexed { index, field ->
                        if (index > 0) SettingsDivider(inset = AppLayout.CardPadding)
                        ToggleRow(
                            label = stringResource(field.labelRes),
                            checked = field !in hidden,
                            onChange = { visible ->
                                scope.launch { container.prefs.setProductInfoFieldHidden(field, !visible) }
                            }
                        )
                    }
                }
            }
        }
        usdaReferenceValues?.let { enabled ->
            item {
                UsdaReferenceValuesSection(
                    enabled = enabled,
                    onChange = { value -> scope.launch { container.prefs.setUsdaReferenceValuesEnabled(value) } }
                )
            }
        }
        item { UsdaFoodDataCentralKeySection(container) }
    }
}

/**
 * The opt-in USDA reference values for AI estimates (#762), the Android port of the iOS
 * section of the same name. The data is bundled, so it needs neither the key below nor a
 * network request.
 */
@Composable
private fun UsdaReferenceValuesSection(enabled: Boolean, onChange: (Boolean) -> Unit) {
    SectionCard(
        title = stringResource(R.string.usda_reference_values_title),
        footer = stringResource(R.string.usda_reference_values_footer)
    ) {
        ToggleRow(
            label = stringResource(R.string.usda_reference_values_toggle),
            checked = enabled,
            onChange = onChange
        )
    }
}

/**
 * The optional USDA FoodData Central key for barcodes Open Food Facts cannot use (#533). It is
 * kept in the encrypted key store; with no key the app never contacts FoodData Central.
 */
@Composable
private fun UsdaFoodDataCentralKeySection(container: AppContainer) {
    val uriHandler = LocalUriHandler.current
    var key by remember { mutableStateOf(container.keyStore.usdaFoodDataCentralApiKey().orEmpty()) }
    SectionCard(
        title = stringResource(R.string.usda_fooddata_central),
        footer = stringResource(R.string.usda_fdc_settings_footer)
    ) {
        Column(
            modifier = Modifier.padding(start = AppLayout.CardPadding, end = AppLayout.CardPadding, top = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FudGlassTextField(
                value = key,
                onValueChange = { value ->
                    key = value
                    container.keyStore.setUsdaFoodDataCentralApiKey(value)
                },
                placeholder = stringResource(R.string.usda_fdc_api_key_placeholder),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { uriHandler.openUri(FoodDataCentralService.API_KEY_SIGNUP_URL) },
                    contentPadding = PaddingValues(0.dp) // Starts where the field above starts.
                ) {
                    Text(stringResource(R.string.usda_fdc_get_key), color = AppColors.Calorie)
                }
                Spacer(Modifier.weight(1f))
                if (key.isNotEmpty()) {
                    TextButton(onClick = {
                        key = ""
                        container.keyStore.setUsdaFoodDataCentralApiKey(null)
                    }) {
                        Text(stringResource(R.string.settings_clear_key), color = AppColors.Calorie)
                    }
                }
            }
        }
    }
}
