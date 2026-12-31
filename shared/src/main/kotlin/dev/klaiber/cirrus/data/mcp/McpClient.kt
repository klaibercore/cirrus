package dev.klaiber.cirrus.data.mcp

import dev.klaiber.cirrus.cirrusVersion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/** The protocol revision Cirrus implements, sent on every request. */
internal const val MCP_PROTOCOL_VERSION = "2025-06-18"

/** A remote MCP server the user has attached, such as GitHub's. */
data class McpServerConfig(
    val id: String,
    val label: String,
    val url: String,
    /** Sent as `Authorization: Bearer`. Most hosted servers take a PAT here. */
    val token: String? = null,
    val enabled: Boolean = true,
    /**
     * Which wire to speak. New servers default to the current transport and fall back to SSE
     * automatically if the server turns out to want it, so this rarely has to be set by hand.
     */
    val transport: McpTransportKind = McpTransportKind.STREAMABLE_HTTP,
    val credentialUnavailable: Boolean = false,
) {
    override fun toString(): String = "McpServerConfig(id=$id, enabled=$enabled, transport=$transport)"
}

/** A tool as the server describes it. [inputSchema] is passed to the model unchanged. */
data class McpToolDescriptor(
    val name: String,
    val description: String,
    val inputSchema: JsonElement,
    /**
     * What the server says about whether this tool changes anything, from the spec's optional
     * `annotations` block.
     *
     * Three states, and the third is the point. `true` and `false` are the server telling us; null
     * is the server not saying, which is the common case — annotations are optional and most
     * servers omit them. Cirrus treats null as "assume it writes", because the alternative is
     * assuming a tool called `delete_everything` is harmless on the grounds that nobody mentioned
     * otherwise.
     */
    val readOnly: Boolean? = null,
)

sealed class McpException(message: String) : IOException(message) {
    class Transport(detail: String) : McpException("Could not reach the MCP server: $detail")
    class Protocol(detail: String) : McpException("MCP server returned something unexpected: $detail")
    class Remote(val code: Int, detail: String) : McpException("MCP error $code: $detail")
}

/**
 * A Model Context Protocol client.
 *
 * Enough of the protocol to attach a remote server and use its tools: `initialize`, then
 * `tools/list` and `tools/call`. Server-initiated requests, sampling and resources are not
 * implemented, because a chat client that only consumes tools never needs them.
 *
 * The wire itself lives behind [McpTransport]. This class holds the protocol — envelope shape,
 * handshake order, session ids — in one place, so supporting a second transport did not mean
 * writing the protocol twice.
 */
