package dev.klaiber.cirrus.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.klaiber.cirrus.domain.files.DownloadSink
import dev.klaiber.cirrus.domain.workspace.ProjectWorkspace
import kotlinx.coroutines.*

@Composable
internal fun WorkspacePanel(
    project: ProjectWorkspace,
    enabled: Boolean,
    enable: suspend (Boolean) -> Unit,
    downloads: DownloadSink,
) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val clipboard = dev.klaiber.cirrus.ui.util.rememberClipboard()
    var showPath by remember { mutableStateOf(false) }
    val address by project.preview.address.collectAsState()
    val revision by project.revision.collectAsState()
    var listing by remember { mutableStateOf(emptyList<String>()) }
    var editing by remember { mutableStateOf(false) }
    var original by remember { mutableStateOf<String?>(null) }
    var initialText by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(0) }

    fun runAction(block: suspend () -> String) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                status = block()
                error = false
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
        listing = withContext(Dispatchers.IO) { runCatching { project.files() }.getOrDefault(emptyList()) }
        page = page.coerceAtMost(((listing.size - 1) / 8).coerceAtLeast(0))
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        WorkspaceToggle("Allow model access", enabled, !busy) {
            runAction { enable(it); "" }
        }
        Text("Shared files stay here when you delete a chat. Allow chats and agents to send these files to the model. To save files, models also need Allow write actions.",
            style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider()
        WorkspaceToggle("Local web server", address != null, !busy) { start ->
            runAction {
                withContext(Dispatchers.IO) {
                    if (start) project.startPreview() else project.preview.close()
                }
                ""
            }
        }
        Text("Preview a snapshot of site/ on this device. Review scripts before opening. Refresh to publish edits to a new local link.",
            style = MaterialTheme.typography.bodyMedium)
        address?.let { link ->
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { runAction { uri.openUri(link); "" } }) { Text("Open site") }
                OutlinedButton(enabled = !busy, onClick = {
                    runAction {
                        withContext(Dispatchers.IO) { project.startPreview() }
                        "Snapshot updated. Open the new link."
                    }
                }) { Text("Refresh") }
                TextButton(onClick = { clipboard.copy(link); status = "Link copied"; error = false }) { Text("Copy link") }
            }
            Text("Listening on " + link.substringAfter("://").substringBefore('/'),
                style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Shared files · " + listing.size, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = { showPath = !showPath }) { Text(if (showPath) "Hide path" else "Show path") }
        }
        if (showPath) SelectionContainer { Text(project.root.absolutePath, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
        if (status.isNotBlank()) Text(status, color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        if (editing) {
            OutlinedTextField(path, { path = it }, enabled = !busy, label = { Text("Relative path") }, singleLine = true,
                modifier = Modifier.fillMaxWidth())
            OutlinedTextField(body, { body = it }, enabled = !busy, label = { Text("UTF-8 text") }, minLines = 5, maxLines = 14,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth())
            Row {
                Button(enabled = path.isNotBlank() && !busy, onClick = {
                    val name = path
                    val content = body
                    runAction {
                        withContext(Dispatchers.IO) {
                            if (name == original) project.saveEdit(name, initialText, content)
                            else project.save(name, content.toByteArray())
                        }
                        editing = false
                        "Saved $name" + if (address != null) ". Refresh preview to update the site." else ""
                    }
                }) { Text(if (original == path) "Save changes" else "Create file") }
                TextButton(enabled = !busy, onClick = { editing = false; status = "" }) { Text("Cancel") }
            }
        } else {
            FlowRow {
                OutlinedButton(onClick = {
                    editing = true
                    original = null
                    path = ""
                    body = ""
                    status = ""
                }) { Text("New file") }
                if ("site/index.html" !in listing) TextButton(onClick = {
                    original = null
                    path = "site/index.html"
                    body = """<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width">
<title>My first site</title>
<style>body { margin: 12vw; font: 1.25rem system-ui; background: #f4f3f1; color: #141414 }</style>
<h1>Hello from Cirrus</h1>
<p>Edit this file and refresh your local preview.</p>
</html>"""
                    editing = true
                    status = ""
                }) { Text("Start a site") }
                TextButton(onClick = { project.revision.value++ }) { Text("Reload") }
            }
            if (listing.isEmpty()) Text("Create a text file or start with a sample homepage at site/index.html.",
                style = MaterialTheme.typography.bodyMedium)
            for (file in listing.drop(page * 8).take(8)) {
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(modifier = Modifier.weight(1f), onClick = {
                        runAction {
                            body = withContext(Dispatchers.IO) { project.read(file) }
                            initialText = body
                            original = file
                            path = file
                            editing = true
                            ""
                        }
                    }) { Text(file, modifier = Modifier.fillMaxWidth()) }
                    TextButton(onClick = {
                        runAction {
                            val source = withContext(Dispatchers.IO) { project.exportSource(file) }
                            downloads.save(source, source.name, null)?.let { "Saved to " + it.location } ?: "Export cancelled."
                        }
                    }) { Text("Export") }
                    TextButton(onClick = { removing = file }) { Text("Delete") }
                }
            }
            if (listing.size > 8) Row {
                TextButton(enabled = page > 0, onClick = { page-- }) { Text("Previous") }
                TextButton(enabled = (page + 1) * 8 < listing.size, onClick = { page++ }) { Text("Next") }
            }
        }
    }
    removing?.let { name ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Delete $name?") },
            text = { Text("This removes the file for all chats and stops any running preview.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    runAction {
                        withContext(Dispatchers.IO) { project.preview.close(); project.delete(name) }
                        "Deleted $name"
                    }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } })
    }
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
