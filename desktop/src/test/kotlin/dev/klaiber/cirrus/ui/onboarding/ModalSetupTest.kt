package dev.klaiber.cirrus.ui.onboarding

import org.junit.Assert.*
import org.junit.Test

class ModalSetupTest {
    private val modal = OnboardingUiState(
        step = OnboardingStep.HOST, localUrl = "http://192.168.1.10:11434",
        apiKey = "old", hasSavedKey = true, selectedModel = "old",
    ).chooseHost(HostChoice.MODAL)

    @Test
    fun modalStartsEmptyAndRejectsCleartext() {
        assertEquals("", modal.localUrl)
        assertFalse(modal.hasSavedKey)
        assertEquals("", modal.apiKey)
        assertEquals("", modal.selectedModel)
        for (url in listOf("", "http://192.168.1.10:11434", "http://m.modal.direct",
            "https://m.modal.direct.example.org", "https://modal.com/model-apis", "https://m.modal.run?key=secret")) {
            assertFalse(url, modal.copy(localUrl = url).canAdvance)
        }
    }

    @Test
    fun onlyProbeAfterValidToken() {
        for (domain in listOf("team.us-west.modal.direct", "team--model.modal.run")) {
            for (suffix in listOf("", "/", "/v1", "/v1/chat/completions")) {
                val host = modal.copy(localUrl = "https://$domain$suffix")
                assertTrue(host.canAdvance)
                assertFalse(host.canTest)
                assertEquals("https://$domain/v1", host.endpointUrl)
                val key = host.copy(step = OnboardingStep.KEY)
                assertFalse(key.canTest)
                assertFalse(key.copy(apiKey = "Bearer wk-id.ws-secret").canAdvance)
                assertTrue(key.copy(apiKey = "wk-id.ws-secret").canTest)
                assertTrue(key.copy(hasSavedKey = true).canAdvance)
                assertFalse(key.copy(step = OnboardingStep.MODEL).canAdvance)
            }
        }
    }

    @Test
    fun desktopLocalOllamaStillWorks() {
        val local = modal.chooseHost(HostChoice.LOCAL)
        assertTrue(local.canTest)
        assertFalse(OnboardingStep.KEY in local.visibleSteps)
    }
}
