package de.dmc.retro

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION
import android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION
import android.view.KeyEvent
import android.view.MotionEvent
import de.dmc.common.DmcActivity
import de.dmc.common.LogoView
import de.dmc.common.Ui
import org.json.JSONObject
import java.io.File

/** Hauptfenster von RetroDMC. */
class RetroActivity : DmcActivity() {
    private lateinit var stage0: Stage; val stage get() = stage0; private lateinit var input: UiInput; private lateinit var home: HomeScreen; private val sound = Blip()
    private val packages = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = Library.scanSoon(800) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); App.init(this); intent.getStringExtra("keys")?.let { App.set("keys", it) }; PadIn.load(); Img.motion = App.on("motion", true); if (Dirs.allowed()) Dirs.create(); Theme.load()
        stage0 = Stage(this); input = UiInput(stage); home = HomeScreen(this); setContentView(stage); stage.requestFocus(); Ui.immersive(window); stage.onSound = { if (App.on("sounds", true)) sound.play(it) }
        stage.push(home); if (App.on("splash", true) && b == null) stage.push(Splash())
        Library.listener = { home.reload(); (stage.top as? ListScreen)?.reload(); (stage.top as? MenuScreen)?.refresh(); stage.postInvalidateOnAnimation() }
        Library.onNew = { n -> if (n > 0) stage.say(if (n == 1) t("1 neues Spiel gefunden", "1 new game found") else t("$n neue Spiele gefunden", "$n new games found")) }
        App.bg { Library.load(); recover() }; Library.scan(); Library.observe()
        registerReceiver(packages, IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addAction(Intent.ACTION_PACKAGE_REMOVED); addDataScheme("package") }); if (App.on("share")) ShareService.apply(this)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); i.getStringExtra("keys")?.let { App.set("keys", it); PadIn.load(); input.reset() } }
    override fun onDestroy() { runCatching { unregisterReceiver(packages) }; Library.listener = null; Library.onNew = null; super.onDestroy() }
    override fun onResume() { super.onResume(); Ui.immersive(window); input.reset(); stage.requestFocus(); if (Dirs.allowed() && !had) { had = true; Library.scan(); Library.observe() } else Library.scanSoon(400); returned(); clock.run() }
    private var had = Dirs.allowed()
    override fun onPause() { stage.removeCallbacks(clock); input.reset(); super.onPause() }
    /** Uhr und Akku in der Statuszeile auffrischen. */
    private val clock = object : Runnable { override fun run() { stage.postInvalidateOnAnimation(); stage.postDelayed(this, 20000) } }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean = if (e.keyCode in listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)) super.dispatchKeyEvent(e) else input.key(e) || super.dispatchKeyEvent(e)
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean = input.motion(e) || super.dispatchGenericMotionEvent(e)
    override fun onRemoteKey(code: Int): Boolean { if (code != KeyEvent.KEYCODE_MENU) return false; stage.press(Key.START); return true }

    fun askStorage() { val i = Intent(ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")); runCatching { startActivity(i) }.recoverCatching { startActivity(Intent(ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }.onFailure { stage.say(t("Android-Einstellungen, Apps, RetroDMC, Zugriff auf alle Dateien", "Android settings, Apps, RetroDMC, All files access")) } }
    fun mainMenu() = Settings.main(this)
    /** Laengere Arbeit im Hintergrund, Ergebnis als Hinweis. */
    fun job(what: String, f: () -> String) { stage.say(what); App.net.execute { val r = runCatching(f).onFailure { App.log(what, it) }; App.ui { stage.say(r.getOrElse { t("Fehlgeschlagen: ", "Failed: ") + it.message }); (stage.top as? MenuScreen)?.refresh() } } }

    // ---- Spiele starten -----------------------------------------------------------------------------------------------

    fun play(g: Game) {
        if (g.app) return app(g); if (!g.file.exists()) { stage.say(t("Die Datei fehlt", "The file is missing")); Library.scan(); return }
        val b = g.system.missingBios(); if (b.isNotEmpty()) return stage.info(t("BIOS fehlt", "BIOS missing"), t("${g.system.name} braucht ${b[0].names.joinToString(" oder ")} im Ordner RetroDMC/BIOS.", "${g.system.name} needs ${b[0].names.joinToString(" or ")} in RetroDMC/BIOS."))
        val s = Saves.of(g); val auto = s.slot(0); when { !auto.exists() -> start(g, null); App.str("resume", "ask") == "yes" -> start(g, 0); App.str("resume", "ask") == "no" -> start(g, null)
            else -> stage.push(MenuScreen(g.title) { listOf(Row(t("Weiterspielen", "Continue"), { "\u0000" + day(auto.lastModified()) }, image = s.shot(0).path) { stage.pop(); start(g, 0) }, Row(t("Neu starten", "Start fresh")) { stage.pop(); start(g, null) }) }) }
    }
    @Suppress("DEPRECATION") private fun start(g: Game, state: Int?) { startActivityForResult(PlayerActivity.intent(this, g, state), 7); if (!Img.motion) overridePendingTransition(0, 0) }
    @Deprecated("") override fun onActivityResult(r: Int, code: Int, d: Intent?) { @Suppress("DEPRECATION") super.onActivityResult(r, code, d); if (r != 7) return; if (d != null) { File(filesDir, "running.json").delete(); Library.played(d.getStringExtra("id")!!, d.getLongExtra("start", 0), d.getLongExtra("secs", 0)) } else recover(true) }
    /** Der Emulator ist abgestuerzt oder wurde von Android beendet: Spielzeit trotzdem zaehlen und Bescheid geben. */
    private fun recover(now: Boolean = false) { val f = File(filesDir, "running.json"); if (!f.exists()) return; val j = runCatching { JSONObject(f.readText()) }.getOrNull(); if (!now && j != null && File("/proc/${j.optInt("pid")}").exists()) return; f.delete(); if (j == null) return; Library.played(j.getString("id"), j.getLong("start"), j.getLong("secs")); App.ui { stage.say(t("Das Spiel wurde unerwartet beendet", "The game ended unexpectedly")) } }

    private var running: Pair<String, Long>? = null
    private fun app(g: Game) {
        val i = packageManager.getLaunchIntentForPackage(g.pkg) ?: return stage.say(t("Dieses Spiel lässt sich nicht starten", "This game cannot be started")); running = g.id to System.currentTimeMillis()
        // Ohne eigene Aufgabe: Beendet sich das Spiel, liegt RetroDMC direkt darunter.
        i.flags = 0; runCatching { startActivity(i) }.onFailure { running = null; stage.say(it.message.orEmpty()) }
    }
    /** Spielzeit von Android-Spielen aus der Nutzungsstatistik des Systems. Ohne deren Freigabe zaehlt nur der Start. */
    private fun returned() { val (id, start) = running ?: return; running = null; if (System.currentTimeMillis() - start < 1500) return; Library.played(id, start, if (usage()) front(id.removePrefix("app:"), start) else 0) }
    fun usage() = getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    private fun front(p: String, from: Long): Long { val q = getSystemService(UsageStatsManager::class.java).queryEvents(from - 1000, System.currentTimeMillis()); val e = UsageEvents.Event(); var on = 0L; var sum = 0L; while (q.hasNextEvent()) { q.getNextEvent(e); if (e.packageName != p) continue; if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) { if (on == 0L) on = e.timeStamp } else if (e.eventType == UsageEvents.Event.ACTIVITY_PAUSED && on > 0) { sum += e.timeStamp - on; on = 0 } }; return sum / 1000 }

    // ---- Key Mapper des DMC-Launchers --------------------------------------------------------------------------------------

    private fun mapIntent() = Intent("de.dmc.action.MAP_GAME").setPackage("de.dmc.tvos.launcher")
    fun mapper() = mapIntent().resolveActivity(packageManager) != null
    fun openMapper(g: Game) { runCatching { startActivity(mapIntent().putExtra("app", g.pkg)); running = g.id to System.currentTimeMillis() }.onFailure { stage.say(t("Der GameMapper von DMC TV OS ist nicht erreichbar", "The DMC TV OS GameMapper is not available")) } }

    // ---- Menue eines Spiels --------------------------------------------------------------------------------------------------

    fun gameMenu(g: Game): MenuScreen { val s = stage; val c = if (g.app) null else Conf.game(g.id, g.sys); val sv = if (g.app) null else Saves.of(g)
        return MenuScreen(g.title) { listOfNotNull(
            Row(t("Spielen", "Play")) { s.pop(); play(g) },
            if (sv != null && sv.used().isNotEmpty()) Row(t("Spielstand laden", "Load state"), { "${sv.used().size}" }, ">") { s.push(MenuScreen(t("Spielstand laden", "Load state"), wide = true) { sv.used().map { n -> Row(if (n == 0) t("Automatisch", "Automatic") else t("Platz $n", "Slot $n"), { "\u0000" + day(sv.slot(n).lastModified()) }, image = sv.shot(n).path) { s.popTo(s.depth - 2); start(g, n) } } }) } else null,
            Row(if (g.fav) t("Aus Favoriten entfernen", "Remove from favourites") else t("Zu Favoriten", "Add to favourites")) { g.fav = !g.fav; App.bg { Library.save(g) }; s.pop(); home.reload() },
            if (g.app && mapper()) Row(t("Key Mapper öffnen", "Open key mapper"), info = t("Startet das Spiel und öffnet darüber den GameMapper von DMC TV OS.", "Starts the game and opens the DMC TV OS GameMapper on top.")) { s.pop(); openMapper(g) } else null,
            if (c != null) Row(t("Bild und Ton", "Picture and sound"), info = ">") { s.push(Settings.picture(c, g.system) {}) } else null, if (c != null) Row(t("Leistung", "Performance"), info = ">") { s.push(Settings.performance(s, c, g.system) {}) } else null,
            if (sv != null) Row(t("Spielstand-Sicherungen", "Save backups"), { "${sv.list().size}" }, ">") { s.push(backups(g, sv)) } else null,
            Row(t("Angaben bearbeiten", "Edit details"), info = ">") { s.push(edit(g)) }, if (!g.app) Row(t("Cover und Angaben neu suchen", "Search cover and details again")) { s.pop(); Meta.again(g); s.say(t("Suche läuft", "Searching")) } else null,
            Row(t("Ausblenden", "Hide"), info = t("Wieder einblenden: Einstellungen, ROMs und BIOS.", "Show again: Settings, ROMs and BIOS.")) { g.hidden = true; App.bg { Library.save(g) }; s.pop(); home.reload() },
            if (!g.app) Row(t("Spieldatei löschen", "Delete game file")) { s.ask(t("Spieldatei endgültig löschen?", "Delete game file permanently?"), g.id + "\n" + t("Spielstände bleiben erhalten.", "Saves are kept."), t("Löschen", "Delete")) { s.pop(); g.file.delete(); Library.scan() } } else null,
            Row(t("Info", "Info"), { if (g.plays > 0) "${span(g.secs)}, ${g.plays}×" else t("Noch nicht gespielt", "Not played yet") }, if (g.app) g.pkg else "${g.id} · ${size(g.size)}" + (if (g.dbName.isNotEmpty()) " · ${g.dbName}" else ""), side = {})) } }
    private fun edit(g: Game): MenuScreen { fun f(l: String, get: () -> String, set: (String) -> Unit) = Row(l, { get().take(60) }) { stage.push(KeyboardScreen(l, get()) { v -> if (v.isNotBlank() || get().isNotEmpty()) { set(v.trim()); g.edited = true; App.bg { Library.save(g) } } }) }
        return MenuScreen(t("Angaben bearbeiten", "Edit details"), if (g.app) "" else t("Eigenes Cover: Bild als PNG oder JPG mit gleichem Namen neben die Spieldatei legen und hier übernehmen.", "Own cover: place a PNG or JPG with the same name next to the game file and apply it here.")) { listOfNotNull(f(t("Titel", "Title"), { g.title }) { if (it.isNotEmpty()) g.title = it }, f(t("Jahr", "Year"), { g.year }) { g.year = it }, f(t("Entwickler", "Developer"), { g.dev }) { g.dev = it }, f("Publisher", { g.pub }) { g.pub = it }, f("Genre", { g.genre }) { g.genre = it }, f(t("Spieler", "Players"), { g.players }) { g.players = it }, f(t("Beschreibung", "Description"), { g.desc }) { g.desc = it; g.source = "" },
            if (g.app) null else Row(t("Eigenes Cover übernehmen", "Apply own cover")) { val p = listOf("png", "jpg", "jpeg").map { File(g.file.parentFile, "${g.file.nameWithoutExtension}.$it") }.firstOrNull { it.exists() }; if (p == null) stage.say(t("Kein Bild neben der Spieldatei gefunden", "No picture found next to the game file")) else { g.cover = p.path; g.edited = true; App.bg { Library.save(g) }; Img.forget(p.path); stage.say(t("Übernommen", "Applied")) } }) } }
    private fun backups(g: Game, sv: Saves) = MenuScreen(t("Spielstand-Sicherungen", "Save backups"), t("Normale Spielstände, vor jedem Start gesichert.", "Regular saves, backed up before each start.")) { sv.list().map { z -> Row(z.nameWithoutExtension.replace('_', ' '), { size(z.length()) }) { stage.ask(t("Diesen Stand wiederherstellen?", "Restore this version?"), t("Der jetzige Stand wird vorher gesichert.", "The current version is backed up first."), t("Wiederherstellen", "Restore")) { job("…") { sv.restore(z); t("Wiederhergestellt", "Restored") } } } } +
        Row(t("Exportieren", "Export"), info = "RetroDMC/Backups/Export") { job("…") { "Backups/Export/" + Saves.export(g).name } } + Row(t("Importieren", "Import"), info = t("Liest Backups/Export/${g.stem}.zip ein.", "Reads Backups/Export/${g.stem}.zip.")) { stage.ask(t("Spielstand importieren?", "Import save?"), t("Vorhandene Stände mit gleichem Namen werden ersetzt. Der normale Stand wird vorher gesichert.", "Existing saves with the same name are replaced. The regular save is backed up first."), t("Importieren", "Import")) { job("…") { if (Saves.import(g)) t("Importiert", "Imported") else t("Keine Exportdatei gefunden", "No export file found") } } } }
}

