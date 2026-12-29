package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.*
import kotlinx.serialization.json.*

internal fun String.imageMime() = when {
    startsWith("iVBOR") -> "image/png"
    startsWith("UklGR") -> "image/webp"
    startsWith("R0lG") -> "image/gif"
    else -> "image/jpeg"
}

private val ChatRequestDto.instructions get() =
    messages.filter { it.role == "system" }.joinToString("\n\n") { it.content }

private val ChatRequestDto.limit get() =
    options?.get("num_predict")?.jsonPrimitive?.intOrNull?.takeIf { it > 0 }

private fun ChatRequestDto.functions(claude: Boolean) = buildJsonArray {
    for (tool in tools.orEmpty()) addJsonObject {
        val spec = tool.jsonObject.getValue("function").jsonObject
        put("name", spec.getValue("name"))
        spec["description"]?.let { put("description", it) }
        put(if (claude) "input_schema" else "parameters", spec.getValue("parameters"))
        if (!claude) {
            put("type", "function")
            put("strict", false)
        }
    }
}

internal fun ChatRequestDto.responsesBody(plan: Boolean = false) = buildJsonObject {
    put("model", model)
    put("stream", stream || plan)
    put("store", false)
    putJsonArray("include") { add("reasoning.encrypted_content") }
    if (instructions.isNotBlank()) put("instructions", instructions)
    if (!plan) limit?.let { put("max_output_tokens", it.coerceAtLeast(16)) }
    if (!tools.isNullOrEmpty()) {
        if (plan) putJsonArray("tools") {
            addJsonObject {
                put("type", "namespace")
                put("name", "cirrus")
                put("description", "Tools available in Cirrus on the user’s device.")
                put("tools", functions(false))
            }
        } else put("tools", functions(false))
    }
    val reasoning = model.startsWith("gpt-5") || "codex" in model || model.matches(Regex("o[1-9].*"))
    if (reasoning && think is JsonPrimitive && think.content in listOf("low", "medium", "high")) {
        putJsonObject("reasoning") { put("effort", think) }
    }
    if (!plan && !reasoning) options?.get("temperature")?.let { put("temperature", it) }
    format?.let {
        putJsonObject("text") {
            putJsonObject("format") {
                if (it is JsonObject) {
                    put("type", "json_schema")
                    put("name", "response")
                    put("schema", it)
                    put("strict", false)
                } else put("type", "json_object")
            }
        }
    }
    val ids = ArrayDeque<String>()
    putJsonArray("input") {
        for (msg in messages) {
            if (msg.role == "system") continue
            if (msg.role == "tool") {
                addJsonObject {
                    put("type", "function_call_output")
                    put("call_id", ids.removeFirst())
                    put("output", msg.content)
                }
            } else if (msg.replay != null) {
                // Keep reasoning and function calls in their original order with store=false.
                msg.replay.forEach { add(it) }
                msg.toolCalls.orEmpty().forEach { ids.addLast(requireNotNull(it.id)) }
            } else addJsonObject {
                put("role", msg.role)
                if (msg.images.isNullOrEmpty()) put("content", msg.content)
                else putJsonArray("content") {
                    if (msg.content.isNotEmpty()) addJsonObject {
                        put("type", "input_text")
                        put("text", msg.content)
                    }
                    for (image in msg.images) addJsonObject {
                        put("type", "input_image")
                        put("image_url", "data:" + image.imageMime() + ";base64," + image)
                    }
                }
            }
        }
    }
}

internal fun ChatRequestDto.claudeBody() = buildJsonObject {
    put("model", model)
    put("stream", stream)
    put("max_tokens", limit ?: 4096)
    if (instructions.isNotBlank()) put("system", instructions)
    if (!tools.isNullOrEmpty()) put("tools", functions(true))
    if (format is JsonObject) putJsonObject("output_config") {
        putJsonObject("format") {
            put("type", "json_schema")
            put("schema", format)
        }
    }
    val ids = ArrayDeque<String>()
    putJsonArray("messages") {
        val pending = ArrayList<JsonElement>()
        for (msg in messages) {
            if (msg.role == "system") continue
            if (msg.role == "tool") {
                pending += buildJsonObject {
                    put("type", "tool_result")
                    put("tool_use_id", ids.removeFirst())
                    put("content", msg.content)
                }
                // Parallel calls require all their results in a single following user message.
                if (ids.isNotEmpty()) continue
                addJsonObject {
                    put("role", "user")
                    put("content", JsonArray(pending.toList()))
                }
                pending.clear()
                continue
            }
            if (msg.content.isBlank() && msg.images.isNullOrEmpty() && msg.replay == null) continue
            addJsonObject {
                put("role", msg.role)
                if (msg.replay != null) {
                    put("content", msg.replay)
                    msg.toolCalls.orEmpty().forEach { ids.addLast(requireNotNull(it.id)) }
                } else putJsonArray("content") {
                    for (image in msg.images.orEmpty()) addJsonObject {
                        put("type", "image")
                        putJsonObject("source") {
                            put("type", "base64")
                            put("media_type", image.imageMime())
                            put("data", image)
                        }
                    }
                    if (msg.content.isNotBlank()) addJsonObject {
                        put("type", "text")
                        put("text", msg.content)
                    }
                }
            }
        }
    }
}
