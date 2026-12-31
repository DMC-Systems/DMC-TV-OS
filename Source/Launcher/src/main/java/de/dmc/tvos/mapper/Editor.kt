package de.dmc.tvos.mapper

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import de.dmc.common.FocusCard
import de.dmc.common.Ui
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Transparenter Mapping-Editor ueber dem laufenden Spiel. Bedienbar per Touch, Controller und DMC Remote. */
class Editor(m: GameMapper, start: Profile, saved: Profile?) : Layer(m) {
    private val screen = m.windows.size()
    /** Zuletzt gespeicherter Stand, null bei einem neuen Profil. */
    var saved: Profile? = saved?.let { Geo.rebase(it, screen.x, screen.y) }; private set
    var draft = Geo.rebase(start, screen.x, screen.y); private set
    private val base = draft
    private var geo = Geo(draft, screen.x, screen.y)
    private val undo = ArrayDeque<Profile>(); private val redo = ArrayDeque<Profile>()
    private var sel = if (draft.els.isEmpty()) -1 else 0
    /** Bei Wischgesten: Endpunkt statt Startpunkt ausgewaehlt. */
    private var end = false
    private enum class Zone { CANVAS, TOOLS, PANEL }
    private var zone = Zone.CANVAS

    private val canvas = Board()
    private val tools = Ui.row(c); private val toolBox = Ui.column(c); private val status = Ui.text(c, "", 13, Ui.DIM); private val title = Ui.text(c, "", 14, bold = true)
    private val props = Ui.column(c); private val panel = ScrollView(c); private val hints = Ui.text(c, "", 14, 0xFFE4E4E8.toInt())

    // ---- Aufbau ----------------------------------------------------------------------------------------------------------

