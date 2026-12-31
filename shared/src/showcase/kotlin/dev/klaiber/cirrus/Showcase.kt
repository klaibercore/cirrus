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
    const val CODE_TITLE = "Website colours"
    private const val MODEL = "qwen3:8b"

    suspend fun seed(
        settings: SettingsRepository,
        chats: ConversationRepository,
        workspace: ProjectWorkspace,
        wide: Boolean = false,
    ): String {
        check(chats.allConversationIds().isEmpty() && workspace.files().isEmpty())
        // Even a background refresh can only contact this device.
        settings.setBaseUrl("https://localhost:11434")
        settings.setDefaultModel(MODEL)
        settings.setThemeMode(ThemeMode.DARK)
        settings.setShowStarterPrompts(false)
        settings.setShowStats(false)
        settings.setWorkspaceEnabled(true)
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
        for ((title, prompt) in listOf(
            "Print sizes for the zine" to "Which folds work for an A3 sheet?",
            "Night train to Vienna" to "Find the best seat for sunrise.",
            "Map the riverside walk" to "Start at the old footbridge.",
            "Contact sheet layout" to "Three columns with room for notes.",
        )) {
            val chat = chats.createConversation(MODEL, title = title)
            chats.appendMessage(chat.id, Role.USER, prompt)
            if (title == "Map the riverside walk") chats.setPinned(chat.id, true)
        }
        val palette = """
            Use river blue for the page, pale sky for the text and warm amber for links.

            ```css
            :root {
              --river: #112439;
              --sky:   #b6dcff;
              --tram:  #ffbf78;
            }
            ```
        """.trimIndent()
        if (!wide) {
            val id = chats.createConversation(MODEL, title = CODE_TITLE).id
            chats.appendMessage(id, Role.USER, "Give the website the same colours as the walk.")
            chats.appendMessage(id, Role.ASSISTANT, palette, model = MODEL)
        }
        val chat = chats.createConversation(MODEL, title = TITLE, toolsEnabled = true)
        chats.appendMessage(chat.id, Role.USER,
            if (wide) "Read the brief, plan three shots for blue hour and suggest a CSS palette."
            else "Read the brief and plan three shots for my walk at blue hour.")
        chats.appendMessage(
            chat.id, Role.ASSISTANT,
            """
                ## Along the river

                Start at the footbridge **15 minutes after sunset**. Work from wide views to small details.

                1. **The bridge** — frame its reflection before the lights come on.
                2. **The ferry** — follow the wake with a slow shutter.
                3. **The last tram** — catch a warm window against the blue.

                Keep the white balance fixed so the three frames feel like a series.
            """.trimIndent() + if (wide) "\n\n$palette" else "",
            model = MODEL,
            toolInvocations = listOf(ToolInvocation(
                id = "brief", name = "workspace_read", argumentsJson = """{"path":"brief.md"}""",
                resultJson = """{"text":"A pocket guide for a walk along the river."}""", durationMs = 8,
            )),
        )
        return chat.id
    }
}