/** Startbild. */
class Splash : Screen() {
    private var a = 0f; private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun step(dt: Float): Boolean { a += dt; if (a > 2f && stage.top === this) close(); return true }
    override fun draw(g: Gfx) {
        g.rect(0f, 0f, g.w, g.h, 0xFF0A0A0C.toInt()); val k = (a / .55f).coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) }; val s = 150f; val cx = g.w / 2; g.c.save(); g.c.translate(cx - 300 + (1 - k) * -140, g.h / 2 - s / 2 - 20); LogoView.draw(g.c, p, 0f, 0f, s, Color.WHITE.alpha(k), Ui.RED.alpha(k), ((a - .3f) / .4f).coerceIn(0f, 1f)); g.c.restore()
        g.p.typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.NORMAL); g.p.textSize = 74f; g.p.color = Color.WHITE.alpha(((a - .25f) / .4f).coerceIn(0f, 1f)); g.c.drawText("Retro", cx - 120, g.h / 2 + 6, g.p); val w = g.p.measureText("Retro"); g.p.color = Ui.RED.alpha(((a - .4f) / .4f).coerceIn(0f, 1f)); g.c.drawText("DMC", cx - 120 + w, g.h / 2 + 6, g.p)
        val b = ((a - .5f) / 1.1f).coerceIn(0f, 1f); listOf(0xFFE50914, 0xFFF2B705, 0xFF52B788, 0xFF4C8DE8).forEachIndexed { i, c -> g.rect(cx - 118 + i * 98, g.h / 2 + 34, 92 * (b * 4 - i).coerceIn(0f, 1f), 7f, c.toInt()) }
    }
    override fun key(k: Key, repeat: Boolean) { if (a > .3f) close() }
    override fun tap(x: Float, y: Float) = close()
}

/** Drei kurze, selbst erzeugte Klickgeraeusche. */
class Blip {
    private val l = listOf(880.0 to .025, 1320.0 to .05, 560.0 to .045).map { (f, len) -> runCatching {
        val n = (44100 * len).toInt(); val b = ShortArray(n) { (kotlin.math.sin(it * 2 * Math.PI * f / 44100) * 5200 * (1 - it.toDouble() / n)).toInt().toShort() }
        android.media.AudioTrack.Builder().setAudioAttributes(android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build()).setAudioFormat(android.media.AudioFormat.Builder().setSampleRate(44100).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT).setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(n * 2).setTransferMode(android.media.AudioTrack.MODE_STATIC).build().also { it.write(b, 0, n) } }.getOrNull() }
    fun play(i: Int) { val a = l[i] ?: return; runCatching { if (a.playState == android.media.AudioTrack.PLAYSTATE_PLAYING) a.stop(); a.reloadStaticData(); a.play() } }
}
