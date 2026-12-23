package com.apoorvdarshan.calorietracker.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.components.AppCard
import com.apoorvdarshan.calorietracker.ui.components.AppCardHeader
import com.apoorvdarshan.calorietracker.ui.components.AppIconTile
import com.apoorvdarshan.calorietracker.ui.components.AppLayout
import com.apoorvdarshan.calorietracker.ui.components.AppMeaning
import com.apoorvdarshan.calorietracker.ui.components.AppSectionTitle
import com.apoorvdarshan.calorietracker.ui.navigation.BottomNavScrollPadding
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

/** One calculation: its texts, written from shared/calculation-methods, and where the method comes from. */
private class CalcMethod(
    @StringRes val name: Int,
    val body: List<Int>,
    val formula: List<Int>,
    val sources: List<CalcSource>
)

private class CalcSource(val text: String, val url: String? = null)

private class CalcSection(@StringRes val title: Int, @StringRes val note: Int?, val methods: List<CalcMethod>)

/** Keep in step with CalculationMethodSection.all in iOS CalculationMethodsView.swift. */
private val calcSections = listOf(
    CalcSection(R.string.calc_sec_bmr, null, listOf(
        CalcMethod(
            R.string.calc_mifflin_name,
            listOf(R.string.calc_mifflin_body),
            listOf(R.string.calc_mifflin_formula),
            listOf(
                CalcSource(
                    "Mifflin MD, et al. (1990). “A new predictive equation for resting energy expenditure in healthy individuals.” Am J Clin Nutr 51(2):241–247.",
                    "https://pubmed.ncbi.nlm.nih.gov/2305711/"
                )
            )
        ),
        CalcMethod(
            R.string.calc_katch_name,
            listOf(R.string.calc_katch_body),
            listOf(R.string.calc_katch_formula),
            listOf(
                CalcSource(
                    "McArdle WD, Katch FI, Katch VL (2010). Exercise Physiology: Nutrition, Energy, and Human Performance, 7th ed. Lippincott Williams & Wilkins."
                )
            )
        )
    )),
    CalcSection(R.string.calc_sec_maintenance, R.string.calc_sec_maintenance_body, listOf(
        CalcMethod(
            R.string.calc_logs_name,
            listOf(R.string.calc_logs_body),
            listOf(R.string.calc_logs_formula),
            listOf(
                CalcSource(
                    "Hall KD, Chow CC (2011). “Estimating changes in free-living energy intake and its confidence interval.” Am J Clin Nutr 94(1):66–74.",
                    "https://pubmed.ncbi.nlm.nih.gov/21562087/"
                )
            )
        ),
        CalcMethod(
            R.string.calc_burn_name,
            listOf(R.string.calc_burn_body),
            listOf(R.string.calc_burn_formula),
            listOf(
                CalcSource(
                    "Shcherbina A, et al. (2017). “Accuracy in Wrist-Worn, Sensor-Based Measurements of Heart Rate and Energy Expenditure in a Diverse Cohort.” J Pers Med 7(2):3.",
                    "https://pubmed.ncbi.nlm.nih.gov/28538708/"
                )
            )
        ),
        CalcMethod(
            R.string.calc_activity_name,
            listOf(R.string.calc_activity_body),
            listOf(R.string.calc_activity_formula, R.string.calc_activity_factors),
            listOf(
                CalcSource(
                    "FAO/WHO/UNU (2001). Human energy requirements, chapter 5: Energy requirements of adults.",
                    "https://www.fao.org/4/y5686e/y5686e07.htm"
                )
            )
        )
    )),
    CalcSection(R.string.calc_sec_target, null, listOf(
        CalcMethod(
            R.string.calc_target_name,
            listOf(R.string.calc_target_body),
            listOf(R.string.calc_target_formula),
            listOf(
                CalcSource(
                    "Wishnofsky M (1958). “Caloric equivalents of gained or lost weight.” Am J Clin Nutr 6(5):542–546.",
                    "https://pubmed.ncbi.nlm.nih.gov/13594881/"
                )
            )
        ),
        CalcMethod(
            R.string.calc_forecast_name,
            listOf(R.string.calc_forecast_body),
            listOf(R.string.calc_forecast_formula),
            listOf(
                CalcSource(
                    "Hall KD, et al. (2011). “Quantification of the effect of energy imbalance on bodyweight.” Lancet 378(9793):826–837.",
                    "https://pubmed.ncbi.nlm.nih.gov/21872751/"
                )
            )
        ),
        CalcMethod(
            R.string.calc_balance_name,
            listOf(R.string.calc_balance_body),
            listOf(R.string.calc_balance_formula),
            listOf(
                CalcSource(
                    "Wishnofsky M (1958). “Caloric equivalents of gained or lost weight.” Am J Clin Nutr 6(5):542–546.",
                    "https://pubmed.ncbi.nlm.nih.gov/13594881/"
                )
            )
        )
    )),
    CalcSection(R.string.calc_sec_macros, null, listOf(
        CalcMethod(
            R.string.calc_macros_name,
            listOf(R.string.calc_macros_body),
            listOf(R.string.calc_macros_formula),
            listOf(
                CalcSource(
                    "Morton RW, et al. (2018). “A systematic review, meta-analysis and meta-regression of the effect of protein supplementation on resistance training-induced gains in muscle mass and strength in healthy adults.” Br J Sports Med 52(6):376–384.",
                    "https://pubmed.ncbi.nlm.nih.gov/28698222/"
                ),
                CalcSource(
                    "Jäger R, et al. (2017). “International Society of Sports Nutrition Position Stand: protein and exercise.” J Int Soc Sports Nutr 14:20.",
                    "https://pubmed.ncbi.nlm.nih.gov/28642676/"
                ),
                CalcSource(
                    "Helms ER, et al. (2014). “A systematic review of dietary protein during caloric restriction in resistance trained lean athletes.” Int J Sport Nutr Exerc Metab 24(2):127–138.",
                    "https://pubmed.ncbi.nlm.nih.gov/24092765/"
                )
            )
        ),
        CalcMethod(
            R.string.calc_nutrients_name,
            listOf(R.string.calc_nutrients_body),
            listOf(R.string.calc_nutrients_formula),
            listOf(
                CalcSource(
                    "National Institutes of Health, Office of Dietary Supplements. Nutrient Recommendations and Databases.",
                    "https://ods.od.nih.gov/HealthInformation/nutrientrecommendations.aspx"
                ),
                CalcSource(
                    "World Health Organization (2015). Guideline: sugars intake for adults and children.",
                    "https://www.who.int/publications/i/item/9789241549028"
                )
            )
        )
    )),
    CalcSection(R.string.calc_sec_food, null, listOf(
        CalcMethod(
            R.string.calc_food_name,
            listOf(
                R.string.calc_food_photo,
                R.string.calc_food_label,
                R.string.calc_food_barcode,
                R.string.calc_food_usda,
                R.string.calc_food_check
            ),
            emptyList(),
            listOf(
                CalcSource(
                    "U.S. Department of Agriculture. FoodData Central.",
                    "https://fdc.nal.usda.gov/"
                ),
                CalcSource(
                    "Open Food Facts.",
                    "https://world.openfoodfacts.org/"
                )
            )
        )
    )),
    CalcSection(R.string.calc_sec_workouts, null, listOf(
        CalcMethod(
            R.string.calc_workouts_name,
            listOf(R.string.calc_workouts_body),
            listOf(R.string.calc_workouts_formula),
            listOf(
                CalcSource(
                    "Herrmann SD, et al. (2024). “2024 Adult Compendium of Physical Activities: A third update of the energy costs of human activities.” J Sport Health Sci 13(1):6–12.",
                    "https://pubmed.ncbi.nlm.nih.gov/38242596/"
                )
            )
        )
    )),
    CalcSection(R.string.calc_sec_scores, null, listOf(
        CalcMethod(
            R.string.calc_diet_name,
            listOf(R.string.calc_diet_body),
            listOf(R.string.calc_diet_formula),
            listOf(
                CalcSource(
                    "Shams-White MM, et al. (2023). “Healthy Eating Index-2020: Review and Update Process to Reflect the Dietary Guidelines for Americans, 2020–2025.” J Acad Nutr Diet 123(9):1280–1288.",
                    "https://pubmed.ncbi.nlm.nih.gov/37201748/"
                ),
                CalcSource(
                    "U.S. Food and Drug Administration. Daily Values, 21 CFR 101.9.",
                    "https://www.ecfr.gov/current/title-21/chapter-I/subchapter-B/part-101/subpart-A/section-101.9"
                )
            )
        ),
        CalcMethod(
            R.string.calc_age_name,
            listOf(R.string.calc_age_body),
            listOf(R.string.calc_age_formula),
            listOf(
                CalcSource(
                    "Weight: Prospective Studies Collaboration (2009). Lancet 373(9669):1083–1096.",
                    "https://pubmed.ncbi.nlm.nih.gov/19299006/"
                ),
                CalcSource(
                    "Weight: Global BMI Mortality Collaboration (2016). Lancet 388(10046):776–786.",
                    "https://pubmed.ncbi.nlm.nih.gov/27423262/"
                ),
                CalcSource(
                    "Activity: Moore SC, et al. (2012). PLoS Med 9(11):e1001335.",
                    "https://pubmed.ncbi.nlm.nih.gov/23139642/"
                ),
                CalcSource(
                    "Steps: Paluch AE, et al. (2022). Lancet Public Health 7(3):e219–e228.",
                    "https://pubmed.ncbi.nlm.nih.gov/35247352/"
                ),
                CalcSource(
                    "Diet: Shan Z, et al. (2023). JAMA Intern Med 183(2):142–153.",
                    "https://pubmed.ncbi.nlm.nih.gov/36622660/"
                )
            )
        )
    )),
    CalcSection(R.string.calc_sec_body, null, listOf(
        CalcMethod(
            R.string.calc_scale_name,
            listOf(R.string.calc_scale_body),
            listOf(R.string.calc_scale_formula),
            listOf(
                CalcSource(
                    "Sun SS, et al. (2003). “Development of bioelectrical impedance analysis prediction equations for body composition with the use of a multicomponent model for use in epidemiologic surveys.” Am J Clin Nutr 77(2):331–340.",
                    "https://pubmed.ncbi.nlm.nih.gov/12540391/"
                ),
                CalcSource(
                    "Matias CN, et al. (2021). “Fat-free Mass Bioelectrical Impedance Analysis Predictive Equation for Athletes using a 4-Compartment Model.” Int J Sports Med 42(1):27–32.",
                    "https://pubmed.ncbi.nlm.nih.gov/32770535/"
                )
            )
        ),
        CalcMethod(
            R.string.calc_tape_name,
            listOf(R.string.calc_tape_body),
            listOf(R.string.calc_tape_formula),
            listOf(
                CalcSource(
                    "Hodgdon JA, Beckett MB (1984). Prediction of percent body fat for U.S. Navy men and women. Naval Health Research Center, reports 84-11 and 84-29. Equations reprinted in Body Composition and Physical Performance, National Academies Press (1990).",
                    "https://www.ncbi.nlm.nih.gov/books/NBK235939/"
                )
            )
        ),
        CalcMethod(
            R.string.calc_ratios_name,
            listOf(R.string.calc_ratios_body),
            listOf(R.string.calc_ratios_formula),
            listOf(
                CalcSource(
                    "World Health Organization (2011). Waist circumference and waist–hip ratio: report of a WHO expert consultation, 2008.",
                    "https://www.who.int/publications/i/item/9789241501491"
                ),
                CalcSource(
                    "National Institute for Health and Care Excellence (2025). Overweight and obesity management, guideline NG246.",
                    "https://www.nice.org.uk/guidance/ng246"
                ),
                CalcSource(
                    "Frame size: Grant JP (1980). Handbook of Total Parenteral Nutrition. W.B. Saunders."
                )
            )
        )
    ))
)

