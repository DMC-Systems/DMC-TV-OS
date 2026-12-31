package de.dmc.retro

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.BatteryManager
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import de.dmc.common.DmcActivity
import de.dmc.common.Ui
import org.json.JSONObject
import java.io.File
import java.util.EnumSet
import java.util.zip.ZipFile

/** Fuehrt ein Spiel aus, in einem eigenen Prozess: Stuerzt ein Emulator ab, bleibt RetroDMC offen. */
class PlayerActivity : DmcActivity(), SurfaceHolder.Callback, Core.Listener {
    private lateinit var id: String; private lateinit var name: String; private lateinit var sys: Sys; private lateinit var saves: Saves; private lateinit var conf: Conf
    private lateinit var stage: Stage; private lateinit var ui: UiInput; private lateinit var view: SurfaceView; private lateinit var over: Overlay
    private val pads = HashMap<Int, PadIn>(); private val ports = HashMap<Int, Int>(); private val map = HashMap<B, Int>(); private var turbo = EnumSet.noneOf(B::class.java); private var combo = setOf(B.L1, B.R1, B.SELECT)
    private var states = false; private var disks = 0; private var ready = false; private var ended = false; private var speed = 1; private val began = System.currentTimeMillis(); private var secs = 0L; private var since = 0L; private var slot = 1; private var noSave = false
    private var cx = -1f; private var cy = -1f; private var press = false; private var turboOn = false
    private val menu get() = stage.depth > 0
    private val note get() = File(filesDir, "running.json")

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); App.init(this); PadIn.load(); Theme.load(); Img.motion = App.on("motion", true)
        id = intent.getStringExtra("id")!!; sys = Systems.of(intent.getStringExtra("sys")!!); name = intent.getStringExtra("title")!!; saves = Saves(sys, intent.getStringExtra("stem")!!); conf = Conf.game(id, sys.id); slot = conf.int("slot", 1)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); volumeControlStream = android.media.AudioManager.STREAM_MUSIC
        view = SurfaceView(this); view.holder.addCallback(this); stage = Stage(this, true); ui = UiInput(stage); over = Overlay(this); stage.onSound = { }
        setContentView(FrameLayout(this).apply { setBackgroundColor(Color.BLACK); addView(view, -1, -1); addView(over, -1, -1); addView(stage, -1, -1) }); stage.requestFocus(); Ui.immersive(window)
        apply(); Core.listener = this; over.hint = t("Lädt …", "Loading …"); launch()
    }

    // ---- Start --------------------------------------------------------------------------------------------------

    private fun launch() = Thread({
        val err = runCatching {
            saves.backup(); saves.dir.mkdirs(); saves.states.mkdirs()
            val own = File(filesDir, "system"); listOf("ppsspp", "dolphin").forEach { if (sys.core == it) unpack(it, own) }
            var f = File(intent.getStringExtra("path")!!); if (f.extension.lowercase() == "zip" && sys.id != "arcade") f = extract(f)
            val opts = (sys.opts + conf.all("opt:")).flatMap { listOf(it.key, it.value) }.toTypedArray(); val st = intent.getStringExtra("state")
            Core.run("libcore_${sys.core}.so", f.path, true, if (own.isDirectory && sys.core in listOf("ppsspp", "dolphin")) own.path else Dirs.bios.path, saves.dir.path, own.path, saves.sram.path, opts, st)
        }.getOrElse { App.log("Spielstart ${sys.id}", it); it.message ?: it.toString() }
        runOnUiThread { if (err != null && !ended) failed(err) else done() }
    }, "retro-emu").start()

    private fun failed(e: String) {
        over.hint = ""; val s = if (e == "GL") t("Dieser Emulator braucht OpenGL ES 3.2. Das bietet die Grafik dieses Geräts nicht.", "This emulator needs OpenGL ES 3.2, which this device does not offer.") else if (e != "LOAD") e else if (sys.missingBios().isNotEmpty()) t("Es fehlt ein BIOS: ", "A BIOS is missing: ") + sys.missingBios().joinToString { it.names.first() } else t("Der Emulator kann diese Datei nicht laden. Mögliche Gründe: Die Datei ist beschädigt, verschlüsselt oder gehört zu einer anderen Konsole.", "The emulator cannot load this file. It may be damaged, encrypted or belong to another console.") + (if (sys.id == "arcade") t(" Arcade-Spiele müssen zur FBNeo-Version passen.", " Arcade games must match the FBNeo version.") else "")
        ready = false; stage.push(MenuScreen(t("Spiel startet nicht", "Game does not start"), s, onBack = ::done) { listOf(Row("OK") { done() }) })
    }
    /** Beigaben der Emulatoren (Schriften, Shader) einmal je App-Version auspacken. */
    private fun unpack(n: String, to: File) {
        val mark = File(to, "$n.ok"); val v = packageManager.getPackageInfo(packageName, 0).lastUpdateTime.toString(); if (mark.exists() && mark.readText() == v) return; to.mkdirs()
        val z = File(cacheDir, "$n.zip"); assets.open("sys/$n.zip").use { i -> z.outputStream().use(i::copyTo) }; Saves.unzip(z, to); z.delete(); mark.writeText(v)
    }
    private fun extract(z: File): File {
        val d = File(cacheDir, "game"); val e = Library.entry(z, sys.folder) ?: error(t("Im ZIP ist kein passendes Spiel", "No matching game inside the ZIP")); val f = File(d, z.nameWithoutExtension + "." + e.substringAfterLast('.')); d.deleteRecursively(); d.mkdirs()
        ZipFile(z).use { q -> val x = q.getEntry(e); check(x.size < d.usableSpace - (64L shl 20)) { t("Zu wenig Speicherplatz", "Not enough storage") }; q.getInputStream(x).use { i -> f.outputStream().use(i::copyTo) } }; return f
    }
    override fun ready(states: Boolean, disks: Int) = runOnUiThread {
        this.states = states; this.disks = disks; ready = true; over.hint = ""; since = SystemClock.elapsedRealtime(); beat(); if (App.on("comboHint", true)) { over.say(t("Menü: ", "Menu: ") + comboText(), 4500) }
    }
    override fun message(s: String, ms: Int) = runOnUiThread { when (s) { "\u0001" -> over.say(t("Fortgesetzt", "Resumed"), 2000); "\u0002" -> over.say(t("Der Schnellspeicherstand passt nicht mehr. Das Spiel startet von vorn, der alte Stand bleibt erhalten.", "The quick save no longer fits. The game starts fresh, the old state is kept."), 6000).also { noSave = true }; else -> if (s.isNotBlank() && App.on("coreMessages", false)) over.say(s, ms.coerceIn(1500, 6000)) } }

    // ---- Anzeige --------------------------------------------------------------------------------------------------

    @Suppress("DEPRECATION") override fun surfaceCreated(h: SurfaceHolder) { val hz = windowManager.defaultDisplay.refreshRate; if (android.os.Build.VERSION.SDK_INT >= 30) runCatching { h.surface.setFrameRate(60f, android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE) }; Core.surface(h.surface, hz); if (ready && menu) Core.redraw() }
    override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) { if (ready && menu) Core.redraw() }
    override fun surfaceDestroyed(h: SurfaceHolder) = Core.surface(null, 0f)
    private fun apply() {
        conf.reload(); Core.video(conf.int("shader", if (sys.stick) 1 else 2), conf.int("aspect", 0), conf.on("integer", false), if (conf.on("vsync", true)) 1 else 0, speed, conf.int("skip", 0), conf.int("volume", 100), if (conf.on("limit", true)) 1 else 0)
        map.clear(); turbo.clear(); B.entries.forEach { b -> map[b] = conf.get("map:${b.name}")?.toIntOrNull() ?: RETRO.getValue(b); if (conf.on("turbo:${b.name}", false)) turbo += b }
        combo = COMBOS.firstOrNull { it.first == App.str("combo", COMBOS[0].first) }?.second ?: COMBOS[0].second; over.show = conf.on("overlay", App.on("overlay", false))
    }

    // ---- Eingaben ---------------------------------------------------------------------------------------------------

    private fun pad(i: Int) = pads[i] ?: InputDevice.getDevice(i)?.takeIf(PadIn::isPad)?.let { d -> PadIn(d).also { pads[i] = it } }
    /** Wer zuerst drueckt, ist Spieler 1. Danach bekommt jeder weitere Controller den naechsten freien Platz. */
    private fun port(p: PadIn): Int { ports.keys.retainAll { InputDevice.getDevice(it) != null }; return ports.getOrPut(p.id) { val n = (0..7).first { it !in ports.values }; if (n > 0) over.say(t("Spieler ${n + 1}: ${p.name}", "Player ${n + 1}: ${p.name}"), 2500); n } }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode in listOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_HOME)) return super.dispatchKeyEvent(e)
        if (menu) return ui.key(e) || super.dispatchKeyEvent(e)
        val down = e.action == KeyEvent.ACTION_DOWN; val p = pad(e.deviceId)
        if (p != null) { val b = p.button(e.keyCode) ?: return true; if (e.repeatCount > 0) return true; p.key(b, down); check(p); return true }
        // Tastatur: Pfeile, Y X A S, Q W, Eingabe, Umschalt. Esc oder Zurueck oeffnet das Menue.
        if (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_ESCAPE || e.keyCode == KeyEvent.KEYCODE_MENU) { if (!down) openMenu(); return true }
        val b = KEYS[e.keyCode] ?: return super.dispatchKeyEvent(e); if (down) keyboard += b else keyboard -= b; push(0, keyboard, FloatArray(4), 0f, 0f); return true
    }
    private val keyboard = EnumSet.noneOf(B::class.java)
    override fun onGenericMotionEvent(e: MotionEvent): Boolean { if (menu) return ui.motion(e) || super.onGenericMotionEvent(e); if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK)) return super.onGenericMotionEvent(e); val p = pad(e.deviceId) ?: return false; p.motion(e); check(p); return true }
    override fun onRemoteKey(code: Int): Boolean { if (code == KeyEvent.KEYCODE_MENU && !menu) { openMenu(); return true }; return super.onRemoteKey(code) }
    private fun check(p: PadIn) { val x = p.pressed; if (x.containsAll(combo)) { openMenu(); return }; if (sys.pointer) cursor(p); push(port(p), x, p.axis, p.l2, p.r2) }
    private fun push(port: Int, x: Set<B>, a: FloatArray, l2: Float, r2: Float) {
        var m = 0; for (b in x) { if (b in turbo && !turboOn) continue; val r = map[b]!!; if (r in 0..15) m = m or (1 shl r) }; if (turbo.isNotEmpty() && x.any { it in turbo } && !tick) { tick = true; stage.postDelayed(::turboTick, 50) }
        // Konsolen ohne Stick: Der linke Stick wirkt als Steuerkreuz.
        if (conf.on("stickpad", !sys.stick)) { if (a[0] < -.5f) m = m or (1 shl 6); if (a[0] > .5f) m = m or (1 shl 7); if (a[1] < -.5f) m = m or (1 shl 4); if (a[1] > .5f) m = m or (1 shl 5) }
        fun s(v: Float) = (v * 32767).toInt().coerceIn(-32767, 32767)
        val right = !sys.pointer; Core.input(port, m, s(a[0]), s(a[1]), if (right) s(a[2]) else 0, if (right) s(a[3]) else 0, s(l2), s(r2))
    }
    private var tick = false
    private fun turboTick() { tick = false; turboOn = !turboOn; if (menu) return; pads.values.forEach { p -> if (p.pressed.any { it in turbo }) push(port(p), p.pressed, p.axis, p.l2, p.r2) } }
    /** Touchscreen von DS und 3DS im Dock: rechter Stick bewegt einen Zeiger, R3 tippt. */
    private var moving = false
    private fun cursor(p: PadIn) { if (cx < 0) { cx = view.width * .5f; cy = view.height * .75f }; val now = B.R3 in p.pressed; if (now != press) { press = now; Core.touch(cx, cy, now) }; if ((p.axis[2] != 0f || p.axis[3] != 0f) && !moving) { moving = true; over.cursorAt = SystemClock.elapsedRealtime(); move(p) } }
    private fun move(p: PadIn) { if (menu || p.axis[2] == 0f && p.axis[3] == 0f) { moving = false; return }; val v = view.height / 70f; cx = (cx + p.axis[2] * v).coerceIn(0f, view.width.toFloat()); cy = (cy + p.axis[3] * v).coerceIn(0f, view.height.toFloat()); over.cursorAt = SystemClock.elapsedRealtime(); Core.touch(cx, cy, press); over.postInvalidateOnAnimation(); stage.postOnAnimation { move(p) } }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (menu || !ready) return super.dispatchTouchEvent(e)
        if (e.pointerCount == 3 && e.actionMasked == MotionEvent.ACTION_POINTER_DOWN) { Core.touch(0f, 0f, false); openMenu(); return true } // Drei Finger: Menue ohne Controller
        if (sys.touch) Core.touch(e.x, e.y, e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL); return true
    }
    override fun rumble(port: Int, strong: Int, weak: Int) = runOnUiThread {
        if (!conf.on("rumble", true)) return@runOnUiThread; val d = ports.entries.firstOrNull { it.value == port }?.key?.let(InputDevice::getDevice) ?: return@runOnUiThread; val a = maxOf(strong, weak) / 257
        @Suppress("DEPRECATION") runCatching { val v = if (android.os.Build.VERSION.SDK_INT >= 31) d.vibratorManager.defaultVibrator else d.vibrator; if (!v.hasVibrator()) return@runCatching; if (a <= 0) v.cancel() else v.vibrate(VibrationEffect.createOneShot(2000, a.coerceIn(1, 255))) }
    }

    // ---- Spielmenue ------------------------------------------------------------------------------------------------

    private fun comboText() = combo.joinToString(" + ") { padLabel(it, pads.values.firstOrNull()?.family ?: "nintendo") }
    private fun openMenu() {
        if (menu || !ready || ended) return; Core.pause(true); pads.values.forEach { it.keys.clear(); Core.input(port(it), 0, 0, 0, 0, 0, 0, 0) }; keyboard.clear(); pause(); ui.reset(); stage.family = pads.values.firstOrNull()?.family ?: "nintendo"
        stage.push(MenuScreen(name, onBack = ::go) { listOfNotNull(
            Row(t("Fortsetzen", "Resume")) { closeMenu() },
            if (states) Row(t("Spielstand speichern", "Save state"), { t("Platz $slot", "Slot $slot") }, side = { slot = (slot - 1 + it + Saves.SLOTS) % Saves.SLOTS + 1; conf.set("slot", "$slot") }) { save(slot) } else null,
            if (states) Row(t("Spielstand laden", "Load state"), { t("Platz $slot", "Slot $slot") + if (saves.slot(slot).exists()) "" else t(" (leer)", " (empty)") }, side = { slot = (slot - 1 + it + Saves.SLOTS) % Saves.SLOTS + 1; conf.set("slot", "$slot") }) { load(slot) } else null,
            if (states) Row(t("Alle Speicherplätze", "All save slots")) { slots() } else null,
            if (disks > 1) Row(t("Disc wechseln", "Change disc"), { "${Core.diskGet() + 1} / $disks" }, side = { d -> val n = (Core.diskGet() + d + disks) % disks; if (Core.diskSet(n) > 0) stage.say("Disc ${n + 1}") }) else null,
            Row(t("Tempo", "Speed"), { "${speed}×" }, t("Schneller Vorlauf ohne Ton", "Fast forward without sound"), side = { speed = (speed - 1 + it + 4) % 4 + 1; apply() }),
            Row(t("Screenshot erstellen", "Take screenshot")) { shot() },
            Row(t("Controller und Tasten", "Controllers and buttons")) { stage.push(controls()) }, Row(t("Bild und Ton", "Picture and sound")) { stage.push(picture()) },
            Row(t("Leistung", "Performance")) { stage.push(Settings.performance(stage, conf, sys) { apply() }) },
            if (Core.opts().isNotEmpty()) Row(t("Emulator-Optionen", "Emulator options")) { stage.push(options()) } else null,
            Row(t("Spiel neu starten", "Restart game")) { stage.ask(t("Spiel neu starten?", "Restart game?"), t("Nicht gespeicherter Fortschritt geht verloren.", "Unsaved progress will be lost."), t("Neu starten", "Restart")) { Core.reset(); closeMenu() } },
            Row(t("Beenden und zur Bibliothek", "Quit to library"), { if (states && conf.on("autosave", true)) t("mit Schnellspeichern", "with quick save") else "" }) { finishGame() }) })
    }
    private fun go() { if (!menu && ready && !ended) { apply(); ui.reset(); Core.pause(false); since = SystemClock.elapsedRealtime() } }
    private fun closeMenu() { stage.popTo(0); go() }
    private fun pause() { if (since > 0) { secs += (SystemClock.elapsedRealtime() - since) / 1000; since = 0 }; beat(false) }
    private fun save(n: Int): Boolean { val ok = Core.save(saves.slot(n).path) > 0; if (ok) { Core.shot()?.let { Saves.png(saves.shot(n), it) }; Img.forget(saves.shot(n).path) }; if (n > 0) stage.say(if (ok) t("Gespeichert auf Platz $n", "Saved to slot $n") else t("Speichern nicht möglich", "Could not save")); return ok }
    private fun load(n: Int) { if (!saves.slot(n).exists()) return stage.say(t("Dieser Platz ist leer", "This slot is empty")); if (Core.load(saves.slot(n).path) > 0) { closeMenu(); over.say(t("Geladen", "Loaded"), 1500) } else stage.say(t("Dieser Spielstand passt nicht zur aktuellen Emulator-Version", "This state does not fit the current emulator version")) }
    private fun slots() = stage.push(MenuScreen(t("Speicherplätze", "Save slots"), wide = true) { (0..Saves.SLOTS).map { n -> val f = saves.slot(n); val e = f.exists(); Row(if (n == 0) t("Automatisch", "Automatic") else t("Platz $n", "Slot $n"), { "\u0000" + if (e) day(f.lastModified()) else t("Leer", "Empty") }, image = if (e) saves.shot(n).path else "") {
        stage.push(MenuScreen(if (n == 0) t("Automatisch", "Automatic") else t("Platz $n", "Slot $n")) { listOfNotNull(if (f.exists()) Row(t("Laden", "Load")) { load(n) } else null, if (n > 0) Row(if (f.exists()) t("Überschreiben", "Overwrite") else t("Hier speichern", "Save here")) { save(n); stage.pop() } else null, if (f.exists()) Row(t("Löschen", "Delete")) { stage.ask(t("Spielstand löschen?", "Delete state?"), "", t("Löschen", "Delete")) { saves.delete(n); stage.pop() } } else null) }) } } })
    private fun shot() { val a = Core.shot() ?: return stage.say(t("Kein Bild vorhanden", "No picture available")); val f = File(Dirs.shots, "${saves.stem}_${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT).format(java.util.Date())}.png"); runCatching { Saves.png(f, a, 1280) }.onSuccess { stage.say("RetroDMC/Screenshots/${f.name}") }.onFailure { stage.say(it.message.orEmpty()) } }
    private fun controls() = MenuScreen(t("Controller und Tasten", "Controllers and buttons"), t("Gilt für dieses Spiel.", "Applies to this game.")) {
        val f = pads.values.firstOrNull()?.family ?: "nintendo"; val names = RETRO.entries.associate { it.value to padLabel(it.key, "nintendo") }
        listOf(head(t("Spieler", "Players"))) + PadIn.all().map { p -> Row(p.name, { ports[p.id]?.let { t("Spieler ${it + 1}", "Player ${it + 1}") } ?: t("Taste drücken", "Press a button") }, side = { d -> val n = ((ports[p.id] ?: -1) + d + 4) % 4; val o = ports.entries.firstOrNull { it.value == n && it.key != p.id }; if (o != null) ports[o.key] = ports[p.id] ?: (0..7).first { it !in ports.values }; ports[p.id] = n; (0..7).forEach { Core.input(it, 0, 0, 0, 0, 0, 0, 0) } }) } +
            listOf(head(t("Optionen", "Options")), toggle(t("Stick als Steuerkreuz", "Stick as D-pad"), get = { conf.on("stickpad", !sys.stick) }) { conf.set("stickpad", if (it) "1" else "0") }, toggle(t("Vibration", "Rumble"), get = { conf.on("rumble", true) }) { conf.set("rumble", if (it) "1" else "0") }, head(t("Taste drückt auf der Konsole", "Button acts as console button"))) +
            B.entries.map { b -> pick(padLabel(b, f), RETRO.values.map { it to names.getValue(it) } + (-1 to t("Nichts", "Nothing")), get = { conf.get("map:${b.name}")?.toIntOrNull() ?: RETRO.getValue(b) }) { conf.set("map:${b.name}", if (it == RETRO[b]) null else "$it") } } +
            head(t("Dauerfeuer", "Turbo")) + listOf(B.S, B.E, B.W, B.N, B.L1, B.R1).map { b -> toggle(padLabel(b, f), get = { conf.on("turbo:${b.name}", false) }) { conf.set("turbo:${b.name}", if (it) "1" else null) } } +
            Row(t("Alles zurücksetzen", "Reset all")) { B.entries.forEach { conf.set("map:${it.name}", null); conf.set("turbo:${it.name}", null) }; stage.say(t("Zurückgesetzt", "Reset")) }
    }
    private fun picture() = Settings.picture(conf, sys) { apply(); Core.redraw() }
    private fun options() = MenuScreen(t("Emulator-Optionen", "Emulator options"), t("Diese Texte liefert der Emulator selbst. Manche Werte gelten erst nach einem Neustart des Spiels.", "These texts come from the emulator itself. Some values need a game restart."), wide = true) {
        val l = Core.opts(); l.groupBy { it.group }.flatMap { (g, o) -> (if (g.isEmpty()) emptyList() else listOf(head(g))) + o.map { x -> pick(x.label, x.values, x.info, { x.value }) { v -> Core.option(x.key, v); conf.set("opt:${x.key}", v) } } } + Row(t("Auf Standard zurücksetzen", "Reset to defaults")) { conf.all("opt:").keys.forEach { conf.set("opt:$it", null) }; l.forEach { o -> Core.option(o.key, sys.opts[o.key] ?: o.def) } }
    }

    // ---- Ende ----------------------------------------------------------------------------------------------------------

    private fun auto() { if (ready && states && conf.on("autosave", true) && !noSave) save(0) }
    private fun finishGame() { if (ended) return; ended = true; stage.popTo(0); over.hint = t("Speichert …", "Saving …"); Thread { runCatching { auto(); Core.pause(false); Core.quit() } }.start(); stage.postDelayed({ done() }, 15000) }
    private var closed = false
    private fun done() { if (closed) return; closed = true; ended = true; pause(); setResult(RESULT_OK, Intent().putExtra("id", id).putExtra("start", began).putExtra("secs", secs)); note.delete(); finish(); stage.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 900) }
    /** Merkt sich laufend die Spielzeit, damit sie auch nach einem Absturz stimmt. */
    private fun beat(next: Boolean = true) { val s = secs + if (since > 0) (SystemClock.elapsedRealtime() - since) / 1000 else 0; if (!closed) runCatching { note.writeText(JSONObject().put("id", id).put("start", began).put("secs", s).put("pid", android.os.Process.myPid()).toString()) }; if (next) stage.postDelayed({ if (since > 0 && !closed) beat() }, 10000) }
    override fun onStop() { super.onStop(); if (ready && !ended) { val m = menu; Core.pause(true); pause(); Thread { runCatching { auto() } }.start(); if (!m) stage.post { openMenu() } } }
    override fun onResume() { super.onResume(); Ui.immersive(window); stage.requestFocus() }

    /** Meldungen, Leistungsanzeige und Zeiger ueber dem Spiel. */
    inner class Overlay(c: Context) : View(c) {
        var hint = ""; set(v) { field = v; postInvalidate() }
        var show = false; set(v) { if (field == v) return; field = v; removeCallbacks(tick); if (v) post(tick); invalidate() }
        var cursorAt = 0L; private var msg = ""; private var until = 0L; private var lines = emptyList<String>(); private val p = Paint(Paint.ANTI_ALIAS_FLAG); private var cpu = 0L; private var at = 0L; private var late = 0.0
        fun say(s: String, ms: Int) { msg = s; until = SystemClock.elapsedRealtime() + ms; invalidate(); postDelayed({ invalidate() }, ms + 50L) }
        private val tick = object : Runnable { override fun run() { if (!show) return; if (!menu) { lines = measure(); invalidate() }; postDelayed(this, 1000) } }
        /** Nur Werte, die Android dieser App wirklich liefert. Was fehlt, erscheint nicht. */
        private fun measure(): List<String> {
            val s = Core.stats(); val o = ArrayList<String>(); val now = SystemClock.elapsedRealtime(); val c = android.os.Process.getElapsedCpuTime(); o += "%.1f FPS · %.1f ms".format(s[0], s[1])
            if (at > 0 && now > at) o += "CPU %.0f %%".format((c - cpu) * 100.0 / (now - at) / Runtime.getRuntime().availableProcessors()) + t(" (Spiel)", " (game)"); cpu = c; at = now; if (s[3] > late) o += t("Verzögert: +%.0f Bilder", "Late: +%.0f frames").format(s[3] - late); late = s[3]
            val m = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }; o += "RAM %.1f / %.1f GB".format((m.totalMem - m.availMem) / 1e9, m.totalMem / 1e9)
            val b = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)); val bm = getSystemService(BatteryManager::class.java); val temp = b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0; val lvl = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY); if (lvl in 1..100) o += t("Akku", "Battery") + " $lvl %" + if (temp > 0) " · %.0f °C".format(temp / 10f) else ""
            val ua = bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW); val mv = b?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0; if (ua != Long.MIN_VALUE && ua < 0 && mv > 1000) o += "%.1f W".format(-ua / 1e6 * mv / 1000.0)
            Settings.temps().forEach { (n, v) -> o += "$n %.0f °C".format(v) }; return o
        }
        override fun onDraw(c: Canvas) {
            val k = height / 720f; p.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            if (hint.isNotEmpty()) { p.textSize = 26 * k; p.color = Color.WHITE; c.drawText(hint, (width - p.measureText(hint)) / 2, height / 2f, p) }
            if (SystemClock.elapsedRealtime() < until) { p.textSize = 19 * k; val w = p.measureText(msg); val x = (width - w) / 2; p.color = 0xD0141418.toInt(); c.drawRoundRect(x - 22 * k, 22 * k, x + w + 22 * k, 66 * k, 22 * k, 22 * k, p); p.color = Color.WHITE; c.drawText(msg, x, 50 * k, p) }
            if (show && lines.isNotEmpty() && ready) { p.textSize = 15 * k; val w = lines.maxOf { p.measureText(it) } + 18 * k; val h = lines.size * 20 * k + 10 * k; val x = App.int("ovX", 1) / 100f * (width - w); val y = App.int("ovY", 2) / 100f * (height - h); p.color = 0x8C000000.toInt(); c.drawRoundRect(x, y, x + w, y + h, 6 * k, 6 * k, p); p.color = Color.WHITE; lines.forEachIndexed { i, s -> c.drawText(s, x + 9 * k, y + (i + 1) * 20 * k, p) } }
            if (sys.pointer && cx >= 0 && SystemClock.elapsedRealtime() - cursorAt < 3000) { p.style = Paint.Style.STROKE; p.strokeWidth = 3 * k; p.color = Color.BLACK; c.drawCircle(cx, cy, 13 * k, p); p.color = if (press) 0xFFE50914.toInt() else Color.WHITE; c.drawCircle(cx, cy, 10 * k, p); p.style = Paint.Style.FILL }
        }
    }

    companion object {
        /** Lage der Taste -> RetroPad-Nummer. */
        val RETRO = linkedMapOf(B.S to 0, B.E to 8, B.W to 1, B.N to 9, B.L1 to 10, B.R1 to 11, B.L2 to 12, B.R2 to 13, B.L3 to 14, B.R3 to 15, B.START to 3, B.SELECT to 2, B.UP to 4, B.DOWN to 5, B.LEFT to 6, B.RIGHT to 7)
        /** L3 und R3 allein gehoeren dem GameMapper, ZL + L + R3 ist fuer spaeter reserviert. Beides kommt hier nicht vor. */
        val COMBOS = listOf("L+R+Minus" to setOf(B.L1, B.R1, B.SELECT), "Plus+Minus" to setOf(B.START, B.SELECT), "ZL+ZR+Minus" to setOf(B.L2, B.R2, B.SELECT), "ZL+ZR+Plus" to setOf(B.L2, B.R2, B.START))
        private val KEYS = mapOf(KeyEvent.KEYCODE_DPAD_UP to B.UP, KeyEvent.KEYCODE_DPAD_DOWN to B.DOWN, KeyEvent.KEYCODE_DPAD_LEFT to B.LEFT, KeyEvent.KEYCODE_DPAD_RIGHT to B.RIGHT, KeyEvent.KEYCODE_Z to B.S, KeyEvent.KEYCODE_Y to B.S, KeyEvent.KEYCODE_X to B.E, KeyEvent.KEYCODE_A to B.W, KeyEvent.KEYCODE_S to B.N, KeyEvent.KEYCODE_Q to B.L1, KeyEvent.KEYCODE_W to B.R1, KeyEvent.KEYCODE_ENTER to B.START, KeyEvent.KEYCODE_SHIFT_LEFT to B.SELECT, KeyEvent.KEYCODE_SHIFT_RIGHT to B.SELECT)
        fun padLabel(b: B, f: String): String { val n = listOf(B.S, B.E, B.W, B.N, B.L1, B.R1, B.L2, B.R2, B.L3, B.R3, B.START, B.SELECT, B.UP, B.DOWN, B.LEFT, B.RIGHT).indexOf(b); val d = listOf(t("Kreuz oben", "D-pad up"), t("Kreuz unten", "D-pad down"), t("Kreuz links", "D-pad left"), t("Kreuz rechts", "D-pad right"))
            return ((when (f) { "nintendo" -> listOf("B", "A", "Y", "X", "L", "R", "ZL", "ZR", "L3", "R3", "Plus", "Minus"); "playstation" -> listOf("✕", "○", "□", "△", "L1", "R1", "L2", "R2", "L3", "R3", "Options", "Share"); else -> listOf("A", "B", "X", "Y", "LB", "RB", "LT", "RT", "L3", "R3", "Start", "Select") }) + d)[n] }
        fun intent(c: Context, g: Game, state: Int?) = Intent(c, PlayerActivity::class.java).putExtra("id", g.id).putExtra("sys", g.sys).putExtra("title", g.title).putExtra("stem", g.stem).putExtra("path", g.file.path).also { i -> if (state != null) i.putExtra("state", Saves.of(g).slot(state).path) }
    }
}
