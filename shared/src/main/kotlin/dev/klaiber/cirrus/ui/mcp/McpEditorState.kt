package dev.klaiber.cirrus.ui.mcp

import dev.klaiber.cirrus.data.mcp.mcpConnectionProblem
import dev.klaiber.cirrus.data.repository.McpProbeResult

/** A change of address or token invalidates both completed and in-flight probes. */
data class McpEditorState(
    val editingId: String? = null,
    val label: String = "",
    val url: String = "",
    val token: String = "",
    val isProbing: Boolean = false,
    val isSaving: Boolean = false,
    val tokenCleared: Boolean = false,
    val probe: McpProbeResult? = null,
    val isProbeStale: Boolean = false,
    val saveError: String? = null,
    val revision: Any = Any(),
) {
    val isNew: Boolean get() = editingId == null
    val problem: String? get() = if (url.isBlank()) null else mcpConnectionProblem(url, token)
    val canProbe: Boolean get() = url.isNotBlank() && problem == null && !isProbing && !isSaving
    val canSave: Boolean get() = canProbe && label.isNotBlank() &&
        probe is McpProbeResult.Success && !isProbeStale

    fun withUrl(value: String): McpEditorState {
        if (value.trim() == url.trim()) return copy(url = value)
        return invalidate().copy(url = value, token = "", tokenCleared = tokenCleared || token.isNotBlank())
    }

    fun withToken(value: String): McpEditorState {
        if (value.trim() == token.trim()) return copy(token = value)
        return invalidate().copy(token = value, tokenCleared = false)
    }

    private fun invalidate() = copy(
        isProbeStale = probe != null, revision = Any(), isProbing = false, saveError = null,
    )

    override fun toString(): String = "McpEditorState(isNew=$isNew, isProbing=$isProbing)"
}
