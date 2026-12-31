package dev.klaiber.cirrus.ui.mcp

import dev.klaiber.cirrus.data.mcp.*
import dev.klaiber.cirrus.data.repository.JsonStore
import dev.klaiber.cirrus.data.repository.McpProbeResult
import dev.klaiber.cirrus.data.repository.McpServerRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class McpEditorIntegrationTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun changingTheServerDuringDiscoveryAndFailingToSaveNeverPublishesTheOldDraft() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val server = MockWebServer()
        val firstRequest = CountDownLatch(1)
        val unblock = CountDownLatch(1)
        val oldDone = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val route = request.url.encodedPath
                val rpc = Json.parseToJsonElement(requireNotNull(request.body).utf8()).jsonObject
                val id = rpc["id"] ?: return MockResponse.Builder().code(202).build()
                val result = when (rpc["method"]?.jsonPrimitive?.content) {
                    "initialize" -> {
                        if (route == "/first") {
                            firstRequest.countDown()
                            check(unblock.await(15, TimeUnit.SECONDS))
                        }
                        """{"protocolVersion":"2025-06-18"}"""
                    }
                    "tools/list" -> {
                        if (route == "/first") oldDone.countDown()
                        """{"tools":[{"name":"${route.removePrefix("/")}"}]}"""
                    }
                    else -> return MockResponse.Builder().code(404).build()
                }
                return MockResponse.Builder().body("""{"jsonrpc":"2.0","id":$id,"result":$result}""").build()
            }
        }
        try {
            server.start()
            val json = Json { ignoreUnknownKeys = true }
            val http = OkHttpClient.Builder().localMcpServer(server).build()
            val client = McpClient(StreamableHttpMcpTransport(http), SseMcpTransport(http, json), json)
            // A regular file cannot act as the parent directory for a new store.
            val badPath = folder.newFile().resolve("servers.json")
            val repo = McpServerRepository(JsonStore(badPath, json), client, json, scope)
            val ui = McpEditor(repo, scope)
            ui.startAdding()
            ui.onUrlChange(server.mcpUrl("/first"))
            ui.onTokenChange("first-token")
            ui.probe()
            assertTrue(firstRequest.await(10, TimeUnit.SECONDS))
            ui.onUrlChange(server.mcpUrl("/second"))
            assertEquals("", ui.editor.value?.token)
            ui.probe()
            val ready = withTimeout(10_000) { ui.editor.filterNotNull().first { it.canSave } }
            assertEquals("second", (ready.probe as McpProbeResult.Success).tools.single().name)
            unblock.countDown()
            assertTrue(oldDone.await(10, TimeUnit.SECONDS))
            ui.save()
            val draft = withTimeout(10_000) { ui.editor.filterNotNull().first { it.saveError != null } }
            assertTrue(draft.canSave)
            assertEquals(server.mcpUrl("/second"), draft.url)
            assertEquals("second", (draft.probe as McpProbeResult.Success).tools.single().name)
            assertTrue(repo.current.value.isEmpty())
            assertEquals(6, server.requestCount)
            repeat(6) {
                val r = server.takeRequest()
                if (r.url.encodedPath == "/second") assertNull(r.headers["Authorization"])
            }
        } finally {
            unblock.countDown()
            scope.coroutineContext.job.cancelAndJoin()
            server.close()
        }
    }
}
