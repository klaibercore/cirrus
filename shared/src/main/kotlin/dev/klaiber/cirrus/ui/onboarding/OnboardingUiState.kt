package dev.klaiber.cirrus.ui.onboarding

import dev.klaiber.cirrus.data.remote.ApiCredentials
import dev.klaiber.cirrus.domain.model.AgentTemplate
import dev.klaiber.cirrus.domain.model.ModelInfo

/** Where someone's models live. The rest of the wizard is shaped by this one answer. */
enum class HostChoice(
    val title: String,
    val summary: String,
    val fixedUrl: String? = null,
    val keysUrl: String? = null,
) {
    CLOUD("Ollama Cloud", "Use an Ollama account and API key.", ApiCredentials.DEFAULT_BASE_URL),
    OPENAI("OpenAI", "Use your ChatGPT plan or API key for GPT and Codex.", ApiCredentials.OPENAI,
        "https://platform.openai.com/api-keys"),
    CLAUDE("Claude", "Use Anthropic’s Messages API.", ApiCredentials.CLAUDE,
        "https://platform.claude.com/settings/keys"),
    LOCAL("Ollama or custom endpoint", "Your Ollama server or a Chat Completions service."),
    MODAL("Modal Model API", "Use your service URL and Modal proxy token.");

    companion object {
        fun fromUrl(url: String) = entries.firstOrNull { it.fixedUrl == ApiCredentials.normalizeBaseUrl(url) }
            ?: if (ApiCredentials.isModalUrl(url)) MODAL else LOCAL
    }
}

enum class OnboardingStep { WELCOME, HOST, KEY, MODEL, EXTRAS, DONE }

/** The result of actually trying the connection, rather than of having typed something. */
sealed interface ConnectionProbe {
    data object Untried : ConnectionProbe

    data object Trying : ConnectionProbe

    data class Reached(val modelCount: Int) : ConnectionProbe

    data class Failed(val message: String) : ConnectionProbe
}

data class OnboardingUiState(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val host: HostChoice = HostChoice.CLOUD,
    val localUrl: String = DEFAULT_LOCAL_URL,
    val apiKey: String = "",
    val hasSavedKey: Boolean = false,
    val plan: Boolean = false,
    val probe: ConnectionProbe = ConnectionProbe.Untried,
    val models: List<ModelInfo> = emptyList(),
    val selectedModel: String = "",
    val gitHubToken: String = "",
    val gitHubSaved: Boolean = false,
    val elevenLabsKey: String = "",
    val elevenLabsSaved: Boolean = false,
    val starterTemplate: AgentTemplate? = null,
) {
    val isCloud: Boolean get() = host == HostChoice.CLOUD

    val isModal get() = host == HostChoice.MODAL
    val endpointUrl get() = host.fixedUrl ?: ApiCredentials.normalizeBaseUrl(localUrl)
    val validHost get() = when (host) {
        HostChoice.CLOUD, HostChoice.OPENAI, HostChoice.CLAUDE -> true
        HostChoice.MODAL -> ApiCredentials.isModalUrl(localUrl)
        HostChoice.LOCAL -> ApiCredentials.valid(localUrl) &&
            (ALLOW_HTTP || endpointUrl.startsWith("https://", true))
    }

    val validKey get() = when {
        apiKey.isBlank() -> hasSavedKey || !ApiCredentials.requiresKey(endpointUrl)
        apiKey.trim().any { it.code !in 33..126 } -> false
        isModal -> apiKey.trim().matches(Regex("wk-[^ .\\s]+[.]ws-[^ .\\s]+"))
        else -> true
    }

    val canTest get() = validHost && probe !is ConnectionProbe.Trying && when (step) {
        OnboardingStep.HOST -> !endpointUrl.startsWith("https://", true)
        OnboardingStep.KEY -> validKey
        else -> false
    }

    val canAdvance: Boolean
        get() = probe !is ConnectionProbe.Trying && when (step) {
            OnboardingStep.HOST -> validHost
            OnboardingStep.KEY -> validKey
            OnboardingStep.MODEL -> selectedModel.isNotBlank() || (!endpointUrl.endsWith("/v1") && models.isEmpty())
            else -> true
        }

    fun chooseHost(choice: HostChoice): OnboardingUiState {
        if (choice == host) return this
        return copy(
            host = choice,
            localUrl = if (choice == HostChoice.LOCAL) DEFAULT_LOCAL_URL else "",
            apiKey = "", hasSavedKey = false, plan = false, selectedModel = "",
            models = emptyList(), probe = ConnectionProbe.Untried,
        )
    }

    val stepNumber: Int get() = visibleSteps.indexOf(step) + 1

    val stepCount: Int get() = visibleSteps.size

    /** Bearer credentials may only be configured over HTTPS. */
    val visibleSteps: List<OnboardingStep>
        get() = OnboardingStep.entries.filter { it != OnboardingStep.KEY || endpointUrl.startsWith("https://", true) }
}
