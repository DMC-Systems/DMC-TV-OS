package de.dmc.retro

import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.zip.GZIPInputStream

/** Kleiner HTTP-Client. Nur https, mit neutralem Namen und ohne persoenliche Angaben. */
object Http {
    fun open(u: String, wait: Int = 15000): HttpURLConnection { require(u.startsWith("https://")); return (URL(u).openConnection() as HttpURLConnection).apply { connectTimeout = 10000; readTimeout = wait; setRequestProperty("User-Agent", "RetroDMC/1.0 (Android)") } }
    /** null = gibt es nicht. Netzfehler werfen eine Ausnahme, damit es spaeter noch einmal versucht wird. */
    fun get(u: String, max: Int = 12 shl 20, again: Boolean = true): ByteArray? {
        val c = open(u); try { val r = c.responseCode; if (r == 404 || r == 400) return null; if (r == 429 && again) { c.disconnect(); Thread.sleep(((c.getHeaderField("Retry-After")?.toLongOrNull() ?: 15) * 1000).coerceIn(5000, 60000)); return get(u, max, false) }; if (r != 200) error("HTTP $r"); val o = java.io.ByteArrayOutputStream(); c.inputStream.use { i -> val b = ByteArray(1 shl 15); while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); check(o.size() <= max) { "zu gross" } } }; return o.toByteArray() } finally { c.disconnect() }
    }
}

/**
 * Cover und Beschreibungen.
 * Namen, Jahr, Entwickler, Genre: libretro-database (CC BY-SA 4.0), liegt der App bei und funktioniert ohne Internet.
 * Bilder: libretro-thumbnails auf GitHub. Beschreibungen: Wikipedia (CC BY-SA 4.0), Quelle wird angezeigt.
 */
object Meta {
    const val VERSION = 2
    @Volatile var left = 0; private set
    @Volatile private var running = false
    private class Rec(val crc: Long, val name: String, val year: String, val dev: String, val pub: String, val genre: String, val players: String, val rom: String)

    fun start() {
        if (running) return; running = true
        App.net.execute { try { var l = todo(); left = l.size; while (l.isNotEmpty()) { l.groupBy { it.sys }.forEach { (s, g) -> runCatching { database(Systems.of(s), g) }.onFailure { App.log("Metadaten $s", it) } }; Library.changed()
            if (!App.on("covers", true) || !online()) break
            for (g in l) { runCatching { fetch(g); g.meta = VERSION }.onFailure { android.util.Log.w("RetroDMC", "Metadaten ${g.title}: $it"); g.meta = -1 }; Library.save(g); left--; Library.changed() }
            l = todo().filter { it.meta >= 0 } } } finally { running = false; left = 0; Library.changed() } }
    }
    private fun todo() = Library.games.filter { !it.app && !it.missing && it.meta < VERSION }
    /** Fehlversuche ohne Netz werden beim naechsten Start wiederholt. */
    fun retry() { Library.games.filter { it.meta < 0 }.forEach { it.meta = 0 }; start() }
    fun again(g: Game) { g.meta = 0; g.edited = false; g.dbName = ""; g.desc = ""; listOf(g.cover, g.shot, g.bg).forEach(Img::forget); g.cover = ""; g.shot = ""; g.bg = ""; Library.save(g); start() }
    private fun online(): Boolean { val cm = App.c.getSystemService(android.net.ConnectivityManager::class.java); return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }

    fun key(s: String) = java.text.Normalizer.normalize(Library.clean(s), java.text.Normalizer.Form.NFD).lowercase().replace("&", "and").replace(Regex("\\b(the|a|an)\\b"), "").filter { it in 'a'..'z' || it in '0'..'9' }
    private fun rank(n: String) = when { "(Germany" in n || "De)" in n || "De," in n -> 0; "(Europe" in n || "(World" in n -> 1; "(USA" in n -> 2; else -> 4 } + (if (Regex("\\((Beta|Proto|Demo|Sample|Hack|Pirate|Unl|Aftermarket|Virtual)").containsMatchIn(n) || "[" in n) 10 else 0)

