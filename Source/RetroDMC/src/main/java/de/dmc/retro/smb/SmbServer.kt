package de.dmc.retro.smb

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Kleiner Dateiserver fuer das Heimnetz: SMB 2.1 mit NTLMv2-Anmeldung und Pflicht-Signatur. Genau eine Freigabe, ein Benutzer.
 * SMB1, Gastzugang und Adressen ausserhalb privater Netze werden abgelehnt. Der Code benutzt keine Android-Klassen und ist auf dem PC testbar.
 */
class SmbServer(private val root: File, private val share: String, private val host: String, private val user: String, private val pass: String, private val port: Int, private val events: Events = object : Events {}, private val bind: String = "0.0.0.0") {
    interface Events {
        /** Datei wird gerade geschrieben. */
        fun writing(f: File) {}
        /** Inhalt der Freigabe hat sich geaendert. */
        fun changed(f: File) {}
        fun clients(n: Int) {}
        fun error(what: String, e: Throwable) {}
    }
    private var server: ServerSocket? = null; private val conns = ConcurrentHashMap.newKeySet<Conn>()!!; private val ids = AtomicLong(1); private val guid = Crypt.random(16); private val started = System.currentTimeMillis()
    private val fails = ConcurrentHashMap<InetAddress, Pair<Int, Long>>()
    val clients get() = conns.count { it.authed }
    val running get() = server?.isClosed == false

    fun start() {
        val s = ServerSocket(); s.reuseAddress = true; s.bind(InetSocketAddress(InetAddress.getByName(bind), port), 16); server = s
        Thread({ while (!s.isClosed) try { val c = s.accept(); if (!local(c.inetAddress) || conns.size >= 24) c.close() else { val k = Conn(c); conns += k; Thread({ k.run() }, "smb-client").apply { isDaemon = true }.start() } } catch (e: IOException) { if (!s.isClosed) Thread.sleep(200) } }, "smb-accept").apply { isDaemon = true }.start()
    }
    fun stop() { server?.close(); conns.forEach { it.close() } }

    private class Open(val file: File, val dir: Boolean, val pipe: String?, val write: Boolean) {
        var raf: RandomAccessFile? = null; var list: List<File>? = null; var pos = 0; var pattern = "*"; var delete = false; var dirty = false; var reply = ByteArray(0); var notify: Notify? = null
    }
    private class Notify(val msg: Long, val async: Long, val session: Long, val tree: Int, val recursive: Boolean)
    private class Session { var auth: Ntlm? = null; var key: ByteArray? = null; val trees = HashMap<Int, Boolean>() }
    private class Fail(val code: Int) : Exception()
    private class Req(val b: ByteArray, val at: Int, val end: Int) { val cmd = le16(b, at + 12); val flags = le32(b, at + 16); val next = le32(b, at + 20); val msg = le64(b, at + 24); var tree = le32(b, at + 36); var session = le64(b, at + 40); val body = at + 64
        fun u8(i: Int) = b[body + i].toInt() and 255; fun u16(i: Int) = le16(b, body + i); fun u32(i: Int) = le32(b, body + i); fun u64(i: Int) = le64(b, body + i)
        /** Daten an einem Versatz ab Kopfbeginn, gegen das Paketende geprueft. */
        fun data(off: Int, n: Int): ByteArray { if (n == 0) return ByteArray(0); if (off < 64 || n < 0 || at + off + n > end || at + off + n < 0) throw Fail(PARAM); return b.copyOfRange(at + off, at + off + n) }
        fun text(off: Int, n: Int) = String(data(off, n), Charsets.UTF_16LE) }

