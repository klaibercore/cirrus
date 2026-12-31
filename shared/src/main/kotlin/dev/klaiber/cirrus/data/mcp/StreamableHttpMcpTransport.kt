package dev.klaiber.cirrus.data.mcp

import dev.klaiber.cirrus.di.McpHttp
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.BufferedSource
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** The Streamable HTTP POST can return JSON or a stream containing progress and a reply. */
@Singleton
class StreamableHttpMcpTransport @Inject constructor(
    @McpHttp httpClient: OkHttpClient,
) : McpTransport {
    // An MCP POST can have side effects. Keep credentials and session IDs on the chosen URL
    // and never turn a failed exchange into a second attempt to perform the same action.
    private val http = httpClient.newBuilder()
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .apply { if (httpClient.callTimeoutMillis == 0) callTimeout(120, TimeUnit.SECONDS) }
        .build()

    override fun send(
        server: McpServerConfig,
        body: String,
        requestId: Long?,
        sessionId: String?,
    ): McpTransportReply {
        val request = Request.Builder()
            .url(server.url)
            .header("Accept", "application/json, text/event-stream")
            .header("MCP-Protocol-Version", MCP_PROTOCOL_VERSION)
            .post(mcpRequestBody(body))
            .apply {
                server.token?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") }
                sessionId?.let { header("Mcp-Session-Id", it) }
            }
            .build()

        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw response.mcpError()
                if (requestId == null) return McpTransportReply("")
                val source = response.body.source()
                val eventStream = response.header("Content-Type")?.substringBefore(';')?.trim()
                    .equals("text/event-stream", ignoreCase = true)
                val reply = if (eventStream) {
                    source.readEventReply(requestId)
                } else {
                    if (source.request(MAX_MCP_BYTES + 1L)) tooLarge()
                    source.readUtf8()
                }
                return McpTransportReply(reply, response.header("Mcp-Session-Id"))
            }
        } catch (e: McpException) {
            throw e
        } catch (e: IOException) {
            throw McpException.Transport(e.message ?: "network error")
        }
    }

    override fun close(serverId: String) = Unit

    /** Stop when the matching reply arrives. The stream can stay open after that point. */
    private fun BufferedSource.readEventReply(requestId: Long): String {
        var remaining = MAX_MCP_BYTES.toLong()
        var event = ""
        val fields = StringBuilder()
        while (true) {
            val end = indexOf('\n'.code.toByte(), 0, remaining + 1)
            if (end < 0 && buffer.size > remaining) tooLarge()
            val line = readUtf8Line()?.removePrefix("\uFEFF")
            if (line.isNullOrEmpty()) {
                if (event == "endpoint") throw McpTransportMismatch()
                if (fields.isNotEmpty()) {
                    val data = fields.toString()
                    val obj = runCatching { Json.parseToJsonElement(data) as? JsonObject }.getOrNull()
                        ?: throw McpException.Protocol("invalid event data")
                    if ("method" !in obj && obj["id"] == JsonPrimitive(requestId)) return data
                }
                event = ""
                fields.clear()
                if (line == null) throw McpException.Protocol("stream ended without a matching reply")
            } else if (line.startsWith("event:")) {
                event = line.substringAfter(':').trim()
            } else if (line.startsWith("data:")) {
                if (fields.isNotEmpty()) fields.append('\n')
                fields.append(line.substringAfter(':').removePrefix(" "))
            }
            if (end < 0) remaining = 0 else remaining -= end + 1
            if (remaining < 0) tooLarge()
        }
    }

    private fun tooLarge(): Nothing = throw McpException.Protocol("response exceeds 4 MiB")
}
