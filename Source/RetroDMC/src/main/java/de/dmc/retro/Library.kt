package de.dmc.retro

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.FileObserver
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Ein Eintrag der Bibliothek. [id]: Pfad unterhalb von ROMs oder "app:Paketname". Texte sind leer, wenn nichts bekannt ist. */
class Game(val id: String, val sys: String) {
    var title = ""; var crc = 0L; var dbName = ""; var desc = ""; var source = ""; var year = ""; var dev = ""; var pub = ""; var genre = ""; var players = ""; var modes = ""
    var cover = ""; var shot = ""; var bg = ""; var fav = false; var hidden = false; var edited = false; var meta = 0; var origin = ""; var size = 0L; var mtime = 0L; var missing = false
    var added = 0L; var last = 0L; var plays = 0; var secs = 0L
    val app get() = sys == "android"; val pkg get() = id.removePrefix("app:"); val file get() = File(Dirs.roms, id); val system get() = Systems.of(sys)
    /** Name ohne Endung fuer Spielstaende. Unterordner bleiben erkennbar, damit gleiche Namen sich nicht ueberschreiben. */
    val stem get() = id.substringAfter('/').substringBeforeLast('.').replace('/', '_')
    val sort: String by lazy { title.lowercase().removePrefix("the ").removePrefix("der ").removePrefix("die ").removePrefix("das ") }
}

/** Datenbank mit Spielen, Metadaten und Spielzeiten. Dateien im ROM-Ordner werden hier nie veraendert. */
object Library {
    private val cols = listOf("title", "dbName", "descr", "source", "year", "dev", "pub", "genre", "players", "modes", "cover", "shot", "bg", "origin")
    private val db: SQLiteDatabase by lazy { object : SQLiteOpenHelper(App.c, "library.db", null, 1) {
        override fun onCreate(d: SQLiteDatabase) {
            d.execSQL("CREATE TABLE games(id TEXT PRIMARY KEY, sys TEXT, ${cols.joinToString { "$it TEXT DEFAULT ''" }}, crc INTEGER DEFAULT 0, fav INTEGER DEFAULT 0, hidden INTEGER DEFAULT 0, edited INTEGER DEFAULT 0, meta INTEGER DEFAULT 0, size INTEGER DEFAULT 0, mtime INTEGER DEFAULT 0, missing INTEGER DEFAULT 0, added INTEGER DEFAULT 0, last INTEGER DEFAULT 0, plays INTEGER DEFAULT 0, secs INTEGER DEFAULT 0)")
            d.execSQL("CREATE TABLE sessions(id TEXT, start INTEGER, secs INTEGER)")
        }
        override fun onUpgrade(d: SQLiteDatabase, a: Int, b: Int) = Unit
    }.writableDatabase }

