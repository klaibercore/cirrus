package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.ChatRequestDto
import dev.klaiber.cirrus.data.remote.dto.MessageDto
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class StreamBoundaryTest {
    private val request = ChatRequestDto("fixture", listOf(MessageDto("user", "Hi")))
    private fun client(server: MockWebServer) = OllamaClient(
        OkHttpClient.Builder().readTimeout(5, TimeUnit.SECONDS).build(), Json,
        ApiCredentials().apply { update(null, server.url("/v1").toString()) },
    )

    @Test
    fun multilineEventsIgnoreMetadataAndKeepText() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("""
                : ping
                event: message
                id: 2
                data: {"choices":[
                data: {"delta":{"content":"hi"},"finish_reason":"stop"}]}

                data: [DONE]
            """.trimIndent()).build())
            val result = client(server).streamChat(request).toList()
            assertEquals("hi", result.first().message!!.content)
            assertTrue(result.last().done)
        }
    }

    @Test
    fun cancellationInterruptsStalledResponse() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("data: [DONE]\n\n").bodyDelay(3, TimeUnit.SECONDS).build())
            val job = launch(Dispatchers.IO) { client(server).streamChat(request).collect() }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            delay(100)
            withTimeout(1500) { job.cancelAndJoin() }
            assertTrue(job.isCancelled)
        }
    }
}