    /** Ein Durchlauf durch die Datei einer Konsole fuer alle offenen Spiele, erst nach Pruefsumme, dann nach Namen. */
    private fun database(s: Sys, l: List<Game>) {
        val open = l.filter { it.dbName.isEmpty() && !it.edited }; if (open.isEmpty()) return; val crcs = open.filter { it.crc != 0L }.groupBy { it.crc }; val names = open.groupBy { key(File(it.id).nameWithoutExtension) }; val roms = open.groupBy { File(it.id).name.lowercase() }
        val best = HashMap<Game, Pair<Int, Rec>>(); val others = HashMap<Game, java.util.TreeSet<Pair<Int, String>>>()
        fun offer(g: Game, r: Rec, k: Int) { val o = best[g]; if (o == null || k < o.first) best[g] = k to r }
        GZIPInputStream(App.c.assets.open("meta/${s.id}.bin"), 1 shl 16).bufferedReader().useLines { q -> q.forEach { x -> val f = x.split('\t'); if (f.size < 8) return@forEach; val r = Rec(f[0].toLongOrNull(16) ?: 0, f[1], f[2], f[3], f[4], f[5], f[6], f[7])
            if (r.crc != 0L) crcs[r.crc]?.forEach { offer(it, r, -100 + rank(r.name)) }
            if (s.id == "arcade") roms[r.rom]?.forEach { offer(it, r, -50) } else names[key(r.name)]?.forEach { others.getOrPut(it) { java.util.TreeSet(compareBy({ p -> p.first }, { p -> p.second })) } += rank(r.name) to r.name; offer(it, r, if (r.name == File(it.id).nameWithoutExtension) -50 else rank(r.name) + if (r.dev.isEmpty()) 1 else 0) } } }
        best.forEach { (g, b) -> val r = b.second; others[g]?.let { o -> alts[g.id] = o.map { it.second }.filter { it != r.name }.take(4) }; g.dbName = r.name; g.title = Library.clean(r.name); g.year = r.year; g.dev = r.dev; g.pub = r.pub; g.genre = r.genre; g.players = r.players; g.modes = when { r.players.isEmpty() -> ""; r.players == "1" -> t("Einzelspieler", "Single player"); else -> t("Lokaler Mehrspieler", "Local multiplayer") }; Library.save(g) }
    }
    /** Fassungen aus anderen Regionen, falls es fuer die eigene kein Cover gibt. */
    private val alts = java.util.concurrent.ConcurrentHashMap<String, List<String>>()
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun fetch(g: Game) {
        if (g.dbName.isNotEmpty()) {
            // Zeichen, die in Dateinamen nicht vorkommen, stehen in der Bildersammlung als Unterstrich.
            fun safe(x: String) = x.replace(Regex("[&*/:`<>?\\\\|\"]"), "_")
            val names = (listOf(g.dbName, g.dbName.replace(Regex(" \\((Rev|v)[^)]*\\)"), "")) + alts[g.id].orEmpty()).map(::safe).distinct(); val repo = g.system.repo.replace(' ', '_')
            fun pic(kind: String, tag: String): String { for (name in names) { var file = "$name.png"; repeat(2) {
                val b = Http.get("https://raw.githubusercontent.com/libretro-thumbnails/${enc(repo)}/master/$kind/${enc(file)}") ?: return@repeat
                if (b.size > 100 && b[1] == 'P'.code.toByte()) { val o = File(Dirs.media, "${hash(g.id)}-$tag.png"); o.writeSafe(b); Img.forget(o.path); return o.path }
                // Verweise zwischen Regionen liegen dort als kleine Textdatei mit dem Zielnamen.
                if (b.size < 300) file = String(b).trim().substringAfterLast('/') } }; return "" }
            if (g.cover.isEmpty()) g.cover = pic("Named_Boxarts", "cover"); if (g.shot.isEmpty()) g.shot = pic("Named_Snaps", "shot"); if (g.bg.isEmpty()) g.bg = pic("Named_Titles", "title")
        }
        // Wikipedia bittet um hoechstens eine Anfrage zur Zeit und Pausen dazwischen.
        if (g.desc.isEmpty()) Thread.sleep(600)
        if (g.desc.isEmpty() && g.dbName.isNotEmpty()) wiki(g, if (App.german) "de" else "en") || App.german && wiki(g, "en")
    }
    private fun wiki(g: Game, lang: String): Boolean {
        val q = "\"${g.title}\" ${if (lang == "de") "Computerspiel" else "video game"} ${g.system.name}"
        val b = Http.get("https://$lang.wikipedia.org/w/api.php?action=query&format=json&generator=search&gsrlimit=5&prop=extracts&exintro=1&explaintext=1&exlimit=5&gsrsearch=${enc(q)}") ?: return false
        val p = JSONObject(String(b)).optJSONObject("query")?.optJSONObject("pages") ?: return false; val want = key(g.title)
        val hit = p.keys().asSequence().map(p::getJSONObject).sortedBy { it.optInt("index") }.firstOrNull { val x = it.optString("extract"); key(it.optString("title")) == want && Regex("spiel|game", RegexOption.IGNORE_CASE).containsMatchIn(x.take(700)) } ?: return false
        g.desc = hit.getString("extract").trim().replace(Regex("\n+"), "\n").let { if (it.length > 1500) it.take(1500).substringBeforeLast('.') + "." else it }; g.source = "Wikipedia ($lang): ${hit.getString("title")}, CC BY-SA 4.0"; return g.desc.isNotEmpty()
    }
}