    override fun show(): Boolean {
        m.windows.scale(); root.removeAllViews()
        root.addView(canvas, -1, -1)
        toolBox.apply {
            background = Ui.round(0xD917171B.toInt(), 18, 1, 0xFF3A3A44.toInt()); setPadding(Ui.px(12), Ui.px(8), Ui.px(12), Ui.px(8)); isClickable = true
            addView(tools, LinearLayout.LayoutParams(-1, -2))
            addView(Ui.row(c).apply { title.maxLines = 1; addView(title); status.maxLines = 1; status.gravity = Gravity.END; addView(status, Ui.lp(0, -2, 1f, l = 16)) }, Ui.lp(-1, -2, t = 6, l = 6, r = 6))
        }
        root.addView(toolBox, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply { setMargins(Ui.px(14), Ui.px(10), Ui.px(14), 0) })
        tool("profile", "Profil ▾") { profileMenu() }; tool("add", "+ Element") { addMenu() }; tool("save", "Speichern") { save() }; tool("saveAs", "Speichern unter") { saveAs() }
        tool("undo", "Rückgängig") { step(undo, redo) }; tool("redo", "Wiederholen") { step(redo, undo) }; tool("delete", "Löschen") { deleteSelected() }; tool("reset", "Zurücksetzen") { reset() }; tool("close", "Schließen") { leave() }
        props.setPadding(Ui.px(12), Ui.px(12), Ui.px(12), Ui.px(12))
        panel.apply { isVerticalScrollBarEnabled = false; isFocusable = false; clipToPadding = false; background = Ui.round(0xD917171B.toInt(), 18, 1, 0xFF3A3A44.toInt()); isClickable = true; addView(props) }
        root.addView(panel, FrameLayout.LayoutParams(Ui.px(330), -2, Gravity.END or Gravity.TOP))
        hints.apply { background = Ui.round(0xD917171B.toInt(), 16); setPadding(Ui.px(18), Ui.px(8), Ui.px(18), Ui.px(8)); gravity = Gravity.CENTER }
        root.addView(hints, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.px(10) })
        val ok = m.windows.add(root, "DMC GameMapper Editor", true)
        refresh(true); return ok
    }

    private fun tool(tag: String, label: String, run: () -> Unit) {
        tools.addView(FocusCard(c).apply {
            this.tag = tag; radius = 11; zoom = 1.03f; base = 0xFF2A2A32.toInt(); contentDescription = label
            addView(Ui.text(c, label, 14).apply { gravity = Gravity.CENTER; maxLines = 1; setPadding(Ui.px(6), Ui.px(11), Ui.px(6), Ui.px(11)) }, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
            setOnClickListener { run() }
        }, Ui.lp(0, -2, if (label.length > 13) 1.45f else if (label.length < 9) .95f else 1.15f, l = 3, r = 3))
    }

    private val dirty get() = draft != (saved ?: base)
    fun controllers() { val p = m.pads.current; status.text = if (p == null) "Kein Controller verbunden" else Pads.describe(c, p); hint() }

    /** Aktualisiert alles nach einer Aenderung. [rebuild] baut die Eigenschaften des ausgewaehlten Elements neu auf. */
    private fun refresh(rebuild: Boolean = false) {
        geo = Geo(draft, screen.x, screen.y); if (sel >= draft.els.size) sel = draft.els.size - 1
        title.text = "${draft.name}${if (dirty) " *" else ""}  ·  ${if (draft.app.isEmpty()) "Alle Apps" else m.label(draft.app)}${if (draft.note.isNotEmpty()) "  ·  ${draft.note}" else ""}"
        title.maxWidth = Ui.px(760); title.ellipsize = android.text.TextUtils.TruncateAt.END
        listOf("undo" to undo.isNotEmpty(), "redo" to redo.isNotEmpty(), "delete" to (sel >= 0), "reset" to dirty).forEach { (t, on) -> tools.findViewWithTag<View>(t)?.alpha = if (on) 1f else .4f }
        if (rebuild) properties(); side(); controllers(); canvas.invalidate()
    }

    private fun hint() {
        fun k(n: Nav) = m.hint(n)
        hints.text = when {
            capturing -> "Drücke jetzt die gewünschte Taste am Controller. Tippen bricht ab."
            zone == Zone.TOOLS -> "◀ ▶ wählen    ${k(Nav.OK)} ausführen    ${k(Nav.BACK)} zurück zur Fläche"
            zone == Zone.PANEL -> "▲ ▼ wählen    ◀ ▶ verstellen    ${k(Nav.OK)} auswählen    ${k(Nav.BACK)} zurück zur Fläche"
            draft.els.isEmpty() -> "${k(Nav.Y)} oder „+ Element“ fügt das erste Element hinzu    ${k(Nav.X)} Werkzeuge    ${k(Nav.BACK)} schließen"
            else -> "Stick/Kreuz verschieben    R-Stick Größe    ${k(Nav.L)}/${k(Nav.R)} Element    ${k(Nav.OK)} bearbeiten    ${k(Nav.Y)} neu    ${k(Nav.X)} Werkzeuge    ${k(Nav.PLUS)} speichern    ${k(Nav.BACK)} schließen"
        }
    }

    // ---- Aenderungen ------------------------------------------------------------------------------------------------------------

    private var group = ""; private var groupAt = 0L
    /** Schnelle Folgen derselben Aenderung (Ziehen, Regler) zaehlen als ein Schritt fuer Rueckgaengig. */
    private fun change(p: Profile, what: String, rebuild: Boolean = false) {
        if (p == draft) return
        val t = SystemClock.uptimeMillis(); if (what != group || t - groupAt > 700) { undo.addLast(draft); if (undo.size > 60) undo.removeFirst() }
        group = what; groupAt = t; redo.clear(); draft = p; refresh(rebuild)
    }
    private fun step(from: ArrayDeque<Profile>, to: ArrayDeque<Profile>) { val p = from.removeLastOrNull() ?: return; to.addLast(draft); draft = p; group = ""; refresh(true) }
    private fun edit(what: String, rebuild: Boolean = false, f: (El) -> El) { if (sel < 0) return; val e = f(draft.els[sel]).checked() ?: return; change(draft.copy(els = draft.els.toMutableList().also { it[sel] = e }), "$what$sel$end", rebuild) }
    private fun insert(l: List<El>) { if (draft.els.size + l.size > Profile.MAX_ELS) return m.notify("Höchstens ${Profile.MAX_ELS} Elemente", "", false); sel = draft.els.size; end = false; change(draft.copy(els = draft.els + l), "add", true) }
    private fun deleteSelected() { if (sel < 0) return; change(draft.copy(els = draft.els.filterIndexed { i, _ -> i != sel }), "del", true); end = false; if (zone == Zone.PANEL) focus(Zone.CANVAS) }
    private fun reset() { if (dirty) menu("Alle Änderungen seit dem Speichern verwerfen?", listOf(Choice("Abbrechen") {}, Choice("Zurücksetzen") { change((saved ?: base), "reset", true) }), "Rückgängig holt sie bei Bedarf zurück.") }

    private fun save(then: () -> Unit = {}) {
        val p = draft.copy(note = ""); if (!m.store.save(p)) return m.notify("Speichern fehlgeschlagen", "", false)
        draft = p; saved = p; m.use(p); m.notify("Profil gespeichert", p.name, true); refresh(); then()
    }
    private fun saveAs() = ask("Neuer Profilname", draft.name) { n -> draft = draft.copy(id = Profile.newId(), name = m.store.unique(n)); save { refresh() } }

    /** Schliesst den Editor und fragt bei ungespeicherten Aenderungen nach. */
    fun leave() {
        if (capturing) stopCapture()
        if (modal) closeModals()
        if (!dirty) return finish()
        menu("Änderungen speichern?", listOf(Choice("Speichern") { save(::finish) }, Choice("Verwerfen") { finish() }, Choice("Weiter bearbeiten") {}))
    }
    private fun finish() {
        val active = m.closeLayer().let { m.active }
        if (!active && saved != null) m.notify("Editor geschlossen", "${In.short(m.hotkeys.config.toggle, m.pads.family)} dreimal drücken schaltet das Mapping ein", false)
    }
    /** Beim Wechsel der App geht nichts verloren. */
    fun saveOnLeave() { if (dirty && draft.els.isNotEmpty()) { m.store.save(draft); m.notify("Profil automatisch gespeichert", draft.name, true) } }

    // ---- Menues ---------------------------------------------------------------------------------------------------------------------

    private fun addMenu() {
        val u = .5f; val v = .55f
        menu("Element hinzufügen", listOf(
            Choice("Button", "Taste tippt oder hält") { insert(listOf(El(Kind.BUTTON, "", u, v))); capture() },
            Choice("Trigger", "L2, R2, ZL, ZR mit Schwelle") { insert(listOf(El(Kind.BUTTON, "R2", u, v))); capture() },
            Choice("Linker Analogstick", "Bewegung") { insert(listOf(El(Kind.STICK, In.LS, .2f, .7f))) },
            Choice("Rechter Analogstick", "Zielen") { insert(listOf(El(Kind.STICK, In.RS, .8f, .7f, opt = true))) },
            Choice("Steuerkreuz", "Vier Richtungen") { insert(listOf(El(Kind.DPAD, In.DPAD, .2f, .7f, radius = .12f))) },
            Choice("Wischgeste", "Start- und Endpunkt") { insert(listOf(El(Kind.SWIPE, "", u, v, size = .1f, x2 = u + .15f, y2 = v))); capture() },
            Choice("Kamera", "Umsehen durch Ziehen") { insert(listOf(El(Kind.CAMERA, In.RS, .7f, .45f, radius = .22f))) },
        ))
    }

    private fun profileMenu() {
        val others = m.store.profiles.filter { it.id != draft.id }.sortedByDescending { it.app == draft.app }
        menu("Profil", listOf(
            Choice("Umbenennen", draft.name) { ask("Profilname", draft.name) { n -> change(draft.copy(name = n), "name") } },
            Choice("Gilt für", if (draft.app.isEmpty()) "Alle Apps" else m.label(draft.app)) { change(draft.copy(app = if (draft.app.isEmpty()) m.app else ""), "app"); profileMenu() },
            Choice("Bei anderem Seitenverhältnis", when (draft.fit) { Fit.ANCHOR -> "Ränder"; Fit.STRETCH -> "Strecken"; Fit.BOX -> "Schwarze Ränder" }) { fitMenu() },
            Choice("Neues leeres Profil") { switch(Profile(Profile.newId(), m.store.unique(m.label(m.app)), m.app, screen.x, screen.y), null) },
        ) + others.map { p -> Choice("Laden: ${p.name}", if (p.app.isEmpty()) "" else m.label(p.app)) { switch(p, p) } })
    }
    private fun fitMenu() = menu("Bei anderem Seitenverhältnis", Fit.entries.map { f -> Choice(f.label, if (draft.fit == f) "●" else "") { change(draft.copy(fit = f), "fit") } })
    private fun switch(p: Profile, s: Profile?) {
        val go = { val r = Geo.rebase(p, screen.x, screen.y); saved = s?.let { r }; undo.clear(); redo.clear(); draft = r; sel = if (r.els.isEmpty()) -1 else 0; end = false; if (s != null) m.use(s); refresh(true) }
        if (dirty) menu("Änderungen speichern?", listOf(Choice("Speichern") { save(go) }, Choice("Verwerfen") { go() }, Choice("Abbrechen") {})) else go()
    }

    // ---- Taste zuweisen ---------------------------------------------------------------------------------------------------------------

    var capturing = false; private set
    private var captureBox: View? = null; private var captureAt = 0L
    private val captureEnd = Runnable { stopCapture() }
    private fun capture() {
        if (sel < 0) return; stopCapture(); capturing = true; captureAt = SystemClock.uptimeMillis()
        captureBox = FrameLayout(c).apply {
            isClickable = true; setOnClickListener { stopCapture() }
            addView(panel().apply { gravity = Gravity.CENTER_HORIZONTAL; addView(Ui.text(c, "Drücke die gewünschte Taste", 24, bold = true)); addView(Ui.text(c, "am Controller. Zum Abbrechen tippen oder kurz warten.", 16, Ui.DIM), Ui.lp(-2, -2, t = 10, b = 8)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }.also { root.addView(it, -1, -1) }
        main.postDelayed(captureEnd, 7000); hint()
    }
    private fun stopCapture() { main.removeCallbacks(captureEnd); captureBox?.let(root::removeView); captureBox = null; capturing = false; hint() }
    fun capture(i: String): Boolean {
        if (!capturing) return false
        if (SystemClock.uptimeMillis() - captureAt < 120) return true
        stopCapture()
        edit("in", true) { e -> if (altOn(e)) e.copy(alt = e.alt + (model to (e.alt[model] ?: Alt()).copy(input = i))) else e.copy(input = i) }
        return true
    }

    // ---- Eigenschaften -------------------------------------------------------------------------------------------------------------------

    private val model get() = m.pads.current?.model ?: ""
    private fun altOn(e: El) = model.isNotEmpty() && model in e.alt
    /** Zeile: links/rechts verstellt, OK oder Tippen loest [ok] aus. */
    private inner class Prop(label: String, private val value: () -> String, private val by: ((Int) -> Unit)?, ok: (() -> Unit)?) : FocusCard(c), Adjustable {
        private val v = Ui.text(c, value(), 15, bold = true)
        init {
            tag = "p:$label"; radius = 10; zoom = 1.01f; this.base = 0xFF26262D.toInt(); contentDescription = label
            addView(Ui.row(c).apply {
                setPadding(Ui.px(12), Ui.px(if (by != null) 5 else 11), Ui.px(8), Ui.px(if (by != null) 5 else 11)); addView(Ui.text(c, label, 14, 0xFFD0D0D6.toInt()), LinearLayout.LayoutParams(0, -2, 1f))
                fun arrow(s: String, d: Int) = Ui.text(c, s, 17, Ui.DIM).apply { gravity = Gravity.CENTER; setOnClickListener { adjust(d) }; isFocusable = false }
                if (by != null) addView(arrow("◀", -1), LinearLayout.LayoutParams(Ui.px(38), Ui.px(32)))
                addView(v.apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2)); if (by != null) addView(arrow("▶", 1), LinearLayout.LayoutParams(Ui.px(38), Ui.px(32)))
            })
            setOnClickListener { if (ok != null) ok() else by?.invoke(1); v.text = value() }
        }
        override fun adjust(dir: Int) { by?.invoke(dir); v.text = value() }
    }

    private fun properties() {
        val keep = props.findFocus()?.tag; props.removeAllViews(); val e = draft.els.getOrNull(sel)
        panel.visibility = if (e == null) View.GONE else View.VISIBLE; if (e == null) return
        fun cur() = draft.els[sel]
        fun row(l: String, v: () -> String, by: ((Int) -> Unit)? = null, ok: (() -> Unit)? = null) = props.addView(Prop(l, v, by, ok), Ui.lp(-1, -2, b = 5))
        fun pct(l: String, get: (El) -> Float, step: Float, set: (El, Float) -> El) = row(l, { "${(get(cur()) * 100).roundToInt()} %" }, { d -> edit(l) { set(it, ((get(it) + d * step) * 1000).roundToInt() / 1000f) } })
        fun flag(l: String, get: (El) -> Boolean, set: (El, Boolean) -> El) = row(l, { if (get(cur())) "Ein" else "Aus" }, { edit(l) { set(it, !get(it)) } })
        props.addView(Ui.text(c, "${e.kind.label} ${sel + 1} von ${draft.els.size}${if (e.kind == Kind.SWIPE) if (end) " · Ende" else " · Start" else ""}", 16, bold = true), Ui.lp(-1, -2, l = 4, b = 10))
        val sticky = e.kind == Kind.STICK || e.kind == Kind.CAMERA
        row("Belegung", { In.label(cur().input(model), m.pads.family) }, if (!sticky && e.kind != Kind.DPAD) null else { d -> val o = if (sticky) In.STICKS else listOf(In.DPAD) + In.STICKS; input(o[(o.indexOf(cur().input(model)) + d + o.size) % o.size]) }, if (sticky || e.kind == Kind.DPAD) null else ::capture)
        if (e.kind == Kind.BUTTON || e.kind == Kind.SWIPE) { pct("Größe", { it.size }, .01f) { x, v -> x.copy(size = v) }; if (In.trigger(e.input(model))) pct("Trigger-Schwelle", { it.thr }, .05f) { x, v -> x.copy(thr = v) } }
        else pct(if (e.kind == Kind.DPAD) "Abstand" else "Bewegungsradius", { it.radius }, .01f) { x, v -> x.copy(radius = v) }
        if (e.kind == Kind.DPAD) flag("Vier einzelne Tasten", { it.opt }) { x, v -> x.copy(opt = v) }
        if (sticky || e.kind == Kind.DPAD && e.input(model) != In.DPAD) pct("Deadzone", { it.dz(model) }, .01f) { x, v -> if (altOn(x)) x.copy(alt = x.alt + (model to x.alt[model]!!.copy(dz = v.coerceIn(0f, .6f)))) else x.copy(dz = v) }
        if (sticky) {
            pct("Empfindlichkeit", { it.sens(model) }, .05f) { x, v -> if (altOn(x)) x.copy(alt = x.alt + (model to x.alt[model]!!.copy(sens = v.coerceIn(.1f, 5f)))) else x.copy(sens = v) }
            row("Verlauf", { cur().curve.let { if (it < .95f) "Schnell" else if (it > 1.05f) "Fein ${(it * 10).roundToInt() / 10f}" else "Linear" } }, { d -> edit("curve") { it.copy(curve = ((it.curve + d * .1f) * 10).roundToInt() / 10f) } })
        }
        if (e.kind != Kind.BUTTON && e.kind != Kind.SWIPE) { flag("X-Achse umkehren", { it.invX }) { x, v -> x.copy(invX = v) }; flag("Y-Achse umkehren", { it.invY }) { x, v -> x.copy(invY = v) } }
        if (e.kind == Kind.STICK) flag("Richtung beim Loslassen halten", { it.opt }) { x, v -> x.copy(opt = v) }
        if (e.kind == Kind.CAMERA) row("Am Rand", { if (cur().opt) "Stehen bleiben" else "Nachfassen" }, { edit("opt") { it.copy(opt = !it.opt) } })
        if (e.kind == Kind.SWIPE) {
            pct("Distanz", { hypot((it.x2 - it.x) * draft.aspect, it.y2 - it.y) }, .02f) { x, v -> val d = hypot((x.x2 - x.x) * draft.aspect, x.y2 - x.y); if (d < .005f) x.copy(x2 = x.x + .05f) else (v.coerceIn(.02f, 1.5f) / d).let { k -> x.copy(x2 = x.x + (x.x2 - x.x) * k, y2 = x.y + (x.y2 - x.y) * k) } }
            row("Dauer", { "${cur().ms} ms" }, { d -> edit("ms") { it.copy(ms = it.ms + d * 10) } }); flag("Am Ziel halten", { it.opt }) { x, v -> x.copy(opt = v) }
            row(if (end) "Startpunkt auswählen" else "Endpunkt auswählen", { "" }, null) { end = !end; refresh(true) }
        }
        if (model.isNotEmpty()) row("Nur für diesen Controller", { if (altOn(cur())) "Ein" else "Aus" }, { edit("alt", true) { x -> if (altOn(x)) x.copy(alt = x.alt - model) else x.copy(alt = x.alt + (model to Alt(x.input, x.dz, x.sens))) } })
        if (e.kind == Kind.DPAD) row("In vier Buttons aufteilen", { "" }, null) { split() }
        row("Duplizieren", { "" }, null) { insert(listOf(cur().copy(x = cur().x + .04f, y = cur().y + .04f, x2 = cur().x2 + .04f, y2 = cur().y2 + .04f).checked()!!)) }
        row("Löschen", { "" }, null) { deleteSelected() }
        if (zone == Zone.PANEL) (keep?.let { props.findViewWithTag<View>(it) } ?: props.getChildAt(1))?.requestFocus()
    }
    private fun input(i: String) = edit("in", true) { e -> if (altOn(e)) e.copy(alt = e.alt + (model to e.alt[model]!!.copy(input = i))) else e.copy(input = i) }
    private fun split() {
        val e = draft.els[sel]; val rx = e.radius * geo.h / screen.x
        val l = listOf(Triple("UP", 0f, -e.radius), Triple("DOWN", 0f, e.radius), Triple("LEFT", -rx, 0f), Triple("RIGHT", rx, 0f)).map { (i, x, y) -> El(Kind.BUTTON, i, e.x + x, e.y + y, size = .08f).checked()!! }
        change(draft.copy(els = draft.els.filterIndexed { i, _ -> i != sel } + l), "split"); sel = draft.els.size - 4; if (zone == Zone.PANEL) zone = Zone.CANVAS; refresh(true)
    }

    /** Eigenschaften immer auf der Seite, auf der das Element nicht liegt. */
    private var right = true
    private fun side() {
        val e = draft.els.getOrNull(sel); val x = if (e == null) 0f else if (end) e.x2 else e.x
        if (x > .58f) right = false else if (x < .42f) right = true
        val lp = panel.layoutParams as FrameLayout.LayoutParams; val g = Gravity.TOP or if (right) Gravity.END else Gravity.START
        if (lp.gravity != g || lp.topMargin == 0) { lp.gravity = g; lp.setMargins(Ui.px(14), Ui.px(108), Ui.px(14), Ui.px(56)); panel.layoutParams = lp }
    }

    // ---- Controller -------------------------------------------------------------------------------------------------------------------------

    private fun focus(z: Zone) {
        zone = z; root.findFocus()?.clearFocus()
        when (z) { Zone.TOOLS -> tools.getChildAt(0).requestFocus(); Zone.PANEL -> if (sel >= 0) { props.getChildAt(1)?.requestFocus() } else zone = Zone.CANVAS; else -> Unit }
        hint(); canvas.invalidate()
    }

    override fun nav(n: Nav, repeat: Boolean) {
        if (capturing) return
        if (modal) return super.nav(n, repeat)
        if (zone == Zone.CANVAS) return canvasNav(n, repeat)
        when (n) {
            Nav.UP, Nav.DOWN, Nav.LEFT, Nav.RIGHT -> move(if (zone == Zone.TOOLS) tools else props, n)
            Nav.OK -> if (!repeat) root.findFocus()?.performClick()
            Nav.BACK, Nav.X -> if (!repeat) focus(Zone.CANVAS)
            Nav.PLUS -> save(); else -> Unit
        }
    }
    private fun canvasNav(n: Nav, repeat: Boolean) {
        when (n) {
            Nav.LEFT -> shift(-1f, 0f, repeat); Nav.RIGHT -> shift(1f, 0f, repeat); Nav.UP -> shift(0f, -1f, repeat); Nav.DOWN -> shift(0f, 1f, repeat)
            Nav.OK -> if (sel >= 0) focus(Zone.PANEL) else addMenu(); Nav.BACK -> leave(); Nav.X -> focus(Zone.TOOLS); Nav.Y -> addMenu()
            Nav.L -> cycle(-1); Nav.R -> cycle(1); Nav.PLUS -> save(); Nav.MINUS -> step(undo, redo)
        }
    }
    private fun cycle(d: Int) {
        if (draft.els.isEmpty()) return; val e = draft.els.getOrNull(sel)
        if (e?.kind == Kind.SWIPE && end == (d < 0)) end = !end else { sel = (sel + d + draft.els.size) % draft.els.size; end = d < 0 && draft.els[sel].kind == Kind.SWIPE }
        refresh(true)
    }
    private fun shift(x: Float, y: Float, fast: Boolean) { val k = geo.h / 720f * if (fast) 8 else 2; by(x * k, y * k) }
    private fun by(px: Float, py: Float) = edit("pos") { e -> place(e, end, (if (end) geo.x(e.x2) else geo.x(e.x)) + px, (if (end) geo.y(e.y2) else geo.y(e.y)) + py) }
    /** Beim Verschieben des Startpunkts wandert eine Wischgeste als Ganzes mit. */
    private fun place(e: El, end: Boolean, x: Float, y: Float): El {
        val u = geo.u(x); val v = geo.v(y); if (end) return e.copy(x2 = u, y2 = v)
        return e.copy(x = u, y = v, x2 = if (e.kind == Kind.SWIPE) e.x2 + u - e.x else u, y2 = if (e.kind == Kind.SWIPE) e.y2 + v - e.y else v)
    }

    private var pad = Pad(); private var running = false; private var lastFrame = 0L
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(t: Long) {
            val dt = ((t - lastFrame) / 1e9f).coerceIn(0f, .05f); lastFrame = t
            fun f(v: Float) = if (abs(v) < .2f) 0f else v * abs(v)
            val x = f(pad.lx); val y = f(pad.ly); val z = f(pad.ry)
            if (x == 0f && y == 0f && z == 0f || zone != Zone.CANVAS || modal || !root.isAttachedToWindow) { running = false; return }
            if (x != 0f || y != 0f) by(x * dt * geo.h * .9f, y * dt * geo.h * .9f)
            if (z != 0f) edit("size") { scaled(it, 1 - z * dt * 1.2f) }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    private fun scaled(e: El, k: Float) = if (e.kind == Kind.BUTTON || e.kind == Kind.SWIPE) e.copy(size = e.size * k) else e.copy(radius = e.radius * k)
    /** true: Die Sticks bewegen das ausgewaehlte Element. */
    fun sticks(s: Pad): Boolean {
        if (modal || zone != Zone.CANVAS) return false
        pad = s; if (!running && maxOf(abs(s.lx), abs(s.ly), abs(s.ry)) > .2f && sel >= 0) { running = true; lastFrame = System.nanoTime(); Choreographer.getInstance().postFrameCallback(frame) }
        return true
    }

    // ---- Flaeche und Touch --------------------------------------------------------------------------------------------------------------------

    private inner class Board : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var grab = -1; private var grabEnd = false; private var dx = 0f; private var dy = 0f; private var resize = false; private var pinch = 0f; private var moved = false; private var sx = 0f; private var sy = 0f
        private val dim = m.store.prefs.getInt("dim", 40)
        override fun onDraw(c: Canvas) {
            c.drawColor(Color.argb(dim * 255 / 100, 0, 0, 0))
            val f = m.pads.family
            draft.els.forEachIndexed { i, e -> if (i != sel) Draw.element(c, p, e, geo, f, model, false) }
            val e = draft.els.getOrNull(sel) ?: return
            val x = if (end) geo.x(e.x2) else geo.x(e.x); val y = if (end) geo.y(e.y2) else geo.y(e.y)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1f; p.color = 0x50FFFFFF; c.drawLine(0f, y, width.toFloat(), y, p); c.drawLine(x, 0f, x, height.toFloat(), p)
            Draw.element(c, p, e, geo, f, model, true, end = end)
            val (hx, hy) = handle(e); p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawCircle(hx, hy, Ui.px(9).toFloat(), p); p.color = Ui.accent; c.drawCircle(hx, hy, Ui.px(6).toFloat(), p)
        }
        private fun handle(e: El): Pair<Float, Float> { val r = Draw.radius(e, geo) * .7071f; return geo.x(e.x) + r to geo.y(e.y) + r }
        private fun touchRadius(e: El) = maxOf(Draw.radius(e, geo).coerceAtMost(geo.h * .11f), Ui.px(26).toFloat())

        @SuppressLint("ClickableViewAccessibility") override fun onTouchEvent(t: MotionEvent): Boolean {
            when (t.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    zone = Zone.CANVAS; root.findFocus()?.clearFocus(); grab = -1; resize = false; moved = false; pinch = 0f; sx = t.x; sy = t.y
                    draft.els.getOrNull(sel)?.let { e -> val (hx, hy) = handle(e); if (hypot(t.x - hx, t.y - hy) < Ui.px(26)) { resize = true; grab = sel; return true } }
                    // Das oberste, naechstgelegene Element unter dem Finger.
                    val hits = draft.els.flatMapIndexed { i, e -> listOfNotNull(Triple(i, false, hypot(t.x - geo.x(e.x), t.y - geo.y(e.y)) / touchRadius(e)), if (e.kind == Kind.SWIPE) Triple(i, true, hypot(t.x - geo.x(e.x2), t.y - geo.y(e.y2)) / Ui.px(30)) else null) }
                    val h = hits.filter { it.third < 1.1f }.minByOrNull { it.third }
                    if (h != null) { grab = h.first; grabEnd = h.second; val e = draft.els[grab]; dx = (if (grabEnd) geo.x(e.x2) else geo.x(e.x)) - t.x; dy = (if (grabEnd) geo.y(e.y2) else geo.y(e.y)) - t.y; if (sel != grab || end != grabEnd) { sel = grab; end = grabEnd; refresh(true) } }
                    hint()
                }
                MotionEvent.ACTION_POINTER_DOWN -> if (t.pointerCount == 2 && sel >= 0) { grab = sel; pinch = hypot(t.getX(0) - t.getX(1), t.getY(0) - t.getY(1)) }
                MotionEvent.ACTION_MOVE -> {
                    if (grab < 0 || grab != sel) return true
                    if (pinch > 0 && t.pointerCount >= 2) { val d = hypot(t.getX(0) - t.getX(1), t.getY(0) - t.getY(1)); if (d > 10) { edit("size") { scaled(it, d / pinch) }; pinch = d }; return true }
                    if (pinch > 0) return true
                    if (!moved && hypot(t.x - sx, t.y - sy) < Ui.px(6)) return true
                    moved = true
                    if (resize) edit("size") { e -> val r = hypot(t.x - geo.x(e.x), t.y - geo.y(e.y)) / geo.h; if (e.kind == Kind.BUTTON || e.kind == Kind.SWIPE) e.copy(size = r * 2) else e.copy(radius = r) }
                    else edit("pos") { e -> place(e, end, t.x + dx, t.y + dy) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { if (resize) properties(); grab = -1; pinch = 0f }
            }
            return true
        }
    }
}
