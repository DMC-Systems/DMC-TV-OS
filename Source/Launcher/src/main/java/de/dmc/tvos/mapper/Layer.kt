package de.dmc.tvos.mapper

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.FocusFinder
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import de.dmc.common.FocusCard
import de.dmc.common.Ui

/** Bedienbefehle fuer Overlays, egal ob sie vom Controller oder von DMC Remote kommen. */
enum class Nav { UP, DOWN, LEFT, RIGHT, OK, BACK, X, Y, L, R, PLUS, MINUS }

/** Zeile, deren Wert links/rechts verstellt. */
interface Adjustable { fun adjust(dir: Int) }

class Choice(val label: String, val detail: String = "", val run: () -> Unit)

/** Fenster ueber der laufenden App. Sie nehmen dem Spiel nie den Fokus, es laeuft deshalb weiter. */
class Windows(private val s: AccessibilityService) {
    private val wm = s.getSystemService(WindowManager::class.java)
    fun size(): Point = Point().also { @Suppress("DEPRECATION") s.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(it) }

    /** Gleiche Skalierung wie der Launcher, passend zur aktuellen Aufloesung. */
    fun scale() {
        val p = size(); val user = s.getSharedPreferences("dmc", 0).getInt("scale", 100) / 100f
        Ui.scale = minOf(maxOf(p.x, p.y) / 1280f, minOf(p.x, p.y) / 720f).coerceAtLeast(.4f) * user
        Ui.accent = de.dmc.tvos.Profiles.prefs(s).getInt("accent", Ui.RED)
    }

    fun add(v: View, title: String, touch: Boolean, w: Int = -1, h: Int = -1, gravity: Int = Gravity.TOP or Gravity.START, x: Int = 0, y: Int = 0): Boolean {
        val f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
            (if (touch) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        val p = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, f, PixelFormat.TRANSLUCENT)
        p.gravity = gravity; p.x = x; p.y = y; p.title = title; p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (android.os.Build.VERSION.SDK_INT >= 30) p.setFitInsetsTypes(0)
        return runCatching { wm.addView(v, p) }.isSuccess
    }
    fun remove(v: View?) { if (v != null) runCatching { wm.removeViewImmediate(v) } }
}

/** Bildschirmfuellende Ebene mit Menues darueber. Steuerung ueber [nav], weil das Fenster keinen Tastaturfokus besitzt. */
open class Layer(protected val m: GameMapper) {
    protected val c: AccessibilityService = m.service
    val root = FrameLayout(c)
    private val modals = ArrayList<Modal>()
    private inner class Modal(val view: ViewGroup, val before: View?, val cancel: (() -> Unit)?, val pad: NamePad? = null)
    val modal get() = modals.isNotEmpty()
    val naming get() = modals.lastOrNull()?.pad
    protected val main = Handler(Looper.getMainLooper())

    open fun show(): Boolean { m.windows.scale(); return m.windows.add(root, "DMC GameMapper", true) }
    open fun remove() { m.windows.remove(root) }

    open fun nav(n: Nav, repeat: Boolean = false) { if (modal) modalNav(n, repeat) }

    private fun modalNav(n: Nav, repeat: Boolean) {
        val t = modals.last()
        if (t.pad != null && t.pad.nav(n)) return
        when (n) {
            Nav.UP, Nav.DOWN, Nav.LEFT, Nav.RIGHT -> move(t.view, n)
            Nav.OK -> if (!repeat) t.view.findFocus()?.performClick()
            Nav.BACK -> if (!repeat) cancelModal()
            else -> Unit
        }
    }
    fun cancelModal() { val t = modals.lastOrNull() ?: return; close(t); t.cancel?.invoke() }
    private fun close(t: Modal) { modals -= t; root.removeView(t.view); if (!modal) t.before?.takeIf { it.isAttachedToWindow }?.requestFocus() }
    fun closeModals() { modals.toList().forEach { root.removeView(it.view) }; modals.clear() }

    protected fun move(g: ViewGroup, n: Nav) {
        val f = g.findFocus()
        if ((n == Nav.LEFT || n == Nav.RIGHT) && f is Adjustable) return f.adjust(if (n == Nav.LEFT) -1 else 1)
        val d = when (n) { Nav.UP -> View.FOCUS_UP; Nav.DOWN -> View.FOCUS_DOWN; Nav.LEFT -> View.FOCUS_LEFT; else -> View.FOCUS_RIGHT }
        if (f == null) g.requestFocus(View.FOCUS_DOWN) else FocusFinder.getInstance().findNextFocus(g, f, d)?.requestFocus(d)
    }

    private fun push(box: View, w: Int, cancel: (() -> Unit)?, pad: NamePad? = null): Modal {
        val v = FrameLayout(c).apply {
            setBackgroundColor(0x99000000.toInt()); isClickable = true; isFocusable = false; setPadding(0, Ui.px(36), 0, Ui.px(36))
            setOnClickListener { cancelModal() }
            addView(box.apply { isClickable = true; isFocusable = false }, FrameLayout.LayoutParams(w, -2, Gravity.CENTER))
        }
        val t = Modal(v, root.findFocus(), cancel, pad); modals += t; root.addView(v, -1, -1); return t
    }