    private inner class Conn(private val s: Socket) {
        private val out: OutputStream = s.getOutputStream(); private val sessions = HashMap<Long, Session>(); private val opens = ConcurrentHashMap<Long, Open>(); private var lastFile = -1L; private var lastCode = 0; @Volatile var authed = false
        fun close() { runCatching { s.close() } }

        fun run() {
            try { s.tcpNoDelay = true; s.soTimeout = 30000; val i = s.getInputStream().buffered(1 shl 17); val h = ByteArray(4)
                while (true) { if (!full(i, h)) break; val n = (h[1].toInt() and 255 shl 16) or (h[2].toInt() and 255 shl 8) or (h[3].toInt() and 255); if (h[0].toInt() != 0) { if (h[0].toInt() == 0x85 - 256) continue; break }; if (n < 32 || n > MAX + 65536) break; val b = ByteArray(n); if (!full(i, b)) break; if (!packet(b)) break } }
            catch (_: IOException) {} catch (e: Exception) { events.error("SMB", e) }
            finally { close(); opens.values.forEach { runCatching { finish(it) } }; opens.clear(); conns -= this; events.clients(clients) }
        }
        private fun full(i: InputStream, b: ByteArray): Boolean { var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) return false; n += r }; return true }

        private fun packet(b: ByteArray): Boolean {
            if (b[0] == 0xff.toByte()) { // Alte Aushandlung: Windows fragt so, ob SMB2 geht
                if (b[4].toInt() != 0x72) return false; val t = String(b, Charsets.ISO_8859_1); if ("SMB 2.???" !in t && "SMB 2.002" !in t) return false
                send(negotiate(if ("SMB 2.???" in t) 0x2ff else 0x202).let { head(0, 0, 0, 0, 0, 1, 1).raw(it).bytes() }); return true }
            if (le32(b, 0) != 0x424d53fe || b.size < 66) return false
            val all = Out(4096); var at = 0; var tree = 0; var session = 0L; lastFile = -1; lastCode = 0; var start = -1; var signKey: ByteArray? = null
            fun seal(end: Boolean) { if (start < 0) return; if (!end) { all.align(8, start); all.set32(start + 20, all.size - start) }; signKey?.let { k -> val m = all.bytes(); val sig = Crypt.hmac("HmacSHA256", k, m.copyOfRange(start, all.size)); for (i in 0..3) all.set32(start + 48 + i * 4, le32(sig, i * 4)) } }
            while (true) {
                val nx = le32(b, at + 20); val end = if (nx == 0) b.size else at + nx; if (nx < 0 || end > b.size || end - at < 66) return false; val r = Req(b, at, end)
                val related = r.flags and 4 != 0; if (related) { r.tree = tree; r.session = session } else { lastCode = 0; lastFile = -1 }; tree = r.tree; session = r.session
                if (r.cmd == 12) { cancel(r); if (nx == 0) break; at = end; continue }
                val res = answer(r, related, b.copyOfRange(at, end)); if (res != null) {
                    seal(false); start = all.size; val credit = le16(b, at + 14).coerceIn(1, 256); val se = if (r.cmd == 1 && res.session != 0L) res.session else r.session
                    signKey = sessions[se]?.key?.takeIf { r.cmd != 0 && (r.cmd != 1 || res.code == 0) }
                    all.raw(head(r.cmd, res.code, r.msg, res.tree ?: r.tree, se, credit, le16(b, at + 6), (if (related) 4 else 0) or (if (signKey != null) 8 else 0)).bytes()).raw(res.body); tree = res.tree ?: r.tree; session = se
                    if (r.cmd == 1 && res.code == LOGON) { seal(true); send(all.bytes()); return true }
                }
                if (nx == 0) break; at = end
            }
            if (start >= 0) { seal(true); send(all.bytes()) }; return true
        }
        private fun send(m: ByteArray) { synchronized(out) { out.write(byteArrayOf(0, (m.size shr 16).toByte(), (m.size shr 8).toByte(), m.size.toByte()) + m); out.flush() } }
        private fun head(cmd: Int, code: Int, msg: Long, tree: Int, session: Long, credit: Int, charge: Int, extra: Int = 0) = Out(512).apply { u32(0x424d53fe); u16(64); u16(charge); u32(code); u16(cmd); u16(credit); u32(1 or extra); u32(0); u64(msg); u32(0xfeff); u32(tree); u64(session); zero(16) }
        private fun async(cmd: Int, code: Int, n: Notify, body: ByteArray) {
            val o = Out().apply { u32(0x424d53fe); u16(64); u16(1); u32(code); u16(cmd); u16(if (code == PENDING) 1 else 0); u32(1 or 2 or 8); u32(0); u64(n.msg); u64(n.async); u64(n.session); zero(16); raw(body) }
            sessions[n.session]?.key?.let { k -> val sig = Crypt.hmac("HmacSHA256", k, o.bytes()); for (i in 0..3) o.set32(48 + i * 4, le32(sig, i * 4)) }; send(o.bytes())
        }

        private inner class Res(val code: Int, val body: ByteArray = ERR, val tree: Int? = null, val session: Long = 0)
        private fun ok(o: Out) = Res(0, o.bytes())

        private fun answer(r: Req, related: Boolean, raw: ByteArray): Res? {
            try {
                if (r.cmd == 0) return Res(0, negotiate(pickDialect(r))); if (r.cmd == 1) return setup(r)
                val s = sessions[r.session]?.takeIf { it.key != null } ?: return Res(DELETED)
                // Jede Anfrage muss gueltig signiert sein. Echo ohne Signatur erlauben manche Clients nicht anders.
                if (r.flags and 8 == 0) { if (r.cmd != 13) return Res(DENIED) } else { val sig = raw.copyOfRange(48, 64); raw.fill(0, 48, 64); if (!MessageDigest.isEqual(sig, Crypt.hmac("HmacSHA256", s.key!!, raw).copyOf(16))) return Res(DENIED) }
                if (related && lastCode != 0 && r.cmd != 5) return Res(lastCode)
                if (r.cmd in 4..19 && r.cmd != 13 && r.tree !in s.trees) return Res(NETNAME)
                val x = when (r.cmd) {
                    2 -> { sessions.remove(r.session); opens.values.forEach(::finish); opens.clear(); return Res(0, Out().u16(4).u16(0).bytes()) }
                    3 -> tree(r, s); 4 -> { s.trees.remove(r.tree); ok(Out().u16(4).u16(0)) }; 5 -> create(r, s.trees[r.tree]!!); 6 -> closeFile(r); 7 -> { open(r.u64(8)).raf?.fd?.sync(); ok(Out().u16(4).u16(0)) }
                    8 -> read(r); 9 -> write(r); 10 -> { open(r.u64(8)); ok(Out().u16(4).u16(0)) }; 11 -> ioctl(r); 13 -> ok(Out().u16(4).u16(0)); 14 -> queryDir(r); 15 -> return notify(r); 16 -> query(r); 17 -> setInfo(r); else -> Res(UNSUPPORTED)
                }
                lastCode = if (x.code < 0 && x.code != OVERFLOW) x.code else 0; return x
            } catch (e: Fail) { lastCode = e.code; return Res(e.code) }
            catch (e: IndexOutOfBoundsException) { lastCode = PARAM; return Res(PARAM) }
            catch (e: IOException) { lastCode = if (root.usableSpace < 1 shl 20) FULL else DENIED; return Res(lastCode) }
        }

        // ---- Anmeldung ------------------------------------------------------------------------------------------
        private var dialect = 0
        private fun pickDialect(r: Req): Int { val n = r.u16(2); val l = (0 until n).map { r.u16(36 + it * 2) }; dialect = if (0x210 in l) 0x210 else if (0x202 in l) 0x202 else throw Fail(UNSUPPORTED); return dialect }
        private fun negotiate(d: Int): ByteArray { val t = Ntlm.offer(); return Out().apply { u16(65); u16(3); u16(d); u16(0); raw(guid); u32(if (d == 0x210) 4 else 0); val m = if (d == 0x210) MAX else 65536; u32(m); u32(m); u32(m); u64(filetime(System.currentTimeMillis())); u64(filetime(started)); u16(128); u16(t.size); u32(0); raw(t) }.bytes() }
        private fun setup(r: Req): Res {
            val ip = s.inetAddress; val f = fails[ip]; if (f != null && f.first >= 8) { if (System.currentTimeMillis() - f.second < 60000) { Thread.sleep(1500); return Res(LOGON) }; fails.remove(ip) }
            val id = if (r.session == 0L) ids.getAndIncrement() or (guid[0].toLong() and 127 shl 40) else r.session; if (sessions.size > 8) return Res(DENIED); val se = sessions.getOrPut(id) { if (r.session != 0L) return Res(DELETED); Session() }
            val a = se.auth ?: Ntlm(host, user, pass).also { se.auth = it }; val t = runCatching { a.step(r.data(r.u16(12), r.u16(14))) }.getOrDefault(ByteArray(0)); val body = Out().u16(9).u16(0).u16(72).u16(t.size).raw(t).bytes()
            if (a.done) { se.auth = null; se.key = a.key; authed = true; s.soTimeout = 0; fails.remove(ip); events.clients(clients); return Res(0, body, session = id) }
            if (a.failed || t.isEmpty()) { sessions.remove(id); fails.compute(ip) { _, o -> (o?.first ?: 0) + 1 to System.currentTimeMillis() }; Thread.sleep(300); return Res(LOGON) }
            return Res(MORE, body, session = id)
        }
        private fun tree(r: Req, s: Session): Res {
            val n = r.text(r.u16(4), r.u16(6)).substringAfterLast('\\'); val pipe = n.equals("IPC$", true); if (!pipe && !n.equals(share, true)) return Res(NONET); val id = ids.getAndIncrement().toInt(); s.trees[id] = pipe
            return Res(0, Out().u16(16).u8(if (pipe) 2 else 1).u8(0).u32(if (pipe) 0x30 else 0x00000030).u32(0).u32(0x001f01ff).bytes(), tree = id)
        }

        // ---- Dateien --------------------------------------------------------------------------------------------
        private fun open(id: Long): Open { val k = if (id == -1L) lastFile else id; return opens[k] ?: throw Fail(CLOSED) }
        /** Loest einen Namen der Gegenstelle auf. Pfade ausserhalb der Freigabe sind nicht erreichbar, auch nicht ueber Verknuepfungen. */
        private fun path(n: String): File {
            if (n.isEmpty()) return root; if (n.any { it < ' ' || it in "\"*:<>?|/" }) throw Fail(BADNAME); val p = n.trim('\\').split('\\'); if (p.any { it == ".." || it == "." || it.isEmpty() }) throw Fail(BADNAME)
            var f = root; for (x in p) { val d = File(f, x); f = if (d.exists()) d else f.list()?.firstOrNull { it.equals(x, true) }?.let { File(f, it) } ?: d }
            val c = f.canonicalPath; val base = root.canonicalPath; if (c != base && !c.startsWith(base + File.separator)) throw Fail(DENIED); return f
        }
        private fun create(r: Req, pipe: Boolean): Res {
            val name = r.text(r.u16(44), r.u16(46)); val access = r.u32(24); val disp = r.u32(36); val opts = r.u32(40); val id = ids.getAndIncrement()
            if (pipe) { val p = name.trimStart('\\').lowercase(); if (p != "srvsvc") throw Fail(NOTFOUND); opens[id] = Open(root, false, p, false); lastFile = id; return ok(created(1, null, id)) }
            val f = path(name); val was = f.exists(); val wantDir = opts and 1 != 0; val noDir = opts and 0x40 != 0
            if (was && disp == 2) throw Fail(EXISTS); if (!was && (disp == 1 || disp == 4)) throw Fail(if (f.parentFile?.isDirectory == true) NOTFOUND else NOPATH); if (was && f.isDirectory && noDir) throw Fail(ISDIR); if (was && !f.isDirectory && wantDir) throw Fail(NOTDIR)
            val modify = access and (0x2 or 0x4 or 0x100 or 0x10000 or 0x40000000 or 0x10000000) != 0; var act = 1
            if (!was) { if (f.parentFile?.isDirectory != true) throw Fail(NOPATH); if (wantDir) { if (!f.mkdir()) throw Fail(DENIED) } else if (!f.createNewFile()) throw Fail(DENIED); act = 2; touched(f) }
            val dir = f.isDirectory; if (opts and 0x1000 != 0 && f == root) throw Fail(DENIED); val o = Open(f, dir, null, modify || !was)
            if (!dir) { val wr = access and (0x2 or 0x4 or 0x40000000 or 0x10000000) != 0 || !was; val rd = access and (0x1 or 0x20 or 0x80000000.toInt() or 0x10000000 or 0x2000000) != 0
                if (wr) { o.raf = RandomAccessFile(f, "rw"); events.writing(f) } else if (rd) o.raf = RandomAccessFile(f, "r"); if (was && disp in listOf(0, 4, 5)) { (o.raf ?: throw Fail(DENIED)).setLength(0); o.dirty = true; act = if (disp == 0) 0 else 3 }; if (!was) o.dirty = true }
            o.delete = opts and 0x1000 != 0; opens[id] = o; lastFile = id; return ok(created(act, f, id))
        }
        private fun attr(f: File) = if (f.isDirectory) 0x10 else 0x80
        private fun times(o: Out, f: File) { val t = filetime(f.lastModified()); o.u64(t).u64(t).u64(t).u64(t) }
        private fun alloc(n: Long) = (n + 4095) / 4096 * 4096
        private fun len(f: File) = if (f.isDirectory) 0 else f.length()
        private fun created(act: Int, f: File?, id: Long) = Out().apply { u16(89); u8(0); u8(0); u32(act); if (f == null) { zero(32); u64(4096); u64(0); u32(0x80) } else { times(this, f); u64(alloc(len(f))); u64(len(f)); u32(attr(f)) }; u32(0); u64(id); u64(id); u32(0); u32(0); u8(0) }
        private fun finish(o: Open) {
            o.raf?.close(); o.raf = null; o.notify?.let { n -> o.notify = null; runCatching { async(15, CLEANUP, n, ERR) } }; if (o.pipe != null) return
            if (o.delete && o.file != root) { if (o.dir) o.file.delete() else o.file.delete(); touched(o.file) } else if (o.dirty) touched(o.file) else if (o.write && !o.dir) events.changed(o.file)
        }
        private fun closeFile(r: Req): Res {
            val id = r.u64(8).let { if (it == -1L) lastFile else it }; val o = opens.remove(id) ?: throw Fail(CLOSED); finish(o); val post = r.u16(2) and 1 != 0 && o.pipe == null && o.file.exists()
            return ok(Out().apply { u16(60); u16(if (post) 1 else 0); u32(0); if (post) { times(this, o.file); u64(alloc(len(o.file))); u64(len(o.file)); u32(attr(o.file)) } else zero(52) })
        }
        private fun read(r: Req): Res {
            val n = r.u32(4); val off = r.u64(8); val o = open(r.u64(16)); if (n < 0 || n > MAX) throw Fail(PARAM); if (o.dir) throw Fail(ISDIR)
            val b = if (o.pipe != null) o.reply.also { o.reply = ByteArray(0) } else { val f = o.raf ?: throw Fail(DENIED); synchronized(f) { val left = f.length() - off; if (left <= 0 && n > 0) throw Fail(EOF); ByteArray(minOf(n.toLong(), left).toInt()).also { f.seek(off); f.readFully(it) } } }
            return ok(Out(b.size + 32).u16(17).u8(80).u8(0).u32(b.size).u32(0).u32(0).raw(b))
        }
        private fun write(r: Req): Res {
            val n = r.u32(4); val off = r.u64(8); val o = open(r.u64(16)); if (n < 0 || n > MAX) throw Fail(PARAM); val d = r.u16(2); if (r.at + d + n > r.end) throw Fail(PARAM)
            if (o.pipe != null) o.reply = Rpc.answer(r.data(d, n), share, host) else { val f = o.raf ?: throw Fail(DENIED); if (!o.write) throw Fail(DENIED); if (off < 0 || root.usableSpace < n + (32L shl 20)) throw Fail(FULL); synchronized(f) { f.seek(off); f.write(r.b, r.at + d, n) }; o.dirty = true }
            return ok(Out().u16(17).u16(0).u32(n).u32(0).u32(0))
        }
        private fun ioctl(r: Req): Res {
            val code = r.u32(4); val id = r.u64(8); val d = r.data(r.u32(24).coerceAtLeast(0), r.u32(28)); fun out(b: ByteArray, c: Int = 0) = Res(c, Out().u16(49).u16(0).u32(code).u64(r.u64(8)).u64(r.u64(16)).u32(112).u32(0).u32(112).u32(b.size).u32(0).u32(0).raw(b).bytes())
            return when (code) { 0x0011c017 -> { open(id); out(Rpc.answer(d, share, host)) }
                0x00140204 -> out(Out().u32(if (dialect == 0x210) 4 else 0).raw(guid).u16(3).u16(dialect).bytes()) // Aushandlung nachtraeglich bestaetigen, schuetzt vor Herabstufung
                0x00060194, 0x000601B0 -> Res(0xC0000225.toInt()); 0x001401fc -> Res(BADREQ); else -> Res(BADREQ) }
        }

        // ---- Ordnerlisten -----------------------------------------------------------------------------------------
        private fun glob(p: String, n: String): Boolean { if (p == "*" || p == "*.*") return true; val x = p.map { when (it) { '*', '<' -> ".*"; '?', '>' -> "."; '"' -> "\\."; else -> Regex.escape(it.toString()) } }.joinToString(""); return Regex(x, RegexOption.IGNORE_CASE).matches(n) }
        private fun queryDir(r: Req): Res {
            val cls = r.u8(2); val fl = r.u8(3); val o = open(r.u64(8)); if (!o.dir) throw Fail(PARAM); val max = minOf(r.u32(28), MAX); val pat = r.text(r.u16(24), r.u16(26))
            if (fl and 0x11 != 0 || o.list == null) { if (pat.isNotEmpty()) o.pattern = pat; o.pos = 0; val l = o.file.listFiles()?.filter { glob(o.pattern, it.name) }?.sortedBy { it.name.lowercase() } ?: throw Fail(DENIED); o.list = (if (o.pattern == "*" || o.pattern == "*.*") listOf(o.file, o.file.takeIf { it == root } ?: o.file.parentFile!!) else emptyList()) + l; if (o.list!!.isEmpty()) throw Fail(NOFILE) }
            val l = o.list!!; if (o.pos >= l.size) throw Fail(NOMORE); val dots = o.pattern == "*" || o.pattern == "*.*"; val b = Out(minOf(max, 65536)); var last = -1
            while (o.pos < l.size) {
                val f = l[o.pos]; val n = Crypt.utf16(if (dots && o.pos == 0) "." else if (dots && o.pos == 1) ".." else f.name); val fixed = when (cls) { 1 -> 64; 2 -> 68; 3 -> 94; 12 -> 12; 37 -> 104; 38 -> 80; else -> throw Fail(BADCLASS) }; val start = (b.size + 7) / 8 * 8
                if (start + fixed + n.size > max) { if (last < 0) throw Fail(MISMATCH); break }; if (last >= 0) { b.align(8); b.set32(last, start - last) }; last = start; b.u32(0).u32(0)
                if (cls != 12) { times(b, f); b.u64(len(f)); b.u64(alloc(len(f))); b.u32(attr(f)) }; b.u32(n.size); if (cls != 12 && cls != 1) b.u32(0); if (cls == 3 || cls == 37) b.u8(0).u8(0).zero(24)
                if (cls == 37) b.u16(0).u64(fid(f)); if (cls == 38) b.u32(0).u64(fid(f)); b.raw(n); o.pos++; if (fl and 2 != 0) break
            }
            return ok(Out(b.size + 16).u16(9).u16(72).u32(b.size).raw(b.bytes()))
        }
        private fun fid(f: File) = f.path.lowercase().fold(1125899906842597L) { h, c -> 31 * h + c.code } and Long.MAX_VALUE

        // ---- Eigenschaften ----------------------------------------------------------------------------------------
        private fun query(r: Req): Res {
            val type = r.u8(2); val cls = r.u8(3); val max = r.u32(4); val o = open(r.u64(24)); val f = o.file; val b = Out(); val n = if (o.pipe != null) 0 else len(f)
            fun basic() { times(b, f); b.u32(attr(f)).u32(0) }; fun std() { b.u64(alloc(n)).u64(n).u32(1).u8(if (o.delete) 1 else 0).u8(if (o.dir) 1 else 0).u16(0) }; fun rel() = if (f == root) "\\" else "\\" + f.relativeTo(root).path.replace(File.separatorChar, '\\')
            when (type) {
                1 -> when (cls) { 4 -> basic(); 5 -> std(); 6 -> b.u64(fid(f)); 7 -> b.u32(0); 8 -> b.u32(0x1f01ff); 14 -> b.u64(0); 16 -> b.u32(0); 17 -> b.u32(0)
                    18 -> { basic(); std(); b.u64(fid(f)).u32(0).u32(0x1f01ff).u64(0).u32(0).u32(0); val p = Crypt.utf16(rel()); b.u32(p.size).raw(p) }; 9, 48 -> { val p = Crypt.utf16(if (cls == 48) rel().trimStart('\\') else rel()); b.u32(p.size).raw(p) }
                    22 -> if (!o.dir) { val p = Crypt.utf16("::\$DATA"); b.u32(0).u32(p.size).u64(n).u64(alloc(n)).raw(p) }; 28 -> b.u64(n).zero(8); 34 -> { times(b, f); b.u64(alloc(n)).u64(n).u32(attr(f)).u32(0) }; 35 -> b.u32(attr(f)).u32(0); else -> throw Fail(BADCLASS) }
                2 -> { val total = root.totalSpace / 4096; val free = root.usableSpace / 4096; when (cls) { 1 -> { val p = Crypt.utf16(share); b.u64(filetime(started)).u32(0x444d4300).u32(p.size).u8(0).u8(0).raw(p) }; 3 -> b.u64(total).u64(free).u32(8).u32(512); 4 -> b.u32(7).u32(0x20)
                    5 -> { val p = Crypt.utf16("NTFS"); b.u32(0x6).u32(255).u32(p.size).raw(p) }; 7 -> b.u64(total).u64(free).u64(free).u32(8).u32(512); 11 -> b.u32(512).u32(4096).u32(4096).u32(4096).u32(0).u32(0).u32(0); else -> throw Fail(BADCLASS) } }
                3 -> b.u8(1).u8(0).u16(0x8004).u32(0).u32(0).u32(0).u32(0) // Leere Rechteliste: Der angemeldete Benutzer darf alles in der Freigabe
                else -> throw Fail(UNSUPPORTED)
            }
            var d = b.bytes(); var code = 0; if (d.size > max) { if (type == 3) return Res(SMALL, Out().u16(9).u16(0).u32(4).u32(d.size).bytes()); if (type == 1 && cls !in listOf(18, 22, 9, 48)) throw Fail(MISMATCH); d = d.copyOf(max); code = OVERFLOW }
            return Res(code, Out(d.size + 16).u16(9).u16(72).u32(d.size).raw(d).bytes())
        }
        private fun setInfo(r: Req): Res {
            val type = r.u8(2); val cls = r.u8(3); val d = r.data(r.u16(8), r.u32(4)); val o = open(r.u64(16)); val f = o.file; val done = Out().u16(2); if (type == 3) return ok(done); if (type != 1) throw Fail(UNSUPPORTED); if (o.pipe != null) throw Fail(DENIED)
            when (cls) {
                4 -> { val t = le64(d, 16); if (t > 0) { val ms = unixtime(t); if (ms > 0) { f.setLastModified(ms); o.dirty = true } } }
                10, 65 -> { if (f == root) throw Fail(DENIED); val over = d[0].toInt() and 1 != 0; val n = le32(d, 16); if (n < 0 || 20 + n > d.size) throw Fail(PARAM); val to = path(String(d, 20, n, Charsets.UTF_16LE)); val same = to.path.equals(f.path, true)
                    if (to.exists() && !same) { if (!over || to.isDirectory) throw Fail(EXISTS); if (!to.delete()) throw Fail(DENIED) }; if (to.parentFile?.isDirectory != true) throw Fail(NOPATH); if (o.raf != null) { o.raf?.close(); o.raf = null }
                    if (!f.renameTo(File(to.parentFile, String(d, 20, n, Charsets.UTF_16LE).substringAfterLast('\\')))) throw Fail(DENIED); val real = File(to.parentFile, String(d, 20, n, Charsets.UTF_16LE).substringAfterLast('\\'))
                    val k = opens.entries.first { it.value === o }.key; val m = Open(real, o.dir, null, true).also { it.dirty = o.dirty }; if (!o.dir) m.raf = RandomAccessFile(real, "rw"); opens[k] = m; touched(f); touched(real) }
                13, 64 -> { val del = d[0].toInt() and 1 != 0; if (f == root) throw Fail(DENIED); if (del && o.dir && f.list()?.isNotEmpty() == true) throw Fail(NOTEMPTY); o.delete = del }
                20 -> { val n = le64(d, 0); if (n < 0) throw Fail(PARAM); if (n - f.length() > root.usableSpace - (32L shl 20)) throw Fail(FULL); (o.raf ?: throw Fail(DENIED)).setLength(n); o.dirty = true }
                19 -> { val n = le64(d, 0); val x = o.raf ?: throw Fail(DENIED); if (n - f.length() > root.usableSpace - (32L shl 20)) throw Fail(FULL); if (n < x.length()) { x.setLength(n); o.dirty = true } }
                14, 16, 15 -> Unit; else -> throw Fail(BADCLASS)
            }
            return ok(done)
        }

        // ---- Aenderungsmeldungen, damit der Explorer sich von selbst aktualisiert --------------------------------------
        private fun notify(r: Req): Res? { val o = open(r.u64(8)); if (!o.dir) throw Fail(PARAM); if (o.notify != null) return Res(UNSUPPORTED); val n = Notify(r.msg, ids.getAndIncrement(), r.session, r.tree, r.u16(2) and 1 != 0); o.notify = n; async(15, PENDING, n, ERR); return null }
        private fun cancel(r: Req) { val o = opens.values.firstOrNull { it.notify?.let { n -> n.msg == r.msg || r.flags and 2 != 0 && n.async == le64(r.b, r.at + 32) } == true } ?: return; val n = o.notify!!; o.notify = null; async(15, CANCELLED, n, ERR) }
        fun fire(f: File) = opens.values.forEach { o -> val n = o.notify ?: return@forEach; if (f.parentFile == o.file || n.recursive && f.path.startsWith(o.file.path + File.separator)) { o.notify = null; runCatching { async(15, ENUMDIR, n, Out().u16(9).u16(0).u32(0).u8(0).bytes()) } } }
    }
    private fun touched(f: File) { events.changed(f); conns.forEach { it.fire(f) } }

    companion object {
        private const val MAX = 1 shl 20
        private val ERR = Out().u16(9).u8(0).u8(0).u32(0).u8(0).bytes()
        private const val PENDING = 0x103; private const val CLEANUP = 0x10b; private const val ENUMDIR = 0x10c; private const val CANCELLED = 0xC0000120.toInt(); private const val MORE = 0xC0000016.toInt(); private const val LOGON = 0xC000006D.toInt(); private const val DENIED = 0xC0000022.toInt()
        private const val PARAM = 0xC000000D.toInt(); private const val UNSUPPORTED = 0xC00000BB.toInt(); private const val DELETED = 0xC0000203.toInt(); private const val NETNAME = 0xC00000C9.toInt(); private const val NONET = 0xC00000CC.toInt(); private const val CLOSED = 0xC0000128.toInt()
        private const val NOTFOUND = 0xC0000034.toInt(); private const val NOPATH = 0xC000003A.toInt(); private const val EXISTS = 0xC0000035.toInt(); private const val BADNAME = 0xC0000033.toInt(); private const val ISDIR = 0xC00000BA.toInt(); private const val NOTDIR = 0xC0000103.toInt(); private const val NOTEMPTY = 0xC0000101.toInt()
        private const val EOF = 0xC0000011.toInt(); private const val NOMORE = 0x80000006.toInt(); private const val NOFILE = 0xC000000F.toInt(); private const val FULL = 0xC000007F.toInt(); private const val MISMATCH = 0xC0000004.toInt(); private const val BADCLASS = 0xC0000003.toInt(); private const val BADREQ = 0xC0000010.toInt(); private const val OVERFLOW = 0x80000005.toInt(); private const val SMALL = 0xC0000023.toInt()
        /** Nur Heimnetz: 10/8, 172.16/12, 192.168/16, 169.254/16 und das Geraet selbst. */
        fun local(a: InetAddress) = a is Inet4Address && (a.isSiteLocalAddress || a.isLoopbackAddress || a.isLinkLocalAddress)
    }
}

