package dev.klaiber.cirrus.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.klaiber.cirrus.data.remote.ApiCredentials
import dev.klaiber.cirrus.ui.onboarding.HostChoice
import dev.klaiber.cirrus.ui.theme.Pill

/** The origin remains visible, including nonstandard ports. The full route is a tap away. */
@Composable
internal fun ChatDestination(
    endpoint: String,
    plan: Boolean,
    focus: Boolean,
    openParameters: () -> Unit,
    openSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember(endpoint) { mutableStateOf(false) }
    val secure = endpoint.startsWith("https://", true)
    val host = endpoint.substringAfter("://").substringBefore('/')
    val color = if (secure) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
    Row(
        modifier.fillMaxWidth().padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f, fill = false).clip(Pill)
                .clickable(role = Role.Button, onClickLabel = "Review chat destination") { expanded = true }
                .heightIn(min = 48.dp).padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (secure) Icons.Outlined.Lock else Icons.Outlined.LockOpen,
                contentDescription = if (secure) "HTTPS" else null,
                tint = color, modifier = Modifier.size(15.dp),
            )
            Text(
                text = when {
                    !secure -> "Unencrypted · $host"
                    plan -> "ChatGPT · $host"
                    else -> host
                },
                style = MaterialTheme.typography.labelMedium,
                color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(
            onClick = openParameters,
            colors = ButtonDefaults.textButtonColors(
                contentColor = if (focus) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                containerColor = if (focus) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier.semantics { stateDescription = if (focus) "On" else "Off" },
        ) {
            Icon(Icons.Outlined.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (focus) "Focus on" else "Focus", style = MaterialTheme.typography.labelMedium)
        }
    }
    if (expanded) {
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text("Chat destination") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val service = when {
                        plan -> "ChatGPT plan"
                        endpoint == ApiCredentials.OPENAI -> "OpenAI API"
                        endpoint == ApiCredentials.CLAUDE -> "Claude API"
                        HostChoice.fromUrl(endpoint) == HostChoice.CLOUD -> "Ollama Cloud"
                        ApiCredentials.isModalUrl(endpoint) -> "Modal Model API"
                        endpoint.endsWith("/v1") -> "Chat Completions"
                        else -> "Ollama"
                    }
                    Text(service, style = MaterialTheme.typography.titleMedium)
                    SelectionContainer { Text(endpoint, style = MaterialTheme.typography.bodyMedium) }
                    if (!secure) Text("HTTP sends data without encryption. Keys are disabled.", color = color)
                    Text("This service receives your messages, the conversation history you send, attachments and tool results.")
                    if (focus) Text("Focus is on. Tools, skills and memory recall are paused for this chat.")
                    if (plan) Text("Requests count toward your ChatGPT plan allowance.")
                }
            },
            confirmButton = { TextButton(onClick = { expanded = false }) { Text("Done") } },
            dismissButton = {
                TextButton(onClick = { expanded = false; openSettings() }) { Text("Open settings") }
            },
        )
    }
}
