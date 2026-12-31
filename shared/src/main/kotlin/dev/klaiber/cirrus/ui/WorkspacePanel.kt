package dev.klaiber.cirrus.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.klaiber.cirrus.domain.files.DownloadSink
import dev.klaiber.cirrus.domain.workspace.ProjectWorkspace
import dev.klaiber.cirrus.ui.components.OutlinedPanel
import dev.klaiber.cirrus.ui.util.rememberClipboard
import kotlinx.coroutines.*

private const val PAGE_SIZE = 8
private const val HOMEPAGE = "site/index.html"
private const val SAMPLE = """<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width">
<title>My first site</title>
<style>body { margin: 12vw; font: 1.25rem system-ui; background: #f4f3f1; color: #141414 }</style>
<h1>Hello from Cirrus</h1>
<p>Edit this file and refresh your local preview.</p>
</html>"""

private data class Edit(val original: String?, val name: String, val text: String)

@Composable
internal fun WorkspacePanel(
    project: ProjectWorkspace,
    enabled: Boolean,
    enable: suspend (Boolean) -> Unit,
    downloads: DownloadSink,
) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val clipboard = rememberClipboard()
    var showPath by remember { mutableStateOf(false) }
    val address by project.preview.address.collectAsState()
    val needsRefresh by project.previewNeedsRefresh.collectAsState()
    val revision by project.revision.collectAsState()
    var files by remember { mutableStateOf(emptyList<String>()) }
    var loadError by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Edit?>(null) }
    var error by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(0) }

    fun action(block: suspend () -> String) {
        if (busy) return
        busy = true
        status = ""
        error = false
        scope.launch {
            try {
                status = block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = true
                status = e.message ?: "Could not complete the action."
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(revision) {
        val listing = withContext(Dispatchers.IO) { runCatching { project.files() } }
        loadError = listing.isFailure
        files = listing.getOrDefault(emptyList())
        if (files.size <= PAGE_SIZE) filter = ""
    }
    val matches = remember(files, filter) { files.filter { it.contains(filter.trim(), ignoreCase = true) } }
    val lastPage = (matches.size - 1).coerceAtLeast(0) / PAGE_SIZE
    val current = page.coerceAtMost(lastPage)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedPanel(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                WorkspaceToggle("Allow model access", enabled, !busy) {
                    action { enable(it); "" }
                }
                Help("Chats and agents can read shared files when tools are on. Saving also requires Allow write actions.")
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                Spacer(Modifier.height(6.dp))
                WorkspaceToggle("Local web server", address != null, !busy && (HOMEPAGE in files || address != null)) { start ->
                    action {
                        withContext(Dispatchers.IO) {
                            if (start) project.startPreview() else project.preview.close()
                        }
                        ""
                    }
                }
                val link = address
                when {
                    link != null -> {
                        Help(if (needsRefresh) "The site has changed. Refresh to preview your edits at a new link."
                            else "Only this device can open the snapshot of site/. Review scripts before opening.")
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Outlined.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(link.substringAfter("://").substringBefore('/'),
                                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                        }
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(enabled = !busy, onClick = { action { uri.openUri(link); "" } }) { Text("Open site") }
                            OutlinedButton(enabled = !busy, onClick = {
                                action {
                                    withContext(Dispatchers.IO) { project.startPreview() }
                                    "Preview updated. Use the new link."
                                }
                            }) { Text("Refresh") }
                            TextButton(enabled = !busy, onClick = {
                                clipboard.copy(link)
                                status = "Local link copied"
                                error = false
                            }) { Text("Copy link") }
                        }
                    }
                    HOMEPAGE !in files -> Help("Create site/index.html or choose Start a site to enable a local preview.")
                    else -> Help("Preview a snapshot of site/ on this device. Refresh after edits to get a new link.")
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Shared files · " + files.size, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { showPath = !showPath }) { Text(if (showPath) "Hide path" else "Show path") }
            IconButton(onClick = { project.revision.value++ }) {
                Icon(Icons.Outlined.Refresh, contentDescription = "Reload files")
            }
        }
        if (showPath) SelectionContainer {
            Text(project.root.absolutePath, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
        }
        if (loadError) Text("Could not read the workspace. Check the folder and reload.", color = MaterialTheme.colorScheme.error)
        else Help("Files stay here when you delete a chat. Select a text file to edit it.")
        if (status.isNotBlank() && editing == null) Status(status, error)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = {
                status = ""
                editing = Edit(null, "", "")
            }) {
                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New file")
            }
            if (HOMEPAGE !in files && !loadError) TextButton(enabled = !busy, onClick = {
                status = ""
                editing = Edit(null, HOMEPAGE, SAMPLE)
            }) { Text("Start a site") }
        }
        if (files.size > PAGE_SIZE) {
            OutlinedTextField(filter, { filter = it; page = 0 }, singleLine = true,
                label = { Text("Find a file") }, modifier = Modifier.fillMaxWidth())
            if (matches.isEmpty()) Help("No files match this search.")
        }
        if (matches.isNotEmpty()) OutlinedPanel(modifier = Modifier.fillMaxWidth()) {
            Column {
                for ((i, file) in matches.drop(current * PAGE_SIZE).take(PAGE_SIZE).withIndex()) key(file) {
                    if (i > 0) HorizontalDivider()
                    FileRow(file, !busy, open = {
                        action {
                            val text = withContext(Dispatchers.IO) { project.read(file) }
                            editing = Edit(file, file, text)
                            ""
                        }
                    }, export = {
                        action {
                            val source = withContext(Dispatchers.IO) { project.exportSource(file) }
                            downloads.save(source, source.name, null)?.let { "Saved to " + it.location } ?: "Export cancelled."
                        }
                    }, delete = { removing = file })
                }
            }
        }
        if (lastPage > 0) Row(
            Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(enabled = current > 0, onClick = { page = current - 1 }) { Text("Previous") }
            Text("${current + 1} of ${lastPage + 1}", style = MaterialTheme.typography.labelMedium)
            TextButton(enabled = current < lastPage, onClick = { page = current + 1 }) { Text("Next") }
        }
    }

    editing?.let { edit ->
        Editor(edit, files, busy, status.takeIf { error }, onChange = { status = ""; error = false }, cancel = {
            editing = null
            status = ""
        }, save = { name, content ->
            action {
                withContext(Dispatchers.IO) {
                    if (name == edit.original) project.saveEdit(name, edit.text, content)
                    else project.save(name, content.toByteArray())
                }
                editing = null
                filter = ""
                "Saved $name"
            }
        })
    }

    removing?.let { name ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Delete $name?") },
            text = { Text("This removes the file for all chats and stops any running preview.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    action {
                        withContext(Dispatchers.IO) { project.delete(name) }
                        "Deleted $name"
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } })
    }
}

