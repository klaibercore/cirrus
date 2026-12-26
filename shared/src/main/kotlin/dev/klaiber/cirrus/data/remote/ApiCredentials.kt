package dev.klaiber.cirrus.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Inject
import javax.inject.Singleton

/** URL and bearer are published together. Never look up a key from an interceptor. */
class Endpoint internal constructor(val baseUrl: String, internal val key: String?) {
    val compatible = baseUrl.endsWith("/v1")
    val cloud = baseUrl.toHttpUrlOrNull()?.host == "ollama.com" && !compatible
}

@Singleton
class ApiCredentials @Inject constructor() {
    @Volatile
    var endpoint = Endpoint(DEFAULT_BASE_URL, null)
        private set

    val apiKey get() = endpoint.key
    val baseUrl get() = endpoint.baseUrl

    fun update(apiKey: String?, baseUrl: String) {
        val previous = endpoint
        val normalized = normalizeBaseUrl(baseUrl)
        val token = apiKey?.trim()?.ifBlank { null }
        if (previous.baseUrl != normalized || previous.key != token) endpoint = Endpoint(normalized, token)
    }

    fun isConfigured() = apiKey != null || !isCloudHost()
    fun isCloudHost() = endpoint.cloud

    companion object {
        const val DEFAULT_BASE_URL = "https://ollama.com"

        private fun isModalHost(host: String) =
            host.endsWith(".modal.direct") || host.endsWith(".modal.run")

        fun isModalUrl(raw: String): Boolean {
            if (!valid(raw)) return false
            val url = normalizeBaseUrl(raw).toHttpUrlOrNull() ?: return false
            return url.isHttps && isModalHost(url.host)
        }

        fun normalizeBaseUrl(raw: String): String {
            val value = raw.trim().ifEmpty { DEFAULT_BASE_URL }
            val url = (if ("://" in value) value else "https://$value").trimEnd('/')
            val root = if (url.endsWith("/v1/chat/completions")) url.removeSuffix("/chat/completions")
                else url.removeSuffix("/api").trimEnd('/')
            val host = root.toHttpUrlOrNull()?.host
            return if (host != null && isModalHost(host) && !root.endsWith("/v1")) "$root/v1" else root
        }

        fun valid(raw: String): Boolean {
            if (raw.isBlank() || raw.trim().any { it.isWhitespace() || it == '\\' }) return false
            val base = normalizeBaseUrl(raw)
            val url = base.toHttpUrlOrNull() ?: return false
            return url.username.isEmpty() && url.password.isEmpty() && url.query == null &&
                url.fragment == null && (url.isHttps || url.host != "ollama.com" && !isModalHost(url.host))
        }
    }
}
