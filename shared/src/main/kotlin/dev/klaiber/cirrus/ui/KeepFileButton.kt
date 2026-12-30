package dev.klaiber.cirrus.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.klaiber.cirrus.domain.files.ScratchpadFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun KeepFileButton(file: ScratchpadFile, copy: suspend (ScratchpadFile, String) -> Unit) {
    key(file) {
        var open by remember { mutableStateOf(false) }
        IconButton(onClick = { open = true }) {
            Icon(Icons.Outlined.CreateNewFolder, contentDescription = "Copy to workspace")
        }
        if (open) {
            var path by remember { mutableStateOf(file.path) }
            var saving by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()
            AlertDialog(
                onDismissRequest = { if (!saving) open = false },
                title = { Text("Copy to workspace") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("The copy stays when this chat is deleted. Other chats can read it if you enable model access.")
                        OutlinedTextField(
                            value = path,
                            onValueChange = { path = it; error = null },
                            enabled = !saving,
                            label = { Text("Relative path") },
                            singleLine = true,
                            isError = error != null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(error ?: "Use site/index.html for a local homepage.",
                            color = if (error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !saving && path.isNotBlank(), onClick = {
                        saving = true
                        scope.launch {
                            try {
                                copy(file, path)
                                open = false
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = if (e is IllegalArgumentException) e.message else "Could not copy this file."
                            } finally {
                                saving = false
                            }
                        }
                    }) { Text("Copy") }
                },
                dismissButton = { TextButton(enabled = !saving, onClick = { open = false }) { Text("Cancel") } },
            )
        }
    }
}
