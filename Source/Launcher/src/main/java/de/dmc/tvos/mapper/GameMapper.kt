package de.dmc.tvos.mapper

import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import de.dmc.common.CrashLog
import de.dmc.common.Ui
import de.dmc.tvos.Catalog
import de.dmc.tvos.PowerService

/**
 * DMC GameMapper: uebersetzt Controller-Eingaben in Touch, systemweit im DMC-Systemdienst.
 *
 * Weg einer Eingabe: Controller -> Android (Tastenlayout des Geraets) -> dieser Dienst -> [Engine] -> [TouchLink] -> dmc_touchd ->
 * Linux uinput -> Android-Eingabesystem -> Spiel. Fuer das Spiel ist es ein normaler zweiter Touchscreen.
 */
class GameMapper(val service: PowerService) {
    val store = MapperStore(service)
    val windows = Windows(service)
    val link = TouchLink()
    val pads = Pads(service, ::padsChanged)
    private val main = Handler(Looper.getMainLooper())
    private val engine = Engine(::send)
    val hotkeys = Hotkeys(store.hotkeys)
    private val prefs = store.prefs

    /** App im Vordergrund, erkannt an ihrem Paketnamen. */
    var app = ""; private set
    var profile: Profile? = null; private set
    var active = false; private set
    /** RetroDMC liest den Controller selbst. Dort bleiben Kombinationen und Mapping aus, nur der Mausmodus der Joy-Cons stoert. */
    private val retro get() = app == Catalog.RETRO
    private val padOnly get() = active || layer != null || retro
    private var layer: Layer? = null
    val editor get() = layer as? Editor
    private var align: Align? = null
    private var alignKey = ""
    private var size = windows.size()
    /** Apps, in denen das Mapping beim Verlassen aktiv war. */
    private val resume = HashSet<String>()
    /** Mapping soll laufen, ist aber vielleicht gerade unterbrochen (Wechsel der Aufloesung, Touch-Dienst startet neu). */
    private var wanted = false; private var tries = 0
    private var editNext: Pair<String, String>? = null
    private val badge = Badge()
    var delays = 0L; var delaySum = 0L; var delayMax = 0L

    // ---- Start und Ende ----------------------------------------------------------------------------------------

