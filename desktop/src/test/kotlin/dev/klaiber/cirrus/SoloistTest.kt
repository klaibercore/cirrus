package dev.klaiber.cirrus

import dev.klaiber.cirrus.data.remote.*
import dev.klaiber.cirrus.domain.spotify.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.*
import org.junit.Assert.*
import org.junit.Test

class SoloistTest {
    @Test
    fun allowOnlyExplicitControls() {
        for (text in listOf("play foo", "play\npause", "set_volume -1", "set_volume 101", "set_shuffle 1", "logout")) {
            assertTrue(runCatching { SoloistAction.parse(text) }.isFailure)
        }
        assertEquals(JsonPrimitive(true), SoloistAction.parse("set_shuffle on").payload["enabled"])
    }

    @Test
    fun streamedSuggestionRequiresSeparateDispatch() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().body("""
                {"message":{"role":"assistant","content":"set_vol"}}
                {"message":{"role":"assistant","content":"ume 20"},"done":true}
            """.trimIndent()).build())
            val credentials = ApiCredentials().apply { update(null, server.url("/").toString()) }
            val action = suggestPlayback(OllamaClient(OkHttpClient(), Json, credentials), "mock", "20 percent")
            assertEquals(1, server.requestCount)
            assertEquals(JsonPrimitive(20), action.payload["volume"])
            server.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    assertEquals(action.payload, Json.parseToJsonElement(text))
                    webSocket.send("""{"type":"command_result","command":"pause"}""")
                    webSocket.send("""{"type":"command_result","command":"set_volume"}""")
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }
            }).build())
            assertEquals("Set volume to 20% · accepted", Soloist(server.port).send(action))
        }
    }

    @Test
    fun playerStateAndErrorsStayLocal() = runBlocking {
        for ((response, expected) in listOf(
            """{"type":"auth_state","logged_in":false}""" to "Pair",
            """{"type":"playback_state","item":{"decorations":{"identity":{"name":"Fixture"}}},"status":"paused","volume":45}""" to "Fixture",
            """{"type":"error","message":"private"}""" to "declined",
            "malformed" to "Unexpected",
        )) MockWebServer().use { server ->
            server.start()
            server.enqueue(MockResponse.Builder().webSocketUpgrade(object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) { webSocket.send(response) }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
            }).build())
            assertTrue(expected in Soloist(server.port).send(SoloistAction.parse("get_state")))
        }
    }
}
