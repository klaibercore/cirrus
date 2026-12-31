package dev.klaiber.cirrus.ui.onboarding

import dev.klaiber.cirrus.ALLOW_HTTP
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.klaiber.cirrus.domain.model.AgentTemplate
import dev.klaiber.cirrus.ui.CirrusBadge
import dev.klaiber.cirrus.ui.components.OutlinedPanel
import dev.klaiber.cirrus.ui.components.PillButton
import dev.klaiber.cirrus.ui.components.PillStyle
import dev.klaiber.cirrus.ui.theme.ContainerShape
import dev.klaiber.cirrus.ui.theme.LargeContainerShape
import dev.klaiber.cirrus.ui.theme.Pill

private const val KEYS_URL = "https://ollama.com/settings/keys"
private const val SIGN_UP_URL = "https://ollama.com"
private const val DOWNLOAD_URL = "https://ollama.com/download"
private const val GITHUB_TOKEN_URL = "https://github.com/settings/tokens"
private const val ELEVENLABS_URL = "https://elevenlabs.io/app/settings/api-keys"

@Composable
internal fun SetupSteps(
    state: OnboardingUiState,
    model: OnboardingModel,
    heading: @Composable () -> Unit = { WelcomeHeading() },
) {
    state.saveError?.let {
        StatusPanel(ok = false, title = "Could not save", body = it)
        Spacer(Modifier.height(12.dp))
    }
    when (state.step) {
        OnboardingStep.WELCOME -> WelcomeStep(heading)
        OnboardingStep.HOST -> HostStep(state, model)
        OnboardingStep.KEY -> KeyStep(state, model)
        OnboardingStep.MODEL -> ModelStep(state, model)
        OnboardingStep.EXTRAS -> ExtrasStep(state, model)
        OnboardingStep.DONE -> DoneStep(state, model)
    }
    Spacer(Modifier.height(32.dp))
}

@Composable
internal fun StepDots(current: Int, total: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(total) { index ->
            Box(
                modifier = Modifier
                    .size(if (index == current - 1) 8.dp else 6.dp)
                    .clip(Pill)
                    .background(
                        if (index == current - 1) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
            )
        }
    }
}