    private val display = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(i: Int) = Unit
        override fun onDisplayRemoved(i: Int) = Unit
        override fun onDisplayChanged(i: Int) { if (i == Display.DEFAULT_DISPLAY) displayChanged() }
    }
    private val screen = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { closeLayer(); release() } }

    fun start() {
        pads.start(); link.connect(); info()
        service.getSystemService(DisplayManager::class.java).registerDisplayListener(display, main)
        service.registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_OFF))
        changed()
    }

    fun stop() {
        closeLayer(); deactivate(quiet = true); info(off = true); main.removeCallbacksAndMessages(null); toast?.let(windows::remove); toast = null
        runCatching { service.getSystemService(DisplayManager::class.java).unregisterDisplayListener(display) }; runCatching { service.unregisterReceiver(screen) }
        pads.stop(); link.close(); changed()
    }

    private var sticksOn: Boolean? = null
    private val infoLater = Runnable { info(force = true) }
    /**
     * Meldet nur an, was gerade gebraucht wird: Stick-Bewegungen gehen ausserhalb von Mapping und Editor direkt an die App.
     * Android setzt dabei seinen Eingabefilter zurueck und verschluckt das Loslassen gedrueckter Tasten. Deshalb wird erst umgeschaltet,
     * wenn keine Taste mehr gedrueckt ist, spaetestens nach gut einer Sekunde.
     */
    @SuppressLint("NewApi") private fun info(off: Boolean = false, force: Boolean = false) {
        main.removeCallbacks(infoLater); if (retro) link.connect(); link.mouse(!off && padOnly)
        if (!off && sticksOn == (active || layer != null)) return
        val held = pads.list.any { it.keys.isNotEmpty() }
        if (!off && !force && held && sticksOn != null) { main.postDelayed(infoLater, 1200); return }
        if (held) { hotkeys.reset(); pads.clear(); eaten.clear() }
        val i = service.serviceInfo ?: return
        i.flags = if (off) i.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS.inv() else i.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        i.eventTypes = if (off) 0 else AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val sticks = !off && (active || layer != null)
        if (Build.VERSION.SDK_INT >= 34) i.motionEventSources = if (sticks) android.view.InputDevice.SOURCE_JOYSTICK else 0
        if (!sticks) pads.clearAxes()
        sticksOn = sticks; service.serviceInfo = i
    }

    // ---- App-Erkennung --------------------------------------------------------------------------------------------

    private val activities = HashMap<String, Boolean>()
    fun event(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val p = e.packageName?.toString() ?: return; val k = e.className?.toString() ?: return
        if (p == app) return
        // Nur echte App-Seiten zaehlen, keine Dialoge, Tastaturen oder Systemleisten. Texte des Ereignisses werden nicht gelesen.
        val real = activities.getOrPut("$p/$k") { runCatching { service.packageManager.getActivityInfo(ComponentName(p, k), 0) }.isSuccess }
        if (real) appChanged(p)
    }

    private fun appChanged(p: String) {
        val old = app
        if (active) resume += old else resume -= old
        editor?.saveOnLeave(); closeLayer(resume = false); deactivate(quiet = true); wanted = false
        app = p; profile = null; hotkeys.reset(); info()
        if (prefs.getBoolean("auto", true) && !own(p)) {
            profile = store.choose(p)
            if (profile != null && (p in resume || prefs.getBoolean("autoOn", false))) activate()
        }
        editNext?.let { (a, id) -> if (a == p) { editNext = null; store.get(id)?.let { profile = it }; main.postDelayed({ if (app == a) openEditor() }, 1500) } }
        changed()
    }
    private fun own(p: String) = p.isEmpty() || p == service.packageName || p == Catalog.RETRO
    fun label(p: String): String = runCatching { service.packageManager.run { getApplicationLabel(getApplicationInfo(p, 0)).toString() } }.getOrDefault(p)

    // ---- Eingaben ---------------------------------------------------------------------------------------------------

    /** Tasten, deren Druck hier verbraucht wurde. Auch ihr Loslassen darf die App dann nicht erreichen, und umgekehrt. */
    private val eaten = HashSet<Long>()
    private fun id(e: KeyEvent) = e.deviceId.toLong() shl 32 or e.keyCode.toLong()

    fun key(e: KeyEvent): Boolean = runCatching { onKey(e) }.getOrElse { fail(it); false }
    private fun onKey(e: KeyEvent): Boolean {
        val p = pads.of(e.deviceId) ?: return false
        // Die Screenshot-Taste schaltet im Joy-Con-Dienst den Mausmodus um. Waehrend des Mappings bleibt er aus.
        if (e.scanCode == 309 && e.action == KeyEvent.ACTION_UP && padOnly) for (t in longArrayOf(150, 1200)) main.postDelayed({ if (padOnly) link.mouse(true) }, t)
        if (retro) return false
        val i = p.input(e.keyCode) ?: return false
        val now = SystemClock.uptimeMillis(); val down = e.action == KeyEvent.ACTION_DOWN
        if (down && e.repeatCount > 0) return id(e) in eaten
        val hit: Hotkeys.Hit?
        pads.use(p); p.key(i, down)
        val capturing = editor?.capturing == true
        if (capturing) { hotkeys.reset(); hit = null } else {
            hit = if (down) { hotkeys.down(i, e.eventTime); null } else hotkeys.up(i, e.eventTime)
            main.removeCallbacks(holdCheck); hotkeys.due(now).let { if (it > 0) main.postDelayed(holdCheck, it) }
        }
        val eat = if (down) layer != null || active && (i in BASIC || mapped(i, p)) else id(e) in eaten
        if (down && eat) eaten += id(e) else if (!down) eaten -= id(e)
        if (layer != null) { if (down && eat) layerKey(i) else if (!down) repeatStop(i) } else if (active) { count(e.eventTime); step() }
        if (!down && main.hasCallbacks(infoLater)) info()
        hit?.let(::hit)
        return eat
    }
    private fun mapped(i: String, p: PadDevice) = profile?.els?.any { it.input(p.model) == i } == true

    fun motion(e: MotionEvent) { runCatching {
        val p = pads.of(e.deviceId) ?: return
        val before = p.pressed.toSet(); p.motion(e)
        if (layer != null) layerMotion(p, before) else if (active) { count(e.eventTime); step() }
    }.onFailure(::fail) }

    private fun fail(t: Throwable) { CrashLog.add(service, "GameMapper", t); runCatching { closeLayer(); deactivate(quiet = true) } }
    private fun count(t: Long) { val d = SystemClock.uptimeMillis() - t; delays++; delaySum += d; if (d > delayMax) delayMax = d }

    private val holdCheck = Runnable { hotkeys.check(SystemClock.uptimeMillis())?.let(::hit) }
    private fun hit(h: Hotkeys.Hit) = when (h) { Hotkeys.Hit.EDITOR -> toggleEditor(); Hotkeys.Hit.TOGGLE -> toggle(); Hotkeys.Hit.PROFILES -> openProfiles() }

    private val tick = Runnable { step() }
    private fun step() { main.removeCallbacks(tick); if (!active) return; val n = engine.update(pads.state(), SystemClock.uptimeMillis()); if (n > 0) main.postDelayed(tick, n) }

    // ---- Bedienung der Overlays -----------------------------------------------------------------------------------

    private var held: Nav? = null; private var heldKey = ""
    private val repeat = object : Runnable { override fun run() { val n = held ?: return; layer?.nav(n, true) ?: return; main.postDelayed(this, 90) } }
    private fun navOf(i: String) = when (i) { "UP" -> Nav.UP; "DOWN" -> Nav.DOWN; "LEFT" -> Nav.LEFT; "RIGHT" -> Nav.RIGHT; "L1" -> Nav.L; "R1" -> Nav.R; "START" -> Nav.PLUS; "SELECT" -> Nav.MINUS
        // Nintendo bestaetigt rechts, alle anderen unten.
        "E" -> if (pads.family == Family.NINTENDO) Nav.OK else Nav.BACK; "S" -> if (pads.family == Family.NINTENDO) Nav.BACK else Nav.OK
        "N" -> if (pads.family == Family.NINTENDO) Nav.X else Nav.Y; "W" -> if (pads.family == Family.NINTENDO) Nav.Y else Nav.X; else -> null }
    /** Beschriftung einer Bedientaste auf dem aktuellen Controller. */
    fun hint(n: Nav): String { val f = pads.family; val nin = f == Family.NINTENDO; return In.short(when (n) { Nav.OK -> if (nin) "E" else "S"; Nav.BACK -> if (nin) "S" else "E"; Nav.X -> if (nin) "N" else "W"; Nav.Y -> if (nin) "W" else "N"; Nav.L -> "L1"; Nav.R -> "R1"; Nav.PLUS -> "START"; else -> "SELECT" }, f) }

    private fun layerKey(i: String) {
        val l = layer ?: return
        if (editor?.capture(i) == true) return
        val n = navOf(i) ?: return
        l.nav(n)
        if (n <= Nav.RIGHT && layer === l) { held = n; heldKey = i; main.removeCallbacks(repeat); main.postDelayed(repeat, 380) }
    }
    private fun repeatStop(i: String) { if (i == heldKey) { held = null; heldKey = ""; main.removeCallbacks(repeat) } }

    private fun layerMotion(p: PadDevice, before: Set<String>) {
        val now = p.pressed
        (now - before).forEach { pads.use(p); layerKey(it) }; (before - now).forEach(::repeatStop)
        val s = pads.state(); val e = editor
        if (e?.capturing == true) { if (s.l2 > .5f) e.capture("L2") else if (s.r2 > .5f) e.capture("R2"); return }
        if (e != null && e.sticks(s)) return
        // In Menues wirkt der linke Stick wie das Steuerkreuz.
        val n = when { s.ly < -.6f -> Nav.UP; s.ly > .6f -> Nav.DOWN; s.lx < -.6f -> Nav.LEFT; s.lx > .6f -> Nav.RIGHT; else -> null }
        if (n == null) { if (maxOf(kotlin.math.abs(s.lx), kotlin.math.abs(s.ly)) < .4f) repeatStop("STICK") }
        else if (heldKey != "STICK" || held != n) { layer?.nav(n); held = n; heldKey = "STICK"; main.removeCallbacks(repeat); main.postDelayed(repeat, 380) }
    }

    /** Taste der Smartphone-Fernbedienung. true = ein Overlay hat sie verarbeitet. */
    fun remoteKey(k: String): Boolean {
        val l = layer ?: return false
        if (k == "home") { editor?.saveOnLeave(); closeLayer(); return false }
        if (k == "enter") { l.naming?.finish(); return true }
        l.nav(when (k) { "up" -> Nav.UP; "down" -> Nav.DOWN; "left" -> Nav.LEFT; "right" -> Nav.RIGHT; "ok" -> Nav.OK; "back" -> Nav.BACK; "menu" -> Nav.X; else -> return false }); return true
    }
    fun remoteText(del: Int, s: String): Boolean { val n = layer?.naming ?: return false; if (del > 0) n.delete(del); n.add(s); return true }
    val naming get() = layer?.naming != null
    fun remoteState() { PowerService.remote?.pushState() }

    // ---- Mapping ein und aus ------------------------------------------------------------------------------------------

    fun toggle() { if (active) { deactivate(); resume -= app } else { if (layer != null) return; if (activate()) resume += app } }

    /** Aktiviert das geladene Profil. Ohne eigenes Profil gilt das Standardprofil. */
    fun activate(quiet: Boolean = false): Boolean {
        if (own(app)) return no("Öffne zuerst ein Spiel oder eine App")
        val p = profile ?: store.get(store.default) ?: return no("Kein Profil für ${label(app)}. ${In.short(hotkeys.config.editor, pads.family)} dreimal drücken öffnet den Editor.")
        if (Build.VERSION.SDK_INT < 34) return no("GameMapper benötigt Android 14 oder neuer")
        if (!link.connect()) return no("Touch-Dienst fehlt. Siehe Einstellungen, Gaming, Diagnose.")
        size = windows.size(); val g = Geo(p, size.x, size.y)
        if (!g.usable) return no("Das Profil „${p.name}“ gilt für das ${if (p.portrait) "Hochformat" else "Querformat"}")
        profile = p; active = true; wanted = true; info(); engine.stop()
        aligned { ok ->
            if (!active) return@aligned
            if (!ok) {
                deactivate(quiet = true)
                // Waehrend der Bildschirm noch umschaltet, kann die Messung scheitern.
                if (tries++ < 3) main.postDelayed({ if (wanted && !active && layer == null) activate(quiet = true) }, 700) else { tries = 0; wanted = false; no("Touch-Dienst erreicht den Bildschirm nicht") }
                return@aligned
            }
            tries = 0; engine.start(p, g, pads.state()); step()
        }
        badge.show(); if (!quiet) notify("GameMapper ein", p.name, true); changed()
        return true
    }
    private fun no(s: String): Boolean { notify(s, "", false); return false }

    fun deactivate(quiet: Boolean = false) {
        if (!active) return
        active = false; release(); badge.hide(); info(); if (!quiet) wanted = false; if (!quiet) notify("GameMapper aus", profile?.name.orEmpty(), false); changed()
    }

    /** Alle Finger sofort loslassen. */
    private fun release() { main.removeCallbacks(tick); engine.stop(); if (active) profile?.let { engine.start(it, Geo(it, size.x, size.y), pads.state()) } }

    private fun send(l: List<Finger>) {
        val a = align ?: return
        if (!link.send(l.map { f -> val (x, y) = a.device(f.x / size.x, f.y / size.y); Finger(f.slot, f.down, x, y) }) && active) main.post { lost() }
    }
    /** Der Dienst wurde neu gestartet: er hat bereits alle Finger losgelassen, also neu verbinden. */
    private fun lost() { if (!active || link.connected) return; deactivate(quiet = true); align = null; retry(6) }
    /** Android startet den Dienst nach hoechstens fuenf Sekunden neu. */
    private fun retry(n: Int) { main.postDelayed({ if (wanted && !active && layer == null) { if (link.connect()) activate(quiet = true) else if (n > 0) retry(n - 1) else no("Touch-Dienst nicht erreichbar") } }, 1500) }

    fun load(p: Profile) { val on = active; if (on) deactivate(quiet = true); profile = p; if (app.isNotEmpty()) store.remember(app, p); if (on) activate() else { notify("Profil geladen", p.name, false); changed() } }
    /** Profile wurden in den Einstellungen geaendert. */
    fun reloadProfiles() { profile = store.get(profile?.id); hotkeys.config = store.hotkeys; pads.reload(); changed() }

    private fun padsChanged(added: PadDevice?, removed: PadDevice?) {
        if (removed != null) { eaten.removeAll { (it shr 32).toInt() == removed.id }; hotkeys.reset(); held = null; main.removeCallbacks(repeat); step(); if (active || layer != null) notify("Controller getrennt", removed.name, false) }
        if (added != null && (active || layer != null)) notify("Controller verbunden", added.name, true)
        // Der Joy-Con-Dienst legt seine Maus beim Verbinden neu an.
        if (padOnly) { link.mouse(true); main.postDelayed({ if (padOnly) link.mouse(true) }, 1000) }
        editor?.controllers(); refreshBadge(); changed()
    }

    private fun displayChanged() {
        val s = windows.size(); if (s == size) return
        engine.stop(); size = s; align = null
        val e = editor; val draft = e?.draft
        if (layer != null) { closeLayer(resume = false); if (draft != null) main.postDelayed({ openEditor(draft, e.saved) }, 400) }
        if (wanted) { deactivate(quiet = true); main.postDelayed({ if (wanted && !active && layer == null) activate(quiet = true) }, 400) }
    }

    // ---- Ausrichtung messen ---------------------------------------------------------------------------------------------

    val alignment get() = align
    /**
     * Beruehrt dreimal ein eigenes unsichtbares Fenster und misst, wo die Punkte ankommen. Das passiert einmal je Aufloesung, das Ergebnis
     * wird gespeichert. Der Selbsttest misst mit [force] neu und beweist damit, dass der ganze Weg bis zum Bildschirm funktioniert.
     */
    fun aligned(force: Boolean = false, done: (Boolean) -> Unit) {
        val key = "${size.x}x${size.y}"; if (!force) { if (align == null || alignKey != key) { align = Align.decode(prefs.getString("align:$key", null)); alignKey = key }; if (align != null) return done(true) }
        val seen = ArrayList<Pair<Float, Float>>(); var over = false
        lateinit var v: View
        fun end(a: Align?) { if (over) return; over = true; main.removeCallbacksAndMessages(v); windows.remove(v); align = a; alignKey = key; prefs.edit().putString("align:$key", a?.encode()).apply(); done(a != null) }
        fun tap() { val (x, y) = Align.PROBES[seen.size]; if (!link.send(listOf(Finger(0, true, x, y)))) return end(null); main.postAtTime({ link.send(listOf(Finger(0, false, x, y))) }, v, SystemClock.uptimeMillis() + 24) }
        v = object : View(service) {
            private var started = false
            @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(e: MotionEvent): Boolean {
                if (over || e.device?.name != TouchLink.DEVICE) return true
                if (e.actionMasked == MotionEvent.ACTION_DOWN && seen.size < Align.PROBES.size) seen += e.rawX / size.x to e.rawY / size.y
                if (e.actionMasked == MotionEvent.ACTION_UP) if (seen.size < Align.PROBES.size) tap() else end(Align.find(seen))
                return true
            }
            // Erst tippen, wenn das Fenster wirklich auf dem Bildschirm ist. Sonst traefe die Messung das Spiel darunter.
            override fun onAttachedToWindow() { super.onAttachedToWindow(); viewTreeObserver.registerFrameCommitCallback { main.postAtTime({ if (!over && !started) { started = true; tap() } }, v, SystemClock.uptimeMillis() + 80) } }
        }
        v.setWillNotDraw(false); v.setBackgroundColor(0x01000000)
        if (!windows.add(v, "DMC Ausrichtung", true)) return end(null)
        main.postAtTime({ end(null) }, v, SystemClock.uptimeMillis() + 5000)
    }

    // ---- Overlays ------------------------------------------------------------------------------------------------------------

    private var wasActive = false
    private fun open(l: Layer) { wasActive = active; deactivate(quiet = true); layer = l; if (l.show()) info() else layer = null; changed() }
    fun closeLayer(resume: Boolean = true) {
        val l = layer ?: return; layer = null; held = null; heldKey = ""; main.removeCallbacks(repeat); l.closeModals(); l.remove(); info(); remoteState()
        val again = resume && wasActive; wasActive = false; if (again) activate(quiet = l !is Editor); changed()
    }

    private fun toggleEditor() { val e = editor; if (e != null) e.leave() else if (layer == null) openEditor() }
    fun openEditor(draft: Profile? = null, saved: Profile? = null) {
        if (own(app)) { no("Öffne zuerst ein Spiel oder eine App"); return }
        if (layer != null) return
        val s = windows.size(); size = s
        val p = draft ?: profile ?: Profile(Profile.newId(), store.unique(label(app)), app, s.x, s.y)
        open(Editor(this, p, saved ?: store.get(p.id)))
    }
    /** Startet eine App und oeffnet dort den Editor mit dem gewaehlten Profil. */
    fun editIn(p: Profile): Boolean { val i = service.packageManager.getLaunchIntentForPackage(p.app) ?: return false; editNext = p.app to p.id; service.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true }

    /** Aufruf aus RetroDMC: Spiel starten und dort sein Profil bearbeiten, notfalls ein neues. */
    fun editApp(p: String): Boolean {
        val s = windows.size(); val x = store.choose(p) ?: Profile(Profile.newId(), store.unique(label(p)), p, maxOf(s.x, s.y), minOf(s.x, s.y)).also(store::save)
        return editIn(if (x.app == p) x else x.copy(id = Profile.newId(), name = store.unique(label(p)), app = p).also(store::save))
    }

    fun use(p: Profile) { profile = p; if (app.isNotEmpty()) store.remember(app, p) }

    fun openProfiles() {
        if (layer != null) return
        if (own(app)) { no("Öffne zuerst ein Spiel oder eine App"); return }
        val on = active; val l = Layer(this); open(l)
        val mine = store.profiles.sortedByDescending { it.app == app }
        val items = ArrayList<Choice>()
        items += Choice(if (on) "Mapping ausschalten" else "Mapping einschalten", profile?.name ?: "Kein Profil") { wasActive = false; closeLayer(); if (on) { resume -= app; wanted = false; notify("GameMapper aus", "", false) } else if (activate()) resume += app }
        mine.forEach { p -> items += Choice(p.name, if (p.id == profile?.id) "● Geladen" else if (p.app == app) label(app) else if (p.app.isEmpty()) "Alle Apps" else label(p.app)) { wasActive = false; use(p); closeLayer(); if (activate()) resume += app } }
        items += Choice("Editor öffnen") { closeLayer(resume = false); openEditor(); wasActive = on }
        items += Choice("Automatische Profilauswahl", if (prefs.getBoolean("auto", true)) "Ein" else "Aus") { prefs.edit().putBoolean("auto", !prefs.getBoolean("auto", true)).apply(); closeLayer(); openProfiles() }
        service.packageManager.getLaunchIntentForPackage(Catalog.RETRO)?.let { r -> items += Choice("Zu RetroDMC wechseln") { closeLayer(); service.startActivity(r.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        l.menu("GameMapper · ${label(app)}", items, start = if (mine.isEmpty()) 1 else 1 + mine.indexOfFirst { it.id == profile?.id }.coerceAtLeast(0)) { closeLayer() }
    }

    // ---- Hinweise und Statussymbol --------------------------------------------------------------------------------------------

    private var toast: View? = null
    private val hideToast = Runnable { windows.remove(toast); toast = null }
    fun notify(title: String, detail: String, on: Boolean) {
        if (!prefs.getBoolean("toasts", true) && detail.isNotEmpty()) return
        main.removeCallbacks(hideToast); hideToast.run(); windows.scale()
        toast = Ui.row(service).apply {
            background = Ui.round(0xE61B1B20.toInt(), 24, 1, 0xFF3A3A44.toInt()); setPadding(Ui.px(20), Ui.px(12), Ui.px(24), Ui.px(12))
            addView(View(service).apply { background = Ui.round(if (on) Ui.accent else 0xFF6B6B75.toInt(), 6) }, Ui.lp(Ui.px(12), Ui.px(12), r = 12))
            addView(Ui.text(service, title, 17, bold = true)); if (detail.isNotEmpty()) addView(Ui.text(service, detail, 16, Ui.DIM), Ui.lp(-2, -2, l = 12))
        }
        if (windows.add(toast!!, "DMC Hinweis", false, -2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL, y = Ui.px(if (editor != null) 104 else 26))) main.postDelayed(hideToast, if (detail.isEmpty()) 3200L else 1700L) else toast = null
    }

    /** Kleines, unbewegtes Symbol in einer Ecke. Auf Wunsch zusaetzlich die Tasten an ihren Positionen. */
    private inner class Badge {
        private var dot: View? = null; private var labels: View? = null
        fun hide() { windows.remove(dot); windows.remove(labels); dot = null; labels = null }
        fun show() {
            hide(); windows.scale(); val p = profile ?: return
            if (prefs.getBoolean("labels", false)) {
                val g = Geo(p, size.x, size.y); val f = pads.family; val alpha = prefs.getInt("labelAlpha", 45)
                labels = object : View(service) {
                    private val q = Paint(Paint.ANTI_ALIAS_FLAG)
                    override fun onDraw(c: Canvas) = p.els.forEach { Draw.element(c, q, it, g, f, pads.current?.model, false, labels = true, body = false) }
                }.also { it.alpha = alpha / 100f; windows.add(it, "DMC Tasten", false) }
            }
            if (!prefs.getBoolean("badge", true)) return
            val s = Ui.px(26); val corner = prefs.getInt("badgeCorner", 1)
            dot = object : View(service) {
                private val q = Paint(Paint.ANTI_ALIAS_FLAG)
                override fun onDraw(c: Canvas) { q.color = 0xAA101014.toInt(); val r = width / 2f; c.drawCircle(r, r, r, q); Draw.pad(c, q, r, r, r * .62f, Ui.accent) }
            }.also { it.alpha = .7f; windows.add(it, "DMC Status", false, s, s, (if (corner and 1 == 0) Gravity.START else Gravity.END) or (if (corner and 2 == 0) Gravity.TOP else Gravity.BOTTOM), Ui.px(8), Ui.px(8)) }
        }
    }
    /** Zustand fuer "dumpsys activity service PowerService". Enthaelt keine Eingaben. */
    fun dump(w: java.io.PrintWriter) {
        w.println("GameMapper: app=$app profil=${profile?.name} aktiv=$active gewollt=$wanted ebene=${layer?.javaClass?.simpleName} bild=${size.x}x${size.y} lage=$align touch=${link.connected}/${link.version} sticks=$sticksOn")
        w.println("Eingaben=$delays mittel=${if (delays > 0) delaySum / delays else 0}ms max=${delayMax}ms"); pads.list.forEach { w.println("Controller: ${it.name} ${it.model}") }
    }
    fun refreshBadge() { if (active) badge.show() }

    companion object {
        private val BASIC = In.BUTTONS.toSet()
        /** Einstellungsseite: wird bei jeder Aenderung aufgerufen. */
        var listener: (() -> Unit)? = null
        fun changed() { listener?.invoke() }
        fun enabled(c: Context) = MapperStore.prefs(c).getBoolean("on", true)
    }
}
