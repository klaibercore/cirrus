package dev.klaiber.cirrus.data.mcp

import dev.klaiber.cirrus.cirrusVersion
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Verify what actually crosses the wire on both platform source sets. */
class McpProtocolTest {
    private val server = MockWebServer()
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder().localMcpServer(server).callTimeout(10, TimeUnit.SECONDS).build()
    private val client = McpClient(StreamableHttpMcpTransport(http), SseMcpTransport(http, json), json)
    private lateinit var config: McpServerConfig

    @Before fun start() {
        server.start()
        config = McpServerConfig("sample", "Test", server.mcpUrl())
    }

    @After fun close() {
        client.forget(config.id)
        server.close()
    }

    private fun response(id: Int, result: String, session: String? = null) {
        server.enqueue(MockResponse.Builder().apply {
            if (session != null) addHeader("Mcp-Session-Id", session)
        }.body("""{"jsonrpc":"2.0","id":$id,"result":$result}""").build())
    }

    private fun handshake(id: Int = 1, session: String? = null) {
        response(id, """{"protocolVersion":"2025-06-18"}""", session)
        server.enqueue(MockResponse.Builder().code(202).build())
    }

    @Test fun noSessionHeaderDoesNotMeanUninitialized() = runBlocking {
        handshake()
        response(2, """{"tools":[]}""")
        response(3, """{"tools":[]}""")
        client.listTools(config)
        client.listTools(config)
        assertEquals(4, server.requestCount)
        val init = requireNotNull(server.takeRequest().body).utf8()
        assertTrue(cirrusVersion.first().isDigit())
        assertTrue(init.contains(""""version":"$cirrusVersion""""))
    }

    @Test fun editedConnectionDoesNotInheritTheOldSession() = runBlocking {
        handshake(session = "first")
        response(2, """{"tools":[]}""")
        handshake(3, "second")
        response(4, """{"tools":[]}""")
        client.listTools(config)
        client.listTools(config.copy(url = server.mcpUrl("/other"), token = "new"))
        repeat(3) { server.takeRequest() }
        val fresh = server.takeRequest()
        assertEquals("/other", fresh.url.encodedPath)
        assertNull(fresh.headers["Mcp-Session-Id"])
        assertEquals("Bearer new", fresh.headers["Authorization"])
        assertTrue(requireNotNull(fresh.body).utf8().contains("initialize"))
        assertEquals("second", server.takeRequest().headers["Mcp-Session-Id"])
    }

    @Test fun mismatchedResponseCannotBecomeAToolResult() = runBlocking {
        handshake()
        response(4, """{"content":[{"type":"text","text":"wrong request"}]}""")
        val problem = runCatching { client.callTool(config, "read", JsonObject(emptyMap())) }.exceptionOrNull()
        assertTrue(problem is McpException.Protocol)
    }

    @Test fun failedHandshakeIsNeverCached() = runBlocking {
        server.enqueue(MockResponse.Builder().addHeader("Mcp-Session-Id", "bad")
            .body("""{"jsonrpc":"2.0","id":1,"error":{"code":-32602,"message":"invalid"}}""").build())
        handshake(2, "good")
        response(3, """{"tools":[]}""")
        assertTrue(runCatching { client.listTools(config) }.exceptionOrNull() is McpException.Remote)
        client.listTools(config)
        server.takeRequest()
        assertNull(server.takeRequest().headers["Mcp-Session-Id"])
    }

    @Test fun streamCanHaveSplitDataAndProgressAfterTheReply() = runBlocking {
        handshake()
        val stream = """
            : keepalive

            data: {"jsonrpc":"2.0","method":"notifications/progress"}

            event: message
            data: {"jsonrpc":"2.0","id":2,
            data: "result":{"tools":[{"name":"read"}]}}

            data: {"jsonrpc":"2.0","method":"notifications/progress"}

        """.trimIndent()
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "Text/Event-Stream; charset=utf-8")
            .body(stream).build())
        assertEquals("read", client.listTools(config).single().name)
    }

    @Test fun readOnlyRequiresActualBooleans() = runBlocking {
        handshake()
        response(2, """{"tools":[
          {"name":"safe","annotations":{"readOnlyHint":true}},
          {"name":"string","annotations":{"readOnlyHint":"true"}},
          {"name":"bad","annotations":{"readOnlyHint":true,"destructiveHint":"no"}},
          {"name":"mixed","annotations":{"readOnlyHint":true,"destructiveHint":true}}
        ]}""")
        val allowed = client.listTools(config).filter { it.readOnly == true }
        assertEquals(listOf("safe"), allowed.map { it.name })
    }

    @Test fun redirectionCannotForwardASession() = runBlocking {
        handshake(session = "sensitive")
        server.enqueue(MockResponse.Builder().code(307).addHeader("Location", "/elsewhere").build())
        response(2, """{"tools":[]}""")
        val problem = runCatching { client.listTools(config) }.exceptionOrNull()
        assertEquals(307, (problem as? McpException.Remote)?.code)
        assertEquals(3, server.requestCount)
    }

    @Test fun oversizedResultIsRefused() = runBlocking {
        handshake()
        response(2, """{"tools":[],"extra":"${"x".repeat(4 * 1024 * 1024)}"}""")
        val problem = runCatching { client.listTools(config) }.exceptionOrNull()
        assertTrue(problem is McpException.Protocol)
    }

    @Test fun expiredSessionRequiresFreshHandshakeWithoutReplayingTheAction() = runBlocking {
        handshake(session = "expired")
        server.enqueue(MockResponse.Builder().code(404).build())
        handshake(3, "new")
        response(4, """{"tools":[]}""")
        val problem = runCatching { client.callTool(config, "write", JsonObject(emptyMap())) }.exceptionOrNull()
        assertEquals(404, (problem as? McpException.Remote)?.code)
        assertEquals(3, server.requestCount)
        client.listTools(config)
        assertEquals(6, server.requestCount)
        repeat(3) { server.takeRequest() }
        val fresh = server.takeRequest()
        assertNull(fresh.headers["Mcp-Session-Id"])
        assertTrue(requireNotNull(fresh.body).utf8().contains("initialize"))
    }

    @Test fun disabledUnavailableAndCleartextCredentialsNeverReachTheNetwork() = runBlocking {
        for (blocked in listOf(
            config.copy(enabled = false),
            config.copy(credentialUnavailable = true),
            config.copy(url = server.url("/mcp").toString(), token = "secret"),
        )) {
            assertTrue(runCatching { client.listTools(blocked) }.exceptionOrNull() is McpException.Transport)
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun toolCallsAreNotReplayedOnHttpRetryHints() = runBlocking {
        handshake(session = "current")
        server.enqueue(MockResponse.Builder().code(503).addHeader("Retry-After", "0").build())
        response(2, """{"content":[]}""")
        val error = runCatching { client.callTool(config, "write", JsonObject(emptyMap())) }.exceptionOrNull()
        assertEquals(503, (error as? McpException.Remote)?.code)
        assertEquals(3, server.requestCount)
    }
}
