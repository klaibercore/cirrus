package dev.klaiber.cirrus

import dev.klaiber.cirrus.ui.conversationPreview
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationPreviewTest {
    @Test
    fun cleansDrawerPreviewsWithoutInterpretingSourceText() {
        assertEquals("Along the river Start at dusk", conversationPreview("## Along the river\n\nStart at **dusk**"))
        assertEquals("A map for notes", conversationPreview("A [map](https://example.org) for `notes`"))
        assertEquals("val x = 4 * 3", conversationPreview("```kt\nval x = 4 * 3\n```"))
        assertEquals("C#123 #tag", conversationPreview("C#123\n#tag"))
    }
}