    fun panel() = Ui.column(c).apply { background = Ui.round(0xF01B1B20.toInt(), 22, 1, 0xFF3A3A44.toInt()); setPadding(Ui.px(26), Ui.px(24), Ui.px(26), Ui.px(18)) }

    fun menu(title: String, items: List<Choice>, message: String = "", start: Int = 0, cancel: (() -> Unit)? = null) {
        val box = panel(); box.addView(Ui.text(c, title, 24, bold = true), Ui.lp(-1, -2, b = if (message.isEmpty()) 14 else 8))
        if (message.isNotEmpty()) box.addView(Ui.text(c, message, 16, Ui.DIM).apply { setLineSpacing(0f, 1.2f) }, Ui.lp(-1, -2, b = 14))
        val list = Ui.column(c).apply { setPadding(Ui.px(8), Ui.px(6), Ui.px(8), Ui.px(6)) }
        var t: Modal? = null
        items.forEach { i ->
            list.addView(FocusCard(c).apply {
                radius = 12; zoom = 1.02f; contentDescription = i.label
                addView(Ui.row(c).apply {
                    setPadding(Ui.px(18), Ui.px(13), Ui.px(18), Ui.px(13)); addView(Ui.text(c, i.label, 18), LinearLayout.LayoutParams(0, -2, 1f))
                    if (i.detail.isNotEmpty()) addView(Ui.text(c, i.detail, 15, Ui.DIM))
                })
                setOnClickListener { t?.let(::close); i.run() }
            }, Ui.lp(-1, -2, b = 8))
        }
        box.addView(ScrollView(c).apply { isVerticalScrollBarEnabled = false; clipToPadding = false; isFocusable = false; addView(list) }, LinearLayout.LayoutParams(-1, -2, 1f))
        t = push(box, Ui.px(600), cancel); list.getChildAt(start.coerceIn(0, items.lastIndex))?.requestFocus()
    }

    fun ask(title: String, start: String, done: (String) -> Unit) {
        val p = NamePad(c, title, start) { s -> modals.lastOrNull()?.let(::close); m.remoteState(); if (s != null) done(Profile.name(s)) }
        push(p.view, Ui.px(860), { m.remoteState() }, p); m.remoteState()
    }
}

/** Kleine Buchstabentafel fuer Namen. Funktioniert mit Controller, Touch und der Tastatur von DMC Remote. */
class NamePad(private val c: android.content.Context, title: String, start: String, private val done: (String?) -> Unit) {
    private val rows = listOf("1234567890-", "qwertzuiopü", "asdfghjklöä", "yxcvbnmß().")
    private var shift = start.isEmpty(); private var text = start
    private val field = Ui.text(c, "", 24, bold = true).apply { background = Ui.round(0xFF0F0F12.toInt(), 12, 2, 0xFF50505A.toInt()); setPadding(Ui.px(20), Ui.px(14), Ui.px(20), Ui.px(14)); maxLines = 1 }
    private val keys = ArrayList<Pair<android.widget.TextView, String>>()
    val view: LinearLayout = Ui.column(c).apply {
        background = Ui.round(0xF01B1B20.toInt(), 22, 1, 0xFF3A3A44.toInt()); setPadding(Ui.px(26), Ui.px(22), Ui.px(26), Ui.px(22)); gravity = Gravity.CENTER_HORIZONTAL
        addView(Ui.text(c, title, 22, bold = true), Ui.lp(-1, -2, b = 12)); addView(field, Ui.lp(-1, -2, b = 12))
        fun key(label: String, w: Int, run: () -> Unit) = FocusCard(c).apply { radius = 9; zoom = 1.05f; contentDescription = label; val t = Ui.text(c, label, 19).apply { gravity = Gravity.CENTER }; if (label.length == 1) keys += t to label
            addView(t, FrameLayout.LayoutParams(-1, -1)); setOnClickListener { run() }; layoutParams = Ui.lp(Ui.px(w), Ui.px(46), l = 3, r = 3, t = 3, b = 3) }
        rows.forEach { r -> addView(Ui.row(c).apply { r.forEach { ch -> addView(key(ch.toString(), 66) { add(if (shift && ch != 'ß') ch.uppercase() else ch.toString()) }) } }, LinearLayout.LayoutParams(-2, -2)) }
        addView(Ui.row(c).apply {
            addView(key("Umschalt", 140) { shift = !shift; paint() }); addView(key("Leerzeichen", 220) { add(" ") }); addView(key("Löschen", 140) { delete(1) }); addView(key("Fertig", 140) { done(text) }.apply { base = Ui.accent })
        }, LinearLayout.LayoutParams(-2, -2))
        post { ((getChildAt(3) as ViewGroup).getChildAt(0)).requestFocus() }
    }
    init { paint() }
    private fun paint() { field.text = if (text.isEmpty()) " " else "$text|"; keys.forEach { (v, l) -> v.text = if (shift && l != "ß") l.uppercase() else l } }
    fun add(s: String) { text = (text + s.filter { !it.isISOControl() }).take(40); if (shift && s.isNotBlank()) shift = false; paint() }
    fun delete(n: Int) { text = text.dropLast(n); paint() }
    fun finish() = done(text)
    fun nav(n: Nav): Boolean { when (n) { Nav.X -> delete(1); Nav.Y -> add(" "); Nav.L -> { shift = !shift; paint() }; Nav.PLUS -> done(text); else -> return false }; return true }
}
