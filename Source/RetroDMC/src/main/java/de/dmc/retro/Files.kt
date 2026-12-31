package de.dmc.retro

import android.graphics.Color
import java.io.File

/** Dateimanager, nur innerhalb des RetroDMC-Ordners. Die Hauptordner selbst lassen sich nicht umbenennen oder loeschen. */
class FilesScreen(private val a: RetroActivity, start: File) : Screen() {
    private var dir = if (start.isDirectory) start else Dirs.root; private var list = emptyList<File>(); private var at = 0; private val marked = LinkedHashSet<File>(); private var scroll = Anim(); private var rows = 1; private var free = false
    companion object { private var clip = emptyList<File>(); private var cut = false }
    override fun enter() = read(); override fun resume() = read()
    private fun read(sel: File? = null) { list = dir.listFiles().orEmpty().filter { !it.name.startsWith(".") }.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })); marked.retainAll(list.toSet()); at = (if (sel != null) list.indexOf(sel) else at).coerceIn(0, maxOf(0, list.size - 1)); redraw() }
    private fun fixed(f: File) = f == Dirs.root || f.parentFile == Dirs.root || f.parentFile == Dirs.roms && f.name in Systems.folders
    override fun step(dt: Float) = scroll.step(dt)
    override fun hints() = listOf(Key.A to t("Öffnen", "Open"), Key.X to t("Aktionen", "Actions"), Key.Y to t("Markieren", "Mark"), Key.B to if (dir == Dirs.root) t("Zurück", "Back") else t("Ordner hoch", "Up"))
    override fun draw(g: Gfx) {
        val th = g.th; g.grad(0f, 0f, g.w, g.h, th.bg2, th.bg); g.rect(0f, 0f, g.w, 84f, th.text.alpha(.08f)); g.text(t("Dateimanager", "File manager"), 30f, 14f, 27f, th.text, true); g.text("RetroDMC/" + dir.relativeTo(Dirs.root).path, 30f, 52f, 17f, th.dim, max = g.w - 420)
        g.text(t("Frei: ", "Free: ") + size(Dirs.root.usableSpace), g.w - 30, 18f, 18f, th.text, align = 2); g.text(listOfNotNull(if (marked.isNotEmpty()) t("${marked.size} markiert", "${marked.size} marked") else null, if (clip.isNotEmpty()) t("${clip.size} in Ablage", "${clip.size} in clipboard") else null).joinToString(" · "), g.w - 30, 50f, 16f, th.accent, align = 2)
        val top = 96f; val rh = 46f; rows = ((g.h - 44 - top) / rh).toInt(); if (!free) scroll.to = (at - rows / 2f + .5f).coerceIn(0f, maxOf(0f, list.size - rows.toFloat())); if (list.isEmpty()) g.text(t("Dieser Ordner ist leer", "This folder is empty"), g.w / 2, 320f, 24f, th.dim, align = 1)
        g.c.save(); g.c.clipRect(0f, top, g.w, g.h - 42); for (i in scroll.v.toInt()..minOf(list.size - 1, scroll.v.toInt() + rows + 1)) { val f = list[i]; val y = top + (i - scroll.v) * rh; val s = i == at; if (s) g.rect(20f, y + 1, g.w - 40, rh - 3, th.sel, th.radius); val c = if (s) th.selText else th.text
            if (f.isDirectory) { g.rect(40f, y + 15, 24f, 17f, 0xFFF2B705.toInt(), 3f); g.rect(40f, y + 11, 11f, 6f, 0xFFF2B705.toInt(), 2f) } else { g.rect(43f, y + 10, 18f, 24f, c.alpha(.5f), 2f); g.rect(47f, y + 16, 10f, 2f, if (s) th.sel else th.bg); g.rect(47f, y + 21, 10f, 2f, if (s) th.sel else th.bg) }
            if (f in marked) { g.rect(24f, y + 8, 6f, rh - 17, th.accent.let { if (s) Color.WHITE else it }, 3f) }; g.text(f.name, 80f, y + 13, 19f, c, max = g.w - 460); g.text(if (f.isDirectory) t("Ordner", "Folder") else size(f.length()), g.w - 220, y + 14, 17f, c.alpha(.8f), align = 2); g.text(java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(f.lastModified()), g.w - 40, y + 14, 17f, c.alpha(.8f), align = 2) }; g.c.restore()
    }
    override fun key(k: Key, repeat: Boolean) {
        val f = list.getOrNull(at); free = false
        when (k) {
            Key.UP -> if (list.isNotEmpty()) at = if (at > 0) at - 1 else if (repeat) 0 else list.size - 1; Key.DOWN -> if (list.isNotEmpty()) at = if (at < list.size - 1) at + 1 else if (repeat) at else 0; Key.L, Key.LEFT -> at = maxOf(0, at - rows); Key.R, Key.RIGHT -> at = (at + rows).coerceIn(0, maxOf(0, list.size - 1))
            Key.A -> if (!repeat && f != null) { if (f.isDirectory) { dir = f; at = 0; scroll.snap(0f); marked.clear(); read() } else actions() }
            Key.B -> if (!repeat) { if (dir == Dirs.root) close() else { val o = dir; dir = dir.parentFile!!; marked.clear(); read(o) } }
            Key.Y -> if (f != null) { if (!marked.remove(f)) marked += f; if (at < list.size - 1) at++ }; Key.X, Key.START -> if (!repeat) actions(); else -> Unit
        }
    }
    private fun actions() {
        val f = list.getOrNull(at); val sel = marked.ifEmpty { setOfNotNull(f) }.toList(); val ok = sel.none(::fixed); val one = sel.singleOrNull(); val s = stage
        fun fresh() { Library.scanSoon(300); read() }
        s.push(MenuScreen(if (sel.size > 1) t("${sel.size} Einträge", "${sel.size} items") else one?.name ?: dir.name) { listOfNotNull(
            if (sel.isNotEmpty()) Row(t("Kopieren", "Copy")) { clip = sel; cut = false; marked.clear(); s.pop() } else null, if (sel.isNotEmpty() && ok) Row(t("Ausschneiden", "Cut")) { clip = sel; cut = true; marked.clear(); s.pop() } else null,
            if (clip.isNotEmpty()) Row(t("Hier einfügen", "Paste here"), { "${clip.size}" }) { s.pop(); paste() } else null,
            if (one != null && ok) Row(t("Umbenennen", "Rename")) { s.pop(); s.push(KeyboardScreen(t("Neuer Name", "New name"), one.name) { n -> val x = name(n); val to = File(one.parentFile, x); if (x.isEmpty() || x == one.name) Unit else if (to.exists() && !x.equals(one.name, true) || !one.renameTo(to)) s.say(t("Name schon vergeben oder nicht möglich", "Name already used or not possible")) else fresh(); read(to) }) } else null,
            if (one?.extension?.lowercase() == "zip") Row(t("Hier entpacken", "Extract here"), info = t("Vorhandene Dateien werden nicht überschrieben.", "Existing files are not overwritten.")) { s.pop(); a.job(t("Entpacke …", "Extracting …")) { val d = free(File(one.parentFile, one.nameWithoutExtension)); d.mkdirs(); val n = Saves.unzip(one, d); App.ui(::fresh); t("$n Dateien entpackt", "$n files extracted") } } else null,
            if (one?.isFile == true && !one.path.startsWith(Dirs.roms.path)) Row(t("Als ROM importieren", "Import as ROM"), info = ">") { s.pop(); import(one) } else null,
            Row(t("Neuer Ordner", "New folder")) { s.pop(); s.push(KeyboardScreen(t("Name des Ordners", "Folder name")) { n -> val x = name(n); if (x.isNotEmpty() && !File(dir, x).mkdir()) s.say(t("Nicht möglich", "Not possible")); read(File(dir, x)) }) },
            if (sel.isNotEmpty() && ok) Row(t("Löschen", "Delete")) { s.pop(); s.ask(t("Endgültig löschen?", "Delete permanently?"), sel.take(4).joinToString("\n") { it.name } + (if (sel.size > 4) "\n…" else ""), t("Löschen", "Delete")) { a.job(t("Lösche …", "Deleting …")) { sel.forEach { it.deleteRecursively() }; App.ui(::fresh); t("Gelöscht", "Deleted") } } } else null) })
    }
    private fun name(n: String) = n.trim().filter { it >= ' ' && it !in "\\/:*?\"<>|" }.trimEnd('.', ' ').take(120)
    private fun free(f: File): File { if (!f.exists()) return f; var i = 2; while (true) { val x = File(f.parentFile, if (f.isDirectory || f.extension.isEmpty()) "${f.name} ($i)" else "${f.nameWithoutExtension} ($i).${f.extension}"); if (!x.exists()) return x; i++ } }
    private fun paste() { val l = clip; val to = dir; val c = cut; if (l.any { to.path == it.path || to.path.startsWith(it.path + "/") }) return stage.say(t("Ein Ordner passt nicht in sich selbst", "A folder cannot go into itself")); if (c) clip = emptyList()
        a.job(if (c) t("Verschiebe …", "Moving …") else t("Kopiere …", "Copying …")) { check(c || l.sumOf { f -> f.walkTopDown().filter { it.isFile }.sumOf { it.length() } } < to.usableSpace - (64L shl 20)) { t("Zu wenig Speicherplatz", "Not enough storage") }
            l.filter { it.exists() }.forEach { f -> val d = free(File(to, f.name)); if (c) { if (f.parentFile != to) check(f.renameTo(d)) { f.name } } else { Library.busy += d.path; try { f.copyRecursively(d) } finally { Library.busy -= d.path } } }; App.ui { Library.scanSoon(300); read() }; t("Fertig", "Done") } }
    private fun import(f: File) { val x = f.extension.lowercase(); val l = Systems.emulated.filter { x in it.exts || x == "zip" && it.zip || x == "zip" && it.id == "arcade" }; if (l.isEmpty()) return stage.say(t("Keine Konsole kennt diese Dateiart", "No console knows this file type")); stage.push(MenuScreen(t("Zu welcher Konsole?", "Which console?")) { l.map { s -> Row(s.name) { stage.pop(); a.job(t("Kopiere …", "Copying …")) { val d = free(File(s.dir, f.name)); Library.busy += d.path; try { f.copyTo(d) } finally { Library.busy -= d.path }; Library.scanSoon(200); t("Importiert: ${s.name}", "Imported: ${s.name}") } } } }) }
    override fun tap(x: Float, y: Float) { if (y < 84) return key(Key.B, false); val i = (scroll.v + (y - 96) / 46).toInt(); if (i !in list.indices) return; if (i == at) key(Key.A, false) else { at = i; free = true } }
    override fun hold(x: Float, y: Float) { val i = (scroll.v + (y - 96) / 46).toInt(); if (i in list.indices) { at = i; free = true; actions() } }
    override fun drag(dx: Float, dy: Float, x: Float, y: Float) { free = true; scroll.snap((scroll.v - dy / 46).coerceIn(0f, maxOf(0f, list.size - rows.toFloat()))) }
}

