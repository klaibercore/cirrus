package dev.klaiber.cirrus.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.klaiber.cirrus.data.remote.OllamaClient
import dev.klaiber.cirrus.domain.spotify.*
import kotlinx.coroutines.*

@Composable
internal fun SoloistPanel(client: OllamaClient, model: String) {
    val player = remember { Soloist() }
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    var request by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("Ready to connect") }
    var proposal by remember(model) { mutableStateOf<SoloistAction?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun perform(block: suspend () -> String) {
        if (busy) return
        busy = true
        proposal = null
        scope.launch {
            try {
                message = withTimeout(45000) { block() }
            } catch (_: TimeoutCancellationException) {
                message = "Timed out. Refresh to check playback."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "No control suggested. Check your model or ask for one action."
            } finally { busy = false }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Text("Spotify Soloist", style = MaterialTheme.typography.titleLarge)
        Text("Start Soloist, then select it in Spotify Connect. Keep its unauthenticated control port on loopback.",
            style = MaterialTheme.typography.bodyMedium)
        SelectionContainer { Text("soloist --ws 127.0.0.1:9090", fontFamily = FontFamily.Monospace) }
        TextButton(onClick = { uri.openUri("https://developer.spotify.com/personal/documentation/soloist/tutorials/getting-started") }) {
            Text("Set up Soloist with Premium")
        }
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for ((command, icon) in listOf(
                        "skip_prev" to Icons.Filled.SkipPrevious, "play" to Icons.Filled.PlayArrow,
                        "pause" to Icons.Filled.Pause, "skip_next" to Icons.Filled.SkipNext,
                    )) {
                        val action = SoloistAction.parse(command)
                        FilledIconButton(enabled = !busy, onClick = { perform { player.send(action) } }) {
                            Icon(icon, contentDescription = action.label)
                        }
                    }
                    for (command in listOf("activate", "get_state")) {
                        val action = SoloistAction.parse(command)
                        TextButton(enabled = !busy, onClick = { perform { player.send(action) } }) { Text(action.label) }
                    }
                }
                Text(if (busy) "Working…" else message, style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            }
        }
        OutlinedTextField(request, { request = it.take(500); proposal = null }, enabled = !busy,
            label = { Text("Ask for a playback control") }, placeholder = { Text("Set volume to 30%") },
            modifier = Modifier.fillMaxWidth())
        Text("Only your instruction goes to the model. Review the action before applying it. Model charges may apply.",
            style = MaterialTheme.typography.bodySmall)
        val pending = proposal
        if (pending == null) {
            Button(enabled = model.isNotBlank() && !busy && request.isNotBlank(), onClick = {
                perform {
                    proposal = suggestPlayback(client, model, request)
                    "Review the suggested control"
                }
            }) { Text("Suggest control") }
            if (model.isBlank()) Text("Choose a default model in Connection first.")
        } else Row {
            Button(onClick = { perform { player.send(pending) } }) { Text("Apply · " + pending.label) }
            TextButton(onClick = { proposal = null; message = "Cancelled" }) { Text("Cancel") }
        }
        HorizontalDivider()
        Text("Spotify Web API", style = MaterialTheme.typography.titleLarge)
    }
}
