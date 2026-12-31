package de.dmc.retro

import android.graphics.Bitmap
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Spielstaende eines Spiels. Alles liegt unter RetroDMC/Saves, damit es Updates ueberlebt und im Netzwerk sichtbar ist. */
class Saves(val sys: Sys, val stem: String) {
    val dir = File(Dirs.saves, sys.folder); val sram = File(dir, "$stem.srm"); val states = File(Dirs.saves, "States/${sys.folder}/$stem"); private val backups = File(Dirs.backups, "${sys.folder}/$stem")
    fun slot(n: Int) = File(states, if (n == 0) "auto.state" else "slot$n.state")
    fun shot(n: Int) = File(states, if (n == 0) "auto.png" else "slot$n.png")
    fun used() = (0..SLOTS).filter { slot(it).length() > 0 }
    fun delete(n: Int) { slot(n).delete(); shot(n).delete(); Img.forget(shot(n).path) }
    private fun own() = dir.listFiles { f -> f.isFile && f.name.startsWith("$stem.") && !f.name.endsWith(".tmp") }.orEmpty().toList()
    /** Sichert die normalen Spielstaende vor dem Start, aber nur wenn sie sich seit der letzten Sicherung geaendert haben. Zehn Staende bleiben. */
    fun backup() {
        val l = own(); if (l.isEmpty()) return; val newest = l.maxOf { it.lastModified() }; val old = list(); if (old.isNotEmpty() && old.first().lastModified() >= newest) return
        zip(File(backups, SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date()) + ".zip"), l.map { it to it.name }); list().drop(10).forEach { it.delete() }
    }
    fun list() = backups.listFiles { f -> f.extension == "zip" }.orEmpty().sortedByDescending { it.name }
    /** Der jetzige Stand wird vorher selbst gesichert. Der automatische Schnellspeicherstand passt danach nicht mehr und wird umbenannt. */
    fun restore(z: File) { val l = own(); if (l.isNotEmpty()) zip(File(backups, SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.ROOT).format(Date()) + t("_vor_Wiederherstellung", "_before_restore") + ".zip"), l.map { it to it.name }); unzip(z, dir); slot(0).let { if (it.exists()) it.renameTo(File(states, "auto.state.alt")) } }

    companion object {
        const val SLOTS = 8
        fun of(g: Game) = Saves(g.system, g.stem)
        fun zip(out: File, l: List<Pair<File, String>>) { out.parentFile!!.mkdirs(); val t = File(out.parentFile, out.name + ".tmp"); try { ZipOutputStream(t.outputStream().buffered()).use { z -> l.forEach { (f, n) -> z.putNextEntry(ZipEntry(n).apply { time = f.lastModified() }); f.inputStream().use { it.copyTo(z) }; z.closeEntry() } }; check(t.renameTo(out)) } finally { t.delete() } }
        /** Entpackt nur innerhalb des Ziels. */
        fun unzip(z: File, to: File): Int { var n = 0; val base = to.canonicalPath + File.separator; ZipFile(z).use { q -> check(q.entries().asSequence().sumOf { maxOf(0, it.size) } < to.usableSpace - (64L shl 20)) { t("Zu wenig Speicherplatz", "Not enough storage") }
            q.entries().asSequence().filter { !it.isDirectory }.forEach { e -> val f = File(to, e.name); check(f.canonicalPath.startsWith(base)) { "Pfad: ${e.name}" }; f.parentFile!!.mkdirs(); val x = File(f.parentFile, f.name + ".tmp"); q.getInputStream(e).use { i -> x.outputStream().use(i::copyTo) }; if (e.time > 0) x.setLastModified(e.time); f.delete(); check(x.renameTo(f)); n++ } }; return n }
        /** Alle Spielstaende in eine Datei. */
        fun exportAll(): File { val o = File(Dirs.backups, t("Alle-Spielstaende_", "All-saves_") + SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.ROOT).format(Date()) + ".zip"); zip(o, Dirs.saves.walkTopDown().filter { it.isFile && !it.name.endsWith(".tmp") }.map { it to it.relativeTo(Dirs.saves).path }.toList()); return o }
        fun export(g: Game): File { val s = of(g); val o = File(Dirs.backups, "Export/${g.stem}.zip"); zip(o, s.own().map { it to "save/${it.name}" } + s.states.listFiles().orEmpty().map { it to "states/${it.name}" }); return o }
        fun import(g: Game): Boolean { val z = File(Dirs.backups, "Export/${g.stem}.zip"); if (!z.exists()) return false; val s = of(g); s.backup(); val t = File(App.c.cacheDir, "import").apply { deleteRecursively(); mkdirs() }; unzip(z, t); File(t, "save").listFiles().orEmpty().forEach { it.copyTo(File(s.dir, it.name), true) }; File(t, "states").listFiles().orEmpty().forEach { it.copyTo(File(s.states, it.name), true) }; t.deleteRecursively(); return true }
        fun png(f: File, a: IntArray, max: Int = 480) { val b = Bitmap.createBitmap(a, 2, a[0], a[0], a[1], Bitmap.Config.ARGB_8888); val k = minOf(1f, max.toFloat() / a[0]); val s = if (k < 1) Bitmap.createScaledBitmap(b, max, (a[1] * k).toInt(), true) else b; val o = java.io.ByteArrayOutputStream(); s.compress(Bitmap.CompressFormat.PNG, 90, o); f.writeSafe(o.toByteArray()) }
    }
}
