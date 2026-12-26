package dev.klaiber.cirrus.ui.onboarding

import dev.klaiber.cirrus.data.remote.ApiCredentials
import dev.klaiber.cirrus.domain.model.AgentTemplate
import dev.klaiber.cirrus.domain.model.ModelInfo

/** Where someone's models live. The rest of the wizard is shaped by this one answer. */
enum class HostChoice { CLOUD, MODAL, LOCAL }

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
    val endpointUrl get() = if (isCloud) ApiCredentials.DEFAULT_BASE_URL else ApiCredentials.normalizeBaseUrl(localUrl)
    val validHost get() = when (host) {
        HostChoice.CLOUD -> true
        HostChoice.MODAL -> ApiCredentials.isModalUrl(localUrl)
        HostChoice.LOCAL -> ApiCredentials.valid(localUrl) &&
            (ALLOW_HTTP || endpointUrl.startsWith("https://", true))
    }

    val validKey get() = when {
        apiKey.isBlank() -> hasSavedKey || (!isCloud && !isModal)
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
            OnboardingStep.MODEL -> selectedModel.isNotBlank() || (!isModal && models.isEmpty())
            else -> true
        }

    fun chooseHost(choice: HostChoice): OnboardingUiState {
        if (choice == host) return this
        return copy(
            host = choice,
            localUrl = if (choice == HostChoice.LOCAL) DEFAULT_LOCAL_URL else "",
            apiKey = "", hasSavedKey = false, selectedModel = "",
            models = emptyList(), probe = ConnectionProbe.Untried,
        )
    }

    val stepNumber: Int get() = visibleSteps.indexOf(step) + 1

    val stepCount: Int get() = visibleSteps.size

    /** Bearer credentials may only be configured over HTTPS. */
    val visibleSteps: List<OnboardingStep>
        get() = OnboardingStep.entries.filter { it != OnboardingStep.KEY || endpointUrl.startsWith("https://", true) }
}
