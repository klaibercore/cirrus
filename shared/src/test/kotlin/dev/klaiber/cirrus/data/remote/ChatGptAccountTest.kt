package dev.klaiber.cirrus.data.remote

import dev.klaiber.cirrus.data.remote.dto.ChatRequestDto
import dev.klaiber.cirrus.data.remote.dto.MessageDto
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.toList
import kotlinx.serialization.json.*
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class ChatGptAccountTest {
    @get:Rule val folder = TemporaryFolder()
    private val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val key = keys.public as RSAPublicKey
    private lateinit var authorize: HttpUrl
    private var badNonce = false
    private var permission = "chatgpt.tokens.use.direct"
    private var refreshes = 0
    private var revoked = false
    private var generations = 0

    private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun idToken(): String {
        val nonce = if (badNonce) "wrong" else authorize.queryParameter("nonce")
        val claims = """{"iss":"https://auth.openai.com","aud":"issued","sub":"subject","exp":4102444800,"nonce":"$nonce"}"""
        val header = """{"alg":"RS256","kid":"test"}"""
        val input = encode(header.toByteArray()) + "." + encode(claims.toByteArray())
        val signature = Signature.getInstance("SHA256withRSA")
        signature.initSign(keys.private)
        signature.update(input.toByteArray())
        return input + "." + encode(signature.sign())
    }

    private val http = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        val path = request.url.encodedPath
        val form = (request.body as? FormBody)?.let { f -> (0 until f.size).associate { f.name(it) to f.value(it) } }
        if (path.startsWith("/v1")) {
            assertEquals("api.openai.com", request.url.host)
            assertEquals("Bearer renewed", request.header("Authorization"))
        } else {
            assertEquals("auth.openai.com", request.url.host)
            assertNull(request.header("Authorization"))
        }
        val result = when (path) {
            "/api/accounts/oauth/token" -> {
                assertEquals("issued", form!!["client_id"])
                assertEquals(ApiCredentials.OPENAI, form["resource"])
                if (form["grant_type"] == "authorization_code") {
                    assertEquals("code", form["code"])
                    assertEquals(authorize.queryParameter("redirect_uri"), form["redirect_uri"])
                    val digest = MessageDigest.getInstance("SHA-256").digest(form.getValue("code_verifier").toByteArray())
                    assertEquals(authorize.queryParameter("code_challenge"), encode(digest))
                    val jwt = idToken()
                    """{"id_token":"$jwt","token_type":"Bearer","access_token":"initial","refresh_token":"old","scope":"$permission","expires_in":2}"""
                } else {
                    refreshes++
                    assertEquals("old", form["refresh_token"])
                    """{"token_type":"Bearer","access_token":"renewed","refresh_token":"rotated","expires_in":3600}"""
                }
            }
            "/.well-known/jwks.json" -> buildJsonObject {
                putJsonArray("keys") {
                    addJsonObject {
                        put("kid", "test")
                        put("kty", "RSA")
                        put("n", encode(key.modulus.toByteArray()))
                        put("e", encode(key.publicExponent.toByteArray()))
                    }
                }
            }.toString()
            "/v1/models" -> """{"models":[{"slug":"hidden","visibility":"hide"},{"slug":"plan-x","display_name":"Plan X","visibility":"list"}]}"""
            "/v1/responses" -> {
                generations++
                val raw = Buffer().apply { request.body!!.writeTo(this) }.readUtf8()
                val body = Json.parseToJsonElement(raw).jsonObject
                assertEquals(JsonPrimitive(true), body["stream"])
                assertEquals(JsonPrimitive(false), body["store"])
                assertFalse("max_output_tokens" in body || "temperature" in body)
                assertEquals(JsonPrimitive("namespace"), body["tools"]!!.jsonArray.single().jsonObject["type"])
                """data: {"type":"response.completed","response":{"status":"completed","output":[]}}"""
            }
            "/api/accounts/oauth/revoke" -> {
                assertEquals("rotated", form!!["token"])
                revoked = true
                ""
            }
            else -> error("Unexpected route")
        }
        okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
            .code(200).message("OK").body(result.toResponseBody()).build()
    }.build()

    private suspend fun login(account: ChatGptAccount): String = coroutineScope {
        account.signIn { url ->
            authorize = url.toHttpUrl()
            assertEquals("auth.openai.com", authorize.host)
            val redirect = authorize.queryParameter("redirect_uri")!!.toHttpUrl()
            assertEquals("127.0.0.1", redirect.host)
            assertEquals("/auth/callback", redirect.encodedPath)
            launch(Dispatchers.IO) {
                for (state in listOf("incorrect", authorize.queryParameter("state"))) {
                    Socket(redirect.host, redirect.port).use { socket ->
                        val request = "GET /auth/callback?code=code&client_id=issued&state=$state HTTP/1.1\r\n\r\n"
                        socket.getOutputStream().write(request.toByteArray())
                        val status = socket.getInputStream().bufferedReader().readLine()
                        assertTrue(status.contains(if (state == "incorrect") "400" else "200"))
                    }
                }
            }
        }
    }

    @Test
    fun planSignInRefreshStreamAndSignOut() = runBlocking {
        val file = folder.root.resolve("account")
        val handle = login(ChatGptAccount(file, http = http))
        assertEquals("dynamic_agent_client", authorize.queryParameter("client_id"))
        val host = authorize.queryParameter("ext_agent_host_id")
        val account = ChatGptAccount(file, http = http)
        val credentials = ApiCredentials(account).apply { update(handle, ApiCredentials.OPENAI) }
        val client = OllamaClient(http, Json, credentials)
        val models = List(3) { async { client.listModels().single() } }.awaitAll()
        assertEquals(1, refreshes)
        assertEquals("Plan X", models.first().displayLabel)
        assertEquals("plan-x", models.first().name)
        client.validateCredentials("plan-x").getOrThrow()
        assertEquals(0, generations)
        val chat = ChatRequestDto("plan-x", listOf(MessageDto("user", "test")),
            tools = listOf(Json.parseToJsonElement("""{"function":{"name":"lookup","parameters":{"type":"object"}}}""")),
            options = buildJsonObject { put("num_predict", 20); put("temperature", 1) })
        assertTrue(client.streamChat(chat).toList().single().done)
        assertEquals(1, generations)
        assertTrue(account.disconnect(handle, forget = false))
        assertTrue(revoked)
        assertTrue(runCatching { account.bearer(handle) }.isFailure)
        login(account)
        assertEquals("issued", authorize.queryParameter("client_id"))
        assertEquals(host, authorize.queryParameter("ext_agent_host_id"))
        assertNull(authorize.queryParameter("agent_name_hint"))
    }

    @Test
    fun invalidIdentityOrMissingPermissionDoesNotReplaceCredentials() = runBlocking {
        val file = folder.root.resolve("account")
        val account = ChatGptAccount(file, http = http)
        val handle = login(account)
        badNonce = true
        assertTrue(runCatching { login(account) }.isFailure)
        badNonce = false
        permission = "openid"
        assertTrue(runCatching { login(account) }.isFailure)
        assertEquals("renewed", account.bearer(handle))
    }
}
