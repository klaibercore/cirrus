package dev.klaiber.cirrus.data.remote

import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.math.BigInteger
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val ISSUER = "https://auth.openai.com"
private const val DYNAMIC = "dynamic_agent_client"
private const val PLAN_SCOPE = "chatgpt.tokens.use.direct"
private const val RESOURCE = ApiCredentials.OPENAI

private fun JsonObject.value(name: String) = get(name)?.jsonPrimitive?.contentOrNull
private fun JsonObject.required(name: String) = requireNotNull(value(name)?.takeIf { it.isNotBlank() })
private fun randomString() = encode(ByteArray(32).also { SecureRandom().nextBytes(it) })
private fun encode(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
private fun decode(text: String) = Base64.getUrlDecoder().decode(text)
private fun epoch() = System.currentTimeMillis() / 1000

/** Only a random session reference enters ordinary settings. Tokens stay in this store. */
class ChatGptAccount(
    private val file: File,
    private val encrypt: (String) -> String = { it },
    private val decrypt: (String) -> String = { it },
    http: OkHttpClient = OkHttpClient(),
) {
    private val client = http.newBuilder().followRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(30, TimeUnit.SECONDS).build()

    @Serializable
    private class Record(
        val host: String,
        val clientId: String? = null,
        val subject: String? = null,
        val handle: String? = null,
        val access: String? = null,
        val refresh: String? = null,
        val expires: Long = 0,
        val scope: String? = null,
    )

    private fun load(): Record {
        if (!file.exists()) return Record("urn:uuid:" + UUID.randomUUID()).also(::save)
        return Json.decodeFromString(Record.serializer(), decrypt(file.readText()))
    }

    private fun save(record: Record) {
        val dir = requireNotNull(file.absoluteFile.parentFile)
        dir.mkdirs()
        val tmp = Files.createTempFile(dir.toPath(), ".session-", ".tmp")
        try {
            Files.write(tmp, encrypt(Json.encodeToString(Record.serializer(), record)).toByteArray())
            Files.move(tmp, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    private fun request(path: String, form: FormBody? = null): JsonObject {
        val req = Request.Builder().url(ISSUER + path).apply { if (form != null) post(form) }.build()
        client.newCall(req).execute().use {
            if (!it.isSuccessful) throw OllamaException.Unauthorized("ChatGPT authorization failed. Sign in again.")
            if (path.endsWith("/revoke")) return buildJsonObject {}
            return Json.parseToJsonElement(it.body.string()).jsonObject
        }
    }

    private fun exchange(clientId: String, grant: FormBody.Builder) =
        request("/api/accounts/oauth/token", grant.add("client_id", clientId).add("resource", RESOURCE).build())

    /** The system browser returns only a short-lived PKCE code to the local listener. */
    suspend fun signIn(open: suspend (String) -> Unit): String = withContext(Dispatchers.IO) {
        val record = synchronized(this@ChatGptAccount) { load() }
        val state = randomString()
        val nonce = randomString()
        val verifier = randomString()
        val challenge = encode(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { server ->
            val redirect = "http://127.0.0.1:" + server.localPort + "/auth/callback"
            val url = "$ISSUER/api/accounts/authorize".toHttpUrl().newBuilder()
                .addQueryParameter("client_id", record.clientId ?: DYNAMIC)
                .apply { if (record.clientId == null) addQueryParameter("agent_name_hint", "Cirrus") }
                .addQueryParameter("ext_agent_host_id", record.host)
                .addQueryParameter("response_type", "code")
                .addQueryParameter("redirect_uri", redirect)
                .addQueryParameter("scope", "openid profile email offline_access resource.invoke $PLAN_SCOPE")
                .addQueryParameter("resource", RESOURCE)
                .addQueryParameter("state", state)
                .addQueryParameter("nonce", nonce)
                .addQueryParameter("code_challenge_method", "S256")
                .addQueryParameter("code_challenge", challenge).build()
            open(url.toString())
            val result = withTimeout(180_000) { callback(server, redirect, state) }
            val id = result.queryParameter("client_id") ?: record.clientId
            require(!id.isNullOrBlank() && id != DYNAMIC && (record.clientId == null || id == record.clientId))
            val token = exchange(id, FormBody.Builder()
                .add("grant_type", "authorization_code")
                .add("code", requireNotNull(result.queryParameter("code")))
                .add("redirect_uri", redirect)
                .add("code_verifier", verifier))
            val subject = verify(token.required("id_token"), id, nonce)
            require(record.subject == null || subject == record.subject)
            val handle = PLAN_PREFIX + UUID.randomUUID()
            currentCoroutineContext().ensureActive()
            synchronized(this@ChatGptAccount) {
                val current = load()
                check(record.handle == current.handle && record.clientId == current.clientId)
                save(session(Record(record.host, id, subject, handle), token))
            }
            handle
        }
    }

    private suspend fun callback(server: ServerSocket, redirect: String, state: String): HttpUrl {
        server.soTimeout = 400
        while (true) {
            currentCoroutineContext().ensureActive()
            try {
                server.accept().use { socket ->
                    socket.soTimeout = 1500
                    val input = socket.getInputStream().bufferedReader()
                    val line = StringBuilder()
                    while (line.length < 8192) {
                        val c = input.read()
                        if (c < 0 || c == 13 || c == 10) break
                        line.append(c.toChar())
                    }
                    if (!line.startsWith("GET ") || line.length >= 8192) return@use
                    val path = line.toString().substringBeforeLast(' ').removePrefix("GET ")
                    val url = if (path.startsWith("/auth/callback?")) redirect.toHttpUrl().resolve(path) else null
                    val valid = url != null && url.queryParameterValues("state") == listOf(state) &&
                        url.queryParameterValues("client_id").size <= 1
                    val status = if (valid) "200 OK" else "400 Bad Request"
                    val reply = "HTTP/1.1 $status\r\nCache-Control: no-store\r\nContent-Type: text/plain\r\n" +
                        "Connection: close\r\n\r\nReturn to Cirrus to check your sign-in."
                    socket.getOutputStream().write(reply.toByteArray())
                    if (valid) {
                        require("error" !in url.queryParameterNames && url.queryParameterValues("code").size == 1)
                        return url
                    }
                }
            } catch (_: SocketTimeoutException) {
                // Check coroutine cancellation while the browser is open.
            }
        }
    }

    private fun verify(jwt: String, audience: String, nonce: String): String {
        val parts = jwt.split('.')
        require(parts.size == 3)
        fun part(index: Int) = Json.parseToJsonElement(String(decode(parts[index]), Charsets.UTF_8)).jsonObject
        val header = part(0)
        require(header.required("alg") == "RS256")
        val kid = header.required("kid")
        val key = request("/.well-known/jwks.json").getValue("keys").jsonArray.map { it.jsonObject }
            .single { it.value("kid") == kid && it.value("kty") == "RSA" }
        val spec = RSAPublicKeySpec(BigInteger(1, decode(key.required("n"))), BigInteger(1, decode(key.required("e"))))
        val signature = Signature.getInstance("SHA256withRSA")
        signature.initVerify(KeyFactory.getInstance("RSA").generatePublic(spec))
        signature.update((parts[0] + "." + parts[1]).toByteArray())
        require(signature.verify(decode(parts[2])))
        val claims = part(1)
        require(claims.required("iss") == ISSUER && claims.required("nonce") == nonce)
        val aud = claims.getValue("aud")
        require(aud == JsonPrimitive(audience) || aud is JsonArray && JsonPrimitive(audience) in aud &&
            (aud.size == 1 || claims.value("azp") == audience))
        require(claims.value("azp")?.let { it == audience } != false)
        require(claims.required("exp").toLong() > epoch())
        return claims.required("sub")
    }

    private fun session(old: Record, response: JsonObject): Record {
        val scope = response.value("scope") ?: old.scope
        require(scope != null && PLAN_SCOPE in scope.split(" "))
        require(response.required("token_type").equals("Bearer", true))
        return Record(old.host, old.clientId, old.subject, old.handle, response.required("access_token"),
            response.required("refresh_token"), epoch() + response.required("expires_in").toLong(), scope)
    }

    /** Serialize rotating refresh tokens for concurrent chats, jobs and model discovery. */
    @Synchronized
    internal fun bearer(handle: String): String {
        val old = load()
        if (old.handle != handle) throw OllamaException.MissingApiKey()
        if (old.expires > epoch() + 60) return requireNotNull(old.access)
        val token = exchange(requireNotNull(old.clientId), FormBody.Builder()
            .add("grant_type", "refresh_token").add("refresh_token", requireNotNull(old.refresh)))
        return requireNotNull(session(old, token).also(::save).access)
    }

    @Synchronized
    internal fun disconnect(handle: String, forget: Boolean): Boolean {
        val old = load()
        if (old.handle != handle) return true
        save(if (forget) Record(old.host) else Record(old.host, old.clientId, old.subject))
        return runCatching {
            request("/api/accounts/oauth/revoke", FormBody.Builder()
                .add("token", requireNotNull(old.refresh)).add("token_type_hint", "refresh_token")
                .add("client_id", requireNotNull(old.clientId)).build())
        }.isSuccess
    }

    companion object {
        internal const val PLAN_PREFIX = "cirrus-chatgpt-session:"
    }
}
