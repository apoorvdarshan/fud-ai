package com.apoorvdarshan.calorietracker.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apoorvdarshan.calorietracker.R
import com.apoorvdarshan.calorietracker.ui.theme.AppColors

@Composable
internal fun WelcomeStep(onStart: () -> Unit, onUsedBefore: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.weight(1f)) {
            Column(
                // In the middle while it fits, scrolling once it doesn't.
                Modifier
                    .fadingEdges()
                    .verticalScroll(rememberScrollState())
                    .onboardingColumn()
                    .heightIn(min = maxHeight)
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_logo),
                    contentDescription = stringResource(R.string.onboarding_logo_description),
                    modifier = Modifier.size(112.dp)
                )
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.semantics(mergeDescendants = true) { heading() },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    WelcomeHeadline(stringResource(R.string.onboarding_welcome_line1), MaterialTheme.colorScheme.onBackground)
                    WelcomeHeadline(stringResource(R.string.onboarding_welcome_line2), AppColors.Calorie)
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(R.string.onboarding_welcome_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = secondaryColor(),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(28.dp))
                OnboardingCard(padding = 20.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        OnboardingFeatureRow(Icons.Outlined.PhotoCamera, stringResource(R.string.onboarding_feature_snap))
                        OnboardingFeatureRow(Icons.Outlined.Forum, stringResource(R.string.onboarding_feature_coach))
                        OnboardingFeatureRow(Icons.Outlined.FitnessCenter, stringResource(R.string.onboarding_feature_library))
                        OnboardingFeatureRow(Icons.Outlined.Widgets, stringResource(R.string.onboarding_feature_widgets))
                    }
                }
            }
        }
        OnboardingFooter(text = stringResource(R.string.action_get_started), onClick = onStart) {
            OnboardingQuietButton(
                text = stringResource(R.string.returning_entry),
                onClick = onUsedBefore,
                color = AppColors.Calorie,
                modifier = Modifier.testTag("onboarding.returningEntry")
            )
        }
    }
}

@Composable
private fun WelcomeHeadline(text: String, color: Color) {
    Text(text, fontSize = 34.sp, lineHeight = 41.sp, fontWeight = FontWeight.Bold, color = color, textAlign = TextAlign.Center)
}