@Composable
private fun FileRow(file: String, enabled: Boolean, open: () -> Unit, export: () -> Unit, delete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val icon = when (file.substringAfterLast('.').lowercase()) {
        "css", "html", "js", "mjs", "json" -> Icons.Outlined.Code
        "png", "jpg", "jpeg", "webp", "svg", "avif", "gif" -> Icons.Outlined.Image
        else -> Icons.Outlined.Description
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clickable(enabled = enabled, role = Role.Button, onClick = open)
                .heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Text(file, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box {
            IconButton(enabled = enabled, onClick = { menu = true }) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "Actions for $file")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Export") }, onClick = { menu = false; export() })
                DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) }, onClick = { menu = false; delete() })
            }
        }
    }
}

@Composable
private fun Editor(
    edit: Edit,
    files: List<String>,
    busy: Boolean,
    error: String?,
    onChange: () -> Unit,
    cancel: () -> Unit,
    save: (String, String) -> Unit,
) {
    // File contents can be private and larger than Android's saved state limit.
    var path by remember { mutableStateOf(edit.name) }
    var body by remember { mutableStateOf(edit.text) }
    var confirm by remember { mutableStateOf(false) }
    val changed = body != edit.text || path != edit.name
    val duplicate = path != edit.original && path in files
    fun dismiss() {
        if (busy) return
        if (changed) confirm = true else cancel()
    }
    AlertDialog(
        onDismissRequest = ::dismiss,
        title = { Text(if (edit.original == null) "New file" else "Edit file") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(path, { path = it; onChange() }, enabled = !busy, label = { Text("Relative path") },
                    isError = duplicate,
                    singleLine = true, placeholder = { Text("notes/brief.md") }, modifier = Modifier.fillMaxWidth())
                if (duplicate) Status("This file already exists. Choose a different path.", true)
                else if (edit.original != null && path != edit.original) Help("Saving to a new path keeps the original file.")
                OutlinedTextField(body, { body = it; onChange() }, enabled = !busy, label = { Text("File contents") },
                    minLines = 6, maxLines = 16, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("UTF-8 text up to 1 MiB") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                if (error != null) Status(error, true)
            }
        },
        confirmButton = {
            Button(enabled = path.isNotBlank() && !busy && !duplicate && (edit.original == null || changed),
                onClick = { save(path, body) }) {
                Text(when {
                    edit.original == null -> "Create file"
                    path == edit.original -> "Save changes"
                    else -> "Save a copy"
                })
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = ::dismiss) { Text("Cancel") } },
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Discard your changes?") },
        text = { Text("Your latest edits have not been saved.") },
        confirmButton = { TextButton(onClick = cancel) { Text("Discard", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep editing") } },
    )
}

@Composable
private fun Help(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Status(text: String, error: Boolean) {
    Text(text, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Composable
private fun WorkspaceToggle(title: String, checked: Boolean, enabled: Boolean, change: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(
            value = checked, role = Role.Switch, enabled = enabled, onValueChange = change,
        ).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}
