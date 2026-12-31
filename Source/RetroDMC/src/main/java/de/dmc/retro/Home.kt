package de.dmc.retro

import android.graphics.Color
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Hintergruende der Themes. */
object Back {
    fun draw(g: Gfx, s: Sys?, k: Float = 1f, strength: Float = 1f) {
        val th = g.th; th.image("backgrounds", s?.id ?: "default")?.let { f -> Img.file(f.path, 1280)?.let { b -> g.image(b, 0f, 0f, g.w, g.h, true, k); return } }
        val c = if (s != null && th.systemColors) s.color else th.accent
        when (th.backdrop) {
            "art" -> {
                g.grad(0f, 0f, g.w, g.h, mix(th.bg2, c, .62f).alpha(k), mix(th.bg, c, .16f).alpha(k)); if (s == null) return
                // Schraege Baender und die Konsole gross im Hintergrund
                g.p.style = Paint.Style.FILL; g.p.shader = null; g.c.save(); g.c.rotate(-18f, g.w / 2, g.h / 2); for (i in 0..5) { g.p.color = Color.WHITE.alpha(.035f * k * strength); g.c.drawRect(-200f + i * 300f, -400f, -60f + i * 300f, g.h + 400, g.p) }; g.c.restore()
                if (strength > .9f) { g.image(Art.console(s.id), g.w * .5f - 330, 34f, 660f, 300f, alpha = k) } else g.image(Art.console(s.id), g.w - 420, g.h - 330, 460f, 300f, alpha = k * .13f)
            }
            "grid" -> {
                g.grad(0f, 0f, g.w, g.h * .62f, th.bg.alpha(k), th.bg2.alpha(k)); g.rect(0f, g.h * .62f, g.w, g.h, mix(th.bg, Color.BLACK, .4f).alpha(k)); val hy = g.h * .62f; val sun = g.h * .22f
                g.p.shader = android.graphics.LinearGradient(0f, hy - sun * 1.4f, 0f, hy, 0xFFFFD84A.toInt().alpha(k), th.accent.alpha(k), android.graphics.Shader.TileMode.CLAMP); g.c.save(); g.c.clipRect(0f, 0f, g.w, hy); g.c.drawCircle(g.w / 2, hy - sun * .35f, sun, g.p); g.c.restore(); g.p.shader = null
                for (i in 0..6) g.rect(g.w / 2 - sun, hy - 8 - i * 20f, sun * 2, 2f + (6 - i), mix(th.bg, th.bg2, .8f).alpha(k)); g.p.strokeWidth = 2f; g.p.color = th.accent.alpha(.75f * k); g.p.style = Paint.Style.STROKE
                for (i in -14..14) g.c.drawLine(g.w / 2 + i * 34f, hy, g.w / 2 + i * 190f, g.h, g.p); val t = if (Img.motion) g.time * .35f % 1f else 0f; for (i in 0..9) { val z = (i + t) / 10f; val y = hy + (g.h - hy) * z * z; g.c.drawLine(0f, y, g.w, y, g.p) }; g.p.style = Paint.Style.FILL
            }
            "waves" -> {
                g.grad(0f, 0f, g.w, g.h, th.bg2.alpha(k), th.bg.alpha(k)); g.p.style = Paint.Style.STROKE; g.p.shader = null; val t = if (Img.motion) g.time else 0f
                for (l in 0..2) { val q = android.graphics.Path(); var x = -10f; while (x <= g.w + 24) { val y = g.h * (.56f + l * .04f) + sin(x / (230f + l * 40) + t * (.28f + l * .06f) + l) * (46f - l * 6) + sin(x / 97f - t * .2f) * 9; if (x < 0) q.moveTo(x, y) else q.lineTo(x, y); x += 24f }; g.p.strokeWidth = 34f - l * 11; g.p.color = Color.WHITE.alpha((.05f + l * .05f) * k); g.c.drawPath(q, g.p) }; g.p.style = Paint.Style.FILL
            }
            "dots" -> { g.grad(0f, 0f, g.w, g.h, th.bg2.alpha(k), th.bg.alpha(k)); g.p.color = th.text.alpha(.05f * k); g.p.shader = null; var y = 16f; while (y < g.h) { var x = 16f; while (x < g.w) { g.c.drawCircle(x, y, 2f, g.p); x += 28f }; y += 28f }; g.rect(0f, 0f, 10f, g.h, 0xFF00A8C6.toInt().alpha(k)); g.rect(g.w - 10, 0f, 10f, g.h, th.accent.alpha(k)) }
            else -> g.grad(0f, 0f, g.w, g.h, th.bg2.alpha(k), th.bg.alpha(k))
        }
    }
    val moving get() = Img.motion && (Theme.now.backdrop == "grid" || Theme.now.backdrop == "waves")
}