/**
 * Explains every calculation Fud AI makes, with the formula and links to the sources. The texts are shared with
 * iOS CalculationMethodsView. Reachable from Settings → Goals & Nutrition → Calculation Methods and from
 * onboarding's plan page.
 */
@Composable
fun CalculationMethodsScreen(
    /** The page the back button returns to. */
    backTitle: String = stringResource(R.string.nav_settings),
    onBack: () -> Unit
) {
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = AppLayout.SideMargin),
            contentPadding = PaddingValues(
                top = 14.dp,
                bottom = BottomNavScrollPadding
            ),
            verticalArrangement = Arrangement.spacedBy(AppLayout.CardSpacing)
        ) {
            item {
                SettingsDetailHeader(backTitle, stringResource(R.string.settings_calc_methods), onBack)
            }
            item {
                CalcNoteCard(R.string.calc_intro_title, Icons.Outlined.Calculate, R.string.calc_intro_body, R.string.calc_intro_when)
            }
            item { CalcNoteCard(R.string.calc_sent_title, Icons.Outlined.AutoAwesome, R.string.calc_sent_body) }

            calcSections.forEach { section ->
                item {
                    Column(
                        Modifier.padding(top = AppLayout.SectionSpacing - AppLayout.CardSpacing),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AppSectionTitle(stringResource(section.title))
                        if (section.note != null) {
                            Text(
                                stringResource(section.note),
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = settingsGrey
                            )
                        }
                    }
                }
                items(section.methods) { CalcMethodCard(it) }
            }

            item {
                CalcNoteCard(
                    R.string.settings_not_medical_title, Icons.Outlined.WarningAmber, R.string.settings_not_medical_body,
                    color = AppMeaning.Warning,
                    modifier = Modifier.padding(top = AppLayout.SectionSpacing - AppLayout.CardSpacing)
                )
            }
        }
    }
}

