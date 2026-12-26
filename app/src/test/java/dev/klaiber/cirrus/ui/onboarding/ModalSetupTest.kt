package dev.klaiber.cirrus.ui.onboarding

import org.junit.Assert.*
import org.junit.Test

class ModalSetupTest {
    @Test
    fun androidBlocksCleartextBeforeTestingAndUsesModalDirect() {
        val local = OnboardingUiState(step = OnboardingStep.HOST).chooseHost(HostChoice.LOCAL)
        val example = local.copy(localUrl = "http://192.168.1.10:11434")
        assertFalse(example.canTest)
        assertFalse(example.canAdvance)
        val modal = example.chooseHost(HostChoice.MODAL)
        assertEquals("", modal.localUrl)
        val host = modal.copy(localUrl = "https://my-endpoint.us-west.modal.direct")
        assertEquals("https://my-endpoint.us-west.modal.direct/v1", host.endpointUrl)
        assertTrue(host.canAdvance)
        assertFalse(host.canTest)
        assertTrue(host.copy(step = OnboardingStep.KEY, apiKey = "wk-test.ws-test").canTest)
    }
}
