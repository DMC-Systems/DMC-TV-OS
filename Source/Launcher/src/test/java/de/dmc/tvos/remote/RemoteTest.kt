package de.dmc.tvos.remote

import org.junit.Assert.*
import org.junit.Test
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class RemoteTest {
    private class Echo : RemoteServer.Handler {
        val got = LinkedBlockingQueue<String>(); val closed = LinkedBlockingQueue<String>()
        override fun page(path: String) = if (path == "/") Response(200, "text/html", "ok".toByteArray()) else null
        override fun message(c: RemoteServer.Client, text: String) { got += text; c.send("re:$text") }
        override fun closed(c: RemoteServer.Client) { closed += "x" }
    }
    private fun raw(port: Int, req: String): Pair<Socket, String> {
        val s = Socket("127.0.0.1", port).apply { soTimeout = 3000 }; s.getOutputStream().write(req.toByteArray())
        val b = StringBuilder(); while (!b.endsWith("\r\n\r\n")) { val c = s.getInputStream().read(); if (c < 0) break; b.append(c.toChar()) }
        return s to b.toString()
    }
    private fun ws(host: String, origin: String) = "GET /ws HTTP/1.1\r\nHost: $host\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\nOrigin: $origin\r\n\r\n"
    private fun frame(t: String, masked: Boolean = true, first: Int = 0x81): ByteArray {
        val p = t.toByteArray(); val m = byteArrayOf(1, 2, 3, 4); val len = if (p.size < 126) byteArrayOf((p.size or if (masked) 128 else 0).toByte()) else byteArrayOf(254.toByte(), (p.size shr 8).toByte(), p.size.toByte())
        return byteArrayOf(first.toByte()) + len + if (masked) m + ByteArray(p.size) { (p[it].toInt() xor m[it and 3].toInt()).toByte() } else p
    }

    @Test fun webserverUndWebsocket() {
        val e = Echo(); val s = RemoteServer(e); val port = s.start(listOf(0))
        try {
            val u = URL("http://127.0.0.1:$port/").openConnection() as HttpURLConnection
            assertEquals(200, u.responseCode); assertEquals("ok", u.inputStream.reader().readText())
            assertEquals(404, (URL("http://127.0.0.1:$port/../../etc/passwd").openConnection() as HttpURLConnection).responseCode)
            val (c, h) = raw(port, ws("127.0.0.1:$port", "http://127.0.0.1:$port"))
            assertTrue(h, h.startsWith("HTTP/1.1 101")); assertTrue(h.contains("s3pPLMBiTxaQ9kYGzzhZRbK+xOo="))
            c.getOutputStream().write(frame("hällo")); assertEquals("hällo", e.got.poll(3, TimeUnit.SECONDS))
            val r = ByteArray(2 + "re:hällo".toByteArray().size); java.io.DataInputStream(c.getInputStream()).readFully(r)
            assertEquals("re:hällo", String(r, 2, r.size - 2))
            c.getOutputStream().write(frame("x".repeat(5000))) // zu gross: Server trennt
            assertNotNull(e.closed.poll(3, TimeUnit.SECONDS)); assertTrue(e.got.isEmpty()); assertTrue(s.clients.isEmpty())
        } finally { s.stop() }
    }
    @Test fun fremdeSeitenUndNamenWerdenAbgewiesen() {
        val s = RemoteServer(Echo()); val port = s.start(listOf(0))
        try {
            assertTrue(raw(port, ws("127.0.0.1:$port", "http://evil.example")).second.startsWith("HTTP/1.1 403"))
            assertTrue(raw(port, "GET / HTTP/1.1\r\nHost: evil.example\r\n\r\n").second.startsWith("HTTP/1.1 403"))
            assertTrue(raw(port, "POST / HTTP/1.1\r\nHost: 127.0.0.1\r\n\r\n").second.startsWith("HTTP/1.1 405"))
            val (c, _) = raw(port, ws("dmctv.local", "http://dmctv.local"))
            c.getOutputStream().write(frame("offen", masked = false)); assertEquals(-1, c.getInputStream().read())
        } finally { s.stop() }
    }
    @Test fun nurPrivateAdressen() {
        fun ok(a: String) = RemoteServer.local(InetAddress.getByName(a))
        assertTrue(ok("192.168.1.2") && ok("10.0.0.3") && ok("172.16.9.1") && ok("127.0.0.1"))
        assertFalse(ok("8.8.8.8") || ok("172.32.0.1") || ok("2001:db8::1"))
        assertTrue(RemoteServer.allowedHost("DMCTV.local:8080")); assertFalse(RemoteServer.allowedHost("1.2.3") || RemoteServer.allowedHost("999.1.1.1") || RemoteServer.allowedHost(""))
    }
    @Test fun kopplung() {
        var t = 1000L; var saved = ""; val p = Pairing(null, { t }) { saved = it }
        assertTrue(p.pair("123456", "x") is Pairing.Result.Expired) // ohne Anzeige am Fernseher kein Koppeln
        val pin = p.show(); assertEquals(6, pin.length); assertEquals(pin, p.show())
        val wrong = if (pin == "000000") "000001" else "000000"
        assertEquals(4, (p.pair(wrong, "x") as Pairing.Result.Wrong).left)
        val ok = p.pair(pin, "Pixel <b>9</b>") as Pairing.Result.Ok
        assertEquals("Pixel b9b", ok.device.name); assertFalse(saved.contains(ok.token)); assertNotEquals(pin, p.show())
        val again = Pairing(saved, { t }) { saved = it }
        assertEquals(ok.device.id, again.login(ok.token)?.id); assertNull(again.login("0".repeat(64)))
        again.remove(ok.device.id); assertNull(Pairing(saved, { t }) {}.login(ok.token))
    }
    @Test fun codeWirdNachFehlversuchenGesperrt() {
        var t = 0L; val p = Pairing(null, { t }) {}; val pin = p.show(); val wrong = if (pin == "000000") "000001" else "000000"
        repeat(4) { assertTrue(p.pair(wrong, "") is Pairing.Result.Wrong) }
        assertEquals(30, (p.pair(wrong, "") as Pairing.Result.Locked).seconds)
        assertTrue(p.pair(p.show(), "") is Pairing.Result.Locked); t += 31_000; assertTrue(p.pair(p.show(), "") is Pairing.Result.Ok)
        val q = p.show(); t += Pairing.TTL + 1; assertTrue(p.pair(q, "") is Pairing.Result.Expired)
    }
    @Test fun mdnsFrageUndAntwort() {
        val ip = InetAddress.getByName("192.168.1.50") as Inet4Address
        val q = byteArrayOf(0, 7, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 5) + "DMCtv".toByteArray() + byteArrayOf(5) + "local".toByteArray() + byteArrayOf(0, 0, 1, 0x80.toByte(), 1)
        val r = Mdns.question(q, q.size, "dmctv.local")!!; assertTrue(r.unicast); assertEquals(7, r.id)
        assertNull(Mdns.question(q, q.size, "anderer.local")); assertNull(Mdns.question(q, 20, "dmctv.local"))
        val a = Mdns.answer("dmctv.local", ip, 0, null); assertArrayEquals(ip.address, a.takeLast(4).toByteArray()); assertNull(Mdns.question(a, a.size, "dmctv.local"))
        val loop = byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0xC0.toByte(), 12, 0, 1, 0, 1); assertNull(Mdns.question(loop, loop.size, "dmctv.local"))
    }
    /** Schreibt QR-Codes fuer die Gegenprobe mit einem fremden Leser (Tests/check_qr.py). */
    @Test fun qrCode() {
        val out = java.io.File("build/qr").apply { mkdirs() }
        listOf("http://192.168.178.123:8080/#123456", "http://10.0.0.2:8080/", "http://255.255.255.255:8080/#000000").forEachIndexed { i, s ->
            val m = Qr.encode(s); assertEquals(29, m.size); java.io.File(out, "$i.txt").writeText(s + "\n" + m.joinToString("\n") { r -> r.joinToString("") { if (it) "1" else "0" } })
        }
    }
}