/** Statuszeile: Uhr, Akku und laufende Freigabe. */
fun status(g: Gfx, col: Int) {
    val s = android.text.format.DateFormat.getTimeFormat(App.c).format(System.currentTimeMillis()); val b = App.c.getSystemService(android.os.BatteryManager::class.java).getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
    var x = g.w - 26; x -= g.text(s, x, 20f, 19f, col, align = 2) + 18; if (b in 1..100) x -= g.text("$b %", x, 20f, 19f, col.alpha(.8f), align = 2) + 18; if (ShareService.running) x -= g.text(t("Freigabe an", "Sharing on"), x, 21f, 16f, col.alpha(.8f), align = 2) + 18
    if (Meta.left > 0) g.text(t("Cover werden geladen: ${Meta.left}", "Loading covers: ${Meta.left}"), x, 21f, 16f, col.alpha(.8f), align = 2)
}

/** Hauptmenue: Karussell der Konsolen. Leere Konsolen erscheinen nicht. */
class HomeScreen(private val host: RetroActivity) : Screen() {
    var list = emptyList<Pair<Sys, Int>>(); private var at = 0; private val pos = Anim(0f, 10f); private var dragging = false; private var from: Sys? = null; private val fade = Anim(1f, 7f)
    override fun enter() = reload()
    override fun resume() = reload()
    fun reload() {
        val keep = list.getOrNull(at)?.first?.id ?: App.str("home"); val g = Library.visible(); val n = g.groupingBy { it.sys }.eachCount()
        list = listOf(Systems.favs to g.count { it.fav }, Systems.recent to g.count { it.last > 0 }.coerceAtMost(30), Systems.android to (n["android"] ?: 0)).filter { it.second > 0 } + Systems.emulated.mapNotNull { s -> n[s.id]?.let { s to it } }
        val i = list.indexOfFirst { it.first.id == keep }.coerceAtLeast(0); if (i != at || pos.v.isNaN()) { at = i; pos.snap(i.toFloat()) }; if (hasStage) redraw()
    }
    override fun step(dt: Float): Boolean { val a = pos.step(dt); val b = fade.step(dt); return a || b || Back.moving }
    override fun hints() = if (list.isEmpty()) listOf(Key.START to t("Menü", "Menu"), Key.B to t("Beenden", "Exit")) else listOf((if (Theme.now.carousel == "column") Key.UP else Key.LEFT) to t("Auswählen", "Choose"), Key.A to t("Öffnen", "Open"), Key.Y to t("Suchen", "Search"), Key.X to t("Zufallsspiel", "Random game"), Key.START to t("Menü", "Menu"), Key.B to t("Beenden", "Exit"))
    private fun near(i: Int): Float { val n = list.size; var d = i - pos.v; if (n > 3) { d = ((d % n) + n) % n; if (d > n / 2f) d -= n }; return d }

