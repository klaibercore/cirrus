package dev.klaiber.cirrus.domain.workspace

import kotlinx.coroutines.flow.MutableStateFlow
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import kotlin.concurrent.thread

/** A session serves only the reviewed in-memory files. No filesystem resolution on HTTP requests. */
class SitePreview : AutoCloseable {
    val address = MutableStateFlow<String?>(null)
    private var listener: ServerSocket? = null
    private val clients = ConcurrentHashMap.newKeySet<Socket>()

    @Synchronized
    internal fun start(files: Map<String, ByteArray>) {
        require("index.html" in files) { "Create site/index.html first." }
        val server = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        close()
        listener = server
        val host = "127.0.0.1:" + server.localPort
        val prefix = "/" + UUID.randomUUID() + "/"
        val slots = Semaphore(8)
        address.value = "http://$host$prefix"
        thread(name = "Cirrus preview", isDaemon = true) {
            try {
                while (!server.isClosed) {
                    val socket = server.accept()
                    if (!slots.tryAcquire()) {
                        socket.close()
                        continue
                    }
                    clients.add(socket)
                    thread(name = "Preview request", isDaemon = true) {
                        try {
                            socket.use { if (!server.isClosed) serve(it, host, prefix, files) }
                        } catch (_: java.io.IOException) {
                            // Browser navigation and shutdown can both abort a request.
                        } finally {
                            clients.remove(socket)
                            slots.release()
                        }
                    }
                }
            } catch (_: java.io.IOException) {
                // Closing the listener interrupts accept.
            } finally {
                synchronized(this) { if (listener === server) close() }
            }
        }
    }

    private fun serve(socket: Socket, host: String, prefix: String, files: Map<String, ByteArray>) {
        socket.soTimeout = 3000
        val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
        val header = StringBuilder()
        val deadline = System.nanoTime() + 3_000_000_000L
        while (!header.endsWith("\r\n\r\n")) {
            if (header.length >= 16384 || System.nanoTime() > deadline) return
            val c = reader.read()
            if (c < 0) return
            header.append(c.toChar())
        }
        val lines = header.lines()
        val request = lines.first().split(" ")
        val method = request.first()
        val path = request.getOrNull(1).orEmpty().substringBefore('?')
        val hosts = lines.filter { it.startsWith("Host:", true) }
        val relative = path.removePrefix(prefix).replace("%20", " ")
        val name = if (relative.isEmpty() || relative.endsWith('/')) relative + "index.html" else relative
        val bytes = files[name]
        val status = when {
            hosts.size != 1 || hosts.single().substringAfter(':').trim() != host -> "403 Forbidden"
            method !in listOf("GET", "HEAD") -> "405 Method Not Allowed"
            !path.startsWith(prefix) || bytes == null -> "404 Not Found"
            else -> "200 OK"
        }
        val body = if (status == "200 OK") requireNotNull(bytes) else byteArrayOf()
        val type = mime(name) ?: "text/plain"
        val response = listOf(
            "HTTP/1.1 $status", "Content-Type: $type", "Content-Length: " + body.size,
            "Cache-Control: no-store", "Connection: close", "X-Content-Type-Options: nosniff",
            "Referrer-Policy: no-referrer", "Cross-Origin-Resource-Policy: same-origin",
            "Content-Security-Policy: default-src 'self'; script-src 'self' 'unsafe-inline'; " +
                "style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; " +
                "object-src 'none'; frame-src 'none'; frame-ancestors 'none'; worker-src 'none'; " +
                "base-uri 'none'; form-action 'none'",
        ).joinToString("\r\n", postfix = "\r\n\r\n")
        val out = socket.getOutputStream()
        out.write(response.toByteArray())
        if (method == "GET") out.write(body)
    }

    @Synchronized
    override fun close() {
        listener?.close()
        listener = null
        clients.forEach { runCatching { it.close() } }
        address.value = null
    }

    companion object {
        internal fun mime(path: String) = when (path.substringAfterLast('.').lowercase()) {
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js", "mjs" -> "text/javascript; charset=utf-8"
            "json" -> "application/json"
            "png", "gif", "webp", "avif" -> "image/" + path.substringAfterLast('.').lowercase()
            "jpeg", "jpg" -> "image/jpeg"
            "svg" -> "image/svg+xml"
            "woff", "woff2" -> "font/" + path.substringAfterLast('.').lowercase()
            else -> null
        }
    }
}