/** Liste der Freigaben (srvsvc), damit im Explorer schon \\ADRESSE genuegt. */
internal object Rpc {
    fun answer(q: ByteArray, share: String, host: String): ByteArray {
        if (q.size < 16) return ByteArray(0); val call = le32(q, 12)
        fun pdu(type: Int, body: ByteArray) = Out().u8(5).u8(0).u8(type).u8(3).u32(0x10).u16(16 + body.size).u16(0).u32(call).raw(body).bytes()
        if (q[2].toInt() == 11) { // Anmeldung am Dienst
            val n = q[24].toInt() and 255; val o = Out().u16(4280).u16(4280).u32(0x53f0).u16(13).raw("\\PIPE\\srvsvc\u0000".toByteArray()).align(4); o.u8(n).u8(0).u16(0); var p = 28
            repeat(n) { val c = q[p + 2].toInt() and 255; val syntax = q.copyOfRange(p + 24, p + 44); val ndr = syntax.copyOf(4).contentEquals(byteArrayOf(4, 0x5d, 0x88.toByte(), 0x8a.toByte())); if (ndr) o.u16(0).u16(0).raw(syntax) else o.u16(2).u16(2).zero(20); p += 24 + 20 * c }; return pdu(12, o.bytes()) }
        if (q[2].toInt() != 0 || q.size < 24) return pdu(3, Out().u32(0).u32(0).u32(0x1c010003).u32(0).bytes())
        fun str(o: Out, s: String) { val b = Crypt.utf16(s + "\u0000"); o.align(4); o.u32(b.size / 2).u32(0).u32(b.size / 2).raw(b).align(4) }; fun resp(o: Out) = pdu(2, Out().u32(o.size).u32(0).raw(o.bytes()).bytes())
        val o = Out(); return when (le16(q, 22)) {
            15 -> { o.u32(1).u32(1).u32(0x20000).u32(2).u32(0x20004).u32(2).u32(0x20008).u32(0).u32(0x2000c).u32(0x20010).u32(0x80000003.toInt()).u32(0x20014); str(o, share); str(o, "RetroDMC"); str(o, "IPC$"); str(o, ""); o.u32(2).u32(0x20018).u32(0).u32(0); resp(o) }
            16 -> { val n = String(q, 24, q.size - 24, Charsets.UTF_16LE); val ipc = "IPC$" in n.uppercase(); if (!ipc && !n.contains(share, true)) resp(o.u32(1).u32(0).u32(2310)) else { o.u32(1).u32(0x20000).u32(0x20004).u32(if (ipc) 0x80000003.toInt() else 0).u32(0x20008); str(o, if (ipc) "IPC$" else share); str(o, ""); o.u32(0); resp(o) } }
            21 -> { o.u32(101).u32(0x20000).u32(500).u32(0x20004).u32(6).u32(1).u32(0x1003).u32(0x20008); str(o, host); str(o, "RetroDMC"); o.u32(0); resp(o) }
            else -> pdu(3, Out().u32(0).u32(0).u32(0x1c010002).u32(0).bytes())
        }
    }
}