    override fun draw(g: Gfx) {
        val th = g.th; if (list.isEmpty()) return empty(g); val (s, n) = list[at]; if (fade.v < 1f && from != null) Back.draw(g, from); Back.draw(g, s, fade.v)
        val word = if (s.special) (if (n == 1) t("1 Eintrag", "1 entry") else t("$n Einträge", "$n entries")) else if (n == 1) t("1 Spiel", "1 game") else t("$n Spiele verfügbar", "$n games available")
        when (th.carousel) {
            "column" -> {
                val cy = g.h / 2 - 20; for (i in list.indices) { val d = near(i); if (abs(d) > 4) continue; val k = 1 - abs(d).coerceAtMost(1f); val sz = 26f + 18 * k; g.text(list[i].first.name, 110f + 14 * k, cy + d * 74 - sz / 2, sz, mix(th.dim, th.text, k).alpha(1 - abs(d) * .2f), true) }
                g.rect(84f, cy - 28, 5f, 56f, th.accent, 2f); g.image(Art.console(s.id), g.w * .52f, 120f, g.w * .42f, 340f, alpha = fade.v); g.text(word, g.w * .73f, 484f, 22f, th.dim, align = 1); if (s.year > 0) g.text("${s.maker} · ${s.year}", g.w * .73f, 516f, 18f, th.dim.alpha(.7f), align = 1); status(g, th.text)
            }
            "wheel" -> {
                val cy = 306f; for (i in list.indices.sortedByDescending { abs(near(it)) }) { val d = near(i); if (abs(d) > 3.2f) continue; val k = 1 - abs(d).coerceAtMost(1f); val w = 250f + 170 * k; val h = 200f + 130 * k; val x = g.w / 2 + d * 290 + d.coerceIn(-1f, 1f) * 60 - w / 2; val a = (1.25f - abs(d) * .32f).coerceIn(0f, 1f); val y = cy - h / 2
                    val card = if (th.systemColors) list[i].first.color else mix(th.bg2, th.text, .06f + .06f * k); g.rect(x, y, w, h, card.alpha(a * .96f), th.radius); if (k > .02f) g.frame(x - 3, y - 3, w + 6, h + 6, th.accent.alpha(k), th.radius + 3, 4f); g.image(Art.console(list[i].first.id), x + 14, y + 12, w - 28, h * .62f, alpha = a); Art.logo(g, list[i].first, x + 14, y + h * .64f, w - 28, h * .32f, th.text, a) }
                g.text(if (th.upper) s.name.uppercase() else s.name, g.w / 2, 516f, 32f, th.text, true, 1, g.w - 120); g.text(word, g.w / 2, 566f, 20f, th.dim, align = 1); status(g, th.text)
            }
            else -> {
                val y = 356f; val h = 156f; g.rect(0f, y, g.w, h, th.strip); val logo = if (th.strip ushr 24 < 90) th.text else th.stripText
                for (i in list.indices) { val d = near(i); if (abs(d) > 2.7f) continue; val k = 1 - abs(d).coerceAtMost(1f); val w = 230f + 130 * k; val lh = 92f + 48 * k; Art.logo(g, list[i].first, g.w / 2 + d * 326 - w / 2, y + (h - lh) / 2, w, lh, logo, .38f + .62f * k) }
                g.rect(0f, y + h, g.w, 40f, 0xCC000000.toInt()); g.text(if (th.upper) word.uppercase() else word, g.w / 2, y + h + 11, 19f, Color.WHITE, align = 1)
                g.text(s.name, g.w / 2, y + h + 62, 26f, Color.WHITE, true, 1); if (s.year > 0) g.text("${s.maker} · ${s.year}" + if (s.test) t(" · experimentell", " · experimental") else "", g.w / 2, y + h + 98, 17f, Color.WHITE.alpha(.72f), align = 1); status(g, Color.WHITE)
            }
        }
    }
    private fun empty(g: Gfx) {
        Back.draw(g, null); val th = g.th; g.text("RetroDMC", g.w / 2, 170f, 54f, th.text, true, 1); val ok = Dirs.allowed()
        g.wrap(if (!ok) t("RetroDMC braucht einmal Zugriff auf den Speicher, um Spiele zu finden. Drücke A und schalte den Zugriff ein.", "RetroDMC needs storage access once to find your games. Press A and enable access.")
            else if (Library.scanning) t("Suche nach Spielen …", "Searching for games …") else t("Noch keine Spiele. Schalte im Menü die Netzwerkfreigabe ein und kopiere ROMs vom PC in den Ordner der Konsole, oder lade freie Spiele aus dem Homebrew Store.", "No games yet. Enable network sharing in the menu and copy ROMs from your PC into the console folder, or download free games from the Homebrew Store."), g.w / 2 - 380, 270f, 760f, 23f, th.dim); status(g, th.text)
    }
    private fun go(d: Int) { if (list.size < 2) return; from = list[at].first; val n = list.size; if (n > 3) { at = (at + d + n) % n; val t = pos.v + (near(at)); pos.to = t } else { at = (at + d).coerceIn(0, n - 1); pos.to = at.toFloat() }; fade.snap(if (Img.motion) 0f else 1f); fade.to = 1f; App.set("home", list[at].first.id) }
    override fun key(k: Key, repeat: Boolean) {
        val col = Theme.now.carousel == "column"
        when (k) {
            Key.LEFT -> if (!col) go(-1); Key.RIGHT -> if (!col) go(1); Key.UP -> if (col) go(-1); Key.DOWN -> if (col) go(1); Key.L -> go(-1); Key.R -> go(1)
            Key.A -> if (!repeat) { if (!Dirs.allowed()) host.askStorage() else list.getOrNull(at)?.let { stage.push(ListScreen(host, it.first)) } }
            Key.Y -> if (!repeat && list.isNotEmpty()) stage.push(ListScreen(host, null)); Key.X -> if (!repeat) Library.visible().filter { !it.app }.ifEmpty { Library.visible() }.randomOrNull()?.let { host.play(it) }
            Key.START, Key.SELECT -> if (!repeat) stage.push(host.mainMenu()); Key.B -> if (!repeat) stage.ask(t("RetroDMC beenden?", "Exit RetroDMC?"), "", t("Beenden", "Exit")) { host.finishAndRemoveTask() }
            else -> Unit
        }
    }
    override fun tap(x: Float, y: Float) { if (list.isEmpty()) return key(if (Dirs.allowed()) Key.START else Key.A, false); val g = stage.width.toFloat() / stage.height * 720; if (Theme.now.carousel == "column") { val d = ((y - 340) / 74).roundToInt(); if (d == 0 || x > 640) key(Key.A, false) else repeat(abs(d)) { go(if (d < 0) -1 else 1) } } else if (x < g * .32f) go(-1) else if (x > g * .68f) go(1) else key(Key.A, false) }
    override fun hold(x: Float, y: Float) = key(Key.START, false)
    override fun drag(dx: Float, dy: Float, x: Float, y: Float) { dragging = true; pos.snap(pos.v - (if (Theme.now.carousel == "column") dy / 74 else dx / 326)) }
    override fun release(vx: Float, vy: Float) { if (!dragging || list.isEmpty()) return; dragging = false; val n = list.size; val v = if (Theme.now.carousel == "column") vy / 74 else vx / 326; val p = (pos.v - v * .16f).roundToInt().let { if (n > 3) it else it.coerceIn(0, n - 1) }; from = list[at].first; val new = ((p % n) + n) % n; if (new != at) { at = new; fade.snap(0f); fade.to = 1f; App.set("home", list[at].first.id) }; pos.to = p.toFloat() }
    override fun wheel(d: Int) = go(d)
}

