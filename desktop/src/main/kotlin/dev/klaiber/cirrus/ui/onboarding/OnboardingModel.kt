package dev.klaiber.cirrus.ui.onboarding

import dev.klaiber.cirrus.data.remote.ApiCredentials
import dev.klaiber.cirrus.data.repository.AgentRepository
import dev.klaiber.cirrus.data.repository.ModelRepository
import dev.klaiber.cirrus.data.repository.SettingsRepository
import dev.klaiber.cirrus.domain.agents.AgentScheduler
import dev.klaiber.cirrus.domain.model.AgentTemplate
import dev.klaiber.cirrus.domain.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

/**
 * State for the screen, as a plain class rather than a `ViewModel`.
 *
 * A desktop window has no back stack for one to survive, so the equivalent lifetime is the
 * composition and the scope is passed in — see `ConversationsModel` for the full argument.
 */
class OnboardingModel(
    internal val settings: SettingsRepository,
    private val models: ModelRepository,
    private val agents: AgentRepository,
    private val scheduler: AgentScheduler,
    private val scope: CoroutineScope,
) {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    init {
        // Somebody re-running the wizard from settings has answers already; show them their own.
        val current = settings.current.value
        _uiState.update { state ->
            state.copy(
                host = HostChoice.fromUrl(current.baseUrl),
                localUrl = current.baseUrl.takeIf { it != ApiCredentials.DEFAULT_BASE_URL } ?: DEFAULT_LOCAL_URL,
                hasSavedKey = current.hasApiKey,
                plan = current.chatGptPlan,
                selectedModel = current.defaultModel,
                gitHubSaved = current.hasGitHubToken,
                elevenLabsSaved = current.hasElevenLabsKey,
                models = models.models.value,
            )
        }
    }

    fun setHost(choice: HostChoice) = _uiState.update {
        it.chooseHost(choice)
    }

    fun setLocalUrl(url: String) = _uiState.update {
        it.copy(localUrl = url, apiKey = "", hasSavedKey = false, selectedModel = "", models = emptyList(), probe = ConnectionProbe.Untried)
    }

    fun planChanged(connected: Boolean) {
        _uiState.update {
            it.copy(plan = connected, apiKey = "", hasSavedKey = connected, selectedModel = "",
                models = emptyList(), probe = ConnectionProbe.Untried)
        }
        if (connected) testConnection()
    }

    fun setApiKey(key: String) = _uiState.update {
        it.copy(apiKey = key, probe = ConnectionProbe.Untried)
    }

    fun setGitHubToken(token: String) = _uiState.update { it.copy(gitHubToken = token) }

    fun setElevenLabsKey(key: String) = _uiState.update { it.copy(elevenLabsKey = key) }

    fun selectModel(name: String) {
        _uiState.update { it.copy(selectedModel = name) }
    }

    fun chooseStarter(template: AgentTemplate?) = _uiState.update {
        it.copy(starterTemplate = if (it.starterTemplate == template) null else template)
    }

    /**
     * Saves what has been typed and then actually asks the host for its models.
     *
     * Saving first is deliberate: the credential holder the HTTP layer reads is fed from the same
     * store, so a probe against unsaved values would test something other than what the app will
     * do afterwards.
     */
    fun testConnection() {
        val state = _uiState.value
        if (!state.canTest) return
        _uiState.update { it.copy(probe = ConnectionProbe.Trying) }
        scope.launch {
            settings.setBaseUrl(state.endpointUrl)
            if (state.validKey && state.apiKey.isNotBlank()) settings.setApiKey(state.apiKey, state.endpointUrl)

            val result = models.refresh()
            if (_uiState.value.endpointUrl != state.endpointUrl || _uiState.value.apiKey != state.apiKey) return@launch
            result.fold(
                onSuccess = { list ->
                    _uiState.update { current ->
                        current.copy(
                            probe = ConnectionProbe.Reached(list.size),
                            models = list,
                            apiKey = "",
                            hasSavedKey = current.hasSavedKey || state.apiKey.isNotBlank(),
                            // Nothing chosen yet, and exactly one model, is not a choice.
                            selectedModel = current.selectedModel.ifBlank {
                                list.singleOrNull()?.name.orEmpty()
                            },
                        )
                    }
                    _uiState.value.selectedModel
                        .takeIf { it.isNotBlank() }
                        ?.let { settings.setDefaultModel(it) }
                },
                onFailure = { error ->
                    val message = if (state.isModal && error is dev.klaiber.cirrus.data.remote.OllamaException.ModelNotFound) {
                        "This service did not list models. Check the URL or continue and enter the model ID from Modal."
                    } else error.userMessage()
                    _uiState.update { it.copy(probe = ConnectionProbe.Failed(message)) }
                },
            )
        }
    }

    fun saveGitHubToken() {
        val token = _uiState.value.gitHubToken.trim()
        if (token.isEmpty()) return
        scope.launch {
            settings.setGitHubToken(token)
            // A token nobody offers to the model is a token that does nothing.
            settings.setGitHubToolsEnabled(true)
            _uiState.update { it.copy(gitHubToken = "", gitHubSaved = true) }
        }
    }

    fun saveElevenLabsKey() {
        val key = _uiState.value.elevenLabsKey.trim()
        if (key.isEmpty()) return
        scope.launch {
            settings.setElevenLabsKey(key)
            _uiState.update { it.copy(elevenLabsKey = "", elevenLabsSaved = true) }
        }
    }

    /**
     * Moves on, saving whatever the step collected.
     *
     * Testing the connection also saves, but nobody is obliged to test: a key typed carefully and
     * then lost because the user pressed Continue instead of "Test connection" is the single most
     * annoying way for a setup wizard to fail.
     */
    fun next() {
        val state = _uiState.value
        if (!state.canAdvance) return
        when (state.step) {
            OnboardingStep.HOST -> {
                scope.launch {
                    settings.setBaseUrl(state.endpointUrl)
                    if (_uiState.value == state) advance(1)
                }
                return
            }
            OnboardingStep.KEY -> if (state.apiKey.isNotBlank()) {
                scope.launch {
                    settings.setApiKey(state.apiKey, state.endpointUrl)
                    if (_uiState.value == state) {
                        _uiState.update { it.copy(apiKey = "", hasSavedKey = true) }
                        advance(1)
                    }
                }
                return
            }
            OnboardingStep.MODEL -> {
                scope.launch {
                    settings.setDefaultModel(state.selectedModel.trim())
                    if (_uiState.value == state) advance(1)
                }
                return
            }
            OnboardingStep.EXTRAS -> {
                saveGitHubToken()
                saveElevenLabsKey()
            }
            else -> Unit
        }
        advance(1)
    }

    fun back() = advance(-1)

    private fun advance(delta: Int) = _uiState.update { state ->
        val steps = state.visibleSteps
        val at = steps.indexOf(state.step)
        state.copy(step = steps.getOrElse(at + delta) { state.step })
    }

    /**
     * Closes the wizard.
     *
     * Marked done even when it was skipped: a wizard that reappears until it gets its way is worse
     * than no wizard, and everything it asks for is reachable from settings afterwards.
     */
    fun finish(onDone: () -> Unit) {
        val state = _uiState.value
        val template = state.starterTemplate
        scope.launch {
            // Skipping should not throw away something that was typed. "I pasted the key and it
            // did not save" is indistinguishable from a broken key from where the user is sitting.
            if (state.validKey && state.apiKey.isNotBlank()) settings.setApiKey(state.apiKey, state.endpointUrl)
            if (state.gitHubToken.isNotBlank()) {
                settings.setGitHubToken(state.gitHubToken.trim())
                settings.setGitHubToolsEnabled(true)
            }
            if (state.elevenLabsKey.isNotBlank()) settings.setElevenLabsKey(state.elevenLabsKey.trim())

            if (template != null) {
                val agent = agents.create(
                    name = template.name,
                    prompt = template.prompt,
                    model = null,
                    minuteOfDay = template.minuteOfDay,
                    days = template.days,
                    toolsEnabled = template.toolsEnabled,
                    notifyOnFinish = true,
                )
                scheduler.schedule(agent)
            }
            settings.setOnboardingCompleted(true)
            onDone()
        }
    }

}

internal const val ALLOW_HTTP = true
internal const val DEFAULT_LOCAL_URL = "http://localhost:11434"
