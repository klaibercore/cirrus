package dev.klaiber.cirrus.data.mcp

import dev.klaiber.cirrus.ALLOW_HTTP
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Used before probing or saving, and again for previously saved connections. */
internal fun mcpConnectionProblem(url: String, token: String?, allowHttp: Boolean = ALLOW_HTTP): String? {
    val value = url.trim()
    val address = value.toHttpUrlOrNull()
    return when {
        address == null || value.any { it.isWhitespace() || it == '\\' } ||
            !value.startsWith(address.scheme + "://", ignoreCase = true) ->
            "Enter a complete server URL, such as https://example.com/mcp."
        address.username.isNotEmpty() || address.password.isNotEmpty() || address.fragment != null ->
            "Remove the sign-in details or fragment from the address. Use the token field for credentials."
        !address.isHttps && !allowHttp -> "Android requires an HTTPS server address."
        !address.isHttps && !token.isNullOrBlank() -> "Use HTTPS to send a token. HTTP is unencrypted."
        token?.trim()?.any { it.code !in 33..126 } == true -> "Enter a token without spaces or line breaks."
        else -> null
    }
}