/** Spieleliste einer Konsole, der Favoriten, oder die Suche ueber alles ([sys] = null). */
class ListScreen(private val host: RetroActivity, private val sys: Sys?) : Screen() {
    private var all = emptyList<Game>(); private var games = emptyList<Game>(); private var at = 0; private val pos = Anim(0f, 16f); private var query = ""; private var genre = ""; private var only = ""; private var order = App.str("order", "name"); private var free = false; private var since = 0f; private val pic = Anim(1f, 9f); private var cols = 1
    private val grid get() = App.str("view", "auto").let { if (it == "auto") Theme.now.list else it } == "grid"
    override fun enter() { reload(); if (sys == null) search() else { at = games.indexOfFirst { it.id == App.str("at:${sys.id}") }.coerceAtLeast(0); pos.snap((at / cols).toFloat()) } }
    override fun resume() = reload()
    fun reload() {
        val keep = games.getOrNull(at)?.id; all = if (sys == null) Library.visible().sortedBy { it.sort } else Library.of(sys.id); val q = query.lowercase()
        games = all.filter { (q.isEmpty() || q in it.title.lowercase() || q in it.dev.lowercase()) && (genre.isEmpty() || genre in it.genre) && when (only) { "fav" -> it.fav; "new" -> it.plays == 0; "multi" -> (it.players.filter(Char::isDigit).toIntOrNull() ?: 1) > 1; else -> true } }
        if (sys?.id != "recent") games = when (order) { "last" -> games.sortedByDescending { it.last }; "time" -> games.sortedByDescending { it.secs }; "year" -> games.sortedBy { it.year.ifEmpty { "9999" } }; "added" -> games.sortedByDescending { it.added }; else -> games }
        at = games.indexOfFirst { it.id == keep }.let { if (it < 0) at.coerceIn(0, maxOf(0, games.size - 1)) else it }; pos.to = (at / cols).toFloat(); if (all.isEmpty() && sys != null && hasStage && stage.top === this) close() else redraw()
    }
    private fun search() = stage.push(KeyboardScreen(t("Spiel suchen", "Search game"), query, live = { query = it; at = 0; reload() }) { query = it; reload() })
    override fun step(dt: Float): Boolean { since += dt; val a = pos.step(dt); return pic.step(dt) || a || Back.moving }
    override fun hints() = listOfNotNull(if (games.isEmpty()) null else Key.A to t("Spielen", "Play"), Key.X to t("Optionen", "Options"), Key.Y to if (games.getOrNull(at)?.fav == true) t("Favorit entfernen", "Unfavourite") else t("Favorit", "Favourite"), Key.L to t("Blättern", "Page"), Key.SELECT to t("Suche & Filter", "Search & filter"), Key.B to t("Zurück", "Back"))
    override fun draw(g: Gfx) {
        val th = g.th; Back.draw(g, sys ?: games.getOrNull(at)?.system, strength = .5f); val light = Art.lum(th.bg) > .5f; if (th.backdrop == "grid" || th.backdrop == "waves") g.rect(0f, 0f, g.w, g.h, th.bg.alpha(.72f)); val tx = if (th.backdrop == "art") Color.WHITE else th.text; val dm = if (th.backdrop == "art") 0xFFD4D7DE.toInt() else th.dim
        g.rect(0f, 0f, g.w, 84f, if (light) 0x22000000 else 0x55000000)
        if (sys != null) Art.logo(g, sys, 26f, 4f, 330f, 76f, tx, 1f) else g.text(t("Suche", "Search"), 30f, 26f, 32f, tx, true)
        val sub = listOfNotNull(if (query.isEmpty()) null else "„$query“", genre.ifEmpty { null }, when (only) { "fav" -> t("Favoriten", "Favourites"); "new" -> t("Ungespielt", "Unplayed"); "multi" -> t("Mehrspieler", "Multiplayer"); else -> null }).joinToString(" · "); g.text(if (sub.isEmpty()) if (games.size == 1) t("1 Spiel", "1 game") else t("${games.size} Spiele", "${games.size} games") else "$sub · ${games.size}", 390f, 34f, 19f, dm, max = g.w - 780); status(g, tx)
        if (games.isEmpty()) { g.text(t("Nichts gefunden", "Nothing found"), g.w / 2, 330f, 28f, tx, true, 1); g.text(t("Minus öffnet Suche und Filter", "Minus opens search and filter"), g.w / 2, 376f, 19f, dm, align = 1); return }
        if (grid) raster(g, tx) else detail(g, tx, dm)
    }
    private fun cover(g: Gfx, x: Game, px: Int = 640) = if (x.app) Img.icon(x.pkg) else Img.file(x.cover.ifEmpty { x.shot }, px)
    /** Ersatzbild, solange kein Cover da ist: Zeichnung der Konsole mit Titel. */
    private fun blank(g: Gfx, s: Game, x: Float, y: Float, w: Float, h: Float) { g.rect(x, y, w, h, mix(s.system.color, Color.BLACK, .45f), g.th.radius); g.image(Art.console(s.sys), x + w * .1f, y + h * .08f, w * .8f, h * .5f); g.wrap(s.title, x + w * .08f, y + h * .64f, w * .84f, (w * .085f).coerceIn(12f, 24f), Color.WHITE, 3) }

