package dev.klaiber.cirrus

import dev.klaiber.cirrus.di.AppContainer
import dev.klaiber.cirrus.domain.model.AgentTemplate
import dev.klaiber.cirrus.ui.onboarding.ConnectionProbe
import dev.klaiber.cirrus.ui.onboarding.HostChoice
import dev.klaiber.cirrus.ui.onboarding.OnboardingModel
import dev.klaiber.cirrus.ui.onboarding.OnboardingStep
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SetupFlowTest {
    @get:Rule val folder = TemporaryFolder()

    private fun journey(block: suspend (OnboardingModel, AppContainer) -> Unit) = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val app = AppContainer(folder.newFolder(), scope)
        try {
            app.start()
            val model = OnboardingModel(
                app.settingsRepository, app.modelRepository, app.agentRepository, app.agentScheduler, this,
            )
            withTimeout(12_000) { block(model, app) }
        } finally {
            scope.cancel()
        }
    }

    private suspend fun OnboardingModel.advance(step: OnboardingStep) {
        next()
        assertEquals(step, uiState.first { !it.saving }.step)
    }

    @Test
    fun skipDoesNotSaveTypedKeysEnableToolsOrScheduleAnAgent() = journey { wizard, app ->
        wizard.advance(OnboardingStep.HOST)
        wizard.setHost(HostChoice.CLAUDE)
        wizard.advance(OnboardingStep.KEY)
        wizard.setApiKey("fake-key")
        wizard.setGitHubToken("fake-token")
        wizard.setElevenLabsKey("fake-speech")
        wizard.chooseStarter(AgentTemplate.All.first())
        val done = CompletableDeferred<Unit>()
        wizard.skip { done.complete(Unit) }
        done.await()
        val settings = app.settingsRepository.current.value
        assertTrue(settings.onboardingCompleted)
        assertFalse(settings.hasApiKey)
        assertFalse(settings.hasGitHubToken)
        assertFalse(settings.hasElevenLabsKey)
        assertFalse(settings.gitHubToolsEnabled)
        assertTrue(app.agentRepository.all().isEmpty())
    }

    @Test
    fun desktopProbeListsModelsWithoutCredentialsOrGeneratingText() = journey { wizard, app ->
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("""{"data":[{"id":"sample"}]}""").build())
            wizard.advance(OnboardingStep.HOST)
            wizard.setHost(HostChoice.LOCAL)
            wizard.setLocalUrl(server.url("/v1").toString())
            assertEquals(5, wizard.uiState.value.stepCount)
            assertFalse(app.settingsRepository.setApiKey("wrong", server.url("/v1").toString()))
            wizard.testConnection()
            val reached = wizard.uiState.first { it.probe !is ConnectionProbe.Trying }
            assertEquals(ConnectionProbe.Reached(1), reached.probe)
            assertEquals("sample", reached.selectedModel)
            wizard.advance(OnboardingStep.MODEL)
            wizard.advance(OnboardingStep.EXTRAS)
            wizard.advance(OnboardingStep.DONE)
            val done = CompletableDeferred<Unit>()
            wizard.finish { done.complete(Unit) }
            done.await()
            assertEquals(1, server.requestCount)
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/v1/models", request.url.encodedPath)
            assertNull(request.headers["Authorization"])
            assertEquals("sample", app.settingsRepository.current.value.defaultModel)
            val reopened = OnboardingModel(
                app.settingsRepository, app.modelRepository, app.agentRepository, app.agentScheduler, CoroutineScope(currentCoroutineContext()),
            )
            assertEquals(HostChoice.LOCAL, reopened.uiState.value.host)
            assertEquals("sample", reopened.uiState.value.selectedModel)
            assertEquals(server.url("/v1").toString(), reopened.uiState.value.endpointUrl)
        }
    }

    @Test
    fun oldKeyCannotFollowAnEndpointChange() = journey { wizard, app ->
        val settings = app.settingsRepository
        wizard.advance(OnboardingStep.HOST)
        wizard.setHost(HostChoice.OPENAI)
        wizard.advance(OnboardingStep.KEY)
        wizard.setApiKey("only-for-openai")
        wizard.advance(OnboardingStep.MODEL)
        val before = settings.current.value
        assertTrue(before.hasApiKey)
        wizard.back()
        wizard.back()
        wizard.setHost(HostChoice.CLAUDE)
        wizard.advance(OnboardingStep.KEY)
        assertFalse(settings.setApiKey("late-key", before.baseUrl))
        assertFalse(settings.current.value.hasApiKey)
        assertFalse(wizard.uiState.value.canAdvance)
        assertTrue(wizard.uiState.value.models.isEmpty())
    }
}
