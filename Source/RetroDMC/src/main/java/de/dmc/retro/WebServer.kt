package de.dmc.retro

import de.dmc.retro.smb.SmbServer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Dateimanager fuer den Browser, falls SMB nicht geht. Gleiche Anmeldung wie die Freigabe, nur im Heimnetz, nur im RetroDMC-Ordner. */
class WebServer(private val root: File, private val user: () -> String, private val pass: () -> String, private val port: Int, private val ev: SmbServer.Events) {
    private var s: ServerSocket? = null; private val pool = Executors.newFixedThreadPool(6) { Thread(it, "retro-web").apply { isDaemon = true } }; private val fails = ConcurrentHashMap<InetAddress, Pair<Int, Long>>()
    val running get() = s?.isClosed == false
    fun start() { val x = ServerSocket(); x.reuseAddress = true; x.bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), port), 16); s = x; Thread({ while (!x.isClosed) runCatching { val c = x.accept(); if (SmbServer.local(c.inetAddress)) pool.execute { runCatching { c.use(::serve) } } else c.close() } }, "retro-web-accept").apply { isDaemon = true }.start() }
    fun stop() { s?.close(); pool.shutdownNow() }

    private fun line(i: InputStream): String { val b = StringBuilder(); while (b.length < 8192) { val c = i.read(); if (c < 0 || c == '\n'.code) break; if (c != '\r'.code) b.append(c.toChar()) }; return b.toString() }
    private fun OutputStream.head(code: Int, type: String, len: Long, vararg h: String) = write(("HTTP/1.1 $code ${if (code < 300) "OK" else "Fehler"}\r\nContent-Type: $type\r\nContent-Length: $len\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nContent-Security-Policy: default-src 'self' 'unsafe-inline'; frame-ancestors 'none'\r\n" + h.joinToString("") { "$it\r\n" } + "\r\n").toByteArray())
    private fun OutputStream.text(code: Int, s: String, type: String = "text/plain; charset=utf-8", vararg h: String) { val b = s.toByteArray(); head(code, type, b.size.toLong(), *h); write(b); flush() }
    private fun file(p: String): File? { val f = File(root, p.trim('/')); val c = f.canonicalPath; val r = root.canonicalPath; return f.takeIf { (c == r || c.startsWith(r + File.separator)) && p.none { it < ' ' } } }

    private fun serve(c: Socket) {
        c.soTimeout = 30000; val i = c.getInputStream().buffered(1 shl 16); val o = c.getOutputStream().buffered(1 shl 16); val r = line(i).split(' '); if (r.size < 3) return; val h = HashMap<String, String>(); while (true) { val l = line(i); if (l.isEmpty() || h.size > 60) break; h[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':').trim() }
        val ip = c.inetAddress; val f = fails[ip]; if (f != null && f.first >= 10 && System.currentTimeMillis() - f.second < 60000) { o.text(429, t("Zu viele Versuche. Bitte eine Minute warten.", "Too many attempts. Please wait a minute.")); return }
        val a = h["authorization"].orEmpty().removePrefix("Basic ").let { runCatching { Base64.getDecoder().decode(it) }.getOrDefault(ByteArray(0)) }
        if (!MessageDigest.isEqual(a, "${user()}:${pass()}".toByteArray())) { if (a.isNotEmpty()) { fails.compute(ip) { _, x -> (if (x != null && System.currentTimeMillis() - x.second < 60000) x.first + 1 else 1) to System.currentTimeMillis() }; Thread.sleep(300) }; o.text(401, t("Anmeldung nötig", "Login required"), "text/plain; charset=utf-8", "WWW-Authenticate: Basic realm=\"RetroDMC\", charset=\"UTF-8\""); return }
        fails.remove(ip); val path = r[1].substringBefore('?'); val q = r[1].substringAfter('?', "").split('&').filter { '=' in it }.associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }; val p = file(q["p"].orEmpty()) ?: return o.text(403, t("Pfad nicht erlaubt", "Path not allowed"))
        // Aendernde Aufrufe brauchen einen eigenen Kopf, den fremde Webseiten nicht setzen koennen.
        if (r[0] != "GET" && h["x-retrodmc"] != "1") return o.text(403, "X-RetroDMC")
        when {
            r[0] == "GET" && path == "/" -> o.text(200, page(), "text/html; charset=utf-8")
            r[0] == "GET" && path == "/list" -> { val l = p.listFiles().orEmpty().filter { !it.name.startsWith(".") }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })); o.text(200, JSONObject().put("free", root.usableSpace).put("files", JSONArray(l.map { JSONObject().put("n", it.name).put("d", it.isDirectory).put("s", it.length()).put("t", it.lastModified()) })).toString(), "application/json") }
            r[0] == "GET" && path == "/get" -> if (!p.isFile) o.text(404, "404") else { o.head(200, "application/octet-stream", p.length(), "Content-Disposition: attachment; filename*=UTF-8''" + java.net.URLEncoder.encode(p.name, "UTF-8").replace("+", "%20")); p.inputStream().use { it.copyTo(o, 1 shl 16) }; o.flush() }
            r[0] == "PUT" && path == "/put" -> {
                val n = h["content-length"]?.toLongOrNull() ?: return o.text(411, "Content-Length"); if (n > root.usableSpace - (64L shl 20)) return o.text(507, t("Zu wenig Speicherplatz", "Not enough storage")); if (p.exists()) return o.text(409, t("Datei ist schon vorhanden", "File already exists")); p.parentFile!!.mkdirs(); val tmp = File(p.parentFile, p.name + ".tmp"); var left = n
                try { tmp.outputStream().use { w -> val b = ByteArray(1 shl 16); while (left > 0) { val k = i.read(b, 0, minOf(left, b.size.toLong()).toInt()); if (k < 0) break; w.write(b, 0, k); left -= k } }; if (left > 0 || !tmp.renameTo(p)) error("abgebrochen"); ev.changed(p); o.text(200, "ok") } catch (e: Exception) { tmp.delete(); o.text(500, e.message.orEmpty()) } }
            r[0] == "POST" && path == "/mkdir" -> o.text(if (p.mkdirs()) 200 else 409, "").also { ev.changed(p) }
            r[0] == "POST" && path == "/move" -> { val to = file(q["to"].orEmpty()); if (to == null || p == root || to.exists() || !p.renameTo(to)) o.text(409, t("Umbenennen nicht möglich", "Cannot rename")) else { ev.changed(p); ev.changed(to); o.text(200, "ok") } }
            r[0] == "POST" && path == "/delete" -> { if (p == root || p.parentFile == root) o.text(403, t("Dieser Ordner gehört zu RetroDMC", "This folder belongs to RetroDMC")) else { val ok = p.deleteRecursively(); ev.changed(p); o.text(if (ok) 200 else 500, "") } }
            else -> o.text(404, "404")
        }
    }
    private fun page() = App.c.assets.open("web/index.html").use { it.reader().readText() }.replace("%LANG%", if (App.german) "de" else "en")
}