    private fun detail(g: Gfx, tx: Int, dm: Int) {
        cols = 1; val th = g.th; val rh = 44f; val top = 98f; val room = g.h - 40 - top - 8; val lw = g.w * .47f; val n = (room / rh).toInt(); val first = (pos.v - n / 2f + .5f).coerceIn(0f, maxOf(0f, games.size - n.toFloat())); if (!free) scroll = first
        g.c.save(); g.c.clipRect(0f, top, lw + 10, top + room); for (i in scroll.toInt()..minOf(games.size - 1, scroll.toInt() + n + 1)) {
            val y = top + (i - scroll) * rh; val s = i == at; val x = games[i]; if (s) g.rect(18f, y + 1, lw - 18, rh - 3, th.sel, th.radius); val col = if (s) th.selText else tx; var left = 36f
            if (sys == null || sys.special && !x.app) { val sw = 70f; g.text(x.system.id.uppercase(), left, y + 15, 13f, if (s) col else mix(x.system.color, Color.WHITE, .4f)); left += sw }; val star = if (x.fav) 26f else 0f
            g.text(if (th.upper) x.title.uppercase() else x.title, left, y + 12, 20f, col, max = lw - left - 14 - star); if (x.fav) g.text("★", lw - 30, y + 11, 20f, if (s) col else 0xFFF2B705.toInt())
        }; g.c.restore(); if (games.size > n) { val h = room * n / games.size; g.rect(lw + 6, top + scroll / games.size * room, 4f, h.coerceAtLeast(20f), dm.alpha(.6f), 2f) }
        val x = games[at]; val px = lw + 40; val pw = g.w - px - 34; val a = pic.v; val shot = x.shot.isNotEmpty() && x.cover.isNotEmpty()
        val iw = if (shot) pw * .5f - 8 else pw; val b = cover(g, x); if (b != null) g.image(b, px, top + 4, iw, 262f, alpha = a, rad = th.radius) else blank(g, x, px + (iw - 220).coerceAtLeast(0f) / 2, top + 4, minOf(iw, 220f), 262f)
        if (shot) Img.file(x.shot)?.let { g.image(it, px + pw * .5f + 8, top + 4, pw * .5f - 8, 262f, alpha = a, rad = th.radius) }
        var y = top + 282; g.text(x.title, px, y, 25f, tx, true, max = pw); y += 37
        val facts = listOf(t("Jahr", "Year") to x.year, "Genre" to x.genre, t("Entwickler", "Developer") to x.dev, "Publisher" to x.pub, t("Spieler", "Players") to x.players, t("Gespielt", "Played") to if (x.plays > 0) "${span(x.secs)}, ${x.plays}×" else "").filter { it.second.isNotEmpty() && it.second != "<unknown>" }
        facts.chunked(2).forEach { r -> r.forEachIndexed { i, (l, v) -> val fx = px + i * pw / 2; val k = g.text("$l  ", fx, y, 16f, dm.alpha(.8f)); g.text(v, fx + k, y, 16f, tx, max = pw / 2 - k - 10) }; y += 24 }; y += 8
        val d = x.desc.ifEmpty { if (x.app) t("Android-Spiel. Key Mapper und weitere Optionen mit X.", "Android game. Key mapper and more options with X.") else if (x.system.test) t("Diese Konsole ist auf der Switch experimentell. Manche Spiele laufen langsam oder gar nicht.", "This console is experimental on the Switch. Some games run slowly or not at all.") else "" }
        val lh = 16f * 1.36f; val lines = ((g.h - 52 - y) / lh).toInt() - (if (x.source.isNotEmpty()) 1 else 0); if (d.isNotEmpty() && lines > 0) { val used = g.wrap(d, px, y, pw, 16f, dm, lines, gap = 1.36f); if (x.source.isNotEmpty()) g.text(x.source, px, y + used + 4, 12f, dm.alpha(.65f), max = pw) }
    }
    private var scroll = 0f
    private fun raster(g: Gfx, tx: Int) {
        cols = 6; val th = g.th; val cw = (g.w - 60) / cols; val ch = 262f; val top = 96f; val room = g.h - 40 - top; val rows = (games.size + cols - 1) / cols; val max = maxOf(0f, rows * ch + 40 - room); if (!free) scroll = (pos.v * ch - (room - ch) / 2).coerceIn(0f, max)
        g.c.save(); g.c.clipRect(0f, top - 6, g.w, g.h - 40); for (pass in 0..1) for (i in games.indices) {
            val s = i == at; if (s != (pass == 1)) continue; val y = top + i / cols * ch - scroll + 8; if (y > g.h || y + ch < 0) continue; val x = 30 + i % cols * cw; val w = cw - 18; val h = ch - 54; val z = if (s) 8f else 0f; val b = cover(g, games[i], 420)
            if (s) { g.rect(x - z - 5, y - z - 5, w + 2 * z + 10, h + 2 * z + 10, th.accent, th.radius + 4) }; if (b != null) { g.rect(x - z, y - z, w + 2 * z, h + 2 * z, if (Art.lum(th.bg) > .5f) 0xFFDADADF.toInt() else 0xFF1B1D26.toInt(), th.radius); g.image(b, x - z, y - z, w + 2 * z, h + 2 * z, rad = th.radius) } else blank(g, games[i], x - z, y - z, w + 2 * z, h + 2 * z)
            if (games[i].fav) g.text("★", x + w - 26, y + 6, 22f, 0xFFF2B705.toInt()); g.text(games[i].title, x + w / 2, y + h + 16, 15f, if (s) th.text else tx.alpha(.75f), s, 1, w)
        }; g.c.restore()
    }
    private fun go(d: Int, wrap: Boolean = true) { if (games.isEmpty()) return; free = false; val n = games.size; at = if (at + d in 0 until n) at + d else if (abs(d) == 1 && wrap) (at + d + n) % n else if (d < 0) (if (cols > 1) at else 0) else if (cols > 1 && at / cols == (n - 1) / cols) at else n - 1; pos.to = (at / cols).toFloat(); pic.snap(if (Img.motion) .25f else 1f); pic.to = 1f; sys?.let { App.set("at:${it.id}", games[at].id) } }
    override fun key(k: Key, repeat: Boolean) {
        val x = games.getOrNull(at)
        when (k) {
            Key.UP -> go(-cols, !repeat); Key.DOWN -> go(cols, !repeat); Key.LEFT -> if (cols > 1) go(-1) else go(-10); Key.RIGHT -> if (cols > 1) go(1) else go(10); Key.L -> if (cols > 1) go(-cols * 2) else jump(-1); Key.R -> if (cols > 1) go(cols * 2) else jump(1); Key.ZL -> { at = 0; go(0) }; Key.ZR -> { at = maxOf(0, games.size - 1); go(0) }
            Key.A -> if (!repeat && x != null) host.play(x); Key.B -> if (!repeat) { if (query.isNotEmpty() && sys != null) { query = ""; reload() } else close() }
            Key.Y -> if (!repeat && x != null) { x.fav = !x.fav; App.bg { Library.save(x) }; reload() }; Key.X, Key.START -> if (!repeat) x?.let { stage.push(host.gameMenu(it)) } ?: filter(); Key.SELECT -> if (!repeat) filter()
        }
    }
    /** Springt zum naechsten Anfangsbuchstaben. */
    private fun jump(d: Int) { if (games.isEmpty() || order != "name") return go(d * 10); fun c(i: Int) = games[i].sort.firstOrNull()?.let { if (it.isLetter()) it else '#' }
        val a = c(at); var i = at; while (i + d in games.indices && c(i) == a) i += d; if (d < 0) { val b = c(i); while (i > 0 && c(i - 1) == b) i-- }; go(i - at) }
    private fun filter() {
        val genres = all.flatMap { it.genre.split(" / ", ",", ";") }.map { it.trim() }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(40).map { it.key }.sorted()
        stage.push(MenuScreen(t("Suche & Filter", "Search & filter")) { listOf(
            Row(t("Suchen", "Search"), { query }) { stage.pop(); search() },
            pick(t("Zeigen", "Show"), listOf("" to t("Alle", "All"), "fav" to t("Favoriten", "Favourites"), "new" to t("Ungespielt", "Unplayed"), "multi" to t("Mehrspieler", "Multiplayer")), get = { only }) { only = it; reload() },
            pick("Genre", listOf("" to t("Alle", "All")) + genres.map { it to it }, get = { genre }) { genre = it; reload() },
            pick(t("Sortieren", "Sort"), listOf("name" to "Name", "last" to t("Zuletzt gespielt", "Last played"), "time" to t("Spielzeit", "Play time"), "year" to t("Jahr", "Year"), "added" to t("Hinzugefügt", "Added")), get = { order }) { order = it; App.set("order", it); reload() },
            pick(t("Ansicht", "View"), listOf("auto" to t("Wie Theme", "As theme"), "detail" to t("Liste mit Details", "List with details"), "grid" to t("Cover-Raster", "Cover grid")), get = { App.str("view", "auto") }) { App.set("view", it); cols = 1; reload() },
            Row(t("Filter zurücksetzen", "Reset filters")) { query = ""; genre = ""; only = ""; reload() }) })
    }
    override fun tap(x: Float, y: Float) { if (games.isEmpty()) return filter(); if (y < 84) return key(Key.B, false); val i = if (cols > 1) ((y - 96 - 8 + scroll) / 262).toInt() * cols + ((x - 30) / ((stage.width.toFloat() / stage.height * 720).coerceAtLeast(1280f) - 60) * cols).toInt() else if (x < 610) (scroll + (y - 98) / 44).toInt() else return key(Key.A, false); if (i !in games.indices) return; if (i == at) key(Key.A, false) else { val f = scroll; go(i - at, false); free = true; scroll = f } }
    override fun hold(x: Float, y: Float) { val o = at; tap2(x, y); if (o in games.indices) games.getOrNull(at)?.let { stage.push(host.gameMenu(it)) } }
    private fun tap2(x: Float, y: Float) { if (cols == 1 && x < 610) { val i = (scroll + (y - 98) / 44).toInt(); if (i in games.indices) { val f = scroll; go(i - at, false); free = true; scroll = f } } }
    override fun drag(dx: Float, dy: Float, x: Float, y: Float) { free = true; scroll = if (cols > 1) (scroll - dy).coerceIn(0f, maxOf(0f, ((games.size + cols - 1) / cols) * 262f + 40 - 584)) else (scroll - dy / 44).coerceIn(0f, maxOf(0f, games.size - 13f)) }
    override fun wheel(d: Int) = go(d * cols, false)
}
