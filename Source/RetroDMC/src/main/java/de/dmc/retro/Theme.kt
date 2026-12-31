package de.dmc.retro

import android.graphics.Color
import android.graphics.Typeface
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/** Aussehen der Oberflaeche. Eingebaute Themes liegen in assets/themes, eigene in RetroDMC/Themes. */
class Theme(val id: String, private val j: JSONObject, val dir: File?) {
    val name: String = j.optString("name", id); val author: String = j.optString("author")
    private fun col(k: String, d: Int) = j.optString(k).takeIf { it.isNotEmpty() }?.let { runCatching { Color.parseColor(it) }.getOrNull() } ?: d
    val bg = col("background", 0xFF101014.toInt()); val bg2 = col("background2", 0xFF1E1E26.toInt()); val text = col("text", Color.WHITE); val dim = col("dim", 0xFFB0B0BA.toInt())
    val accent = col("accent", 0xFFE50914.toInt()); val strip = col("strip", 0xE6FFFFFF.toInt()); val stripText = col("stripText", 0xFF26262B.toInt())
    val panel = col("panel", 0xF21B1B20.toInt()); val sel = col("selection", accent); val selText = col("selectionText", Color.WHITE)
    /** strip = Leiste mit Logos, wheel = grosse Karten, column = senkrecht. */
    val carousel: String = j.optString("carousel", "strip")
    /** detail = Liste mit Beschreibung, grid = Cover-Raster. */
    val list: String = j.optString("list", "detail")
    val motion: String = j.optString("animation", "slide")
    /** art = Konsolenbild, grid = Neonraster, waves = Wellen, dots = Punkte, plain = einfarbig. */
    val backdrop: String = j.optString("backdrop", "art")
    val systemColors = j.optBoolean("systemColors", true); val scanlines = j.optBoolean("scanlines", false); val radius = j.optDouble("radius", 10.0).toFloat(); val upper = j.optBoolean("uppercase", false)
    val title: Typeface = font(j.optString("titleFont")) ?: Typeface.create("sans-serif-black", Typeface.NORMAL)
    val body: Typeface = font(j.optString("font")) ?: Typeface.create("sans-serif-medium", Typeface.NORMAL)
    /** Pixelschriften sind breiter und brauchen kleinere Grade. */
    val titleScale = j.optDouble("titleScale", 1.0).toFloat(); val bodyScale = j.optDouble("fontScale", 1.0).toFloat()
    private fun font(n: String): Typeface? = if (n.isEmpty()) null else runCatching { val f = dir?.let { inside(it, n) }; if (f?.exists() == true) Typeface.createFromFile(f) else Typeface.createFromAsset(App.c.assets, "fonts/$n") }.getOrNull()
    /** Bild aus dem Theme-Ordner, z. B. logos/nes.png oder backgrounds/nes.jpg. */
    fun image(kind: String, sys: String): File? { val d = dir ?: return null; return listOf("$kind/$sys", "$kind/default").flatMap { b -> listOf("png", "jpg", "webp").map { File(d, "$b.$it") } }.firstOrNull { it.exists() } }

    companion object {
        var now = builtin("classic")
        private val BUILTIN = listOf("classic", "arcade", "station", "dark", "switchy")
        private fun inside(d: File, n: String): File? = File(d, n).takeIf { it.canonicalPath.startsWith(d.canonicalPath + File.separator) }
        private fun builtin(id: String) = Theme(id, runCatching { JSONObject(App.c.assets.open("themes/$id.json").use { it.reader().readText() }) }.getOrDefault(JSONObject()), null)
        fun all(): List<Theme> = BUILTIN.map(::builtin) + Dirs.themes.listFiles().orEmpty().filter { File(it, "theme.json").isFile }.sortedBy { it.name }.mapNotNull { d ->
            runCatching { Theme("own:${d.name}", JSONObject(File(d, "theme.json").readText()), d) }.onFailure { App.log("Theme ${d.name}", it) }.getOrNull() }
        fun load() { val id = App.str("theme", "classic"); now = all().firstOrNull { it.id == id } ?: builtin("classic") }
        fun use(x: Theme) { App.set("theme", x.id); now = x }

        /** Entpackt ZIP-Themes aus RetroDMC/Themes. Ergebnis: Anzahl. Nur Bilder, Schriften und JSON, nie ausserhalb des Zielordners. */
        fun install(): Int {
            var n = 0
            Dirs.themes.listFiles { f -> f.extension.lowercase() == "zip" }.orEmpty().forEach { z ->
                runCatching {
                    ZipFile(z).use { zip ->
                        val e = zip.entries().toList(); val main = e.firstOrNull { it.name == "theme.json" || it.name.endsWith("/theme.json") && it.name.count { c -> c == '/' } == 1 } ?: error("theme.json fehlt")
                        val base = main.name.removeSuffix("theme.json"); val out = File(Dirs.themes, z.nameWithoutExtension); check(!out.exists()) { "schon vorhanden" }
                        check(e.sumOf { maxOf(0, it.size) } < 300L shl 20) { "zu gross" }
                        e.filter { !it.isDirectory && it.name.startsWith(base) && it.name.substringAfterLast('.').lowercase() in setOf("json", "png", "jpg", "webp", "ttf", "otf", "txt", "md") }.forEach { x ->
                            val f = inside(out, x.name.removePrefix(base)) ?: error("Pfad"); f.parentFile!!.mkdirs(); zip.getInputStream(x).use { i -> f.outputStream().use(i::copyTo) }
                        }
                    }
                    z.renameTo(File(Dirs.themes, z.name + ".installiert")); n++
                }.onFailure { App.log("Theme ${z.name}", it) }
            }
            return n
        }
    }
}
