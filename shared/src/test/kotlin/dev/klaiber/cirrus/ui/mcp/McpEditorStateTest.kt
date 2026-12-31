package dev.klaiber.cirrus.ui.mcp

import dev.klaiber.cirrus.data.mcp.McpServerConfig
import dev.klaiber.cirrus.data.mcp.McpTransportKind
import dev.klaiber.cirrus.data.mcp.mcpConnectionProblem
import dev.klaiber.cirrus.data.repository.McpProbeResult
import org.junit.Assert.*
import org.junit.Test

class McpEditorStateTest {
    private val url = "https://example.com/mcp"
    private val draft = McpEditorState(
        label = "Example",
        url = url,
        token = "private-token",
        probe = McpProbeResult.Success(emptyList(), McpTransportKind.STREAMABLE_HTTP),
    )

    @Test fun changingOriginOrPathDropsCredentialsAndRetiresPendingResults() {
        assertTrue(draft.canSave)
        for (next in listOf("https://example.org/mcp", "$url/other", "$url?tenant=1", "")) {
            val changed = draft.copy(isProbing = true).withUrl(next)
            assertNotSame(draft.revision, changed.revision)
            assertEquals("", changed.token)
            assertTrue(changed.tokenCleared)
            assertTrue(changed.isProbeStale)
            assertFalse(changed.isProbing)
            assertFalse(changed.canSave)
            assertFalse(changed.withUrl(url).canSave)
        }
    }

    @Test fun tokenUpdatesInvalidateTheProbeButWhitespaceAroundAnAddressDoesNot() {
        val edited = draft.withUrl(" $url ")
        assertTrue(edited.canSave)
        assertSame(draft.revision, edited.revision)
        assertEquals(draft.token, edited.token)
        assertFalse(edited.withToken("new").canSave)
        assertFalse(draft.copy(isSaving = true).canProbe)
        assertFalse(draft.copy(isProbing = true).canSave)
    }

    @Test fun unsafeAddressesAndInvalidTokensAreRejectedBeforeDiscovery() {
        for (address in listOf("file:///private", "https://me:pw@example.com", "$url#fragment", "not a url")) {
            assertFalse(draft.withUrl(address).canProbe)
        }
        assertFalse(draft.withToken("contains spaces").canProbe)
        assertFalse(draft.withToken("new\nline").canProbe)
        val local = "http://localhost:9000/mcp"
        assertNull(mcpConnectionProblem(local, null, allowHttp = true))
        assertNotNull(mcpConnectionProblem(local, "secret", allowHttp = true))
        assertNotNull(mcpConnectionProblem(local, null, allowHttp = false))
    }

    @Test fun logRepresentationsContainNoToken() {
        assertFalse(draft.toString().contains(draft.token))
        assertFalse(McpServerConfig("id", "Test", url, draft.token).toString().contains(draft.token))
    }
}
