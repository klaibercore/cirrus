package dev.klaiber.cirrus.ui.onboarding

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.klaiber.cirrus.ui.components.Hairline
import dev.klaiber.cirrus.ui.components.OutlinedPanel
import dev.klaiber.cirrus.ui.components.PillButton
import dev.klaiber.cirrus.ui.components.PillStyle
import dev.klaiber.cirrus.ui.components.readingMeasure
import dev.klaiber.cirrus.ui.theme.LargeContainerShape
import dev.klaiber.cirrus.ui.window.TitleBarHeight
import dev.klaiber.cirrus.ui.window.TrafficLightWidth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    model: OnboardingModel,
) {
    val state by model.uiState.collectAsState()

    Scaffold(
        topBar = {
            Column {
            // The wizard is the one screen with no sidebar to hold the traffic lights, so it pays
            // the title-bar strip itself and starts the step counter clear of the close button.
            Spacer(Modifier.height(TitleBarHeight))
            TopAppBar(
                title = {
                    Text(
                        text = "Step ${state.stepNumber} of ${state.stepCount}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = TrafficLightWidth),
                    )
                },
                actions = {
                    TextButton(enabled = !state.saving, onClick = { model.skip(onFinished) }) {
                        Text(if (state.step == OnboardingStep.DONE) "Close" else "Skip")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
            }
        },
        bottomBar = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Hairline()
                Row(
                    modifier = Modifier
                        .readingMeasure(WizardMeasure)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.step != state.visibleSteps.first()) {
                        PillButton(
                            label = "Back",
                            onClick = model::back,
                            enabled = !state.saving,
                            style = PillStyle.Secondary,
                        )
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        StepDots(current = state.stepNumber, total = state.stepCount)
                    }
                    if (state.step == OnboardingStep.DONE) {
                        PillButton(
                            label = "Start chatting",
                            onClick = { model.finish(onFinished) },
                            enabled = !state.saving,
                        )
                    } else {
                        PillButton(
                            label = "Continue",
                            onClick = model::next,
                            icon = Icons.AutoMirrored.Outlined.ArrowForward,
                            enabled = state.canAdvance,
                        )
                    }
                }
            }
        },
    ) { padding ->
        // Centred rather than left-aligned. Android had no choice — a phone *is* the measure — but
        // a wizard set hard against the left edge of a 1180pt window puts a paragraph of forty
        // words next to eight hundred points of nothing, and reads as a page that failed to load.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(key(state.step) { rememberScrollState() }),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.readingMeasure(WizardMeasure).padding(horizontal = 20.dp)) {
                SetupSteps(state, model)
            }
        }
    }
}

private val WizardMeasure = 620.dp

internal const val ALLOW_HTTP = true
internal const val DEFAULT_LOCAL_URL = "http://localhost:11434"
internal const val KEY_STORAGE_NOTE = "Cirrus saves keys in its data folder. Anyone who can read that folder can read them."

@Composable
internal fun NotificationsCard() {
    OutlinedPanel(shape = LargeContainerShape, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Outlined.Notifications,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Notifications", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "So a long answer, or a scheduled agent, can tell you it has finished.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
