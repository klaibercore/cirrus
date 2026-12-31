package dev.klaiber.cirrus.ui.mcp

import dev.klaiber.cirrus.data.mcp.MCP_CATALOG
import dev.klaiber.cirrus.data.mcp.McpCatalogEntry
import dev.klaiber.cirrus.data.mcp.McpServerConfig
import dev.klaiber.cirrus.data.repository.McpServerRepository
import dev.klaiber.cirrus.data.repository.McpServerState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope

data class McpUiState(
    val servers: List<McpServerConfig> = emptyList(),
    val states: Map<String, McpServerState> = emptyMap(),
    val catalog: List<McpCatalogEntry> = MCP_CATALOG,
) {
    /** Catalogue entries the user has not already attached, matched on URL. */
    val unattachedCatalog: List<McpCatalogEntry>
        get() = catalog.filterNot { entry ->
            servers.any { it.url.trimEnd('/').equals(entry.url.trimEnd('/'), ignoreCase = true) }
        }
}

/**
 * State for the screen, as a plain class rather than a `ViewModel`.
 *
 * A desktop window has no back stack for one to survive, so the equivalent lifetime is the
 * composition and the scope is passed in — see `ConversationsModel` for the full argument.
 */
class McpModel(
    private val repository: McpServerRepository,
    private val scope: CoroutineScope,
) {

    val uiState: StateFlow<McpUiState> = combine(
        repository.servers,
        repository.states,
    ) { servers, states ->
        McpUiState(servers = servers, states = states)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), McpUiState())

    private val draft = McpEditor(repository, scope)
    val editor = draft.editor
    fun startAdding() = draft.startAdding()
    fun startAdding(entry: McpCatalogEntry) = draft.startAdding(entry)
    fun startEditing(server: McpServerConfig) = draft.startEditing(server)
    fun dismissEditor() = draft.dismissEditor()
    fun onLabelChange(value: String) = draft.onLabelChange(value)
    fun onUrlChange(value: String) = draft.onUrlChange(value)
    fun onTokenChange(value: String) = draft.onTokenChange(value)
    fun probe() = draft.probe()
    fun save() = draft.save()

    fun setEnabled(serverId: String, enabled: Boolean) {
        scope.launch { repository.setEnabled(serverId, enabled) }
    }

    fun remove(serverId: String) {
        scope.launch { repository.remove(serverId) }
    }

    fun refresh(serverId: String) = repository.refresh(serverId)
}