/** Statistik der gespielten Zeit. */
class StatsScreen : Screen() {
    private var s: Library.Stats? = null
    override fun enter() { App.net.execute { val x = Library.stats(); App.ui { s = x; redraw() } } }
    override fun hints() = listOf(Key.B to t("Zurück", "Back"))
    override fun draw(g: Gfx) {
        val th = g.th; g.grad(0f, 0f, g.w, g.h, th.bg2, th.bg); g.text(t("Statistik", "Statistics"), 40f, 26f, 34f, th.text, true); val x = s ?: return
        val tiles = listOf(t("Gesamte Spielzeit", "Total play time") to span(x.secs), t("Spielstarts", "Game starts") to "${x.starts}", t("Ø Sitzung", "Avg. session") to span(x.avg), t("Zuletzt gespielt", "Last played") to (x.games.maxByOrNull { it.last }?.title ?: "-")); val w = (g.w - 80 - 48) / 4
        tiles.forEachIndexed { i, (a, b) -> val px = 40 + i * (w + 16); g.rect(px, 86f, w, 92f, th.text.alpha(.08f), th.radius); g.text(a, px + 18, 102f, 16f, th.dim, max = w - 36); g.text(b, px + 18, 132f, 25f, th.text, true, max = w - 36) }
        if (x.games.isEmpty()) { g.text(t("Noch nichts gespielt", "Nothing played yet"), g.w / 2, 380f, 24f, th.dim, align = 1); return }
        val cw = (g.w - 80 - 40) / 2; fun bars(px: Float, title: String, l: List<Triple<String, Long, Int>>) { g.text(title, px, 204f, 20f, th.text, true); val m = l.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1; l.forEachIndexed { i, (n, v, c) -> val y = 240f + i * 34; g.text(n, px, y, 16f, th.text, max = cw * .42f); g.rect(px + cw * .45f, y + 2, cw * .38f * v / m + 3, 14f, c, 3f); g.text(span(v), px + cw, y, 16f, th.dim, align = 2) } }
        bars(40f, t("Meistgespielt", "Most played"), x.games.take(6).map { Triple(it.title, it.secs, th.accent) }); bars(80 + cw, t("Nach Konsole", "By console"), x.systems.take(6).map { Triple(it.first.name, it.second, th.accent) })
        g.text(t("Letzte 14 Tage", "Last 14 days"), 40f, 462f, 20f, th.text, true); val m = x.days.maxOf { it.second }.coerceAtLeast(1); val bw = (g.w - 80) / 14; val f = java.text.SimpleDateFormat("d.M.", java.util.Locale.ROOT).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        x.days.forEachIndexed { i, (d, v) -> val h = 110f * v / m; val px = 40 + i * bw; g.rect(px + 6, 636 - h - 2, bw - 12, h + 2, if (v > 0) th.accent else th.text.alpha(.2f), 4f); if (v > 0) g.text(span(v), px + bw / 2, 636 - h - 22, 13f, th.dim, align = 1, max = bw); g.text(f.format(d * 86400000L), px + bw / 2, 644f, 14f, th.dim, align = 1) }
    }
    override fun key(k: Key, repeat: Boolean) { if (k == Key.B && !repeat) close() }
    override fun tap(x: Float, y: Float) = close()
}
