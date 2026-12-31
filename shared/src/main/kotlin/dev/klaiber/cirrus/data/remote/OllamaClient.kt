package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.ChatChunkDto
import dev.klaiber.cirrus.data.remote.dto.ChatRequestDto
import dev.klaiber.cirrus.data.remote.dto.ErrorResponseDto
import dev.klaiber.cirrus.data.remote.dto.ShowRequestDto
import dev.klaiber.cirrus.data.remote.dto.ShowResponseDto
import dev.klaiber.cirrus.data.remote.dto.TagModelDto
import dev.klaiber.cirrus.data.remote.dto.TagsResponseDto
import dev.klaiber.cirrus.data.remote.dto.WebFetchRequestDto
import dev.klaiber.cirrus.data.remote.dto.WebFetchResponseDto
import dev.klaiber.cirrus.data.remote.dto.WebSearchRequestDto
import dev.klaiber.cirrus.data.remote.dto.WebSearchResponseDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** All streaming protocols expose the same chunks to chat, agents and background jobs. */
@Singleton
class OllamaClient @Inject constructor(
    httpClient: OkHttpClient,
    private val json: Json,
    private val credentials: ApiCredentials,
) {

    private val httpClient = httpClient.newBuilder().followRedirects(false).build()
    val endpoint get() = credentials.endpoint

    /**
     * Streams a chat completion as NDJSON or server-sent events.
     *
     * The returned flow is cold; collecting it issues the request, and cancelling the collector
     * cancels the underlying [Call] so a long generation stops server-side too.
     */
    fun streamChat(request: ChatRequestDto, target: Endpoint = endpoint): Flow<ChatChunkDto> = flow {
        check(target === endpoint) { "Endpoint changed. Start a new turn." }
        val call = httpClient.newCall(chatRequest(target, request.copy(stream = true)))
        val stream = when (target.protocol) {
            Protocol.COMPLETIONS -> CompletionStream()::read
            Protocol.RESPONSES -> nativeEvents(ResponsesStream()::read)
            Protocol.CLAUDE -> nativeEvents(ClaudeStream()::read)
            Protocol.OLLAMA -> null
        }
        // A completion handler on the collector itself cannot interrupt a blocking read.
        // Its child, with no work of its own, completes immediately on cancellation.
        val abort = kotlinx.coroutines.Job(currentCoroutineContext().job)
        abort.invokeOnCompletion { call.cancel() }
        try {
            val response = try {
                call.execute()
            } catch (io: IOException) {
                throw asOllamaException(io)
            }

            response.use { httpResponse ->
                if (!httpResponse.isSuccessful) {
                    throw errorFor(httpResponse, request.model)
                }
                val source = httpResponse.body.source()
                var sawDone = false
                val callIds = mutableSetOf<String>()
                var hasActions = false
                while (true) {
                    val line = try {
                        if (stream == null) source.boundedLine() else readEvent(source)
                    } catch (e: OllamaException) {
                        throw e
                    } catch (io: IOException) {
                        throw asOllamaException(io)
                    } ?: break

                    if (line.isBlank()) continue
                    val chunk = try {
                        if (stream == null) json.decodeFromString(ChatChunkDto.serializer(), line)
                        else stream(line) ?: continue
                    } catch (e: OllamaException) {
                        throw e
                    } catch (e: Exception) {
                        throw OllamaException.Malformed("Unreadable stream chunk.", e)
                    }
                    // Some failures arrive as a 200 with an error field on a single line.
                    chunk.error?.let { throw OllamaException.ServerError(200, it) }
                    for (tool in chunk.message?.toolCalls.orEmpty()) {
                        hasActions = true
                        val id = tool.id
                        if (tool.function.name.isBlank() || (id != null && (id.isBlank() || !callIds.add(id)))) {
                            throw OllamaException.Malformed("Missing tool name or duplicate tool call ID.")
                        }
                    }
                    if (chunk.done && hasActions && chunk.doneReason in listOf("length", "max_tokens", "content_filter")) {
                        throw OllamaException.Malformed("Endpoint stopped before tool calls were complete.")
                    }
                    emit(chunk)
                    if (chunk.done) {
                        sawDone = true
                        break
                    }
                }
                // A stream that just stops is not a finished answer: the server died, the network
                // moved, or the process was frozen mid-read. Completing quietly here is what makes a
                // half-written reply look like the model's final word, so say so instead.
                // Cancellation never reaches this line — `emit` throws first.
                if (!sawDone) throw OllamaException.Truncated()
            }
        } catch (failure: IOException) {
            // A user cancellation closes the socket and can surface as an IOException.
            currentCoroutineContext().ensureActive()
            throw failure
        } finally {
            abort.complete()
        }
    }.flowOn(Dispatchers.IO)

    /** Bound individual lines before allocating Strings, including comments and NDJSON. */
    private fun okio.BufferedSource.boundedLine(): String? {
        if (indexOf('\n'.code.toByte(), 0, MAX_EVENT_BYTES + 1L) == -1L && buffer.size > MAX_EVENT_BYTES) {
            throw OllamaException.Malformed("Stream line too large.")
        }
        return readUtf8Line()
    }

    /** Join data fields per SSE framing. Ignore comments, IDs and provider event labels. */
    private fun readEvent(source: okio.BufferedSource): String? {
        val fields = StringBuilder()
        while (true) {
            val line = source.boundedLine()?.removePrefix("\uFEFF")
            if (line.isNullOrEmpty()) {
                if (fields.isNotEmpty()) return "data:$fields"
                if (line == null) return null
            } else if (line.startsWith("data:")) {
                if (fields.isNotEmpty()) fields.append('\n')
                fields.append(line.substring(5).removePrefix(" "))
                if (fields.length > MAX_EVENT_BYTES) throw OllamaException.Malformed("Stream event too large.")
            }
        }
    }

    private fun nativeEvents(read: (JsonObject) -> ChatChunkDto?): (String) -> ChatChunkDto? = { line ->
        if (line.startsWith("data:")) read(json.parseToJsonElement(line.substringAfter(':').trim()).jsonObject)
        else null
    }

    suspend fun listModels(target: Endpoint = endpoint): List<TagModelDto> = withContext(Dispatchers.IO) {
        // `/api/tags` is readable without a key on the cloud host, so no credential check here.
        if (target.compatible) {
            val models = mutableListOf<TagModelDto>()
            val seen = mutableSetOf<String>()
            var path = "/models"
            while (true) {
                val response = executeForJson(httpClient.newCall(buildRequest(target, path, null)), JsonObject.serializer())
                val data = response[if (target.plan) "models" else "data"] as? JsonArray
                    ?: throw OllamaException.Malformed("Expected a model list from /v1/models.")
                for (entry in data) {
                    if (entry !is JsonObject) continue
                    if (target.plan) {
                        if (entry["visibility"] != JsonPrimitive("list")) continue
                        val slug = (entry["slug"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                        if (slug.isNotBlank()) models += TagModelDto(slug, displayLabel = entry["display_name"]?.jsonPrimitive?.contentOrNull)
                        continue
                    }
                    val id = (entry["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: continue
                    if (target.protocol == Protocol.RESPONSES && !isTextModel(id)) continue
                    if (id.isNotBlank()) models += TagModelDto(id)
                }
                if (target.protocol != Protocol.CLAUDE || response["has_more"]?.jsonPrimitive?.booleanOrNull != true) break
                val cursor = response["last_id"]?.jsonPrimitive?.contentOrNull
                if (cursor.isNullOrBlank() || !seen.add(cursor)) throw OllamaException.Malformed("Invalid model cursor.")
                path = "/models?after_id=" + java.net.URLEncoder.encode(cursor, "UTF-8")
            }
            return@withContext models.distinctBy { it.name }
        }
        val call = httpClient.newCall(buildRequest(target, "/api/tags", body = null))
        executeForJson(call, TagsResponseDto.serializer()).models.filter { it.name.isNotBlank() }.distinctBy { it.name }
    }

    private fun isTextModel(id: String) =
        listOf("gpt-", "chatgpt-", "codex-", "o1", "o3", "o4", "ft:").any { id.startsWith(it) } &&
            listOf("image", "audio", "realtime", "transcribe", "tts", "search-preview").none { it in id }

    /**
     * Reads one model's manifest, whose `capabilities` array is the only authoritative answer to
     * "can this model see images / call tools / think".
     */
    suspend fun showModel(model: String, target: Endpoint = endpoint): ShowResponseDto = withContext(Dispatchers.IO) {
        // Like `/api/tags`, this is metadata; let the caller's error handling deal with a 401.
        val payload = json.encodeToString(ShowRequestDto.serializer(), ShowRequestDto(model))
        val call = httpClient.newCall(buildRequest(target, "/api/show", payload))
        executeForJson(call, ShowResponseDto.serializer())
    }

    suspend fun webSearch(query: String, maxResults: Int): WebSearchResponseDto =
        withContext(Dispatchers.IO) {
            val target = endpoint
            val payload = json.encodeToString(
                WebSearchRequestDto.serializer(),
                WebSearchRequestDto(query = query, maxResults = maxResults),
            )
            val call = httpClient.newCall(buildRequest(target, "/api/web_search", payload))
            executeForJson(call, WebSearchResponseDto.serializer())
        }

    suspend fun webFetch(url: String): WebFetchResponseDto = withContext(Dispatchers.IO) {
        val target = endpoint
        val payload = json.encodeToString(WebFetchRequestDto.serializer(), WebFetchRequestDto(url))
        val call = httpClient.newCall(buildRequest(target, "/api/web_fetch", payload))
        executeForJson(call, WebFetchResponseDto.serializer())
    }

    /** Verifies the current key by issuing a minimal authenticated request. */
    suspend fun validateCredentials(model: String, target: Endpoint = endpoint): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            check(target === endpoint) { "Endpoint changed. Test again." }
            if (target.plan) {
                check(listModels(target).any { it.name == model } && target === endpoint) {
                    "Select a model available on this ChatGPT plan."
                }
                return@runCatching
            }
            val probe = ChatRequestDto(
                model = model,
                messages = listOf(dev.klaiber.cirrus.data.remote.dto.MessageDto("user", "ping")),
                stream = false,
                options = kotlinx.serialization.json.JsonObject(
                    mapOf(
                        "num_predict" to kotlinx.serialization.json.JsonPrimitive(1),
                    ),
                ),
            )
            val call = httpClient.newCall(chatRequest(target, probe))
            call.timeout().timeout(60, java.util.concurrent.TimeUnit.SECONDS)
            val response = try {
                call.execute()
            } catch (io: IOException) {
                throw asOllamaException(io)
            }
            response.use {
                if (!it.isSuccessful) throw errorFor(it, model)
                val responseJson = runCatching { json.parseToJsonElement(it.boundedBody()).jsonObject }.getOrNull()
                val valid = responseJson != null && when (target.protocol) {
                    Protocol.RESPONSES -> responseJson["object"] == JsonPrimitive("response") &&
                        responseJson["output"] is JsonArray && responseJson["status"] != JsonPrimitive("failed")
                    Protocol.CLAUDE -> responseJson["type"] == JsonPrimitive("message") && responseJson["content"] is JsonArray
                    Protocol.OLLAMA -> responseJson["done"] == JsonPrimitive(true) && responseJson["message"] is JsonObject
                    Protocol.COMPLETIONS -> !(responseJson["choices"] as? JsonArray).isNullOrEmpty()
                }
                if (!valid) throw OllamaException.Malformed("Unexpected chat response. Check the endpoint URL.")
            }
        }
    }

    /** Serializes a request exactly as it will be sent, for the developer-mode inspector. */
    fun encodeRequest(request: ChatRequestDto, target: Endpoint = endpoint): String =
        when (target.protocol) {
            Protocol.RESPONSES -> request.responsesBody(target.plan).toString()
            Protocol.CLAUDE -> request.claudeBody().toString()
            Protocol.COMPLETIONS -> request.compatibleBody().toString()
            Protocol.OLLAMA -> json.encodeToString(ChatRequestDto.serializer(), request)
        }

    private fun chatRequest(target: Endpoint, request: ChatRequestDto) = buildRequest(
        target, target.protocol.path, encodeRequest(request, target),
    )

    private fun buildRequest(target: Endpoint, path: String, body: String?): Request {
        check(target === endpoint) { "Endpoint changed. Start a new request." }
        require(ApiCredentials.valid(target.baseUrl)) { "Invalid endpoint URL. Check Settings." }
        check(target.compatible != path.startsWith("/api/")) { "This endpoint does not support Ollama tools." }
        if ((target.cloud || ApiCredentials.requiresKey(target.baseUrl)) && target.key == null && path != "/api/tags" && path != "/api/show") {
            throw OllamaException.MissingApiKey()
        }
        val builder = Request.Builder()
            .url(target.baseUrl + path)
            .header("Accept", "application/json, text/event-stream, application/x-ndjson")
        target.key?.let { saved ->
            val key = if (target.plan) {
                check(target === endpoint)
                requireNotNull(credentials.chatGpt).bearer(saved)
            } else saved
            require(target.baseUrl.startsWith("https://", ignoreCase = true)) { "API keys require HTTPS." }
            require(key.all { it.code in 33..126 }) { "Invalid API key." }
            if (target.protocol == Protocol.CLAUDE) {
                builder.header("x-api-key", key)
                builder.header("anthropic-version", "2026-10-21")
            } else builder.header("Authorization", "Bearer $key")
        }
        if (body != null) {
            builder.post(body.toRequestBody(JSON_MEDIA_TYPE))
        }
        return builder.build()
    }

    private fun <T> executeForJson(
        call: Call,
        deserializer: kotlinx.serialization.DeserializationStrategy<T>,
    ): T {
        val response = try {
            call.execute()
        } catch (io: IOException) {
            throw asOllamaException(io)
        }
        response.use { httpResponse ->
            if (!httpResponse.isSuccessful) throw errorFor(httpResponse, model = null)
            val text = httpResponse.boundedBody()
            return try {
                json.decodeFromString(deserializer, text)
            } catch (e: Exception) {
                throw OllamaException.Malformed("Unexpected response shape.", e)
            }
        }
    }

    private fun Response.boundedBody(): String {
        if (body.source().request(MAX_BODY_BYTES + 1L)) throw OllamaException.Malformed("Response too large.")
        return body.string()
    }

    /** Reads the error envelope and maps the status code onto an actionable exception type. */
    private fun errorFor(response: Response, model: String?): OllamaException {
        val raw = runCatching { response.peekBody(64 * 1024L).string() }.getOrNull()
        val detail = raw
            ?.let { text -> runCatching { json.decodeFromString(ErrorResponseDto.serializer(), text).error }.getOrNull() }
            ?: raw?.let { runCatching {
                json.parseToJsonElement(it).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
            }.getOrNull() }
            ?: raw?.takeIf { it.isNotBlank() && it.length < MAX_INLINE_ERROR_LENGTH }

        return when (response.code) {
            401, 403 -> OllamaException.Unauthorized(detail)
            404 -> OllamaException.ModelNotFound(model ?: "unknown", detail)
            429 -> OllamaException.RateLimited(
                detail,
                response.header("Retry-After")?.toLongOrNull(),
            )
            else -> OllamaException.ServerError(response.code, detail)
        }
    }

    private fun asOllamaException(io: IOException): OllamaException =
        if (io is OllamaException) io else OllamaException.Network(io)

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val MAX_INLINE_ERROR_LENGTH = 500
        const val MAX_EVENT_BYTES = 8 * 1024 * 1024
        const val MAX_BODY_BYTES = 16 * 1024 * 1024
    }
}
