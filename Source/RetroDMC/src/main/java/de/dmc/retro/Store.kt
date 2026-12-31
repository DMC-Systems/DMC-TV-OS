package de.dmc.retro

import android.graphics.Color
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest

/** Freies Spiel aus dem Katalog. Der Katalog liegt der App bei: feste Quelle, Lizenz und Pruefsumme je Datei. */
class Free(val id: String, val title: String, val dev: String, val sys: String, val tags: List<String>, val desc: String, val license: String, val repo: String, val url: String, val file: String, val shots: List<String>, val sha: String, val size: Long, val year: String)

object Catalog {
    val all: List<Free> by lazy { val a = JSONArray(App.c.assets.open("store.json").use { it.reader().readText() }); fun JSONArray.l() = (0 until length()).map(::getString)
        (0 until a.length()).map(a::getJSONObject).map { Free(it.getString("id"), it.getString("title"), it.getString("dev"), it.getString("sys"), it.getJSONArray("tags").l(), it.optString("desc"), it.getString("license"), it.optString("repo"), it.getString("url"), it.getString("file"), it.getJSONArray("shots").l(), it.getString("sha"), it.getLong("size"), it.optString("year")) }.sortedBy { it.title.lowercase() } }
    fun target(f: Free) = File(Systems.of(f.sys).dir, "Homebrew/${f.file}")
    fun has(f: Free) = target(f).exists()
    fun picture(u: String): File { val o = File(File(App.c.cacheDir, "store").apply { mkdirs() }, hash(u) + ".png"); if (!o.exists()) Http.get(u)?.let { o.writeSafe(it) }; return o }
    fun download(f: Free, progress: (Float) -> Unit) {
        val c = Http.open(f.url, 30000); val o = target(f); o.parentFile!!.mkdirs(); val t = File(o.parentFile, o.name + ".tmp")
        try { check(c.responseCode == 200) { "HTTP ${c.responseCode}" }; val md = MessageDigest.getInstance("SHA-256"); var n = 0L; c.inputStream.use { i -> t.outputStream().use { w -> val b = ByteArray(1 shl 15); while (true) { val r = i.read(b); if (r < 0) break; w.write(b, 0, r); md.update(b, 0, r); n += r; check(n <= f.size) { t("Größe stimmt nicht", "Size mismatch") }; progress(n.toFloat() / f.size) } } }
            check(md.digest().joinToString("") { "%02x".format(it) } == f.sha) { t("Prüfsumme stimmt nicht. Die Datei wurde verworfen.", "Checksum mismatch. The file was discarded.") }; check(t.renameTo(o)) } finally { t.delete(); c.disconnect() }
        val id = o.relativeTo(Dirs.roms).path; val g = Library.get(id) ?: Game(id, f.sys).apply { added = System.currentTimeMillis() }
        g.title = f.title; g.dev = f.dev; g.desc = f.desc; g.year = f.year; g.genre = f.tags.joinToString(", "); g.source = "Homebrew Hub · ${f.license}"; g.origin = f.id; g.edited = true; g.meta = Meta.VERSION; g.missing = false; g.size = o.length(); g.mtime = o.lastModified()
        f.shots.take(2).forEachIndexed { i, u -> runCatching { val p = File(Dirs.media, "${hash(id)}-s$i.png"); picture(u).copyTo(p, true); if (i == 0) g.cover = p.path else g.shot = p.path } }; Library.save(g); Library.load(); Library.scanSoon(300)
    }
}

