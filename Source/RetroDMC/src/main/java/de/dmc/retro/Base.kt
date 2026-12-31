package de.dmc.retro

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import android.os.Handler
import android.os.Looper
import de.dmc.common.CrashLog
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/** Texte stehen zweisprachig direkt an ihrer Stelle: So kann keine Uebersetzung fehlen. */
fun t(de: String, en: String) = if (App.german) de else en

@SuppressLint("StaticFieldLeak") // Nur der Anwendungskontext
object App {
    lateinit var c: Context; private set
    lateinit var prefs: SharedPreferences; private set
    val main = Handler(Looper.getMainLooper())
    /** Ein Faden fuer Bibliothek und Dateien, mehrere fuer Bilder und Netz. */
    val work = Executors.newSingleThreadExecutor { Thread(it, "retro-work").apply { priority = 3 } }!!
    val net = Executors.newFixedThreadPool(3) { Thread(it, "retro-net").apply { priority = 2 } }!!
    var german = true; private set

    fun init(x: Context) {
        if (!::c.isInitialized) { c = x.applicationContext; prefs = c.getSharedPreferences("retro", Context.MODE_PRIVATE); CrashLog.install(c) }
        lang()
    }
    fun lang() { german = when (prefs.getString("lang", "auto")) { "de" -> true; "en" -> false; else -> Locale.getDefault().language == "de" } }
    fun log(what: String, e: Throwable) { android.util.Log.w("RetroDMC", what, e); CrashLog.add(c, what, e) }
    fun ui(f: () -> Unit) { main.post(f) }
    fun bg(f: () -> Unit) { work.execute { runCatching(f).onFailure { log("Hintergrund", it) } } }
    fun str(k: String, d: String = "") = prefs.getString(k, d)!!
    fun int(k: String, d: Int = 0) = prefs.getInt(k, d)
    fun on(k: String, d: Boolean = false) = prefs.getBoolean(k, d)
    fun set(k: String, v: Any?) = prefs.edit().apply { when (v) { null -> remove(k); is String -> putString(k, v); is Int -> putInt(k, v); is Boolean -> putBoolean(k, v); is Long -> putLong(k, v); else -> error(k) } }.apply()
}

/** Ordner im gemeinsamen Speicher. Sie gehoeren dem Benutzer und bleiben bei Updates und Deinstallation liegen. */
object Dirs {
    val root = File(Environment.getExternalStorageDirectory(), "RetroDMC")
    val roms = File(root, "ROMs"); val bios = File(root, "BIOS"); val saves = File(root, "Saves"); val backups = File(root, "Backups"); val themes = File(root, "Themes"); val shots = File(root, "Screenshots")
    val media get() = File(App.c.filesDir, "media").apply { mkdirs() }
    fun allowed() = android.os.Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
    /** Legt fehlende Ordner an. Vorhandenes bleibt unangetastet. */
    fun create(): Boolean {
        if (!allowed()) return false
        (Systems.folders.map { File(roms, it) } + listOf(bios, saves, backups, themes, shots)).forEach { it.mkdirs() }
        File(root, ".nomedia").runCatching { if (!exists()) createNewFile() }
        return roms.isDirectory
    }
}

fun File.writeSafe(b: ByteArray) {
    parentFile?.mkdirs(); val t = File(parentFile, "$name.tmp"); java.io.FileOutputStream(t).use { it.write(b); it.fd.sync() }; if (!t.renameTo(this)) { delete(); check(t.renameTo(this)) { "Schreiben: $name" } }
}
fun size(b: Long) = when { b >= 1L shl 30 -> "%.1f GB".format(b / 1073741824.0); b >= 1L shl 20 -> "%.1f MB".format(b / 1048576.0); b >= 1024 -> "${b / 1024} KB"; else -> "$b B" }
fun span(s: Long) = when { s >= 3600 -> "${s / 3600} h ${s % 3600 / 60} min"; s >= 60 -> "${s / 60} min"; else -> "$s s" }
fun day(ms: Long): String = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, if (App.german) Locale.GERMANY else Locale.UK).format(ms)
fun hash(s: String) = java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).take(10).joinToString("") { "%02x".format(it) }

/**
 * Einstellungen fuer Bild, Tasten und Emulator in drei Ebenen: Spiel, Konsole, allgemein. Der speziellste Wert gewinnt.
 * Als einzelne Dateien, weil Spiele in einem eigenen Prozess laufen.
 */
class Conf(private val name: String, private val parent: Conf? = null) {
    private val f get() = File(App.c.filesDir, "conf/$name.json")
    private var j = read()
    private fun read() = runCatching { JSONObject(f.readText()) }.getOrDefault(JSONObject())
    fun reload(): Conf { j = read(); parent?.reload(); return this }
    fun own(k: String): String? = if (j.has(k)) j.getString(k) else null
    fun get(k: String): String? = own(k) ?: parent?.get(k)
    fun get(k: String, d: String) = get(k) ?: d
    fun int(k: String, d: Int) = get(k)?.toIntOrNull() ?: d
    fun on(k: String, d: Boolean) = get(k)?.let { it == "1" } ?: d
    fun set(k: String, v: String?) { if (v == null) j.remove(k) else j.put(k, v); f.writeSafe(j.toString().toByteArray()) }
    fun clear() { j = JSONObject(); f.delete() }
    /** Alle Werte mit diesem Anfang, Ebenen zusammengefuehrt. */
    fun all(prefix: String): Map<String, String> = (parent?.all(prefix) ?: emptyMap()) + j.keys().asSequence().filter { it.startsWith(prefix) }.associate { it.removePrefix(prefix) to j.getString(it) }
    companion object {
        fun global() = Conf("all")
        fun system(s: String) = Conf("sys-$s", global())
        fun game(g: String, s: String) = Conf("game-${hash(g)}", system(s))
    }
}
