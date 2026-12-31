package dev.klaiber.cirrus

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import dev.klaiber.cirrus.di.AppContainer
import dev.klaiber.cirrus.domain.model.ThemeMode
import dev.klaiber.cirrus.ui.AppContent
import dev.klaiber.cirrus.ui.Screen
import dev.klaiber.cirrus.ui.SettingsSection
import dev.klaiber.cirrus.ui.onboarding.OnboardingModel
import dev.klaiber.cirrus.ui.onboarding.OnboardingScreen
import dev.klaiber.cirrus.ui.onboarding.OnboardingStep
import dev.klaiber.cirrus.ui.theme.CirrusTheme
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PanelRenderTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun renderPanels() {
        val path = System.getenv("CIRRUS_CAPTURE_DIR")
        assumeTrue("Set CIRRUS_CAPTURE_DIR to run the desktop gallery", !path.isNullOrBlank())
        val dir = File(requireNotNull(path)).apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val app = AppContainer(folder.newFolder(), scope)

        fun render(name: String, mode: ThemeMode, panel: @Composable () -> Unit) {
            val scene = ImageComposeScene(2400, 1760, density = Density(2f)) {
                CirrusTheme(mode) { Surface(Modifier.fillMaxSize()) { panel() } }
            }
            try {
                // Let the real repositories load and Compose settle after the initial layout.
                repeat(12) {
                    scene.render().close()
                    Thread.sleep(60)
                }
                scene.render().use { image ->
                    assertEquals(2400, image.width)
                    assertEquals(1760, image.height)
                    requireNotNull(image.encodeToData()).use { data ->
                        assertTrue("Unexpectedly blank $name", data.size > 40000)
                        File(dir, "$name.png").writeBytes(data.bytes)
                    }
                }
            } finally {
                scene.close()
            }
        }

        fun capture(name: String, mode: ThemeMode, screen: Screen) = render(name, mode) {
            val stack = remember { mutableStateListOf<Screen>(screen) }
            AppContent(app, stack) {}
        }

        try {
            runBlocking { app.start() }
            val setup = OnboardingModel(
                app.settingsRepository, app.modelRepository, app.agentRepository, app.agentScheduler, scope,
            )
            render("welcome", ThemeMode.LIGHT) { OnboardingScreen(onFinished = {}, model = setup) }
            setup.next()
            assertEquals(OnboardingStep.HOST, setup.uiState.value.step)
            render("providers", ThemeMode.LIGHT) { OnboardingScreen(onFinished = {}, model = setup) }
            val chat = runBlocking {
                Showcase.seed(app.settingsRepository, app.conversationRepository, app.projects, wide = true)
            }
            capture("chat", ThemeMode.DARK, Screen.Chat(chat))
            capture("chat-light", ThemeMode.LIGHT, Screen.Chat(chat))
            app.projects.startPreview()
            assertNotNull(app.projects.preview.address.value)
            capture("workspace", ThemeMode.LIGHT, Screen.SettingsGroup(SettingsSection.WORKSPACE))
            capture("music", ThemeMode.DARK, Screen.SettingsGroup(SettingsSection.MUSIC))
            capture("settings", ThemeMode.LIGHT, Screen.Settings)
        } finally {
            app.projects.preview.close()
            scope.cancel()
        }
    }
}
