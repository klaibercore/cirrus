package dev.klaiber.cirrus

import dev.klaiber.cirrus.data.repository.ConversationRepository
import dev.klaiber.cirrus.data.repository.SettingsRepository
import dev.klaiber.cirrus.domain.model.Role
import dev.klaiber.cirrus.domain.model.ThemeMode
import dev.klaiber.cirrus.domain.model.ToolInvocation
import dev.klaiber.cirrus.domain.workspace.ProjectWorkspace

/** Fictional, offline data. This source set is only built into the two test targets. */
internal object Showcase {
    const val TITLE = "A field guide to blue hour"
    private const val MODEL = "qwen3:8b"

    suspend fun seed(
        settings: SettingsRepository,
        chats: ConversationRepository,
        workspace: ProjectWorkspace,
    ): String {
        check(chats.allConversationIds().isEmpty() && workspace.files().isEmpty())
        // Even a background refresh can only contact this device.
        settings.setBaseUrl("https://127.0.0.1:1")
        settings.setDefaultModel(MODEL)
        settings.setThemeMode(ThemeMode.DARK)
        settings.setShowStarterPrompts(false)
        settings.setShowStats(false)
        settings.setOnboardingCompleted(true)

        workspace.save("brief.md", "# Blue hour\nA pocket guide for a walk along the river.".toByteArray())
        workspace.save("site/index.html", """
            <!doctype html>
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <link rel="stylesheet" href="style.css">
            <title>Blue hour</title>
            <h1>Blue hour</h1><p>Three photographs on the way home.</p>
        """.trimIndent().toByteArray())
        workspace.save("site/style.css", """
            body { background: #112439; color: #b6dcff; margin: 12vw; font: 1.5rem system-ui; }
            h1 { font-size: 10vw; letter-spacing: -.05em; }
        """.trimIndent().toByteArray())
        for (title in listOf("Print sizes for the zine", "Night train to Vienna", "Map the riverside walk", "Contact sheet layout")) {
            val chat = chats.createConversation(MODEL, title = title)
            if (title == "Map the riverside walk") chats.setPinned(chat.id, true)
        }
        val chat = chats.createConversation(MODEL, title = TITLE, toolsEnabled = true)
        chats.appendMessage(chat.id, Role.USER,
            "Read the brief and plan three shots for my walk at blue hour.")
        chats.appendMessage(
            chat.id, Role.ASSISTANT,
            """
                ## Along the river

                Start at the footbridge **15 minutes after sunset**. Work from wide views to small details.

                1. **The bridge** — frame its reflection before the lights come on.
                2. **The ferry** — follow the wake with a slow shutter.
                3. **The last tram** — catch a warm window against the blue.

                Keep the white balance fixed so the three frames feel like a series.
            """.trimIndent(),
            model = MODEL,
            toolInvocations = listOf(ToolInvocation(
                id = "brief", name = "workspace_read", argumentsJson = """{"path":"brief.md"}""",
                resultJson = """{"text":"A pocket guide for a walk along the river."}""", durationMs = 8,
            )),
        )
        return chat.id
    }
}