    @Volatile var games: List<Game> = emptyList(); private set
    @Volatile var scanning = false; private set
    var listener: (() -> Unit)? = null
    /** Dateien, die gerade kopiert werden. Sie kommen erst in die Bibliothek, wenn sie vollstaendig sind. */
    val busy: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    private fun Cursor.s(n: String) = getString(getColumnIndexOrThrow(n)).orEmpty(); private fun Cursor.n(n: String) = getLong(getColumnIndexOrThrow(n))
    fun load() {
        val l = ArrayList<Game>(); db.rawQuery("SELECT * FROM games", null).use { c -> while (c.moveToNext()) { if (Systems.maybe(c.s("sys")) == null) continue; l += Game(c.s("id"), c.s("sys")).apply {
            title = c.s("title"); dbName = c.s("dbName"); desc = c.s("descr"); source = c.s("source"); year = c.s("year"); dev = c.s("dev"); pub = c.s("pub"); genre = c.s("genre"); players = c.s("players"); modes = c.s("modes"); cover = c.s("cover"); shot = c.s("shot"); bg = c.s("bg"); origin = c.s("origin")
            crc = c.n("crc"); fav = c.n("fav") > 0; hidden = c.n("hidden") > 0; edited = c.n("edited") > 0; meta = c.n("meta").toInt(); size = c.n("size"); mtime = c.n("mtime"); missing = c.n("missing") > 0; added = c.n("added"); last = c.n("last"); plays = c.n("plays").toInt(); secs = c.n("secs") } } }
        games = l; App.ui { listener?.invoke() }
    }
    @Synchronized fun save(g: Game) {
        db.insertWithOnConflict("games", null, ContentValues().apply {
            put("id", g.id); put("sys", g.sys); put("title", g.title); put("dbName", g.dbName); put("descr", g.desc); put("source", g.source); put("year", g.year); put("dev", g.dev); put("pub", g.pub); put("genre", g.genre); put("players", g.players); put("modes", g.modes); put("cover", g.cover); put("shot", g.shot); put("bg", g.bg); put("origin", g.origin)
            put("crc", g.crc); put("fav", g.fav); put("hidden", g.hidden); put("edited", g.edited); put("meta", g.meta); put("size", g.size); put("mtime", g.mtime); put("missing", g.missing); put("added", g.added); put("last", g.last); put("plays", g.plays); put("secs", g.secs)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }
    fun changed() = App.ui { listener?.invoke() }
    fun get(id: String) = games.firstOrNull { it.id == id }
    fun visible() = games.filter { !it.missing && !it.hidden }
    fun of(sys: String): List<Game> = when (sys) {
        "favs" -> visible().filter { it.fav }.sortedBy { it.sort }
        "recent" -> visible().filter { it.last > 0 }.sortedByDescending { it.last }.take(30)
        else -> visible().filter { it.sys == sys }.sortedBy { it.sort }
    }
    /** Gespielte Zeit. Kurze Starts unter zehn Sekunden zaehlen als Start, aber nicht als Sitzung. */
    fun played(id: String, start: Long, secs: Long) = App.bg {
        val g = get(id) ?: return@bg; g.last = maxOf(g.last, start); g.plays++; g.secs += secs; save(g)
        if (secs >= 10) db.insert("sessions", null, ContentValues().apply { put("id", id); put("start", start); put("secs", secs) }); changed()
    }
    class Stats(val secs: Long, val starts: Int, val sessions: Int, val avg: Long, val games: List<Game>, val systems: List<Pair<Sys, Long>>, val days: List<Pair<Long, Long>>)
    fun stats(): Stats {
        val g = games.filter { it.plays > 0 }; var n = 0; var sum = 0L; val days = HashMap<Long, Long>(); val tz = java.util.TimeZone.getDefault()
        db.rawQuery("SELECT start, secs FROM sessions", null).use { c -> while (c.moveToNext()) { n++; sum += c.getLong(1); val d = (c.getLong(0) + tz.getOffset(c.getLong(0))) / 86400000L; days[d] = (days[d] ?: 0) + c.getLong(1) } }
        val today = System.currentTimeMillis().let { (it + tz.getOffset(it)) / 86400000L }
        return Stats(g.sumOf { it.secs }, g.sumOf { it.plays }, n, if (n > 0) sum / n else 0, g.sortedByDescending { it.secs }, g.groupBy { it.system }.map { (s, l) -> s to l.sumOf { it.secs } }.sortedByDescending { it.second }, (13 downTo 0).map { today - it to (days[today - it] ?: 0) })
    }

    // ---- Suche nach Spielen ----------------------------------------------------------------------------------

    private val later = Runnable { scan() }
    /** Mehrere Aenderungen kurz hintereinander ergeben eine Suche. */
    fun scanSoon(ms: Long = 1800) { App.main.removeCallbacks(later); App.main.postDelayed(later, ms) }
    fun scan(full: Boolean = false) = App.bg {
        scanning = true
        try { if (games.isEmpty()) load(); val before = games.associateBy { it.id }.toMutableMap(); val seen = HashSet<String>(); var news = 0
            if (Dirs.create()) {
                Theme.install(); val found = ArrayList<Pair<File, Sys>>(); Systems.folders.forEach { f -> walk(File(Dirs.roms, f), f, 0, found) }; val skip = parts(found.map { it.first })
                for ((f, s) in found) {
                    if (f.path in skip || f.path in busy) continue; val id = f.relativeTo(Dirs.roms).path; val len = f.length(); if (len == 0L) continue; seen += id; val o = before[id]
                    if (o != null && !o.missing && !full && o.size == len && o.mtime == f.lastModified()) continue
                    val g = o ?: Game(id, s.id).apply { added = System.currentTimeMillis(); title = clean(naming(f, id)); news++ }
                    if (o == null || o.size != len) { g.crc = crc(f, s); if (!g.edited) g.meta = 0 }; g.size = len; g.mtime = f.lastModified(); g.missing = false; save(g); before[id] = g
                }
                // Fehlende Dateien verschwinden aus der Ansicht, Spielzeit und Favorit bleiben fuer eine Rueckkehr erhalten.
                before.values.filter { !it.app && !it.missing && it.id !in seen }.forEach { if (!it.file.exists() || it.file.path in skip) { it.missing = true; save(it) } }
            }
            news += apps(before); games = before.values.toList(); if (news > 0) App.ui { onNew?.invoke(news) }
        } finally { scanning = false; changed() }
        Meta.start()
    }
    var onNew: ((Int) -> Unit)? = null

    /** Wii-U-Spiele koennen als Ordner vorliegen (code/spiel.rpx, title.tmd). Dann zaehlt der Ordnername. */
    private fun naming(f: File, id: String) = if (f.extension.lowercase() in setOf("rpx", "tmd") && id.count { it == '/' } > 1) id.split('/')[1] else f.nameWithoutExtension
    private fun walk(d: File, folder: String, depth: Int, out: ArrayList<Pair<File, Sys>>) {
        for (f in d.listFiles().orEmpty()) {
            if (f.name.startsWith(".") || f.name.endsWith(".tmp")) continue
            if (f.isDirectory) { if (depth < 5) walk(f, folder, depth + 1, out); continue }
            val x = f.extension.lowercase(); val s = Systems.match(folder, x) ?: if (x == "zip" && Systems.canZip(folder)) inner(f, folder) else null
            if (s != null && (x != "zip" || s.id != "arcade" || f.name.lowercase() !in ARCADE_BIOS)) out += f to s
        }
    }
    private val ARCADE_BIOS = setOf("neogeo.zip", "pgm.zip", "decocass.zip", "skns.zip", "nmk004.zip", "isgsm.zip", "midssio.zip", "cchip.zip", "ym2608.zip")
    private val zipCache = HashMap<String, Pair<Long, String?>>()
    /** Sega-Ordner: Welche Konsole steckt im ZIP? */
    private fun inner(f: File, folder: String): Sys? {
        val k = f.path; val c = zipCache[k]?.takeIf { it.first == f.lastModified() } ?: (f.lastModified() to entry(f, folder)?.substringAfterLast('.')?.lowercase()).also { zipCache[k] = it }; return c.second?.let { Systems.match(folder, it) }
    }
    fun entry(f: File, folder: String): String? = runCatching { ZipFile(f).use { z -> z.entries().asSequence().filter { !it.isDirectory && Systems.match(folder, it.name.substringAfterLast('.', "").lowercase()) != null }.maxByOrNull { it.size }?.name } }.getOrNull()
    /** Teile von CD-Abbildern, die nicht einzeln erscheinen sollen: Spuren einer CUE oder GDI und CDs einer M3U. */
    private fun parts(l: List<File>): Set<String> {
        val o = HashSet<String>(); fun add(d: File, n: String) { if (n.isNotBlank()) o += File(d, n.trim().replace('\\', '/')).path }
        for (f in l) runCatching { when (f.extension.lowercase()) {
            "cue" -> f.readLines().forEach { x -> Regex("FILE\\s+\"?(.+?)\"?\\s+\\w+\\s*$", RegexOption.IGNORE_CASE).find(x)?.let { add(f.parentFile!!, it.groupValues[1]) } }
            "gdi" -> f.readLines().drop(1).forEach { x -> Regex("^\\s*\\d+\\s+\\d+\\s+\\d+\\s+\\d+\\s+(\".+?\"|\\S+)").find(x)?.let { add(f.parentFile!!, it.groupValues[1].trim('"')) } }
            "m3u" -> f.readLines().filter { !it.startsWith("#") }.forEach { add(f.parentFile!!, it) }
            "ccd" -> { add(f.parentFile!!, f.nameWithoutExtension + ".img") }
        } }
        return o
    }
    /** Pruefsumme wie in den Datenbanken: ohne die Kopfdaten von Kopiergeraeten, N64 in der Original-Bytefolge. */
    private fun crc(f: File, s: Sys): Long {
        if (!s.cart || f.length() > 600L shl 20) return 0
        return runCatching {
            if (f.extension.lowercase() == "zip") ZipFile(f).use { z -> val e = z.getEntry(entry(f, s.folder) ?: return 0); z.getInputStream(e).use { crc(it, e.size, s) } } else f.inputStream().use { crc(it, f.length(), s) }
        }.getOrDefault(0)
    }
    private fun crc(i: java.io.InputStream, len: Long, s: Sys): Long {
        val c = CRC32(); val b = ByteArray(1 shl 16); var first = true; var order = 0
        while (true) {
            var n = 0; while (n < b.size) { val r = i.read(b, n, b.size - n); if (r < 0) break; n += r }; if (n == 0) break; var o = 0
            if (first) { first = false
                if (s.id == "nes" && n > 16 && b[0] == 'N'.code.toByte() && b[1] == 'E'.code.toByte() && b[2] == 'S'.code.toByte()) o = 16; if (s.id == "snes" && len % 1024 == 512L) o = 512
                if (s.id == "n64") order = when (b[0].toInt() and 255) { 0x37 -> 2; 0x40 -> 4; else -> 0 } }
            if (order == 2) for (k in 0 until n - 1 step 2) { val t = b[k]; b[k] = b[k + 1]; b[k + 1] = t } else if (order == 4) for (k in 0 until n - 3 step 4) { b.reverse(k, k + 4) }
            c.update(b, o, n - o)
        }
        return c.value
    }
    fun clean(n: String): String { val s = n.replace('_', ' ').replace(Regex("\\s*[(\\[][^)\\]]*[)\\]]"), "").replace(Regex("\\s+"), " ").trim(); val m = Regex("^(.*), (The|A|An|Der|Die|Das|Le|La|Les)( - .*)?$").find(s); return (if (m != null) m.groupValues[2] + " " + m.groupValues[1] + m.groupValues[3] else s).ifEmpty { n } }

    private val OWN = setOf("de.dmc.retro", "de.dmc.stream", "de.dmc.remote", "de.dmc.tvos.launcher")
    // ---- Android-Spiele ----------------------------------------------------------------------------------------

    private fun apps(m: MutableMap<String, Game>): Int {
        val pm = App.c.packageManager; val manual = App.prefs.getStringSet("apps", emptySet())!!; var n = 0; val seen = HashSet<String>()
        val l = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }
        for (i in l) {
            val p = i.packageName; if (p in OWN || !(isGame(i) || p in manual)) continue; val id = "app:$p"; seen += id; val o = m[id]; val label = pm.getApplicationLabel(i).toString()
            if (o != null && !o.missing && (o.edited || o.title == label)) continue
            val g = o ?: Game(id, "android").apply { added = System.currentTimeMillis(); n++ }; g.missing = false; if (!g.edited) g.title = label; g.meta = g.meta.coerceAtMost(Meta.VERSION); save(g); m[id] = g
        }
        m.values.filter { it.app && !it.missing && it.id !in seen }.forEach { it.missing = true; save(it) }; return n
    }
    @Suppress("DEPRECATION") fun isGame(i: ApplicationInfo) = i.category == ApplicationInfo.CATEGORY_GAME || i.flags and ApplicationInfo.FLAG_IS_GAME != 0
    fun allApps(): List<Pair<String, String>> { val pm = App.c.packageManager; return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.filter { it.first !in OWN }.sortedBy { it.second.lowercase() } }
    fun manual(p: String, on: Boolean) { val s = App.prefs.getStringSet("apps", emptySet())!!.toMutableSet(); if (on) s += p else s -= p; App.prefs.edit().putStringSet("apps", s).apply(); scan() }

    // ---- Ueberwachung der Ordner ---------------------------------------------------------------------------------

    private val watch = HashMap<String, FileObserver>()
    /** Ein Beobachter je Ordner. Neue Unterordner kommen bei der naechsten Suche dazu. */
    @Suppress("DEPRECATION") fun observe(): Unit = App.bg {
        if (!Dirs.allowed()) return@bg; val dirs = Dirs.roms.walkTopDown().maxDepth(5).filter { it.isDirectory }.take(400).toList() + Dirs.themes
        dirs.filter { it.path !in watch }.forEach { d -> watch[d.path] = object : FileObserver(d.path, CLOSE_WRITE or MOVED_TO or MOVED_FROM or DELETE or CREATE) { override fun onEvent(e: Int, p: String?) { if (p != null && !p.startsWith(".")) { scanSoon(2500); if (e and CREATE != 0 && File(d, p).isDirectory) observe() } } }.also { it.startWatching() } }
    }
}
