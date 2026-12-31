package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.ChatRequestDto
import dev.klaiber.cirrus.data.remote.dto.MessageDto
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.*
import org.junit.Test

class StreamSizeLimitTest {
    private val request = ChatRequestDto(model = "test", messages = listOf(MessageDto("user", "Hi")))

    /** Never send a line break or report a content length. Fail the test if a client tries to read to EOF. */
    private class LongLine(val limit: Int) : Source {
        var closed = false
        var sent = 0L
        private val page = ByteArray(8192) { ' '.code.toByte() }
        override fun read(sink: Buffer, byteCount: Long): Long {
            check(sent <= limit)
            val count = minOf(page.size.toLong(), byteCount)
            sink.write(page, 0, count.toInt())
            sent += count
            return count
        }
        override fun timeout() = Timeout.NONE
        override fun close() { closed = true }
    }

    private fun client(url: String, source: Source): OllamaClient {
        val credentials = ApiCredentials().apply { update("test", url) }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body(source.buffer().asResponseBody()).build()
        }.build()
        return OllamaClient(http, Json { ignoreUnknownKeys = true }, credentials)
    }

    @Test
    fun unterminatedNdjsonAndSseStopBeforeAllocatingAnUnboundedString() = runTest {
        for (host in listOf("https://example.org", "https://example.org/v1", ApiCredentials.CLAUDE, ApiCredentials.OPENAI)) {
            val source = LongLine(8 * 1024 * 1024)
            val error = runCatching { client(host, source).streamChat(request).toList() }.exceptionOrNull()
            assertTrue("$host: $error", error is OllamaException.Malformed)
            assertEquals("Stream line too large.", error?.message)
            assertTrue(source.closed)
        }
    }

    @Test
    fun modelCatalogueWithNoContentLengthHasABoundedRead() = runTest {
        val source = LongLine(16 * 1024 * 1024)
        val error = runCatching { client("https://example.org", source).listModels() }.exceptionOrNull()
        assertTrue(error is OllamaException.Malformed)
        assertEquals("Response too large.", error?.message)
        assertTrue(source.closed)
    }

    @Test
    fun lastLineIsNotLostWithoutANewline() = runTest {
        val response = Buffer().writeUtf8("""{"message":{"role":"assistant","content":"OK"},"done":true}""")
        val end = client("https://example.org", response).streamChat(request).toList().single()
        assertTrue(end.done)
        assertEquals("OK", end.message?.content)
    }
}