/** A heading and a paragraph, set the same way on every step so the wizard reads as one thing. */
@Composable
private fun StepHeader(title: String, body: String) {
    Spacer(Modifier.height(12.dp))
    Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(8.dp))
    Text(
        text = body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun WelcomeHeading() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CirrusBadge()
        Spacer(Modifier.height(16.dp))
        Text("Cirrus", style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun WelcomeStep(heading: @Composable () -> Unit) {
    heading()
    Spacer(Modifier.height(6.dp))
    Text(
        text = "One workspace for your models and files.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 36.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        FeatureRow(
            Icons.Outlined.Dns,
            "Choose a provider",
            "Use Ollama, OpenAI, Claude, your own server or Modal. Switch anytime in Settings.",
        )
        FeatureRow(
            Icons.Outlined.FolderOpen,
            "Keep a shared workspace",
            "Use the same files across chats and preview a website on this device.",
        )
        FeatureRow(
            Icons.Outlined.CenterFocusStrong,
            "Turn on Focus for a chat",
            "Pause tools, skills and memory recall. Your messages still go to the selected provider.",
        )
    }
}

@Composable
private fun FeatureRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Box(
            modifier = Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun HostStep(state: OnboardingUiState, model: OnboardingModel) {
    val uriHandler = LocalUriHandler.current

    StepHeader(
        title = "Where are your models?",
        body = "Choose where chat history, attachments and tool results are sent. Only use endpoints you trust.",
    )

    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HostChoice.entries.forEach { choice ->
            ChoiceCard(
                selected = state.host == choice,
                icon = when (choice) {
                    HostChoice.CLOUD -> Icons.Outlined.Cloud
                    HostChoice.OPENAI -> Icons.Outlined.Key
                    HostChoice.CLAUDE -> Icons.Outlined.Forum
                    HostChoice.LOCAL -> Icons.Outlined.Computer
                    HostChoice.MODAL -> Icons.Outlined.Memory
                },
                title = choice.title,
                body = choice.summary,
                onClick = { model.setHost(choice) },
            )
        }
    }
    if (state.host.fixedUrl == null) {
        val fields = remember { BringIntoViewRequester() }
        LaunchedEffect(state.host) { fields.bringIntoView() }
        Column(Modifier.bringIntoViewRequester(fields)) {
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = state.localUrl,
                onValueChange = model::setLocalUrl,
                label = { Text(if (state.isModal) "Modal service URL" else "Address") },
                placeholder = { Text(if (state.isModal) "https://…modal.direct/v1" else "https://your-server") },
                isError = state.localUrl.isNotBlank() && !state.validHost,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = ContainerShape,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = state.addressError ?: when {
                    state.isModal && state.validHost -> "Next, enter your proxy token for ${state.endpointUrl}."
                    state.isModal -> "Paste the HTTPS service URL from the Modal request example (.modal.direct or .modal.run). Cirrus adds /v1 automatically."
                    !ALLOW_HTTP -> "Android requires HTTPS. Use /v1 for Chat Completions and omit it for Ollama."
                    else -> "HTTP is unencrypted and cannot use keys. Use /v1 for OpenAI-compatible APIs and omit it for Ollama."
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state.addressError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (state.isModal) {
                LinkButton("Open Modal dashboard") { uriHandler.openUri("https://modal.com/model-apis") }
            } else {
                LinkButton("Install Ollama") { uriHandler.openUri(DOWNLOAD_URL) }
            }

            Spacer(Modifier.height(16.dp))
            if (state.validHost && !state.endpointUrl.startsWith("https://", true)) {
                ProbeRow(state = state, onTest = model::testConnection)
            }
        }
    }
}

@Composable
private fun KeyStep(state: OnboardingUiState, model: OnboardingModel) {
    val uriHandler = LocalUriHandler.current
    var visible by remember { mutableStateOf(false) }

    if (state.host == HostChoice.OPENAI) {
        dev.klaiber.cirrus.ui.ChatGptControls(model.settings, state.plan, model::planChanged)
        if (state.plan) {
            ProbeRow(state = state, onTest = model::testConnection)
            return
        }
        Spacer(Modifier.height(16.dp))
    }
    StepHeader(
        title = when {
            state.host.keysUrl != null -> state.host.title + " API key"
            state.isModal -> "Modal proxy token"
            state.isCloud -> "Your Ollama key"
            else -> "Endpoint key (optional)"
        },
        body = (when {
            state.host.keysUrl != null -> "Use a developer API key for " + state.endpointUrl +
                ". API usage is billed separately from chat subscriptions. "
            state.isModal -> "Join your token ID and secret with a period (wk-ID.ws-secret). Omit Bearer. Sent to ${state.endpointUrl}. "
            state.isCloud -> "Create a key at ollama.com. "
            else -> "Sent to ${state.endpointUrl}. "
        }) +
            KEY_STORAGE_NOTE,
    )

    state.host.keysUrl?.let { url ->
        LinkButton("Create an API key") { uriHandler.openUri(url) }
    }
    if (state.isCloud) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LinkButton("Create a key") { uriHandler.openUri(KEYS_URL) }
        LinkButton("ollama.com") { uriHandler.openUri(SIGN_UP_URL) }
    }

    Spacer(Modifier.height(18.dp))
    OutlinedTextField(
        value = state.apiKey,
        isError = state.apiKey.isNotBlank() && !state.validKey,
        onValueChange = model::setApiKey,
        label = { Text(if (state.hasSavedKey) "Replace key" else if (state.isModal) "Proxy token" else "API key") },
        placeholder = { Text(if (state.isModal) "wk-ID.ws-secret" else "paste your key") },
        singleLine = true,
        visualTransformation = if (visible) {
            VisualTransformation.None
        } else {
            PasswordVisualTransformation()
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) {
                        Icons.Outlined.VisibilityOff
                    } else {
                        Icons.Outlined.Visibility
                    },
                    contentDescription = if (visible) "Hide key" else "Show key",
                )
            }
        },
        shape = ContainerShape,
        modifier = Modifier.fillMaxWidth(),
    )

    Spacer(Modifier.height(8.dp))
    if (state.apiKey.isNotBlank() && !state.validKey) {
        Text(
            text = if (state.isModal) "Use wk-ID.ws-secret without spaces or a Bearer prefix."
                else "Paste only the key. Remove spaces, line breaks and any Bearer prefix.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall,
        )
    } else {
        Text(
            text = "Test connection only lists models. Chat, titles, suggestions and agents can incur charges." +
                if (state.isModal) " Modal Model API billing is separate from compute credits." else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (state.hasSavedKey && state.apiKey.isBlank()) {
        Spacer(Modifier.height(8.dp))
        Text(
            text = "A key is already saved on this device.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Spacer(Modifier.height(16.dp))
    ProbeRow(state = state, onTest = model::testConnection)
}

/** Listing models checks reachability. Some hosts allow public model lists. */
@Composable
private fun ProbeRow(state: OnboardingUiState, onTest: () -> Unit) {
    Column {
        PillButton(
            label = if (state.probe is ConnectionProbe.Reached) "Test again" else "Test connection",
            onClick = onTest,
            style = PillStyle.Secondary,
            enabled = state.canTest,
        )
        Spacer(Modifier.height(12.dp))
        when (val probe = state.probe) {
            is ConnectionProbe.Untried -> Unit
            is ConnectionProbe.Trying -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(10.dp))
                Text("Looking for models…", style = MaterialTheme.typography.bodySmall)
            }
            is ConnectionProbe.Reached -> StatusPanel(
                ok = true,
                title = if (probe.modelCount == 0) "Connected, but no models" else "Models found",
                body = when (probe.modelCount) {
                    0 -> "No models listed. Check your endpoint or enter a model ID in the next step."
                    1 -> "One model is available."
                    else -> "${probe.modelCount} models are available."
                },
            )
            is ConnectionProbe.Failed -> StatusPanel(
                ok = false,
                title = "Could not list models",
                body = probe.message,
            )
        }
    }
}

@Composable
private fun StatusPanel(ok: Boolean, title: String, body: String) {
    OutlinedPanel(
        shape = LargeContainerShape,
        color = if (ok) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.errorContainer
        },
        borderColor = if (ok) {
            MaterialTheme.colorScheme.outlineVariant
        } else {
            MaterialTheme.colorScheme.error
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        val onContainer = if (ok) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onErrorContainer
        }
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (ok) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = onContainer,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = onContainer)
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = onContainer,
                )
            }
        }
    }
}

