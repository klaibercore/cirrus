package dev.klaiber.cirrus.ui.mcp

import dev.klaiber.cirrus.data.mcp.McpCatalogEntry
import dev.klaiber.cirrus.data.mcp.McpServerConfig
import dev.klaiber.cirrus.data.repository.McpProbeResult
import dev.klaiber.cirrus.data.repository.McpServerRepository
import dev.klaiber.cirrus.data.repository.newMcpServerId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Each draft owns its own probe. Dismissing an editor or editing credentials retires it. */
class McpEditor(private val repository: McpServerRepository, private val scope: CoroutineScope) {
    private val _editor = MutableStateFlow<McpEditorState?>(null)

    /** Non-null while the add/edit sheet is open. */
    val editor: StateFlow<McpEditorState?> = _editor.asStateFlow()

    fun startAdding() {
        _editor.value = McpEditorState()
    }

    /** Prefills from the catalogue, then behaves exactly like a hand-typed server. */
    fun startAdding(entry: McpCatalogEntry) {
        _editor.value = McpEditorState(label = entry.label, url = entry.url)
    }

    fun startEditing(server: McpServerConfig) {
        _editor.value = McpEditorState(
            editingId = server.id,
            label = server.label,
            url = server.url,
            token = server.token.orEmpty(),
            tokenCleared = server.credentialUnavailable,
        )
    }

    fun dismissEditor() {
        if (_editor.value?.isSaving != true) _editor.value = null
    }

    fun onLabelChange(value: String) {
        _editor.value = _editor.value?.copy(label = value)
    }

    fun onUrlChange(value: String) {
        _editor.value = _editor.value?.withUrl(value)
    }

    fun onTokenChange(value: String) {
        _editor.value = _editor.value?.withToken(value)
    }

    fun probe() {
        val draft = _editor.value ?: return
        if (!draft.canProbe || !_editor.compareAndSet(draft, draft.copy(isProbing = true, saveError = null))) return
        scope.launch {
            val result = repository.probe(draft.url, draft.token)
            _editor.update { current ->
                if (current == null || current.revision !== draft.revision) current
                else current.copy(
                    isProbing = false,
                    probe = result,
                    isProbeStale = false,
                    label = current.label.ifBlank { draft.url.trim().toHttpUrlOrNull()?.host.orEmpty().removePrefix("www.") },
                )
            }
        }
    }

    fun save() {
        val draft = _editor.value ?: return
        if (!draft.canSave) return
        val success = draft.probe as? McpProbeResult.Success ?: return
        if (!_editor.compareAndSet(draft, draft.copy(isSaving = true, saveError = null))) return
        scope.launch {
            try {
                val existing = draft.editingId?.let { id -> repository.current.value.firstOrNull { it.id == id } }
                repository.upsert(
                    McpServerConfig(
                        id = draft.editingId ?: newMcpServerId(),
                        label = draft.label.trim(),
                        url = draft.url.trim(),
                        token = draft.token.trim().takeIf { it.isNotBlank() },
                        enabled = existing?.enabled ?: true,
                        transport = success.transport,
                    ),
                )
                _editor.update { if (it?.revision === draft.revision) null else it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _editor.update {
                    if (it?.revision !== draft.revision) it
                    else it.copy(isSaving = false, saveError = "Could not save this connection. Your draft is still here. Try again.")
                }
            }
        }
    }
}
