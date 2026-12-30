package dev.klaiber.cirrus

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.klaiber.cirrus.domain.model.ThemeMode
import dev.klaiber.cirrus.domain.workspace.ProjectWorkspace
import dev.klaiber.cirrus.domain.files.DesktopDownloadSink
import dev.klaiber.cirrus.data.remote.ApiCredentials
import dev.klaiber.cirrus.data.remote.OllamaClient
import dev.klaiber.cirrus.ui.*
import dev.klaiber.cirrus.ui.theme.CirrusTheme
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PanelRenderTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun renderPanels() {
        val dir = System.getenv("CIRRUS_CAPTURE_DIR")?.let(::File) ?: return
        dir.mkdirs()
        val project = ProjectWorkspace(folder.root.resolve("projects"))
        project.save("site/index.html", "<h1>Preview</h1>".toByteArray())
        project.save("notes.md", "Example".toByteArray())
        fun render(name: String, width: Int, mode: ThemeMode, panel: @Composable () -> Unit) {
            val scene = ImageComposeScene(width, 860) {
                CirrusTheme(mode) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.padding(20.dp)) {
                            panel()
                        }
                    }
                }
            }
            try {
                repeat(6) { scene.render().close(); Thread.sleep(60) }
                scene.render().use { image ->
                    File(dir, "$name.png").writeBytes(requireNotNull(image.encodeToData()).bytes)
                }
            } finally { scene.close() }
        }
        render("soloist", 620, ThemeMode.DARK) {
            SoloistPanel(OllamaClient(OkHttpClient(), Json, ApiCredentials()), "mock")
        }
        project.startPreview()
        try {
            render("workspace", 400, ThemeMode.LIGHT) {
                Text("Workspace", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(20.dp))
                WorkspacePanel(project, false, {}, DesktopDownloadSink())
            }
        } finally { project.preview.close() }
    }
}
