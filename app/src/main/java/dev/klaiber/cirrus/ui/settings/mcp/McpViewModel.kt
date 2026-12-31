package dev.klaiber.cirrus.ui.settings.mcp

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.klaiber.cirrus.data.mcp.MCP_CATALOG
import dev.klaiber.cirrus.data.mcp.McpCatalogEntry
import dev.klaiber.cirrus.data.mcp.McpServerConfig
import dev.klaiber.cirrus.data.repository.McpServerRepository
import dev.klaiber.cirrus.data.repository.McpServerState
import dev.klaiber.cirrus.ui.mcp.McpEditor
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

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

@HiltViewModel
class McpViewModel @Inject constructor(
    private val repository: McpServerRepository,
) : ViewModel() {

    val uiState: StateFlow<McpUiState> = combine(
        repository.servers,
        repository.states,
    ) { servers, states ->
        McpUiState(servers = servers, states = states)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), McpUiState())

    private val draft = McpEditor(repository, viewModelScope)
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
        viewModelScope.launch { repository.setEnabled(serverId, enabled) }
    }

    fun remove(serverId: String) {
        viewModelScope.launch { repository.remove(serverId) }
    }

    fun refresh(serverId: String) = repository.refresh(serverId)
}
