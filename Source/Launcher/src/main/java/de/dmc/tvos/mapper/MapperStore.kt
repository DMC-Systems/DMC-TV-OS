package de.dmc.tvos.mapper

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import de.dmc.common.CrashLog
import org.json.JSONObject
import java.io.File

/** Profile als einzelne JSON-Dateien im App-Speicher. Sie bleiben bei Neustart und Update erhalten. */
class MapperStore(private val c: Context) {
    val prefs = prefs(c)
    private val dir = File(c.filesDir, "gamemapper").apply { mkdirs() }
    private var cache: List<Profile>? = null
    val profiles: List<Profile> get() = cache ?: load().also { cache = it }

    private fun load(): List<Profile> {
        if (!prefs.getBoolean("seeded", false)) {
            runCatching { Profile.import(c.assets.open("gamemapper/brawlstars.json").use { it.reader().readText() }).forEach(::write) }.onFailure { CrashLog.add(c, "GameMapper: Vorlage", it) }
            prefs.edit().putBoolean("seeded", true).apply()
        }
        return dir.listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f -> runCatching { Profile.of(JSONObject(f.readText())) }.getOrNull() }.sortedBy { it.name.lowercase() }
    }

    fun get(id: String?) = profiles.firstOrNull { it.id == id }
    fun save(p: Profile): Boolean = runCatching { write(p); cache = null }.onFailure { CrashLog.add(c, "GameMapper: Speichern", it) }.isSuccess
    /** Erst vollstaendig schreiben, dann umbenennen: Ein Stromausfall zerstoert kein Profil. */
    private fun write(p: Profile) {
        val t = File(dir, "${p.id}.tmp"); java.io.FileOutputStream(t).use { it.write(p.json().toString().toByteArray()); it.fd.sync() }
        check(t.renameTo(File(dir, "${p.id}.json")))
    }
    fun delete(p: Profile) { File(dir, "${p.id}.json").delete(); cache = null; if (default == p.id) default = null }
    fun duplicate(p: Profile) = p.copy(id = Profile.newId(), name = unique(p.name)).also(::save)
    fun unique(n: String): String { val names = profiles.map { it.name }; if (n !in names) return n; var i = 2; while ("$n ($i)" in names) i++; return Profile.name("$n ($i)") }

    var default: String? get() = prefs.getString("default", null); set(v) = prefs.edit().putString("default", v).apply()
    fun forApp(app: String) = profiles.filter { it.app == app && app.isNotEmpty() }
    /** Zuletzt fuer diese App gewaehltes Profil, sonst das erste zugeordnete. */
    fun choose(app: String): Profile? = get(prefs.getString("use:$app", null)) ?: forApp(app).firstOrNull()
    fun remember(app: String, p: Profile) = prefs.edit().putString("use:$app", p.id).apply()

    /** Legt die Datei unter Downloads/DMC GameMapper ab. Ergebnis: Dateiname. */
    fun export(l: List<Profile>): String? = runCatching {
        val base = if (l.size == 1) l[0].name else "Alle Profile"
        val name = base.replace(Regex("[^\\p{L}\\p{N} ()_-]"), "_") + ".dmcmap.json"
        val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, "application/json"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/DMC GameMapper") }
        val u = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
        c.contentResolver.openOutputStream(u)!!.use { it.write(Profile.export(l).toByteArray()) }
        name
    }.onFailure { CrashLog.add(c, "GameMapper: Export", it) }.getOrNull()

    /** Vorhandene Profile werden nie ueberschrieben: Importierte erhalten eine neue Kennung. */
    fun import(u: Uri): Int = runCatching {
        val b = c.contentResolver.openInputStream(u)!!.use { it.readNBytesCompat(MAX_FILE + 1) }
        if (b.size > MAX_FILE) return 0
        val l = Profile.import(String(b)); l.count { save(it.copy(id = Profile.newId(), name = unique(it.name))) }
    }.onFailure { CrashLog.add(c, "GameMapper: Import", it) }.getOrDefault(0)
    private fun java.io.InputStream.readNBytesCompat(n: Int): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(8192); while (o.size() < n) { val r = read(b, 0, minOf(b.size, n - o.size())); if (r < 0) break; o.write(b, 0, r) }; return o.toByteArray() }

    var hotkeys: HotkeyConfig
        get() = HotkeyConfig(prefs.getString("hkEdit", "R3")!!, prefs.getString("hkToggle", "L3")!!, prefs.getString("hkA", "L3")!!, prefs.getString("hkB", "R3")!!, prefs.getInt("hkGap", 400), prefs.getInt("hkHold", 2000))
        set(v) = prefs.edit().putString("hkEdit", v.editor).putString("hkToggle", v.toggle).putString("hkA", v.a).putString("hkB", v.b).putInt("hkGap", v.gap).putInt("hkHold", v.hold).apply()

    companion object {
        private const val MAX_FILE = 1_000_000
        fun prefs(c: Context) = c.getSharedPreferences("gamemapper", Context.MODE_PRIVATE)!!
    }
}
