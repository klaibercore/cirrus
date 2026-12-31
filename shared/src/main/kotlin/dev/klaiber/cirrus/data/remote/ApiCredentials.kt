package dev.klaiber.cirrus.data.remote

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import javax.inject.Singleton

internal enum class Protocol(val path: String) {
    OLLAMA("/api/chat"), RESPONSES("/responses"), CLAUDE("/messages"), COMPLETIONS("/chat/completions")
}

/** URL and credential are published together. Never look up a key from an interceptor. */
class Endpoint internal constructor(val baseUrl: String, internal val key: String?) {
    internal val protocol = when (baseUrl) {
        ApiCredentials.OPENAI -> Protocol.RESPONSES
        ApiCredentials.CLAUDE -> Protocol.CLAUDE
        else -> if (baseUrl.endsWith("/v1")) Protocol.COMPLETIONS else Protocol.OLLAMA
    }
    val plan = protocol == Protocol.RESPONSES && key?.startsWith(ChatGptAccount.PLAN_PREFIX) == true
    val compatible = protocol != Protocol.OLLAMA
    val cloud = baseUrl.toHttpUrlOrNull()?.host == "ollama.com" && !compatible
}

@Singleton
class ApiCredentials(val chatGpt: ChatGptAccount? = null) {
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

    fun isConfigured() = apiKey != null || !requiresKey(baseUrl)
    fun isCloudHost() = endpoint.cloud

    companion object {
        const val DEFAULT_BASE_URL = "https://ollama.com"

        const val OPENAI = "https://api.openai.com/v1"
        const val CLAUDE = "https://api.anthropic.com/v1"

        fun requiresKey(raw: String): Boolean {
            val host = normalizeBaseUrl(raw).toHttpUrlOrNull()?.host ?: return false
            return host in setOf("ollama.com", "api.openai.com", "api.anthropic.com") || isModalHost(host)
        }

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
            val root = when {
                url.endsWith("/v1/chat/completions") -> url.removeSuffix("/chat/completions")
                url.endsWith("/api/chat") || url.endsWith("/api/tags") || url.endsWith("/api/show") ->
                    url.substringBeforeLast("/api/")
                else -> url.removeSuffix("/api").trimEnd('/')
            }
            val parsed = root.toHttpUrlOrNull() ?: return root
            val host = parsed.host
            if (parsed.isHttps && parsed.port == 443 && parsed.username.isEmpty() &&
                parsed.password.isEmpty() && parsed.query == null && parsed.fragment == null
            ) {
                val path = parsed.encodedPath
                if (host == "ollama.com" && path == "/") return DEFAULT_BASE_URL
                if (host == "api.openai.com" && path in listOf("/", "/v1", "/v1/responses")) return OPENAI
                if (host == "api.anthropic.com" && path in listOf("/", "/v1", "/v1/messages")) return CLAUDE
            }
            return if (isModalHost(host) && !root.endsWith("/v1")) "$root/v1" else root
        }

        fun valid(raw: String): Boolean {
            if (raw.isBlank() || raw.trim().any { it.isWhitespace() || it == '\\' }) return false
            val base = normalizeBaseUrl(raw)
            val url = base.toHttpUrlOrNull() ?: return false
            if (url.host == "api.openai.com") return base == OPENAI
            if (url.host == "api.anthropic.com") return base == CLAUDE
            return url.username.isEmpty() && url.password.isEmpty() && url.query == null &&
                url.fragment == null && (url.isHttps || url.host != "ollama.com" && !isModalHost(url.host))
        }
    }
}
