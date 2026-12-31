package dev.klaiber.cirrus

import android.graphics.Bitmap
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.klaiber.cirrus.domain.model.ThemeMode
import dev.klaiber.cirrus.domain.workspace.ProjectWorkspace
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Opt in on a disposable emulator via docs/screenshots/android.sh. No provider credentials. */
@RunWith(AndroidJUnit4::class)
class GalleryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val automation get() = instrumentation.uiAutomation
    private val app get() = instrumentation.targetContext.applicationContext as CirrusApp

    @Test
    fun setupChatFocusAndWebsite() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("showcase") == "true")
        val workspace = ProjectWorkspace(File(app.noBackupFilesDir, "projects"))
        runBlocking {
            val settings = app.settingsRepository.settings.first()
            check(!settings.onboardingCompleted && !settings.hasApiKey)
            check(app.conversationRepository.allConversationIds().isEmpty() && workspace.files().isEmpty())
            app.settingsRepository.setThemeMode(ThemeMode.LIGHT)
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            waitFor("Continue")
            capture("welcome")
            click("Continue")
            waitFor("Where are your models?")
            waitFor("OpenAI")
            waitFor("Claude")
            waitFor("Modal Model API")
            capture("providers")
            click("Ollama or custom endpoint")
            fillField("http://192.168.1.10:11434")
            waitFor("Android requires HTTPS. Use a secure server address. HTTP connections are blocked.")
            click("Modal Model API")
            fillField("sample.modal.direct")
            waitFor("Next, enter your proxy token for https://sample.modal.direct/v1.")
            click("Continue")
            waitFor("Modal proxy token")
            click("Back")
            waitFor("Next, enter your proxy token for https://sample.modal.direct/v1.")
        }

        runBlocking { Showcase.seed(app.settingsRepository, app.conversationRepository, workspace) }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            click("Open conversations")
            waitFor(Showcase.TITLE)
            capture("conversations")
            click(Showcase.TITLE)
            waitFor("Along the river")
            capture("chat")
            click("localhost:11434")
            waitFor("Chat destination")
            waitFor("https://localhost:11434")
            click("Done")
            click("Focus")
            waitFor("Focus mode")
            capture("focus")
            // Do not request a screenshot of a protected window.
            click("Focus mode")
            await("Focus must protect the chat") { scenario.isProtected() }
            click("Reset")
            assertTrue("Reset should preserve Focus", scenario.isProtected())
            click("Focus mode")
            await("Leaving Focus must restore screen capture") { !scenario.isProtected() }
            instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            click("Open conversations")
            click(Showcase.CODE_TITLE)
            waitFor("Give the website the same colours as the walk.")
            capture("code")
            click("Open conversations")
            click("Settings")
            waitFor("Workspace")
            capture("settings")
            click("Workspace")
            waitFor("site/index.html")
            click("Local web server")
            waitFor("Open site")
            capture("workspace")
            click("Local web server")
            await("Stop serving the site") { nodes().none { it.matches("Open site") } }
            click("brief.md")
            waitFor("Save changes")
            fillField("copy.md")
            waitFor("Save a copy")
            click("Cancel")
            waitFor("Discard your changes?")
            click("Keep editing")
            waitFor("Save a copy")
            click("Cancel")
            click("Discard")
            waitFor("site/index.html")
            click("Actions for brief.md")
            click("Delete")
            waitFor("Delete brief.md?")
            click("Cancel")
            waitFor("brief.md")
            val shared = "A fresh draft from another app"
            scenario.onActivity { activity ->
                activity.startActivity(Intent(activity, MainActivity::class.java).apply {
                    action = Intent.ACTION_SEND
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shared)
                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                })
            }
            waitFor(shared)
            scenario.recreate()
            waitFor(shared)
            click("Open conversations")
            click(Showcase.TITLE)
            waitFor("Along the river")
            assertFalse("A consumed share leaked into another chat", nodes().any { it.matches(shared) })
        }
    }

    private fun ActivityScenario<MainActivity>.isProtected(): Boolean {
        var secure = false
        onActivity { secure = it.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0 }
        return secure
    }

    private fun nodes(): List<AccessibilityNodeInfo> = buildList {
        fun visit(node: AccessibilityNodeInfo?) {
            node ?: return
            if (node.isVisibleToUser) add(node)
            for (i in 0 until node.childCount) visit(node.getChild(i))
        }
        visit(automation.rootInActiveWindow)
    }

    private fun AccessibilityNodeInfo.matches(label: String) =
        text?.lines()?.any { it.trim() == label } == true || contentDescription?.toString() == label

    private fun await(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15000
        do {
            if (condition()) return
            SystemClock.sleep(120)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail("$description timed out. Visible labels: " +
            nodes().mapNotNull { it.text ?: it.contentDescription }.joinToString(" | ").take(1800))
    }

    private fun waitFor(label: String) = await("Find $label") { nodes().any { it.matches(label) } }

    private fun fillField(value: String) {
        await("Fill the first text field") {
            nodes().firstOrNull { it.isEditable }?.performAction(
                AccessibilityNodeInfo.ACTION_SET_TEXT,
                Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                },
            ) == true
        }
        instrumentation.waitForIdleSync()
    }

    private fun click(label: String) {
        await("Press $label") {
            val node = nodes().firstOrNull {
                it.matches(label)
            } ?: return@await false
            val target = generateSequence(node) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
            target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        instrumentation.waitForIdleSync()
        SystemClock.sleep(450)
    }

    private fun capture(name: String) {
        instrumentation.waitForIdleSync()
        automation.waitForIdle(500, 5000)
        val image = checkNotNull(automation.takeScreenshot())
        try {
            val output = File(app.filesDir, "gallery").apply { mkdirs() }
            File(output, "$name.png").outputStream().use {
                assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            image.recycle()
        }
    }
}
