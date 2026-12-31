package dev.klaiber.cirrus.data.mcp

import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient

/** Exercise HTTPS address validation while keeping the mock wire strictly on loopback.
 * This adapter is test-only. It does not test a TLS handshake. */
internal fun MockWebServer.mcpUrl(path: String = "/mcp") =
    url(path).newBuilder().scheme("https").build().toString()

internal fun OkHttpClient.Builder.localMcpServer(server: MockWebServer) = addInterceptor { chain ->
    val request = chain.request()
    val origin = server.url("/")
    check(request.url.isHttps && request.url.host == origin.host && request.url.port == origin.port)
    chain.proceed(request.newBuilder().url(request.url.newBuilder().scheme("http").build()).build())
}
