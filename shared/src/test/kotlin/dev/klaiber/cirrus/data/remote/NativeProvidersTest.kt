package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.*
import dev.klaiber.cirrus.data.repository.ModelRepository
import dev.klaiber.cirrus.ui.onboarding.*
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

/** The interceptor terminates every request before DNS, even for the official HTTPS hosts. */
class NativeProvidersTest {
    private val requests = mutableListOf<Request>()
    private val replies = ArrayDeque<String>()
    private val credentials = ApiCredentials()
    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        requests += chain.request()
        okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
            .code(200).message("OK").body(replies.removeFirst().toResponseBody()).build()
    }.build()
    private val client = OllamaClient(http, Json { ignoreUnknownKeys = true }, credentials)
    private val request = ChatRequestDto(
        model = "gpt-5.3-codex",
        messages = listOf(MessageDto("system", "Android"), MessageDto("user", "Hi", images = listOf("iVBOR"))),
        tools = listOf(Json.parseToJsonElement("""{"type":"function","function":{"name":"lookup","parameters":{"type":"object"}}}""")),
    )

    private fun Request.payload() = Json.parseToJsonElement(Buffer().apply { requireNotNull(body).writeTo(this) }.readUtf8()).jsonObject
    private fun events(vararg data: String) = data.joinToString("\n\n") { "data: $it" }

    @Test
    fun pastedOllamaRoutesNeverDuplicateTheApiPathOrLoseTheCloudKeyRequirement() = runTest {
        for (host in listOf("HTTPS://OLLAMA.COM:443/", "ollama.com/api/chat", "ollama.com/api/tags/")) {
            credentials.update(null, host)
            assertEquals(ApiCredentials.DEFAULT_BASE_URL, credentials.baseUrl)
            assertFalse(credentials.isConfigured())
            assertTrue(ApiCredentials.requiresKey(host))
        }
        credentials.update(null, "https://example.org/models/api/chat")
        replies += """{"models":[]}"""
        client.listModels()
        assertEquals("/models/api/tags", requests.single().url.encodedPath)
    }

    @Test
    fun anOldProbeCannotSendANameToTheNewProvider() = runTest {
        credentials.update("test", ApiCredentials.OPENAI)
        val first = client.endpoint
        credentials.update("second", ApiCredentials.CLAUDE)
        assertTrue(client.validateCredentials("first-host-only", first).isFailure)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun customAddressesRouteThroughTheAppropriateProviderForm() {
        val local = OnboardingUiState(step = OnboardingStep.HOST).chooseHost(HostChoice.LOCAL)
        for (url in listOf("my.modal.direct", "api.openai.com", "api.anthropic.com", "ollama.com/api")) {
            val edited = local.copy(localUrl = url)
            assertFalse(edited.canAdvance)
            assertTrue(edited.addressError.orEmpty().contains(HostChoice.fromUrl(url).title))
        }
        assertTrue(local.copy(localUrl = "https://example.org/v1").canAdvance)
    }

    @Test
    fun lateCapabilityRequestsCannotSendPrivateModelNamesToAnotherHost() = runTest {
        credentials.update(null, "https://first.example")
        val catalogue = ModelRepository(client, ModelCapabilityDetector(Json), this)
        replies += """{"models":[{"name":"only-on-first"}]}"""
        catalogue.refresh().getOrThrow()
        // The metadata pass is still queued on the test dispatcher when the user changes hosts.
        credentials.update(null, "https://second.example")
        coroutineContext.job.children.toList().joinAll()
        assertEquals(listOf("first.example"), requests.map { it.url.host })
        assertNull(catalogue.find("only-on-first"))
    }

    @Test
    fun missingModelListsAndNonStringIdsAreNotUsableCatalogues() = runTest {
        credentials.update(null, "https://ollama.example")
        replies += """{"error":"unavailable"}"""
        assertTrue(runCatching { client.listModels() }.exceptionOrNull() is OllamaException.Malformed)
        credentials.update("test", ApiCredentials.CLAUDE)
        replies += """{"data":[{"id":"a"},{"id":123},{"id":"a"}],"has_more":true,"last_id":"a"}"""
        replies += """{"data":[{"id":"a"},{"id":"b"}],"has_more":false}"""
        assertEquals(listOf("a", "b"), client.listModels().map { it.name })
    }

    @Test
    fun incompleteOrAmbiguousCallsCannotBecomeActions() = runTest {
        credentials.update("test", "https://example.org/v1")
        val noArgs = """{"choices":[{"delta":{"tool_calls":[{"id":"1","index":0,"function":{"name":"act"}}]},"finish_reason":"tool_calls"}]}"""
        val changedId = """{"choices":[{"delta":{"tool_calls":[{"id":"2","index":0,"function":{"arguments":"{}"}}]},"finish_reason":"tool_calls"}]}"""
        for (stream in listOf(
            events(noArgs, "[DONE]"),
            events(noArgs, changedId, "[DONE]"),
            events("""{"choices":[{"delta":{"content":"half"}}]}""", "[DONE]"),
        )) {
            replies += stream
            assertTrue(runCatching { client.streamChat(request).toList() }.isFailure)
        }
        credentials.update(null, "https://ollama.example")
        replies += """
            {"message":{"role":"assistant","tool_calls":[{"function":{"name":"act","arguments":{}}}]}}
            {"done":true,"done_reason":"length"}
        """.trimIndent()
        assertTrue(runCatching { client.streamChat(request).toList() }.isFailure)

        credentials.update("test", ApiCredentials.OPENAI)
        val call = """{"type":"function_call","call_id":"same","name":"act","arguments":"{}"}"""
        replies += events("""{"type":"response.completed","response":{"output":[$call,$call]}}""")
        assertTrue(runCatching { client.streamChat(request).toList() }.isFailure)
    }

    @Test
    fun claudeRejectsConflictingDeltaTypes() = runTest {
        credentials.update("test", ApiCredentials.CLAUDE)
        replies += events(
            """{"type":"message_start","message":{}}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"one","name":"act","input":{}}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"{}"}}""",
            """{"type":"content_block_stop","index":0}""",
            """{"type":"message_delta","delta":{"stop_reason":"tool_use"}}""",
            """{"type":"message_stop"}""",
        )
        assertTrue(runCatching { client.streamChat(request).toList() }.exceptionOrNull() is OllamaException.Malformed)
    }

    @Test
    fun modalDirectUsesBearerAndSendsParallelResultsInCallOrder() = runTest {
        credentials.update("wk-fixture.ws-test", "https://example.modal.direct/v1/chat/completions")
        replies += events(
            """{"choices":[{"delta":{"tool_calls":[{"index":1,"id":"b","function":{"name":"lookup","arguments":"{}"}},{"index":0,"id":"a","function":{"name":"lookup","arguments":"{}"}}]}}]}""",
            """{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""",
            """{"choices":[],"usage":{"prompt_tokens":12,"completion_tokens":9}}""",
            "[DONE]",
        )
        val end = client.streamChat(request).toList().last()
        assertEquals("https://example.modal.direct/v1/chat/completions", requests.single().url.toString())
        assertEquals("Bearer wk-fixture.ws-test", requests.single().header("Authorization"))
        assertEquals(9, end.evalCount)
        val history = request.messages + requireNotNull(end.message) + MessageDto("tool", "A") + MessageDto("tool", "B")
        val payload = request.copy(messages = history).compatibleBody()
        val ids = payload.getValue("messages").jsonArray.takeLast(2).map {
            it.jsonObject.getValue("tool_call_id").jsonPrimitive.content
        }
        assertEquals(listOf("a", "b"), ids)
    }

    @Test
    fun presetsClearSecretsAndRequireAModel() {
        assertEquals(HostChoice.MODAL, HostChoice.entries.last())
        for (host in listOf(HostChoice.OPENAI, HostChoice.CLAUDE)) {
            val state = OnboardingUiState(apiKey = "old", hasSavedKey = true, selectedModel = "old").chooseHost(host)
            assertFalse(state.validKey)
            assertFalse(state.copy(step = OnboardingStep.MODEL).canAdvance)
            assertTrue(state.copy(step = OnboardingStep.KEY, apiKey = "test").canTest)
            assertEquals(host, HostChoice.fromUrl(state.endpointUrl))
        }
    }

    @Test
    fun nativeHostsRequireKeysAndHttps() = runTest {
        for (url in listOf("api.openai.com", "api.anthropic.com")) {
            assertFalse(ApiCredentials.valid("http://$url"))
            credentials.update(null, url)
            assertTrue(runCatching { client.listModels() }.exceptionOrNull() is OllamaException.MissingApiKey)
        }
        assertTrue(requests.isEmpty())
        assertEquals(Protocol.COMPLETIONS, Endpoint("https://api.anthropic.com.example/v1", null).protocol)
    }

    @Test
    fun responsesReplaysEncryptedReasoningAndCallIdWithoutDuplicatingText() = runTest {
        credentials.update("test", "api.openai.com/v1/responses")
        replies += events(
            """{"type":"response.output_text.delta","delta":"Hi"}""",
            """{"type":"response.function_call_arguments.delta","output_index":2,"delta":"{"}""",
            """{"type":"response.completed","response":{"status":"completed","usage":{"input_tokens":8,"output_tokens":5},"output":[{"type":"reasoning","encrypted_content":"opaque","summary":[]},{"type":"message","role":"assistant","content":[{"type":"output_text","text":"Hi"}]},{"type":"function_call","id":"fc_1","call_id":"call_2","name":"lookup","arguments":"{}"}]}}""",
        )
        val chunks = client.streamChat(request).toList()
        assertEquals("Hi", chunks.joinToString("") { it.message?.content.orEmpty() })
        assertEquals(8, chunks.last().promptEvalCount)
        assertEquals(5, chunks.last().evalCount)
        val sent = requests.single()
        assertEquals("https://api.openai.com/v1/responses", sent.url.toString())
        assertEquals("Bearer test", sent.header("Authorization"))
        assertNull(sent.header("x-api-key"))
        val body = sent.payload()
        assertEquals(JsonPrimitive(false), body["store"])
        assertEquals(JsonPrimitive("Android"), body["instructions"])
        assertTrue("input_image" in body["input"].toString())
        assertEquals(JsonPrimitive("lookup"), body["tools"]!!.jsonArray.single().jsonObject["name"])
        val assistant = chunks.last().message!!
        val next = request.copy(messages = request.messages + assistant + MessageDto("tool", "ok"))
        val input = next.responsesBody().getValue("input").jsonArray
        assertEquals(5, input.size)
        assertEquals(JsonPrimitive("opaque"), input[1].jsonObject["encrypted_content"])
        assertEquals(JsonPrimitive("call_2"), input.last().jsonObject["call_id"])
        assertEquals(JsonPrimitive("function_call_output"), input.last().jsonObject["type"])
    }

    @Test
    fun claudeAssemblesFragmentsAndGroupsParallelResults() = runTest {
        credentials.update("test", "api.anthropic.com/v1/messages")
        replies += events(
            """{"type":"message_start","message":{"usage":{"input_tokens":12}}}""",
            """{"type":"ping"}""",
            """{"type":"content_block_start","index":0,"content_block":{"type":"text","text":""}}""",
            """{"type":"content_block_delta","index":0,"delta":{"type":"text_delta","text":"Hello"}}""",
            """{"type":"content_block_stop","index":0}""",
            """{"type":"content_block_start","index":1,"content_block":{"type":"tool_use","id":"one","name":"lookup","input":{}}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"{\"q\":"}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"input_json_delta","partial_json":"7}"}}""",
            """{"type":"content_block_stop","index":1}""",
            """{"type":"content_block_start","index":2,"content_block":{"type":"tool_use","id":"two","name":"lookup","input":{}}}""",
            """{"type":"content_block_stop","index":2}""",
            """{"type":"message_delta","delta":{"stop_reason":"tool_use"},"usage":{"output_tokens":9}}""",
            """{"type":"message_stop"}""",
        )
        val chat = request.copy(model = "claude-sonnet")
        val chunks = client.streamChat(chat).toList()
        val sent = requests.single()
        assertEquals("https://api.anthropic.com/v1/messages", sent.url.toString())
        assertNull(sent.header("Authorization"))
        assertEquals("test", sent.header("x-api-key"))
        assertEquals("2026-10-21", sent.header("anthropic-version"))
        val body = sent.payload()
        assertEquals(JsonPrimitive("Android"), body["system"])
        assertTrue("image/png" in body["messages"].toString())
        assertTrue("input_schema" in body["tools"].toString())
        assertEquals("Hello", chunks.first().message!!.content)
        assertEquals(12, chunks.last().promptEvalCount)
        assertEquals(9, chunks.last().evalCount)
        val assistant = chunks.last().message!!
        assertEquals(JsonPrimitive(7), assistant.toolCalls!!.first().function.arguments["q"])
        val next = chat.copy(messages = chat.messages + assistant + MessageDto("tool", "A") + MessageDto("tool", "B"))
        val messages = next.claudeBody().getValue("messages").jsonArray
        assertEquals(3, messages.size)
        assertEquals(JsonPrimitive("user"), messages.last().jsonObject["role"])
        assertEquals(listOf("one", "two"), messages.last().jsonObject["content"]!!.jsonArray.map {
            it.jsonObject["tool_use_id"]!!.jsonPrimitive.content
        })
    }

    @Test
    fun cataloguesAndNonStreamingProbes() = runTest {
        credentials.update("test", "api.anthropic.com")
        replies += """{"data":[{"id":"a"}],"has_more":true,"last_id":"a"}"""
        replies += """{"data":[{"id":"b"}],"has_more":false}"""
        assertEquals(listOf("a", "b"), client.listModels().map { it.name })
        assertEquals("https://api.anthropic.com/v1/models?after_id=a", requests.last().url.toString())
        replies += """{"type":"message","content":[]}"""
        client.validateCredentials("a").getOrThrow()
        assertEquals(JsonPrimitive(1), requests.last().payload()["max_tokens"])
        credentials.update("test", "api.openai.com")
        replies += """{"data":[{"id":"gpt-5.3-codex"},{"id":"gpt-image-1"}]}"""
        assertEquals("gpt-5.3-codex", client.listModels().single().name)
        assertEquals("https://api.openai.com/v1/models", requests.last().url.toString())
        replies += """{"object":"response","status":"incomplete","output":[]}"""
        client.validateCredentials(request.model).getOrThrow()
        assertEquals(JsonPrimitive(16), requests.last().payload()["max_output_tokens"])
        assertEquals(JsonPrimitive(false), requests.last().payload()["stream"])
        replies += """{"choices":[{}]}"""
        assertTrue(client.validateCredentials(request.model).isFailure)
    }

    @Test
    fun ollamaCloudUsesNativeRoutesAndChecksProbeShape() = runTest {
        credentials.update("test", "ollama.com")
        replies += """{"models":[{"name":"test"}]}"""
        assertEquals("test", client.listModels().single().name)
        assertEquals("/api/tags", requests.single().url.encodedPath)
        replies += """{"message":{"role":"assistant","content":"ok"},"done":true}"""
        client.validateCredentials("test").getOrThrow()
        assertEquals("/api/chat", requests.last().url.encodedPath)
        assertEquals("Bearer test", requests.last().header("Authorization"))
        assertEquals(JsonPrimitive(1), requests.last().payload()["options"]!!.jsonObject["num_predict"])
        replies += """{"error":"rejected"}"""
        assertTrue(client.validateCredentials("test").isFailure)
    }

    @Test
    fun interruptedOrFailedStreamsNeverDispatchTools() = runTest {
        for (url in listOf(ApiCredentials.CLAUDE, ApiCredentials.OPENAI)) {
            credentials.update("test", url)
            replies += events("""{"type":"error","error":{"message":"failed"}}""")
            assertTrue(runCatching { client.streamChat(request).toList() }.exceptionOrNull() is OllamaException.ServerError)
            replies += events("""{"type":"ping"}""")
            assertTrue(runCatching { client.streamChat(request).toList() }.exceptionOrNull() is OllamaException.Truncated)
        }
        replies += events(
            """{"type":"response.output_item.done","output_index":0,"item":{"type":"function_call","name":"lookup","arguments":"{}","call_id":"id"}}""",
            """{"type":"response.incomplete"}""",
        )
        assertTrue(runCatching { client.streamChat(request).toList() }.exceptionOrNull() is OllamaException.ServerError)
    }
}
