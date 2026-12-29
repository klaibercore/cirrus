package dev.klaiber.cirrus.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.klaiber.cirrus.domain.model.AppSettings

/** Selecting a bookmark only fills the URL editor. Applying it is a separate action. */
@Composable
internal fun EndpointBookmarks(
    settings: AppSettings,
    select: (String) -> Unit,
    save: (Set<String>) -> Unit,
) {
    val urls = settings.savedEndpoints
    Column {
        Row {
            for (provider in dev.klaiber.cirrus.ui.onboarding.HostChoice.entries) {
                val url = provider.fixedUrl ?: continue
                TextButton(onClick = { select(url) }) { Text(provider.title) }
            }
        }
        if (settings.baseUrl !in urls) {
            TextButton(onClick = { save(urls + settings.baseUrl) }) {
                Text("Bookmark current endpoint")
            }
        }
        if (urls.isNotEmpty()) {
            Text("Bookmarks store addresses only", style = MaterialTheme.typography.labelSmall)
            for (url in urls.sorted()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { select(url) }, modifier = Modifier.weight(1f)) { Text(url) }
                    TextButton(onClick = { save(urls - url) }) { Text("Forget") }
                }
            }
        }
    }
}

@Composable
internal fun EndpointModel(current: String, save: (String) -> Unit) {
    var model by remember(current) { mutableStateOf(current) }
    OutlinedTextField(
        value = model,
        onValueChange = { model = it },
        label = { Text("Model ID from your endpoint") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    if (model.isNotBlank() && model != current) {
        TextButton(onClick = { save(model.trim()) }) { Text("Set default model") }
    }
}
