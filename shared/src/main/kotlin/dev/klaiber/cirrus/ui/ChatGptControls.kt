package dev.klaiber.cirrus.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalUriHandler
import dev.klaiber.cirrus.data.remote.ApiCredentials
import dev.klaiber.cirrus.data.repository.SettingsRepository
import kotlinx.coroutines.*

@Composable
internal fun ChatGptControls(
    repository: SettingsRepository,
    connected: Boolean,
    changed: (Boolean) -> Unit,
) {
    val account = repository.credentials.chatGpt ?: return
    val browser = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var message by remember { mutableStateOf("") }
    Text(if (connected) "ChatGPT plan connected" else "Use your ChatGPT plan", style = MaterialTheme.typography.titleMedium)
    Text(
        "Eligible plans only. Chat, tools and automatic tasks share your allowance and may use credits. " +
            "Signing in replaces this endpoint’s API key and clears the default model.",
        style = MaterialTheme.typography.bodySmall,
    )
    TextButton(onClick = { browser.openUri("https://chatgpt.com/settings/usage") }) { Text("Manage ChatGPT usage") }

    fun authorize(disconnect: Boolean) {
        message = ""
        job = scope.launch {
            try {
                val before = repository.credentials.endpoint
                check(before.baseUrl == ApiCredentials.OPENAI)
                if (disconnect) {
                    check(before.plan)
                    repository.clearApiKey()
                    repository.setDefaultModel("")
                    changed(false)
                    val revoked = withContext(NonCancellable + Dispatchers.IO) {
                        account.disconnect(requireNotNull(before.key), forget = true)
                    }
                    if (!revoked) message = "Signed out locally. Revoke access in ChatGPT settings."
                } else {
                    val handle = account.signIn { url ->
                        withContext(scope.coroutineContext.minusKey(Job)) { browser.openUri(url) }
                    }
                    withContext(NonCancellable) {
                        if (before === repository.credentials.endpoint) {
                            repository.setApiKey(handle, ApiCredentials.OPENAI)
                        }
                        if (repository.credentials.endpoint.key != handle) {
                            withContext(Dispatchers.IO) { account.disconnect(handle, forget = false) }
                            error("Endpoint changed")
                        }
                        repository.setDefaultModel("")
                        changed(true)
                    }
                }
            } catch (_: TimeoutCancellationException) {
                message = "Sign-in timed out. Try again."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "Could not connect. Check plan permissions and try again in your system browser."
            } finally {
                job = null
            }
        }
    }

    if (job != null) {
        Text("Waiting for ChatGPT…")
        TextButton(onClick = { job?.cancel() }) { Text("Cancel") }
    } else {
        Button(onClick = { authorize(false) }) { Text("Continue with ChatGPT") }
        if (connected) TextButton(onClick = { authorize(true) }) { Text("Sign out and forget account") }
    }
    if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)
}