/** Laden fuer freie Spiele. */
class StoreScreen(private val a: RetroActivity) : Screen() {
    private var list = Catalog.all; private var at = 0; private val pos = Anim(); private var sys = ""; private var tag = ""; private var mine = false; private var query = ""; private val state = HashMap<String, Float>(); private val pics = HashMap<String, File?>(); private var free = false
    override fun enter() = filter()
    private fun filter() { list = Catalog.all.filter { (sys.isEmpty() || it.sys == sys) && (tag.isEmpty() || tag in it.tags) && (!mine || Catalog.has(it)) && query.lowercase() in it.title.lowercase() }; at = at.coerceIn(0, maxOf(0, list.size - 1)); if (hasStage) redraw() }
    override fun hints(): List<Pair<Key, String>> { val f = list.getOrNull(at); return listOfNotNull(if (f == null) null else Key.A to if (Catalog.has(f)) t("Spielen", "Play") else t("Laden", "Download"), if (f != null && Catalog.has(f)) Key.X to t("Entfernen", "Remove") else null, Key.Y to t("Filter", "Filter"), Key.B to t("Zurück", "Back")) }
    override fun step(dt: Float) = pos.step(dt)
    private fun pic(u: String): android.graphics.Bitmap? { if (u !in pics) { pics[u] = null; App.net.execute { val f = runCatching { Catalog.picture(u) }.getOrNull(); App.ui { pics[u] = f; redraw() } } }; return pics[u]?.takeIf { it.exists() }?.let { Img.file(it.path) } }
    override fun draw(g: Gfx) {
        val th = g.th; g.grad(0f, 0f, g.w, g.h, th.bg2, th.bg); g.rect(0f, 0f, g.w, 84f, th.text.alpha(.08f)); g.text("Homebrew Store", 30f, 14f, 27f, th.text, true); g.text(t("Freie Spiele mit offener Lizenz", "Free games with open licences") + listOf(sys.let { if (it.isEmpty()) "" else Systems.of(it).name }, tag, if (mine) t("Installiert", "Installed") else "", query).filter { it.isNotEmpty() }.joinToString("") { " · $it" } + " · ${list.size}", 30f, 52f, 17f, th.dim, max = g.w - 60)
        if (list.isEmpty()) { g.text(t("Nichts gefunden", "Nothing found"), g.w / 2, 320f, 26f, th.text, true, 1); return }
        val top = 96f; val rh = 52f; val lw = g.w * .46f; val n = ((g.h - 44 - top) / rh).toInt(); if (!free) pos.to = (at - n / 2f + .5f).coerceIn(0f, maxOf(0f, list.size - n.toFloat())); g.c.save(); g.c.clipRect(0f, top, lw, g.h - 42)
        for (i in pos.v.toInt()..minOf(list.size - 1, pos.v.toInt() + n + 1)) { val f = list[i]; val y = top + (i - pos.v) * rh; val s = i == at; if (s) g.rect(18f, y + 1, lw - 22, rh - 3, th.sel, th.radius); val c = if (s) th.selText else th.text; g.text(f.title, 34f, y + 7, 19f, c, max = lw - 170); g.text("${f.dev} · ${Systems.of(f.sys).name}", 34f, y + 30, 13f, c.alpha(.7f), max = lw - 170)
            state[f.id]?.let { p -> g.rect(lw - 126, y + 21, 100f, 8f, c.alpha(.25f), 4f); g.rect(lw - 126, y + 21, 100f * p, 8f, if (s) c else th.accent, 4f) } ?: if (Catalog.has(f)) g.text(t("Installiert", "Installed"), lw - 24, y + 17, 15f, c.alpha(.85f), align = 2) else g.text(size(f.size), lw - 24, y + 17, 15f, c.alpha(.6f), align = 2) }; g.c.restore()
        val f = list[at]; val x = lw + 36; val w = g.w - x - 34; val b = f.shots.firstOrNull()?.let(::pic); g.rect(x, 104f, w, 270f, if (Art.lum(th.bg) > .5f) 0xFFD5D5DA.toInt() else 0xFF0C0D11.toInt(), th.radius); if (b != null) g.image(b, x, 104f, w, 270f) else g.image(Art.console(f.sys), x, 124f, w, 230f, alpha = .35f)
        g.text(f.title, x, 392f, 27f, th.text, true, max = w); g.text("${f.dev} · ${Systems.of(f.sys).name}" + (if (f.year.isEmpty()) "" else " · ${f.year}"), x, 428f, 16f, th.dim, max = w); g.text(t("Lizenz: ", "Licence: ") + f.license + (if (f.tags.isEmpty()) "" else " · " + f.tags.joinToString()), x, 452f, 15f, th.dim, max = w); g.wrap(f.desc.ifEmpty { f.repo }, x, 482f, w, 16f, th.text, ((g.h - 74 - 482) / 21).toInt()); if (f.repo.isNotEmpty()) g.text(f.repo, x, g.h - 62, 13f, th.dim, max = w)
    }
    override fun key(k: Key, repeat: Boolean) {
        val f = list.getOrNull(at); free = false
        when (k) {
            Key.UP -> if (list.isNotEmpty()) at = if (at > 0) at - 1 else if (repeat) 0 else list.size - 1; Key.DOWN -> if (list.isNotEmpty()) at = if (at < list.size - 1) at + 1 else if (repeat) at else 0; Key.L, Key.LEFT -> at = maxOf(0, at - 9); Key.R, Key.RIGHT -> at = minOf(maxOf(0, list.size - 1), at + 9)
            Key.B -> if (!repeat) close(); Key.Y, Key.START, Key.SELECT -> if (!repeat) menu(); Key.A -> if (!repeat && f != null && f.id !in state) { if (Catalog.has(f)) Library.get(Catalog.target(f).relativeTo(Dirs.roms).path)?.let(a::play) else load(f) }
            Key.X -> if (!repeat && f != null && Catalog.has(f)) stage.ask(t("${f.title} entfernen?", "Remove ${f.title}?"), t("Spielstände bleiben erhalten.", "Saves are kept."), t("Entfernen", "Remove")) { Catalog.target(f).delete(); Library.scanSoon(200); redraw() }; else -> Unit
        }
    }
    private fun load(f: Free) { if (!Dirs.create()) return a.askStorage(); state[f.id] = 0f; App.net.execute { val r = runCatching { Catalog.download(f) { p -> App.ui { state[f.id] = p; redraw() } } }; App.ui { state -= f.id; r.onSuccess { stage.say(t("${f.title} ist in der Bibliothek", "${f.title} is in the library")) }.onFailure { App.log("Store ${f.id}", it); stage.say(t("Download fehlgeschlagen: ", "Download failed: ") + it.message) }; redraw() } } }
    private fun menu() = stage.push(MenuScreen(t("Filter", "Filter")) { listOf(Row(t("Suchen", "Search"), { query }) { stage.pop(); stage.push(KeyboardScreen(t("Suchen", "Search"), query, live = { query = it; filter() }) { query = it; filter() }) },
        pick(t("Konsole", "Console"), listOf("" to t("Alle", "All")) + Catalog.all.map { it.sys }.distinct().map { it to Systems.of(it).name }, get = { sys }) { sys = it; filter() }, pick("Genre", listOf("" to t("Alle", "All")) + Catalog.all.flatMap { it.tags }.distinct().sorted().map { it to it }, get = { tag }) { tag = it; filter() }, toggle(t("Nur installierte", "Installed only"), get = { mine }) { mine = it; filter() }) })
    override fun tap(x: Float, y: Float) { if (y < 84) return key(Key.B, false); if (x > 610) return key(Key.A, false); val i = (pos.v + (y - 96) / 52).toInt(); if (i !in list.indices) return; if (i == at) key(Key.A, false) else { at = i; free = true } }
    override fun drag(dx: Float, dy: Float, x: Float, y: Float) { free = true; pos.snap((pos.v - dy / 52).coerceIn(0f, maxOf(0f, list.size - 11f))) }
}
