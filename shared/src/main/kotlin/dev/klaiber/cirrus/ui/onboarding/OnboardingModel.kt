package dev.klaiber.cirrus.ui.onboarding

import dev.klaiber.cirrus.data.remote.ApiCredentials
import dev.klaiber.cirrus.data.remote.OllamaException
import dev.klaiber.cirrus.data.repository.AgentRepository
import dev.klaiber.cirrus.data.repository.ModelRepository
import dev.klaiber.cirrus.data.repository.SettingsRepository
import dev.klaiber.cirrus.domain.agents.AgentScheduler
import dev.klaiber.cirrus.domain.model.AgentTemplate
import dev.klaiber.cirrus.domain.userMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Android retains this in a ViewModel. Desktop ties the same state to its window. */
class OnboardingModel(
    internal val settings: SettingsRepository,
    private val models: ModelRepository,
    private val agents: AgentRepository,
    private val scheduler: AgentScheduler,
    private val scope: CoroutineScope,
) {
    private val _uiState = MutableStateFlow(settings.current.value.let { current ->
        OnboardingUiState(
            host = HostChoice.fromUrl(current.baseUrl),
            localUrl = current.baseUrl.takeIf { it != ApiCredentials.DEFAULT_BASE_URL } ?: DEFAULT_LOCAL_URL,
            hasSavedKey = current.hasApiKey,
            plan = current.chatGptPlan,
            selectedModel = current.defaultModel,
            gitHubSaved = current.hasGitHubToken,
            elevenLabsSaved = current.hasElevenLabsKey,
            models = models.currentModels(),
        )
    })
    val uiState = _uiState.asStateFlow()
    private var probeJob: Job? = null

    private fun editConnection(change: (OnboardingUiState) -> OnboardingUiState) {
        if (_uiState.value.saving) return
        probeJob?.cancel()
        _uiState.update { change(it).copy(probe = ConnectionProbe.Untried, saveError = null) }
    }

    fun setHost(choice: HostChoice) {
        if (choice != _uiState.value.host) editConnection { it.chooseHost(choice) }
    }

    fun setLocalUrl(url: String) = editConnection {
        it.copy(localUrl = url, apiKey = "", hasSavedKey = false, plan = false, selectedModel = "", models = emptyList())
    }

    fun planChanged(connected: Boolean) {
        editConnection {
            it.copy(plan = connected, apiKey = "", hasSavedKey = connected, selectedModel = "", models = emptyList())
        }
        if (connected) testConnection()
    }

    fun setApiKey(key: String) = editConnection { it.copy(apiKey = key, selectedModel = "", models = emptyList()) }
    fun setGitHubToken(token: String) = _uiState.update { it.copy(gitHubToken = token, saveError = null) }
    fun setElevenLabsKey(key: String) = _uiState.update { it.copy(elevenLabsKey = key, saveError = null) }
    fun selectModel(name: String) = _uiState.update { it.copy(selectedModel = name) }

    fun chooseStarter(template: AgentTemplate?) = _uiState.update {
        it.copy(starterTemplate = if (it.starterTemplate == template) null else template)
    }

    private suspend fun saveEndpointKey(state: OnboardingUiState) {
        if (state.apiKey.isNotBlank()) check(settings.setApiKey(state.apiKey, state.endpointUrl))
        check(settings.credentials.baseUrl == state.endpointUrl)
    }

    /** Fetch a catalogue only. A test does not send a prompt or start an agent. */
    fun testConnection() {
        val state = _uiState.value
        if (!state.canTest) return
        _uiState.update { it.copy(probe = ConnectionProbe.Trying, saveError = null) }
        probeJob = scope.launch {
            try {
                settings.setBaseUrl(state.endpointUrl)
                ensureActive()
                saveEndpointKey(state)
                ensureActive()
                val target = settings.credentials.endpoint
                val result = models.refresh(target)
                ensureActive()
                val list = result.getOrThrow()
                check(target === settings.credentials.endpoint)
                _uiState.update { current ->
                    current.copy(
                        probe = ConnectionProbe.Reached(list.size),
                        models = list,
                        apiKey = "",
                        hasSavedKey = settings.credentials.apiKey != null,
                        selectedModel = current.selectedModel.ifBlank { list.singleOrNull()?.name.orEmpty() },
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ensureActive()
                val message = when {
                    state.isModal && error is OllamaException.ModelNotFound ->
                        "No model list. Check the URL or continue and enter the model ID from Modal."
                    error is OllamaException -> error.userMessage()
                    else -> "Check the endpoint and make sure this device can save the key."
                }
                _uiState.update { it.copy(probe = ConnectionProbe.Failed(message)) }
            }
        }
    }

    /** Only one save may advance the wizard or create a scheduled agent. */
    private fun submit(block: suspend (OnboardingUiState) -> Unit) {
        val state = _uiState.value
        if (state.saving) return
        _uiState.update { it.copy(saving = true, saveError = null) }
        scope.launch {
            try {
                block(state)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _uiState.update { it.copy(saveError = "Check your device storage and connection, then try again.") }
            } finally {
                _uiState.update { it.copy(saving = false) }
            }
        }
    }

    private suspend fun saveGitHub(token: String) {
        if (token.isBlank()) return
        check(settings.setGitHubToken(token.trim()))
        settings.setGitHubToolsEnabled(true)
        _uiState.update { it.copy(gitHubToken = "", gitHubSaved = true) }
    }

    private suspend fun saveSpeech(key: String) {
        if (key.isBlank()) return
        check(settings.setElevenLabsKey(key.trim()))
        _uiState.update { it.copy(elevenLabsKey = "", elevenLabsSaved = true) }
    }

    fun saveGitHubToken() = submit { saveGitHub(it.gitHubToken) }
    fun saveElevenLabsKey() = submit { saveSpeech(it.elevenLabsKey) }

    fun next() {
        val state = _uiState.value
        if (!state.canAdvance) return
        if (state.step == OnboardingStep.WELCOME) {
            advance(1)
            return
        }
        submit {
            when (state.step) {
                OnboardingStep.HOST -> {
                    settings.setBaseUrl(state.endpointUrl)
                    check(settings.credentials.baseUrl == state.endpointUrl)
                }
                OnboardingStep.KEY -> {
                    saveEndpointKey(state)
                    _uiState.update { it.copy(apiKey = "", hasSavedKey = settings.credentials.apiKey != null) }
                }
                OnboardingStep.MODEL -> {
                    check(settings.credentials.baseUrl == state.endpointUrl)
                    settings.setDefaultModel(state.selectedModel.trim())
                }
                OnboardingStep.EXTRAS -> {
                    saveGitHub(state.gitHubToken)
                    saveSpeech(state.elevenLabsKey)
                }
                else -> return@submit
            }
            advance(1)
        }
    }

    fun back() {
        if (_uiState.value.saving) return
        probeJob?.cancel()
        advance(-1)
    }

    private fun advance(delta: Int) = _uiState.update { state ->
        val steps = state.visibleSteps
        val destination = steps.getOrNull(steps.indexOf(state.step) + delta) ?: state.step
        state.copy(step = destination, probe = ConnectionProbe.Untried, saveError = null)
    }

    /** Skip preserves explicitly saved settings but never applies a draft key or a staged agent. */
    fun skip(onDone: () -> Unit) {
        probeJob?.cancel()
        submit {
            settings.setOnboardingCompleted(true)
            onDone()
        }
    }

    fun finish(onDone: () -> Unit) {
        if (_uiState.value.step != OnboardingStep.DONE) return
        submit { state ->
            state.starterTemplate?.let { template ->
                val agent = agents.create(
                    name = template.name,
                    prompt = template.prompt,
                    model = null,
                    minuteOfDay = template.minuteOfDay,
                    days = template.days,
                    toolsEnabled = template.toolsEnabled,
                    notifyOnFinish = true,
                )
                _uiState.update { it.copy(starterTemplate = null) }
                scheduler.schedule(agent)
            }
            settings.setOnboardingCompleted(true)
            onDone()
        }
    }
}
