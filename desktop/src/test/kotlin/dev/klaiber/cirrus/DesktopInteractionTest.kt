package dev.klaiber.cirrus

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import dev.klaiber.cirrus.di.AppContainer
import dev.klaiber.cirrus.domain.model.ThemeMode
import dev.klaiber.cirrus.ui.AppContent
import dev.klaiber.cirrus.ui.Screen
import dev.klaiber.cirrus.ui.SettingsSection
import dev.klaiber.cirrus.ui.theme.CirrusTheme
import kotlinx.coroutines.*
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.jetbrains.skia.Image
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalTestApi::class)
class DesktopInteractionTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun workspaceRetainsEditsAndRotatesThePreviewOnlyOnRefresh() = runSkikoComposeUiTest(
        size = Size(1200f, 880f), density = Density(1f), testTimeout = 60.seconds,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val app = AppContainer(folder.newFolder(), scope)
        val project = app.projects
        val file = "site/style.css"
        val updated = "body { color: #173c60 }"
        try {
            app.start()
            Showcase.seed(app.settingsRepository, app.conversationRepository, project, wide = true)
            val original = project.read(file)
            setContent {
                val stack = remember { mutableStateListOf<Screen>(Screen.SettingsGroup(SettingsSection.WORKSPACE)) }
                CirrusTheme(ThemeMode.LIGHT) {
                    Surface(Modifier.fillMaxSize()) { AppContent(app, stack) {} }
                }
            }
            fun awaitText(text: String) = waitUntil(timeoutMillis = 10_000) {
                onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            }
            awaitText(file)
            onNodeWithText("Local web server").assertIsOff().performClick()
            awaitText("Open site")
            val before = requireNotNull(project.preview.address.value)
            onNodeWithText(file).performClick()
            awaitText("Edit file")
            onNodeWithText("Save changes").assertIsNotEnabled()
            onNode(hasSetTextAction() and hasText(file)).performTextReplacement("brief.md")
            onNodeWithText("Save a copy").assertIsNotEnabled()
            onNodeWithText("This file already exists.", substring = true).assertIsDisplayed()
            onNode(hasSetTextAction() and hasText("brief.md")).performTextReplacement(file)
            onNode(hasSetTextAction() and hasText(original)).performTextReplacement(updated)
            onNodeWithText("Cancel").performClick()
            onNodeWithText("Keep editing").performClick()
            assertEquals(original, project.read(file))
            onNodeWithText("Save changes").performClick()
            awaitText("Saved $file")
            assertEquals(updated, project.read(file))
            assertEquals(before, project.preview.address.value)
            onNodeWithText("The site has changed.", substring = true).assertIsDisplayed()
            onNodeWithText("Refresh").performClick()
            awaitText("Preview updated. Use the new link.")
            assertNotEquals(before, requireNotNull(project.preview.address.value))
            onNodeWithText("The site has changed.", substring = true).assertDoesNotExist()
            onNodeWithText("Local web server").assertIsOn().performClick()
            waitUntil(timeoutMillis = 10_000) { project.preview.address.value == null }
            onNodeWithText("Open site").assertDoesNotExist()
        } finally {
            project.preview.close()
            scope.cancel()
        }
    }

    @Test
    fun reviewAndCancelSoloistSuggestion() = runSkikoComposeUiTest(
        size = Size(2400f, 1760f), density = Density(2f), testTimeout = 45.seconds,
    ) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val app = AppContainer(folder.newFolder(), scope)
        val requests = CopyOnWriteArrayList<RecordedRequest>()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val body = when (request.url.encodedPath) {
                    "/api/chat" -> """
                        {"message":{"role":"assistant","content":"set_vol"}}
                        {"message":{"role":"assistant","content":"ume 30"},"done":true,"done_reason":"stop"}
                    """.trimIndent()
                    "/api/tags" -> """{"models":[{"name":"mock"}]}"""
                    "/api/show" -> """{"capabilities":["completion"]}"""
                    else -> return MockResponse.Builder().code(404).build()
                }
                return MockResponse.Builder().body(body).build()
            }
        }
        try {
            server.start()
            app.start()
            Showcase.seed(app.settingsRepository, app.conversationRepository, app.projects, wide = true)
            app.settingsRepository.setBaseUrl(server.url("/").toString())
            app.settingsRepository.setDefaultModel("mock")
            setContent {
                val stack = remember { mutableStateListOf<Screen>(Screen.SettingsGroup(SettingsSection.MUSIC)) }
                CirrusTheme(ThemeMode.DARK) {
                    Surface(Modifier.fillMaxSize()) { AppContent(app, stack) {} }
                }
            }
            onNodeWithText("Suggest control").assertIsNotEnabled()
            onNodeWithText("Ask for a playback control").performTextInput("Turn the volume down to 30%")
            onNodeWithText("Suggest control").assertIsEnabled().performClick()
            val apply = "Apply · Set volume to 30%"
            waitUntil(timeoutMillis = 15_000) {
                onAllNodesWithText(apply).fetchSemanticsNodes().isNotEmpty()
            }
            onNodeWithText(apply).assertIsDisplayed()
            val chat = requests.single { it.url.encodedPath == "/api/chat" }
            assertNull(chat.headers["Authorization"])
            val wire = requireNotNull(chat.body).utf8()
            assertTrue(wire.contains("Turn the volume down to 30%"))
            assertFalse(wire.contains(Showcase.TITLE))
            // Capture the real decision point. No player or Spotify credentials are needed.
            System.getenv("CIRRUS_CAPTURE_DIR")?.let { path ->
                val dir = File(path).apply { mkdirs() }
                val capture = captureToImage()
                assertEquals(2400, capture.width)
                assertEquals(1760, capture.height)
                Image.makeFromBitmap(capture.asSkiaBitmap()).use { image ->
                    requireNotNull(image.encodeToData()).use { data ->
                        File(dir, "music.png").writeBytes(data.bytes)
                    }
                }
            }
            onNodeWithText("Cancel").performClick()
            onNodeWithText(apply).assertDoesNotExist()
            onNodeWithText("Cancelled").assertIsDisplayed()
        } finally {
            scope.cancel()
            server.close()
        }
    }
}
