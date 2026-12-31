package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.*
import kotlinx.serialization.json.*

/** OpenAI-compatible Chat Completions, including vLLM served on Modal. */
internal fun ChatRequestDto.compatibleBody() = buildJsonObject {
    put("model", model)
    put("stream", stream)
    val ids = ArrayDeque<String>()
    putJsonArray("messages") {
        messages.forEachIndexed { index, message ->
            addJsonObject {
                put("role", message.role)
                if (message.role == "tool") put("tool_call_id", ids.removeFirst())
                val images = message.images.orEmpty()
                if (images.isEmpty()) put("content", message.content)
                else putJsonArray("content") {
                    addJsonObject {
                        put("type", "text")
                        put("text", message.content)
                    }
                    for (image in images) addJsonObject {
                        val mime = image.imageMime()
                        put("type", "image_url")
                        putJsonObject("image_url") { put("url", "data:$mime;base64,$image") }
                    }
                }
                message.toolCalls?.let { calls ->
                    putJsonArray("tool_calls") {
                        calls.forEachIndexed { offset, call ->
                            val id = call.id ?: "call_${index}_$offset"
                            ids.addLast(id)
                            addJsonObject {
                                put("id", id)
                                put("type", "function")
                                putJsonObject("function") {
                                    put("name", call.function.name)
                                    put("arguments", call.function.arguments.toString())
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    tools?.let { put("tools", JsonArray(it)) }
    options?.forEach { (name, value) ->
        when (name) {
            "temperature", "top_p", "frequency_penalty", "presence_penalty", "seed", "stop" -> put(name, value)
            "num_predict" -> if ((value.jsonPrimitive.intOrNull ?: 0) > 0) put("max_tokens", value)
        }
    }
    if (think is JsonPrimitive && think.isString) put("reasoning_effort", think)
    format?.let {
        putJsonObject("response_format") {
            if (it is JsonObject) {
                put("type", "json_schema")
                putJsonObject("json_schema") {
                    put("name", "response")
                    put("schema", it)
                }
            } else put("type", "json_object")
        }
    }
}

private fun JsonObject.string(key: String) = get(key)?.jsonPrimitive?.contentOrNull

/** A single SSE stream. Never dispatch a partially received function call. */
internal class CompletionStream {
    private class Pending {
        var id: String? = null
        var name = ""
        val arguments = StringBuilder()
    }

    private val pending = sortedMapOf<Int, Pending>()
    private var reason: String? = null
    private var usage: JsonObject? = null

    fun read(line: String): ChatChunkDto? {
        if (!line.startsWith("data:")) return null
        val data = line.substringAfter(':').trim()
        if (data == "[DONE]") {
            if (reason.isNullOrBlank()) throw OllamaException.Truncated()
            require(reason != "tool_calls" || pending.isNotEmpty())
            if (pending.isNotEmpty() && reason != "tool_calls" && reason != "stop") {
                throw OllamaException.Malformed("Endpoint stopped before tool calls were complete.")
            }
            val calls = if (reason == "tool_calls" || reason == "stop") pending.values.map {
                require(it.name.isNotBlank())
                val args = Json.parseToJsonElement(it.arguments.toString()).jsonObject
                ToolCallDto(ToolCallFunctionDto(it.name, args), it.id)
            } else emptyList()
            return ChatChunkDto(
                message = if (calls.isEmpty()) null else MessageDto("assistant", toolCalls = calls),
                done = true, doneReason = reason,
                promptEvalCount = usage?.get("prompt_tokens")?.jsonPrimitive?.intOrNull,
                evalCount = usage?.get("completion_tokens")?.jsonPrimitive?.intOrNull,
            )
        }
        val event = Json.parseToJsonElement(data).jsonObject
        if ("error" in event) throw OllamaException.ServerError(200, "Endpoint reported a streaming error.")
        (event["usage"] as? JsonObject)?.let { usage = it }
        val choice = event.getValue("choices").jsonArray.firstOrNull()?.jsonObject ?: return null
        require(reason == null) { "Unexpected data after the final choice." }
        choice.string("finish_reason")?.let { reason = it }
        val delta = choice["delta"] as? JsonObject ?: return null
        (delta["tool_calls"] as? JsonArray)?.forEach {
            val part = it.jsonObject
            val index = part.getValue("index").jsonPrimitive.int
            require(index >= 0)
            val call = pending.getOrPut(index) { Pending() }
            part.string("id")?.let { id ->
                require(id.isNotBlank() && (call.id == null || call.id == id))
                call.id = id
            }
            val function = part["function"] as? JsonObject ?: return@forEach
            call.name += function.string("name").orEmpty()
            call.arguments.append(function.string("arguments").orEmpty())
        }
        return ChatChunkDto(message = MessageDto(
            role = "assistant",
            content = delta.string("content").orEmpty(),
            thinking = delta.string("reasoning_content") ?: delta.string("reasoning"),
        ))
    }
}
