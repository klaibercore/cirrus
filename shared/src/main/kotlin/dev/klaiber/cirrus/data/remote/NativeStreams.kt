package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.*
import kotlinx.serialization.json.*

private fun JsonObject.str(name: String) = get(name)?.jsonPrimitive?.contentOrNull
private fun JsonObject.required(name: String) = requireNotNull(str(name)?.takeIf(String::isNotBlank))
private fun JsonObject.number(name: String) = get(name)?.jsonPrimitive?.intOrNull
private fun textDelta(text: String) = ChatChunkDto(message = MessageDto("assistant", text))
private fun thoughtDelta(text: String) = ChatChunkDto(message = MessageDto("assistant", thinking = text))

private fun JsonObject.failure(): Nothing {
    val error = get("error") as? JsonObject
    throw OllamaException.ServerError(200, error?.str("message") ?: "Provider failed to complete the response.")
}

/** Only completed output items are authoritative. Argument deltas are previews, never executable. */
internal class ResponsesStream {
    private val items = sortedMapOf<Int, JsonObject>()
    private var streamedText = false

    fun read(event: JsonObject): ChatChunkDto? {
        when (event.str("type")) {
            "response.output_text.delta", "response.refusal.delta" -> {
                streamedText = true
                return textDelta(event.str("delta").orEmpty())
            }
            "response.reasoning_summary_text.delta" -> return thoughtDelta(event.str("delta").orEmpty())
            "response.output_item.done" -> {
                val index = requireNotNull(event.number("output_index"))
                require(index >= 0 && index !in items)
                items[index] = event.getValue("item").jsonObject
            }
            "error" -> event.failure()
            "response.failed" -> event.getValue("response").jsonObject.failure()
            "response.incomplete" -> throw OllamaException.ServerError(200, "Incomplete response. Check the output limit.")
            "response.completed" -> {
                val response = event.getValue("response").jsonObject
                if (response.str("status")?.let { it != "completed" } == true) response.failure()
                val output = response["output"]?.jsonArray ?: JsonArray(items.values.toList())
                val replay = output.map { it.jsonObject }.filter {
                    it.str("type") in listOf("message", "reasoning", "function_call")
                }
                val calls = replay.filter { it.str("type") == "function_call" }.map {
                    require(it.str("status")?.let { status -> status == "completed" } != false)
                    val input = Json.parseToJsonElement(it.required("arguments")).jsonObject
                    ToolCallDto(ToolCallFunctionDto(it.required("name"), input), it.required("call_id"))
                }
                val text = if (streamedText) "" else replay.filter { it.str("type") == "message" }
                    .flatMap { it.getValue("content").jsonArray }
                    .joinToString("") { it.jsonObject.str("text") ?: it.jsonObject.str("refusal").orEmpty() }
                val usage = response["usage"] as? JsonObject
                return ChatChunkDto(
                    message = MessageDto("assistant", text, toolCalls = calls, replay = JsonArray(replay)),
                    done = true, doneReason = if (calls.isEmpty()) "stop" else "tool_calls",
                    promptEvalCount = usage?.number("input_tokens"), evalCount = usage?.number("output_tokens"),
                )
            }
        }
        return null
    }
}

internal class ClaudeStream {
    private class Block(val start: JsonObject) {
        val content = StringBuilder()
        val signature = StringBuilder()

        fun finish() = buildJsonObject {
            start.forEach { (key, value) -> put(key, value) }
            when (start.str("type")) {
                "text" -> put("text", start.str("text").orEmpty() + content)
                "thinking" -> {
                    put("thinking", start.str("thinking").orEmpty() + content)
                    if (signature.isNotEmpty()) put("signature", signature.toString())
                }
                "tool_use" -> if (content.isNotBlank()) {
                    put("input", Json.parseToJsonElement(content.toString()).jsonObject)
                }
            }
        }
    }

    private val open = mutableMapOf<Int, Block>()
    private val closed = sortedMapOf<Int, JsonObject>()
    private var reason: String? = null
    private var inputTokens: Int? = null
    private var outputTokens: Int? = null

    fun read(event: JsonObject): ChatChunkDto? {
        val index = event.number("index")
        when (event.str("type")) {
            "error" -> event.failure()
            "message_start" -> {
                val usage = event.getValue("message").jsonObject["usage"] as? JsonObject
                inputTokens = usage?.number("input_tokens")
            }
            "content_block_start" -> {
                val start = event.getValue("content_block").jsonObject
                require(index != null && index >= 0 && index !in open && index !in closed)
                open[index] = Block(start)
                start.str("text")?.takeIf { it.isNotEmpty() }?.let { return textDelta(it) }
            }
            "content_block_delta" -> {
                val block = open.getValue(requireNotNull(index))
                val delta = event.getValue("delta").jsonObject
                when (delta.str("type")) {
                    "text_delta" -> {
                        require(block.start.str("type") == "text")
                        val text = delta.str("text").orEmpty()
                        block.content.append(text)
                        return textDelta(text)
                    }
                    "thinking_delta" -> {
                        require(block.start.str("type") == "thinking")
                        val text = delta.str("thinking").orEmpty()
                        block.content.append(text)
                        return thoughtDelta(text)
                    }
                    "signature_delta" -> {
                        require(block.start.str("type") == "thinking")
                        block.signature.append(delta.str("signature").orEmpty())
                    }
                    "input_json_delta" -> {
                        require(block.start.str("type") in listOf("tool_use", "server_tool_use"))
                        block.content.append(delta.str("partial_json").orEmpty())
                    }
                }
            }
            "content_block_stop" -> {
                requireNotNull(index)
                closed[index] = requireNotNull(open.remove(index)).finish()
            }
            "message_delta" -> {
                reason = event.getValue("delta").jsonObject.str("stop_reason") ?: reason
                outputTokens = (event["usage"] as? JsonObject)?.number("output_tokens") ?: outputTokens
            }
            "message_stop" -> {
                if (open.isNotEmpty() || reason == null) throw OllamaException.Truncated()
                val calls = if (reason != "tool_use") emptyList() else closed.values
                    .filter { it.str("type") == "tool_use" }.map {
                        val function = ToolCallFunctionDto(it.required("name"), it.getValue("input").jsonObject)
                        ToolCallDto(function, it.required("id"))
                    }
                require(reason != "tool_use" || calls.isNotEmpty())
                return ChatChunkDto(
                    message = MessageDto("assistant", toolCalls = calls, replay = JsonArray(closed.values.toList())),
                    done = true, doneReason = reason, promptEvalCount = inputTokens, evalCount = outputTokens,
                )
            }
        }
        return null
    }
}