@Composable
private fun ModelStep(state: OnboardingUiState, model: OnboardingModel) {
    StepHeader(
        title = "Pick a default model",
        body = if (state.isModal) "Use the exact model ID from the request example in your Modal dashboard."
        else "Every new conversation starts with this one. You can change it per conversation " +
            "from the title bar at any time.",
    )

    if (state.models.isEmpty() || state.models.size > MAX_MODEL_ROWS || state.endpointUrl.endsWith("/v1")) {
        OutlinedTextField(
            value = state.selectedModel,
            onValueChange = model::selectModel,
            label = { Text(if (state.models.isEmpty()) "Model ID from your endpoint" else "Search or enter a model ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
    }

    val matches = state.models.filter {
        state.models.size <= MAX_MODEL_ROWS || it.name.contains(state.selectedModel.trim(), ignoreCase = true) ||
            it.displayLabel?.contains(state.selectedModel.trim(), ignoreCase = true) == true
    }
    matches.take(MAX_MODEL_ROWS).forEach { candidate ->
        ChoiceCard(
            selected = state.selectedModel == candidate.name,
            icon = null,
            title = candidate.displayLabel ?: candidate.name,
            body = listOfNotNull(candidate.parameterSize, candidate.quantization, candidate.family)
                .joinToString(" · ")
                .ifBlank { "Available on this host" },
            onClick = { model.selectModel(candidate.name) },
        )
        Spacer(Modifier.height(8.dp))
    }

    if (matches.size > MAX_MODEL_ROWS) {
        Text(
            text = "Showing $MAX_MODEL_ROWS of ${matches.size} models. Type to narrow the list.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ExtrasStep(state: OnboardingUiState, model: OnboardingModel) {
    val uriHandler = LocalUriHandler.current
    var gitHubVisible by remember { mutableStateOf(false) }

    StepHeader(
        title = "Anything else?",
        body = "These extras are optional. Continue saves the keys you enter here. You can also add them later in Settings.",
    )

    NotificationsCard()

    Spacer(Modifier.height(16.dp))
    Text("GitHub", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Text(
        text = "Saving a token enables GitHub tools. The model can read issues, pull requests and code your token can access. Writes need separate permission.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(10.dp))
    if (state.gitHubSaved) {
        SavedRow("A GitHub token is saved.")
    } else {
        OutlinedTextField(
            value = state.gitHubToken,
            onValueChange = model::setGitHubToken,
            label = { Text("Personal access token") },
            placeholder = { Text("github_pat_… or ghp_…") },
            singleLine = true,
            visualTransformation = if (gitHubVisible) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { gitHubVisible = !gitHubVisible }) {
                    Icon(
                        imageVector = if (gitHubVisible) {
                            Icons.Outlined.VisibilityOff
                        } else {
                            Icons.Outlined.Visibility
                        },
                        contentDescription = if (gitHubVisible) "Hide token" else "Show token",
                    )
                }
            },
            shape = ContainerShape,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(
                label = "Save token",
                onClick = model::saveGitHubToken,
                enabled = state.gitHubToken.isNotBlank(),
            )
            LinkButton("Create one") { uriHandler.openUri(GITHUB_TOKEN_URL) }
        }
    }

    Spacer(Modifier.height(20.dp))
    Text("Read answers aloud", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Text(
        text = "Built-in speech needs no key. If you choose an ElevenLabs voice, the text is sent to ElevenLabs.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(10.dp))
    if (state.elevenLabsSaved) {
        SavedRow("An ElevenLabs key is saved.")
    } else {
        OutlinedTextField(
            value = state.elevenLabsKey,
            onValueChange = model::setElevenLabsKey,
            label = { Text("ElevenLabs key (optional)") },
            placeholder = { Text("sk_…") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            shape = ContainerShape,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(
                label = "Save key",
                onClick = model::saveElevenLabsKey,
                enabled = state.elevenLabsKey.isNotBlank(),
            )
            LinkButton("elevenlabs.io") { uriHandler.openUri(ELEVENLABS_URL) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DoneStep(state: OnboardingUiState, model: OnboardingModel) {
    StepHeader(
        title = "Ready",
        body = if (state.selectedModel.isNotBlank()) {
            "New conversations will use ${state.selectedModel}."
        } else {
            "Pick a model from the title bar whenever you are ready — everything else is set up."
        },
    )

    Text("Start with an agent?", style = MaterialTheme.typography.titleSmall)
    Spacer(Modifier.height(4.dp))
    Text(
        text = "A prompt that runs on a schedule and leaves the answer waiting for you. Its " +
            "threads stay on the agents screen, not in your conversation list. Pick one to " +
            "create it, or skip — you can add one any time.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))

    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AgentTemplate.All.filterNot { it.needsGitHub }.take(MAX_STARTER_AGENTS).forEach { template ->
            FilterChip(
                selected = state.starterTemplate == template,
                onClick = { model.chooseStarter(template) },
                label = { Text(template.name) },
            )
        }
    }

    state.starterTemplate?.let { template ->
        Spacer(Modifier.height(14.dp))
        OutlinedPanel(shape = LargeContainerShape, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text(
                    text = "${template.name} · %02d:%02d".format(
                        template.minuteOfDay / 60,
                        template.minuteOfDay % 60,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = template.prompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SavedRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Outlined.CheckCircle,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LinkButton(label: String, onClick: () -> Unit) {
    PillButton(
        label = label,
        onClick = onClick,
        style = PillStyle.Secondary,
        icon = Icons.AutoMirrored.Outlined.OpenInNew,
    )
}

/** One of a small set of mutually exclusive answers, as a card rather than a radio button. */
@Composable
private fun ChoiceCard(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    title: String,
    body: String,
    onClick: () -> Unit,
) {
    OutlinedPanel(
        onClick = onClick,
        shape = LargeContainerShape,
        color = if (selected) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        borderColor = if (selected) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        modifier = Modifier.fillMaxWidth().semantics {
            role = Role.RadioButton
            this.selected = selected
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp).heightIn(min = 46.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(23.dp),
                )
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            Icon(
                imageVector = if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private const val MAX_MODEL_ROWS = 8
private const val MAX_STARTER_AGENTS = 4