@Singleton
class McpClient @Inject constructor(
    private val streamableHttp: StreamableHttpMcpTransport,
    private val sse: SseMcpTransport,
    private val json: Json,
) {
    private val nextId = AtomicLong(1)

    private val channels = ConcurrentHashMap<String, Channel>()

    suspend fun listTools(server: McpServerConfig): List<McpToolDescriptor> =
        withContext(Dispatchers.IO) {
            val result = call(server, "tools/list", JsonObject(emptyMap()))
            val tools = result["tools"]?.jsonArray
                ?: throw McpException.Protocol("tools/list returned no tools array")

            tools.mapNotNull { element ->
                val tool = element.jsonObject
                val name = tool["name"]?.jsonPrimitive?.content ?: return@mapNotNull null
                McpToolDescriptor(
                    name = name,
                    description = tool["description"]?.jsonPrimitive?.content.orEmpty(),
                    inputSchema = tool["inputSchema"] ?: EMPTY_SCHEMA,
                    readOnly = tool.readOnlyHint(),
                )
            }
        }

    /**
     * Reads the spec's tool annotations, which are hints rather than guarantees.
     *
     * `destructiveHint` wins over `readOnlyHint` when a server sets both, because the two together
     * are a contradiction and the cautious reading is the only safe one. Anything malformed is
     * treated as absent rather than as a value.
     */
    private fun JsonObject.readOnlyHint(): Boolean? {
        val annotations = this["annotations"] as? JsonObject ?: return null
        val destructive = annotations["destructiveHint"]?.booleanOrNull()
        if ("destructiveHint" in annotations && destructive != false) return false
        return annotations["readOnlyHint"]?.booleanOrNull()
    }

    private fun JsonElement.booleanOrNull(): Boolean? =
        (this as? JsonPrimitive)?.takeUnless { it.isString }?.content?.toBooleanStrictOrNull()

    /** Runs a tool and flattens the result into the text a model can read. */
    suspend fun callTool(
        server: McpServerConfig,
        name: String,
        arguments: JsonObject,
    ): String = withContext(Dispatchers.IO) {
        val result = call(
            server = server,
            method = "tools/call",
            params = buildJsonObject {
                put("name", name)
                put("arguments", arguments)
            },
        )

        val isError = result["isError"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: false
        val text = result["content"]?.jsonArray
            ?.mapNotNull { entry ->
                val part = entry.jsonObject
                when (part["type"]?.jsonPrimitive?.content) {
                    "text" -> part["text"]?.jsonPrimitive?.content
                    // Images and embedded resources cannot go into a tool result message.
                    else -> null
                }
            }
            ?.joinToString("\n")
            .orEmpty()

        if (isError) {
            buildJsonObject { put("error", text.ifBlank { "the tool reported a failure" }) }
                .toString()
        } else {
            text.ifBlank { result.toString() }
        }
    }

/** Close immediately, including when a settings change races an in-flight handshake. */
    fun forget(serverId: String) {
        channels.remove(serverId)
        streamableHttp.close(serverId)
        sse.close(serverId)
    }

    fun transportFor(serverId: String): McpTransportKind? = channels[serverId]?.kind

    private class Channel {
        val lock = Mutex()
        @Volatile var kind: McpTransportKind? = null
        var readyFor: McpServerConfig? = null
        var sessionId: String? = null

        fun invalidate() {
            readyFor = null
            sessionId = null
        }
    }

    /** Serialize handshakes and actions for this attachment only. Session IDs are optional. */
    private suspend fun call(server: McpServerConfig, method: String, params: JsonObject): JsonObject {
        if (!server.enabled) throw McpException.Transport("server is disabled")
        if (server.credentialUnavailable) throw McpException.Transport("saved token is unavailable. Reconnect this server.")
        mcpConnectionProblem(server.url, server.token)?.let { throw McpException.Transport(it) }
        val channel = channels.computeIfAbsent(server.id) { Channel() }
        return channel.lock.withLock {
            if (channels[server.id] !== channel) throw McpException.Transport("connection changed")
            fun exchange(message: String, id: Long?): McpTransportReply {
                if (channels[server.id] !== channel) throw McpException.Transport("connection changed")
                val transport = if (channel.kind == McpTransportKind.SSE) sse else streamableHttp
                return transport.send(server, message, id, channel.sessionId)
            }

            fun initialize(kind: McpTransportKind) {
                channel.kind = kind
                val id = nextId.getAndIncrement()
                val body = envelope(id, "initialize", buildJsonObject {
                    put("protocolVersion", MCP_PROTOCOL_VERSION)
                    putJsonObject("capabilities") {}
                    putJsonObject("clientInfo") {
                        put("name", "cirrus")
                        put("version", cirrusVersion)
                    }
                })
                val reply = exchange(body, id)
                parseResult(reply.body, id)
                channel.sessionId = reply.sessionId?.takeIf { it.isNotBlank() }
                exchange("""{"jsonrpc":"2.0","method":"notifications/initialized"}""", null)
                channel.readyFor = server
            }

            try {
                if (channel.readyFor != server || (channel.kind == McpTransportKind.SSE && !sse.isOpen(server))) {
                    channel.invalidate()
                    sse.close(server.id)
                    try {
                        initialize(server.transport)
                    } catch (_: McpTransportMismatch) {
                        // Only the handshake is safe to repeat on the other transport.
                        channel.invalidate()
                        initialize(McpTransportKind.SSE)
                    }
                }
                val id = nextId.getAndIncrement()
                parseResult(exchange(envelope(id, method, params), id).body, id)
            } catch (e: McpTransportMismatch) {
                channel.invalidate()
                throw McpException.Protocol("unexpected endpoint event")
            } catch (e: McpException) {
                // In particular a 404 for an expired session requires a fresh initialize.
                // Leave retrying a tool call to the user. It may have changed remote state.
                if (e !is McpException.Remote || e.code in setOf(401, 403, 404)) channel.invalidate()
                throw e
            }
        }
    }

    private fun envelope(id: Long, method: String, params: JsonObject): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("method", method)
        put("params", params)
    }.toString()

    private fun parseResult(body: String, id: Long): JsonObject {
        val message = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw McpException.Protocol("body was not a JSON object")
        if (message["jsonrpc"] != JsonPrimitive("2.0") || message["id"] != JsonPrimitive(id) || "method" in message) {
            throw McpException.Protocol("reply does not match the request")
        }
        if ("error" in message) {
            val error = message["error"] as? JsonObject
            if (error == null || "result" in message) throw McpException.Protocol("invalid error response")
            throw McpException.Remote(
                code = (error["code"] as? JsonPrimitive)?.content?.toIntOrNull() ?: -1,
                detail = (error["message"] as? JsonPrimitive)?.content?.take(500) ?: "unknown error",
            )
        }
        return message["result"] as? JsonObject ?: throw McpException.Protocol("missing result object")
    }

    private companion object {
        val EMPTY_SCHEMA: JsonElement = buildJsonObject { put("type", "object") }
    }
}