@Composable
private fun CalcNoteCard(
    @StringRes title: Int,
    icon: ImageVector,
    @StringRes vararg lines: Int,
    modifier: Modifier = Modifier,
    color: Color = AppColors.Calorie
) {
    AppCard(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIconTile(icon, color = color)
            AppCardHeader(stringResource(title))
        }
        lines.forEach { CalcLine(it) }
    }
}

@Composable
private fun CalcLine(@StringRes text: Int) {
    Text(
        stringResource(text),
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSurface
    )
}

private val OperatorGap = Regex("([+−×=÷]) ")

@Composable
private fun CalcMethodCard(method: CalcMethod) {
    AppCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        AppCardHeader(stringResource(method.name))
        method.body.forEach { CalcLine(it) }
        if (method.formula.isNotEmpty()) {
            Text(
                // Ties each operator to what follows, so a long formula breaks before an operator, not inside a sum.
                method.formula.map { stringResource(it) }.joinToString("\n").replace(OperatorGap, "$1\u00A0"),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(AppLayout.FieldCorner))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            )
        }
        Column {
            Text(
                stringResource(R.string.section_source),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = settingsGrey
            )
            method.sources.forEach { CalcSourceRow(it) }
        }
    }
}

@Composable
private fun CalcSourceRow(source: CalcSource) {
    val uriHandler = LocalUriHandler.current
    Row(
        if (source.url == null) Modifier.padding(vertical = 6.dp) else Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable(
                onClickLabel = stringResource(R.string.calculation_open_source_link),
                role = Role.Button
            ) { uriHandler.openUri(source.url) }
            .heightIn(min = 48.dp)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            source.text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Normal,
            color = settingsGrey,
            modifier = Modifier.weight(1f)
        )
        if (source.url != null) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, tint = AppColors.Calorie, modifier = Modifier.size(16.dp))
        }
    }
}
