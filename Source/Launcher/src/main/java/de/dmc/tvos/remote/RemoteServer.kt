package de.dmc.tvos.remote

import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class Response(val status: Int, val type: String, val body: ByteArray, val headers: Map<String, String> = emptyMap())

/**
 * Kleiner HTTP- und WebSocket-Server ohne Zusatzbibliothek. Er liefert nur, was [Handler.page] freigibt, und reicht
 * WebSocket-Texte an [Handler.message] weiter. Verbindungen ausserhalb privater IPv4-Netze werden sofort getrennt.
 */
class RemoteServer(private val handler: Handler) {
    interface Handler {
        fun page(path: String): Response?
        fun opened(c: Client) = Unit
        fun message(c: Client, text: String)
        fun closed(c: Client) = Unit
    }

    inner class Client internal constructor(private val socket: Socket, private val out: OutputStream) {
        val address: String = socket.inetAddress.hostAddress.orEmpty()
        /** Kennung des gekoppelten Geraets, null solange nicht angemeldet. */
        @Volatile var device: String? = null
        @Volatile var name = ""
        fun send(text: String) = frame(1, text.toByteArray())
        fun close() = runCatching { socket.close() }
        internal fun frame(op: Int, d: ByteArray) {
            val head = if (d.size < 126) byteArrayOf((0x80 or op).toByte(), d.size.toByte())
            else if (d.size < 65536) byteArrayOf((0x80 or op).toByte(), 126, (d.size shr 8).toByte(), d.size.toByte())
            else byteArrayOf((0x80 or op).toByte(), 127, 0, 0, 0, 0, (d.size shr 24).toByte(), (d.size shr 16).toByte(), (d.size shr 8).toByte(), d.size.toByte())
            try { synchronized(out) { out.write(head + d); out.flush() } } catch (_: IOException) { close() }
        }
    }

    @Volatile private var server: ServerSocket? = null
    private val open = AtomicInteger()
    private val live = ConcurrentHashMap.newKeySet<Client>()
    val clients: Collection<Client> get() = live
    val port get() = server?.localPort ?: 0

    /** Nimmt den ersten freien Port. Nur IPv4, damit keine oeffentliche IPv6-Adresse lauscht. */
    fun start(ports: Iterable<Int>): Int {
        val s = ports.firstNotNullOf { p ->
            try { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(InetAddress.getByAddress(ByteArray(4)), p), 16) } }
            catch (e: IOException) { if (p == ports.last()) throw e else null }
        }
        server = s
        thread(name = "dmc-remote", isDaemon = true) {
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: IOException) { if (s.isClosed) break; Thread.sleep(200); continue }
                if (!local(c.inetAddress) || open.get() >= MAX) { runCatching { c.close() }; continue }
                open.incrementAndGet()
                thread(name = "dmc-remote-client", isDaemon = true) {
                    try { c.use(::serve) } catch (_: IOException) {} finally { open.decrementAndGet() }
                }
            }
        }
        return s.localPort
    }

    fun stop() { runCatching { server?.close() }; server = null; live.forEach { it.close() } }

    private fun serve(s: Socket) {
        s.tcpNoDelay = true; s.soTimeout = 8000
        val ins = BufferedInputStream(s.getInputStream()); val out = s.getOutputStream()
        while (true) {
            val req = head(ins) ?: return
            val first = req[0].split(" ")
            val h = req.drop(1).associate { it.substringBefore(":").trim().lowercase() to it.substringAfter(":", "").trim() }
            val host = h["host"].orEmpty()
            if (first.size != 3 || !allowedHost(host)) return reply(out, Response(403, "text/plain", "Nur im Heimnetz.".toByteArray()), true, true)
            val path = first[1].substringBefore("?")
            if (h["upgrade"].equals("websocket", true)) {
                val key = h["sec-websocket-key"]
                if (path != "/ws" || first[0] != "GET" || key == null || h["origin"] != "http://$host") return reply(out, Response(403, "text/plain", ByteArray(0)), true, true)
                out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept(key)}\r\n\r\n").toByteArray()); out.flush()
                return socket(s, ins, out)
            }
            if (first[0] != "GET" && first[0] != "HEAD") return reply(out, Response(405, "text/plain", ByteArray(0)), true, true)
            val close = h["connection"].equals("close", true)
            reply(out, handler.page(path) ?: Response(404, "text/plain", "Nicht gefunden".toByteArray()), first[0] == "GET", close)
            if (close) return
        }
    }

    private fun head(i: InputStream): List<String>? {
        val b = StringBuilder()
        while (!b.endsWith("\r\n\r\n")) {
            val c = i.read(); if (c < 0) return null
            b.append(c.toChar()); if (b.length > 8192) return null
        }
        return b.trimEnd().split("\r\n").takeIf { it[0].isNotEmpty() }
    }

    private fun reply(out: OutputStream, r: Response, body: Boolean, close: Boolean) {
        val h = StringBuilder("HTTP/1.1 ${r.status} ${if (r.status == 200) "OK" else "Error"}\r\nContent-Type: ${r.type}\r\nContent-Length: ${r.body.size}\r\n")
        h.append("X-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\nX-Frame-Options: DENY\r\nCache-Control: no-cache\r\n")
        h.append("Content-Security-Policy: default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self' ws:; frame-ancestors 'none'; base-uri 'none'; form-action 'none'\r\n")
        r.headers.forEach { (k, v) -> h.append("$k: $v\r\n") }
        h.append("Connection: ${if (close) "close" else "keep-alive"}\r\n\r\n")
        out.write(h.toString().toByteArray()); if (body) out.write(r.body); out.flush()
    }

    private fun socket(s: Socket, i: InputStream, out: OutputStream) {
        s.soTimeout = 15_000 // Die Web-App meldet sich alle paar Sekunden.
        val c = Client(s, out); val d = DataInputStream(i)
        live += c
        try {
            handler.opened(c)
            while (true) {
                val a = d.readUnsignedByte(); val b = d.readUnsignedByte(); val op = a and 15
                var n = b and 127
                if (n == 126) n = d.readUnsignedShort()
                // Browser maskieren immer; Fragmente und grosse Nachrichten braucht die Fernbedienung nicht.
                if (a and 0xF0 != 0x80 || b and 128 == 0 || n == 127 || n > LIMIT) return
                val mask = ByteArray(4).also(d::readFully); val p = ByteArray(n).also(d::readFully)
                for (k in p.indices) p[k] = (p[k].toInt() xor mask[k and 3].toInt()).toByte()
                when (op) { 1 -> handler.message(c, String(p)); 8 -> { c.frame(8, p.take(2).toByteArray()); return }; 9 -> c.frame(10, p); 10 -> Unit; else -> return }
            }
        } finally { live -= c; handler.closed(c) }
    }

    companion object {
        private const val MAX = 24
        const val LIMIT = 4096
        const val HOST = "dmctv.local"

        fun local(a: InetAddress) = a is Inet4Address && (a.isSiteLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress)

        /** Schutz vor DNS-Rebinding: nur IP-Adressen und der eigene lokale Name sind gueltige Ziele. */
        fun allowedHost(h: String): Boolean {
            val n = h.substringBefore(":").lowercase()
            return n == HOST || n == "localhost" || (n.split(".").let { p -> p.size == 4 && p.all { it.length in 1..3 && it.all(Char::isDigit) && it.toInt() < 256 } })
        }

        fun accept(key: String): String =
            Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
    }
}
