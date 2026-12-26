package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.ChatRequestDto
import dev.klaiber.cirrus.data.remote.dto.MessageDto
import dev.klaiber.cirrus.data.remote.github.GitHubCredentials
import dev.klaiber.cirrus.data.repository.JsonStore
import dev.klaiber.cirrus.data.repository.SettingsRepository
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class CompatibleApiTest {
    private val request = ChatRequestDto("org/model", listOf(MessageDto("user", "Hi")))

    @Test
    fun endpoints() {
        assertEquals("https://team--app.modal.run/v1", ApiCredentials.normalizeBaseUrl("team--app.modal.run"))
        assertEquals("https://example.org/p/v1", ApiCredentials.normalizeBaseUrl("example.org/p/v1/chat/completions/"))
        for (invalid in listOf("http://x.modal.run", "https://key@host", "host?key=value", "host#fragment", "ftp://host")) {
            assertFalse(invalid, ApiCredentials.valid(invalid))
        }
    }

    @Test
    fun catalogueAndStream() = runTest {
        MockWebServer().use { server ->
            server.start()
            val credentials = ApiCredentials().apply { update(null, server.url("/prefix/v1").toString()) }
            val client = OllamaClient(OkHttpClient(), Json, credentials)
            server.enqueue(MockResponse.Builder().body("""{"data":[{"id":"org/model"}]}""").build())
            assertEquals("org/model", client.listModels().single().name)
            assertEquals("/prefix/v1/models", server.takeRequest().url.encodedPath)
            server.enqueue(MockResponse.Builder().body("""
                : heartbeat

                data: {"choices":[{"delta":{"reasoning_content":"think"}}]}

                data: {"choices":[{"delta":{"content":"hi"},"finish_reason":"stop"}]}

                data: {"choices":[],"usage":{"completion_tokens":2}}

                data: [DONE]
            """.trimIndent()).build())
            val chunks = client.streamChat(request).toList()
            assertEquals("think", chunks.first().message?.thinking)
            assertEquals("hi", chunks[1].message?.content)
            assertTrue(chunks.last().done)
            assertEquals(2, chunks.last().evalCount)
            assertEquals("/prefix/v1/chat/completions", server.takeRequest().url.encodedPath)
            server.enqueue(MockResponse.Builder().body("""data: {"choices":[{"delta":{"content":"partial"}}]}""").build())
            assertTrue(runCatching { client.streamChat(request).toList() }.exceptionOrNull() is OllamaException.Truncated)
        }
    }

    @Test
    fun partialToolCallsAreReassembledAndReplayedById() {
        val stream = CompletionStream()
        stream.read("""data: {"choices":[{"delta":{"tool_calls":[{"id":"abc","index":0,"function":{"name":"read","arguments":"{"}}]}}]}""")
        stream.read("""data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"}"}}]},"finish_reason":"tool_calls"}]}""")
        val response = stream.read("data: [DONE]")!!.message!!
        val body = request.copy(
            messages = request.messages + response + MessageDto("tool", "result"),
            options = buildJsonObject { put("num_predict", 1); put("num_ctx", 32) },
        ).compatibleBody()
        val messages = body.getValue("messages").jsonArray
        assertEquals(JsonPrimitive("abc"), messages.last().jsonObject["tool_call_id"])
        assertEquals(JsonPrimitive(1), body["max_tokens"])
        assertFalse("num_ctx" in body)
        assertEquals("read", response.toolCalls!!.single().function.name)
    }

    @Test
    fun refuseCleartextKeysAndRedirects() = runTest {
        MockWebServer().use { server ->
            server.start()
            val url = server.url("/v1").toString()
            val credentials = ApiCredentials().apply { update("wk-id.ws-secret", url) }
            val client = OllamaClient(OkHttpClient(), Json, credentials)
            assertTrue(client.validateCredentials("model").isFailure)
            assertEquals(0, server.requestCount)
            credentials.update(null, url)
            server.enqueue(MockResponse.Builder().code(307).addHeader("Location", server.url("/other")).build())
            server.enqueue(MockResponse.Builder().build())
            assertTrue(client.validateCredentials("model").isFailure)
            assertEquals(1, server.requestCount)
            val sent = server.takeRequest().body!!.utf8()
            assertTrue(sent.contains("\"max_tokens\":1"))
            assertTrue(sent.contains("\"stream\":false"))
        }
    }

    @Test
    fun switchingForgetsSecretsAndPreservesOnlyBookmarkedUrls() = runTest {
        val file = kotlin.io.path.createTempFile().toFile()
        try {
            val credentials = ApiCredentials()
            val store = JsonStore(file, Json)
            val settings = SettingsRepository(store, credentials, GitHubCredentials())
            val original = credentials.baseUrl
            settings.setApiKey("first-token")
            settings.setDefaultModel("first")
            settings.saveEndpoints(setOf(original, "https://user:pass@bad"))
            settings.setBaseUrl("new.modal.run")
            settings.setApiKey("stale-token", original)
            assertNull(credentials.apiKey)
            assertEquals("https://new.modal.run/v1", credentials.baseUrl)
            val restored = SettingsRepository(store, credentials, GitHubCredentials())
            restored.load()
            assertEquals(setOf(original), restored.current.value.savedEndpoints)
            assertEquals("", restored.current.value.defaultModel)
            assertFalse(file.readText().contains("token"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun modalBearerIsBoundToOneDestination() = runTest {
        val credentials = ApiCredentials().apply { update("wk-id.ws-secret", "test.modal.run") }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("https://test.modal.run/v1/chat/completions", request.url.toString())
            assertEquals("Bearer wk-id.ws-secret", request.header("Authorization"))
            okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK")
                .body("""{"choices":[{"message":{"content":"a"}}]}""".toResponseBody()).build()
        }.build()
        val client = OllamaClient(http, Json, credentials)
        client.validateCredentials("model").getOrThrow()
        val pending = client.streamChat(request)
        credentials.update(null, "other.modal.run")
        assertTrue(runCatching { pending.toList() }.exceptionOrNull() is IllegalStateException)
    }
}
