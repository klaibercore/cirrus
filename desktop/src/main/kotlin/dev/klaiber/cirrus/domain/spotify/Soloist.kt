package dev.klaiber.cirrus.domain.spotify

import dev.klaiber.cirrus.data.remote.OllamaClient
import dev.klaiber.cirrus.data.remote.dto.ChatRequestDto
import dev.klaiber.cirrus.data.remote.dto.MessageDto
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import okhttp3.*
import java.net.Proxy

/** Only these controls can be proposed. No model-supplied host, URI, shell text or additional fields. */
internal class SoloistAction private constructor(val label: String, val payload: JsonObject) {
    companion object {
        private val simple = mapOf(
            "play" to "Play", "pause" to "Pause", "skip_prev" to "Previous",
            "skip_next" to "Next", "activate" to "Activate", "get_state" to "Refresh",
        )
        fun parse(text: String): SoloistAction {
            val words = text.trim().split(" ")
            val command = words.first()
            val label = when {
                words.size == 1 && command in simple -> simple.getValue(command)
                words.size == 2 && command == "set_volume" && words.last().toIntOrNull() in 0..100 ->
                    "Set volume to " + words.last().toInt() + "%"
                words.size == 2 && command == "set_shuffle" && words.last() in listOf("on", "off") ->
                    "Turn shuffle " + words.last()
                else -> throw IllegalArgumentException("Ask for play, pause, skip, shuffle or a volume from 0 to 100.")
            }
            return SoloistAction(label, buildJsonObject {
                put("type", "command")
                put("command", command)
                if (command == "set_volume") put("volume", words.last().toInt())
                if (command == "set_shuffle") put("enabled", words.last() == "on")
            })
        }
    }
}

internal suspend fun suggestPlayback(client: OllamaClient, model: String, text: String): SoloistAction {
    require(model.isNotBlank()) { "Choose a default model in Connection first." }
    val prompt = "Convert this playback request into one command. Return only play, pause, skip_next, " +
        "skip_prev, set_volume N (integer 0 to 100), set_shuffle on, set_shuffle off, or unsupported. " +
        "For ambiguous requests return unsupported."
    val request = ChatRequestDto(model, listOf(MessageDto("system", prompt), MessageDto("user", text)),
        options = buildJsonObject { put("num_predict", 32) }, think = JsonPrimitive(false))
    val answer = StringBuilder()
    val target = client.endpoint
    client.streamChat(request, target).collect {
        answer.append(it.message?.content.orEmpty())
        require(answer.length <= 64 && it.message?.toolCalls.isNullOrEmpty()) { "No valid control returned." }
        if (it.done) require(it.doneReason in listOf(null, "stop", "end_turn", "completed")) {
            "The suggestion was interrupted."
        }
    }
    check(target === client.endpoint)
    val action = SoloistAction.parse(answer.toString())
    require(action.payload["command"]?.jsonPrimitive?.content !in setOf("activate", "get_state")) {
        "Use the manual controls to manage the player."
    }
    return action
}

/** A short connection per user action, independent of Spotify Web API credentials and model clients. */
internal class Soloist(private val port: Int = 9090) {
    suspend fun send(action: SoloistAction): String = withTimeout(6000) {
        val result = CompletableDeferred<String>()
        val command = action.payload.getValue("command")
        val socket = http.newWebSocket(Request.Builder().url("ws://127.0.0.1:$port/").build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.send(action.payload.toString())
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    try {
                        val frame = Json.parseToJsonElement(text).jsonObject
                        when (frame["type"]?.jsonPrimitive?.content) {
                            "auth_state" -> if (frame["logged_in"] == JsonPrimitive(false)) {
                                result.complete("Pair this player in Spotify Connect first.")
                            }
                            "command_result" -> if (frame["command"] == command && command != JsonPrimitive("get_state")) {
                                result.complete(action.label + " · accepted")
                            }
                            "error" -> result.complete("Soloist declined the control. Check the active device.")
                            "playback_state" -> if (command == JsonPrimitive("get_state")) {
                                val item = frame["item"] as? JsonObject
                                val details = item?.get("decorations") as? JsonObject
                                val identity = details?.get("identity") as? JsonObject
                                result.complete(listOfNotNull(
                                    frame["status"]?.jsonPrimitive?.contentOrNull,
                                    identity?.get("name")?.jsonPrimitive?.contentOrNull?.take(100),
                                    frame["volume"]?.jsonPrimitive?.intOrNull?.let { "Volume $it%" },
                                ).joinToString(" · ").ifEmpty { "Connected" })
                            }
                        }
                    } catch (_: Exception) {
                        result.complete("Unexpected response from Soloist.")
                    }
                }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    result.complete("Soloist unavailable. Check the local player on port $port.")
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    result.complete("Soloist disconnected.")
                }
            })
        try { result.await() } finally { socket.close(1000, null) }
    }

    private companion object {
        val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false)
            .retryOnConnectionFailure(false).build()
    }
}
