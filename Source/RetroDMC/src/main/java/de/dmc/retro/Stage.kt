package de.dmc.retro

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.LruCache
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import java.io.File
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/** Tasten der Oberflaeche, benannt nach der Nintendo-Beschriftung. */
enum class Key { UP, DOWN, LEFT, RIGHT, A, B, X, Y, L, R, ZL, ZR, START, SELECT }

/** Zeichenflaeche mit festen Massen: immer mindestens 1280 x 720 Einheiten, egal ob Handheld oder Fernseher. */
class Gfx {
    lateinit var c: Canvas; var w = 1280f; var h = 720f; var time = 0f
    val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG); private val r = RectF()
    val th get() = Theme.now
    fun rect(x: Float, y: Float, w: Float, h: Float, col: Int, rad: Float = 0f) { p.shader = null; p.style = Paint.Style.FILL; p.color = col; r.set(x, y, x + w, y + h); if (rad > 0) c.drawRoundRect(r, rad, rad, p) else c.drawRect(r, p) }
    fun frame(x: Float, y: Float, w: Float, h: Float, col: Int, rad: Float, width: Float) { p.shader = null; p.style = Paint.Style.STROKE; p.strokeWidth = width; p.color = col; r.set(x, y, x + w, y + h); c.drawRoundRect(r, rad, rad, p); p.style = Paint.Style.FILL }
    fun grad(x: Float, y: Float, w: Float, h: Float, a: Int, b: Int, vertical: Boolean = true) { p.style = Paint.Style.FILL; p.color = Color.WHITE; p.shader = LinearGradient(x, y, if (vertical) x else x + w, if (vertical) y + h else y, a, b, Shader.TileMode.CLAMP); c.drawRect(x, y, x + w, y + h, p); p.shader = null }
    fun face(size: Float, bold: Boolean) { p.typeface = if (bold) th.title else th.body; p.textSize = size * if (bold) th.titleScale else th.bodyScale }
    /** Zeichnet eine Zeile, y ist die Oberkante. align: 0 links, 1 Mitte, 2 rechts. Zu lange Texte enden mit Punkten. */
    fun text(s: String, x: Float, y: Float, size: Float, col: Int = th.text, bold: Boolean = false, align: Int = 0, max: Float = 9999f): Float {
        face(size, bold); p.shader = null; p.style = Paint.Style.FILL; p.color = col; var o = s; var tw = p.measureText(o)
        if (tw > max) { val n = p.breakText(s, true, max - p.measureText("…"), null); o = s.take(n).trimEnd() + "…"; tw = p.measureText(o) }
        c.drawText(o, when (align) { 1 -> x - tw / 2; 2 -> x - tw; else -> x }, y + size * .82f, p); return tw
    }
    fun width(s: String, size: Float, bold: Boolean = false): Float { face(size, bold); return p.measureText(s) }
    /** Bricht einen Absatz um. Ergebnis: benoetigte Hoehe. */
    fun wrap(s: String, x: Float, y: Float, w: Float, size: Float, col: Int, lines: Int = 99, draw: Boolean = true, gap: Float = 1.32f): Float {
        face(size, false); var yy = y; var n = 0
        for (para in s.split('\n')) { var rest = para; do {
            if (n >= lines) return yy - y; face(size, false); var k = p.breakText(rest, true, w, null).coerceAtLeast(if (rest.isEmpty()) 0 else 1)
            if (k < rest.length) { val sp = rest.lastIndexOf(' ', k); if (sp > 0) k = sp }
            var line = rest.take(k); rest = rest.drop(k).trimStart(); if (n == lines - 1 && rest.isNotEmpty()) line = line.dropLast(1) + "…"
            if (draw) text(line, x, yy, size, col); yy += size * gap; n++
        } while (rest.isNotEmpty()) }
        return yy - y
    }
    /** Bild in ein Rechteck einpassen (fill = ausfuellen und beschneiden). Ergebnis: gezeichnetes Rechteck. */
    fun image(b: Bitmap, x: Float, y: Float, w: Float, h: Float, fill: Boolean = false, alpha: Float = 1f, rad: Float = 0f): RectF {
        val k = if (fill) maxOf(w / b.width, h / b.height) else min(w / b.width, h / b.height); val iw = b.width * k; val ih = b.height * k; val o = RectF(x + (w - iw) / 2, y + (h - ih) / 2, x + (w + iw) / 2, y + (h + ih) / 2)
        p.shader = null; p.color = Color.WHITE; p.alpha = (alpha * 255).toInt().coerceIn(0, 255); val clip = fill || rad > 0
        if (clip) { c.save(); if (rad > 0) { val q = android.graphics.Path(); if (fill) q.addRoundRect(x, y, x + w, y + h, rad, rad, android.graphics.Path.Direction.CW) else q.addRoundRect(o, rad, rad, android.graphics.Path.Direction.CW); c.clipPath(q) } else c.clipRect(x, y, x + w, y + h) }
        p.isFilterBitmap = b.width > 400 || k < 1.5f; c.drawBitmap(b, null, o, p); p.isFilterBitmap = true; p.alpha = 255; if (clip) c.restore(); return o
    }
}
fun Int.alpha(a: Float) = (this and 0xFFFFFF) or (((this ushr 24) * a.coerceIn(0f, 1f)).toInt() shl 24)
fun mix(a: Int, b: Int, k: Float): Int { fun ch(s: Int) = ((a ushr s and 255) + ((b ushr s and 255) - (a ushr s and 255)) * k).toInt() shl s
    return ch(24) or ch(16) or ch(8) or ch(0) }

/** Wert, der weich zu seinem Ziel laeuft. */
class Anim(var v: Float = 0f, private val speed: Float = 13f) {
    var to = v
    fun step(dt: Float): Boolean { if (!Img.motion || abs(to - v) < .0008f) { val c = v != to; v = to; return c }; v += (to - v) * (1 - exp(-speed * dt)); return true }
    fun snap(x: Float) { v = x; to = x }
}

/** Bilder im Hintergrund laden, verkleinert auf die benoetigte Groesse. */
object Img {
    var motion = true; var changed: (() -> Unit)? = null
    private val none = Any(); private val cache = object : LruCache<String, Any>(48 shl 10) { override fun sizeOf(k: String, v: Any) = if (v is Bitmap) v.byteCount / 1024 + 1 else 1 }
    private val busy = HashSet<String>()
    private fun load(key: String, make: () -> Bitmap?): Bitmap? {
        cache.get(key)?.let { return it as? Bitmap }
        if (busy.add(key)) App.net.execute { val b = runCatching(make).getOrNull(); App.ui { busy -= key; cache.put(key, b ?: none); changed?.invoke() } }
        return null
    }
    fun file(path: String, px: Int = 640): Bitmap? = if (path.isEmpty()) null else load("$px:$path") {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(path, o); var k = 1; while (maxOf(o.outWidth, o.outHeight) / (k * 2) >= px) k *= 2
        BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = k })
    }
    fun icon(pkg: String): Bitmap? = load("app:$pkg") {
        val pm = App.c.packageManager; val i = pm.getApplicationInfo(pkg, 0); val d = pm.getApplicationIcon(i); Bitmap.createBitmap(288, 288, Bitmap.Config.ARGB_8888).also { b -> d.setBounds(0, 0, 288, 288); d.draw(Canvas(b)) }
    }
    fun forget(path: String) { cache.snapshot().keys.filter { it.endsWith(":$path") }.forEach(cache::remove) }
    fun clear() = cache.evictAll()
}

/** Eine Seite oder ein Menue. [overlay]: die Seite darunter bleibt sichtbar. */
abstract class Screen {
    lateinit var stage: Stage; val hasStage get() = ::stage.isInitialized
    open val overlay = false
    /** 0 = unsichtbar, 1 = ganz da. */
    val show = Anim(0f, 11f); var dt = 0f
    open fun enter() {}
    /** Wieder oben, z. B. nach dem Schliessen eines Menues oder der Rueckkehr aus einem Spiel. */
    open fun resume() {}
    open fun leave() {}
    abstract fun draw(g: Gfx)
    /** true, solange sich etwas bewegt. */
    open fun step(dt: Float) = false
    abstract fun key(k: Key, repeat: Boolean)
    open fun tap(x: Float, y: Float) {}
    open fun hold(x: Float, y: Float) {}
    open fun drag(dx: Float, dy: Float, x: Float, y: Float) {}
    open fun release(vx: Float, vy: Float) {}
    open fun wheel(d: Int) { key(if (d < 0) Key.UP else Key.DOWN, false) }
    open fun type(s: String) = false
    open fun hints(): List<Pair<Key, String>> = emptyList()
    fun redraw() = stage.postInvalidateOnAnimation()
    fun close() = stage.pop(this)
}

/** Verwaltet die Seiten, Uebergaenge, Tasten und die Tastenleiste unten. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class Stage(c: Context, private val clear: Boolean = false) : View(c) {
    private val g = Gfx(); private val stack = ArrayList<Screen>(); private var last = 0L; private var k = 1f; private var gone: Screen? = null; private var back = false
    var family = "nintendo"; var toast = ""; private var toastAt = 0L
    val top get() = stack.lastOrNull(); val depth get() = stack.size
    /** Lautlos im Spielmenue, sonst kurze Klickgeraeusche. */
    var onSound: ((Int) -> Unit)? = null

    init { isFocusable = true; isFocusableInTouchMode = true; defaultFocusHighlightEnabled = false; Img.changed = { postInvalidateOnAnimation() } }

    fun push(s: Screen) { s.stage = this; stack += s; s.show.snap(0f); s.show.to = 1f; gone = null; back = false; s.enter(); last = 0; postInvalidateOnAnimation() }
    fun pop(s: Screen? = top) { val x = s ?: return; if (!stack.remove(x)) return; x.leave(); x.show.to = 0f; gone = x; back = true; top?.resume(); postInvalidateOnAnimation() }
    fun reset(s: Screen) { stack.toList().forEach { it.leave() }; stack.clear(); gone = null; push(s) }
    fun popTo(n: Int) { while (stack.size > n) pop() }
    fun say(s: String) { toast = s; toastAt = System.currentTimeMillis(); postInvalidateOnAnimation() }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { k = min(w / 1280f, h / 720f); g.w = w / k; g.h = h / k }

    override fun onDraw(cv: Canvas) {
        val now = System.nanoTime(); val dt = if (last == 0L) .016f else ((now - last) / 1e9f).coerceAtMost(.05f); last = now; g.time += dt; g.c = cv; var busy = false
        cv.save(); cv.scale(k, k)
        val from = stack.indexOfLast { !it.overlay }.coerceAtLeast(0); val t = top
        for (i in from until stack.size) {
            val s = stack[i]; s.dt = dt; busy = s.show.step(dt) or busy; busy = s.step(dt) or busy
            val under = i == from && s.show.v < 1f && from > 0 && !s.overlay
            if (under) { val b = stack[from - 1]; val n = cv.save(); move(cv, b, 1 - s.show.v, false); b.draw(g); cv.restoreToCount(n) }
            val n = cv.save(); if (!s.overlay) move(cv, s, s.show.v, true); s.draw(g); cv.restoreToCount(n)
        }
        gone?.let { s -> s.dt = dt; busy = s.show.step(dt) or busy; if (s.show.v > .02f) { val n = cv.save(); if (!s.overlay) move(cv, s, s.show.v, true); s.draw(g); cv.restoreToCount(n) } else gone = null }
        if (t != null && !clear || t is MenuScreen || t is KeyboardScreen) help(t!!.hints())
        if (toast.isNotEmpty()) {
            val a = System.currentTimeMillis() - toastAt; if (a > 3400) toast = "" else {
                val f = min(1f, min(a / 160f, (3400 - a) / 300f)); val w = g.width(toast, 20f).coerceAtMost(g.w - 120) + 56; g.rect((g.w - w) / 2, 26f - 20 * (1 - f), w, 48f, 0xF0202026.toInt().alpha(f), 24f); g.text(toast, g.w / 2, 40f - 20 * (1 - f), 20f, Color.WHITE.alpha(f), align = 1, max = g.w - 120)
                if (f < 1f) busy = true else postInvalidateDelayed(100)
            }
        }
        if (g.th.scanlines && !clear) { g.p.shader = null; g.p.color = 0x22000000; var y = 0f; while (y < g.h) { cv.drawRect(0f, y, g.w, y + 1.5f, g.p); y += 4f } }
        cv.restore()
        if (busy) postInvalidateOnAnimation() else last = 0
    }
    private fun move(cv: Canvas, s: Screen, v: Float, front: Boolean) {
        when (g.th.motion) {
            "slide" -> cv.translate(if (front) (1 - v) * g.w else -(1 - v) * g.w * .3f, 0f)
            "zoom" -> if (front) { val z = .82f + .18f * v; cv.scale(z, z, g.w / 2, g.h / 2); cv.saveLayerAlpha(0f, 0f, g.w, g.h, (v * 255).toInt()) }
            else -> if (front && v < 1f) cv.saveLayerAlpha(0f, 0f, g.w, g.h, (v * 255).toInt())
        }
    }

    fun label(x: Key): String = when (family) {
        "playstation" -> when (x) { Key.A -> "✕"; Key.B -> "○"; Key.X -> "△"; Key.Y -> "□"; Key.L -> "L1"; Key.R -> "R1"; Key.ZL -> "L2"; Key.ZR -> "R2"; Key.START -> "OPT"; Key.SELECT -> "SH"; else -> arrows(x) }
        "xbox" -> when (x) { Key.A -> "A"; Key.B -> "B"; Key.X -> "Y"; Key.Y -> "X"; Key.L -> "LB"; Key.R -> "RB"; Key.ZL -> "LT"; Key.ZR -> "RT"; Key.START -> "≡"; Key.SELECT -> "⧉"; else -> arrows(x) }
        "keyboard" -> when (x) { Key.A -> "↵"; Key.B -> "Esc"; Key.X -> "F2"; Key.Y -> "F3"; Key.L -> "Bild↑"; Key.R -> "Bild↓"; Key.ZL -> "Pos1"; Key.ZR -> t("Ende", "End"); Key.START -> "F1"; Key.SELECT -> "F4"; else -> arrows(x) }
        else -> when (x) { Key.START -> "+"; Key.SELECT -> "−"; Key.A, Key.B, Key.X, Key.Y, Key.L, Key.R, Key.ZL, Key.ZR -> x.name; else -> arrows(x) }
    }
    private fun arrows(x: Key) = when (x) { Key.UP, Key.DOWN -> "▲▼"; else -> "◀▶" }
    private val hot = ArrayList<Triple<Float, Float, Key>>()
    private fun help(l: List<Pair<Key, String>>) {
        hot.clear(); if (l.isEmpty()) return; val y = g.h - 40; g.rect(0f, y, g.w, 40f, 0xB3000000.toInt()); var x = 26f
        for ((key, s) in l) {
            val lab = label(key); val lw = maxOf(26f, g.p.run { typeface = Typeface.DEFAULT_BOLD; textSize = 15f; measureText(lab) } + 14); val x0 = x
            g.rect(x, y + 7, lw, 26f, 0xFFF2F2F4.toInt(), 13f); g.p.typeface = Typeface.DEFAULT_BOLD; g.p.textSize = 15f; g.p.color = 0xFF202024.toInt(); g.c.drawText(lab, x + (lw - g.p.measureText(lab)) / 2, y + 25.5f, g.p); x += lw + 8
            x += g.text(s, x, y + 11, 17f, Color.WHITE) + 26; hot += Triple(x0, x - 12, key); if (x > g.w - 90) break
        }
    }

    // ---- Eingaben ------------------------------------------------------------------------------------------
    private var held: Key? = null; private var n = 0
    private val again = object : Runnable { override fun run() { val h = held ?: return; n++; press(h, true); postDelayed(this, if (n > 14) 36 else 85) } }
    fun press(x: Key, repeat: Boolean = false) { if (!repeat) onSound?.invoke(when (x) { Key.A -> 1; Key.B -> 2; else -> 0 }); top?.key(x, repeat); postInvalidateOnAnimation() }
    fun down(x: Key) { press(x); if (x <= Key.RIGHT || x == Key.L || x == Key.R) { held = x; n = 0; removeCallbacks(again); postDelayed(again, 360) } }
    fun up(x: Key) { if (held == x) { held = null; removeCallbacks(again) } }
    fun stopRepeat() { held = null; removeCallbacks(again) }
    /** Zeichen von einer echten Tastatur. */
    fun typed(e: KeyEvent): Boolean { val s = top ?: return false; if (e.keyCode == KeyEvent.KEYCODE_DEL) return s.type("\b"); val u = e.unicodeChar; return u >= 32 && s.type(String(Character.toChars(u))) }

    private val touch = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean { val x = e.x / k; val y = e.y / k; val b = if (y > g.h - 44) hot.firstOrNull { x >= it.first && x <= it.second } else null; if (b != null) press(b.third) else top?.tap(x, y); postInvalidateOnAnimation(); return true }
        override fun onLongPress(e: MotionEvent) { top?.hold(e.x / k, e.y / k); postInvalidateOnAnimation() }
        override fun onScroll(a: MotionEvent?, e: MotionEvent, dx: Float, dy: Float): Boolean { top?.drag(-dx / k, -dy / k, e.x / k, e.y / k); postInvalidateOnAnimation(); return true }
        override fun onFling(a: MotionEvent?, e: MotionEvent, vx: Float, vy: Float): Boolean { fling = true; top?.release(vx / k, vy / k); postInvalidateOnAnimation(); return true }
    })
    private var fling = false
    override fun onTouchEvent(e: MotionEvent): Boolean { fling = false; touch.onTouchEvent(e); if (e.actionMasked == MotionEvent.ACTION_UP && !fling || e.actionMasked == MotionEvent.ACTION_CANCEL) { top?.release(0f, 0f); postInvalidateOnAnimation() }; return true }
    override fun onGenericMotionEvent(e: MotionEvent): Boolean { if (e.actionMasked == MotionEvent.ACTION_SCROLL) { val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL); if (v != 0f) { top?.wheel(if (v > 0) -1 else 1); postInvalidateOnAnimation() }; return true }; return super.onGenericMotionEvent(e) }
}

// ---- Menue ---------------------------------------------------------------------------------------------------

/** Zeile eines Menues. [value] wird rechts gezeigt, [side] reagiert auf links und rechts. */
class Row(val label: String, val value: () -> String = { "" }, val info: String = "", val enabled: Boolean = true, val head: Boolean = false, val image: String = "", val side: ((Int) -> Unit)? = null, val run: (() -> Unit)? = null)

fun head(s: String) = Row(s, head = true, enabled = false)
fun toggle(label: String, info: String = "", get: () -> Boolean, set: (Boolean) -> Unit) = Row(label, { if (get()) t("Ein", "On") else t("Aus", "Off") }, info, side = { set(!get()) }, run = { set(!get()) })
/** Auswahl aus festen Werten: links und rechts blaettern, A springt weiter. */
fun <T> pick(label: String, all: List<Pair<T, String>>, info: String = "", get: () -> T, set: (T) -> Unit): Row {
    fun go(d: Int) { val i = all.indexOfFirst { it.first == get() }; set(all[((if (i < 0) 0 else i + d) + all.size) % all.size].first) }
    return Row(label, { all.firstOrNull { it.first == get() }?.second ?: get().toString() }, info, side = ::go, run = { go(1) })
}

/** Menue wie bei EmulationStation: mittig, mit Titel, Werten und Erklaerung. [items] wird nach jeder Aenderung neu gelesen. */
open class MenuScreen(private val title: String, private val message: String = "", private val wide: Boolean = false, private val onBack: (() -> Unit)? = null, private val items: () -> List<Row>) : Screen() {
    override val overlay = true
    protected var rows = emptyList<Row>(); var at = 0; private val scroll = Anim(); private var box = floatArrayOf(0f, 0f, 0f, 0f); private var tops = FloatArray(0); private var free = false
    override fun enter() { rows = items(); at = rows.indexOfFirst { it.enabled }.coerceAtLeast(0) }
    override fun resume() = refresh()
    fun refresh() { rows = items(); at = at.coerceIn(0, maxOf(0, rows.size - 1)); if (rows.getOrNull(at)?.enabled == false) move(1); redraw() }
    override fun step(dt: Float) = scroll.step(dt)
    override fun hints(): List<Pair<Key, String>> { val r = rows.getOrNull(at); return listOfNotNull(Key.UP to t("Auswählen", "Select"), if (r?.side != null) Key.LEFT to t("Ändern", "Change") else null, if (r?.run != null) Key.A to "OK" else null, Key.B to t("Zurück", "Back")) }
    private fun rowH(r: Row, g: Gfx, w: Float) = when { r.head -> 40f; r.image.isNotEmpty() || r.value().startsWith("\u0000") -> 92f; else -> 48f } + 0 * g.w * w
    override fun draw(g: Gfx) {
        val v = show.v; g.rect(0f, 0f, g.w, g.h, 0xA6000000.toInt().alpha(v)); val w = if (wide) minOf(1080f, g.w - 80) else 760f; val x = (g.w - w) / 2
        val info = rows.getOrNull(at)?.info.orEmpty(); val mh = if (message.isEmpty()) 0f else g.wrap(message, 0f, 0f, w - 64, 18f, 0, draw = false) + 10; val ih = if (rows.any { it.info.isNotEmpty() }) 62f else 0f
        val total = rows.map { rowH(it, g, w) }.sum(); val room = minOf(total, g.h - 40 - 70 - 40 - mh - ih - 20); val h = 78 + mh + room + ih + 18; val y = (g.h - 40 - h) / 2 + (1 - v) * 40
        g.c.saveLayerAlpha(0f, 0f, g.w, g.h, (v * 255).toInt()); g.rect(x - 1, y - 1, w + 2, h + 2, g.th.text.alpha(.14f), g.th.radius + 5); g.rect(x, y, w, h, g.th.panel, g.th.radius + 4)
        val pc = if (light(g.th.panel)) 0xFF2D2D2D.toInt() else Color.WHITE; val pd = pc.alpha(.62f)
        g.text(if (g.th.upper) title.uppercase() else title, g.w / 2, y + 24, 28f, pc, true, 1, w - 60); if (mh > 0) g.wrap(message, x + 32, y + 70, w - 64, 18f, pd)
        val ty = y + 72 + mh; box = floatArrayOf(x, ty, w, room); tops = FloatArray(rows.size + 1); for (i in rows.indices) tops[i + 1] = tops[i] + rowH(rows[i], g, w)
        if (!free && rows.isNotEmpty()) scroll.to = (tops[at] + tops[at + 1] - room).div(2).coerceIn(0f, maxOf(0f, total - room)); if (v < .5f) scroll.snap(scroll.to)
        g.c.save(); g.c.clipRect(x, ty, x + w, ty + room)
        rows.forEachIndexed { i, r ->
            val yy = ty + tops[i] - scroll.v; val rh = tops[i + 1] - tops[i]; if (yy > ty + room || yy + rh < ty) return@forEachIndexed
            if (r.head) { g.text(r.label.uppercase(), x + 32, yy + 16, 15f, g.th.accent, true); return@forEachIndexed }
            val s = i == at; if (s) g.rect(x + 14, yy + 2, w - 28, rh - 4, g.th.sel, g.th.radius); val col = if (s) g.th.selText else if (r.enabled) pc else pd.alpha(.5f); var lx = x + 32
            if (r.image.isNotEmpty()) { Img.file(r.image, 320)?.let { g.image(it, lx, yy + 8, 128f, rh - 16, rad = 4f) }; lx += 146 }
            val value = r.value().removePrefix("\u0000"); val vw = if (value.isEmpty()) 0f else minOf(g.width(value, 19f), w * .5f); val arrows = s && r.side != null
            g.text(r.label, lx, yy + (rh - 20) / 2, 20f, col, max = x + w - 40 - lx - vw - (if (arrows) 56 else 12)); if (value.isNotEmpty()) g.text(value, x + w - 32 - (if (arrows) 24 else 0), yy + (rh - 19) / 2, 19f, if (s) col else pd, align = 2, max = w * .5f)
            if (arrows) { g.text("›", x + w - 34, yy + (rh - 26) / 2, 24f, col); g.text("‹", x + w - 32 - 24 - vw - 18, yy + (rh - 26) / 2, 24f, col) } else if (value.isEmpty() && r.run != null && r.info == ">") g.text("›", x + w - 40, yy + (rh - 26) / 2, 24f, col)
        }
        g.c.restore(); if (total > room) { val bh = room * room / total; g.rect(x + w - 8, ty + scroll.v / total * room, 4f, bh, pd.alpha(.6f), 2f) }
        if (ih > 0 && info.length > 1) g.wrap(info, x + 32, ty + room + 12, w - 64, 16f, pd, 3, gap = 1.22f)
        g.c.restore()
    }
    private fun light(c: Int) = Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c) > 1500
    private fun move(d: Int) { if (rows.none { it.enabled }) return; var i = at; do i = (i + d + rows.size) % rows.size while (!rows[i].enabled); at = i; free = false }
    override fun key(k: Key, repeat: Boolean) {
        val r = rows.getOrNull(at)
        when (k) {
            Key.UP -> if (!repeat || at > 0) move(-1); Key.DOWN -> if (!repeat || at < rows.size - 1) move(1)
            Key.LEFT, Key.RIGHT -> r?.side?.let { it(if (k == Key.LEFT) -1 else 1); if (stage.top === this) refresh() }
            Key.A -> if (!repeat && r?.enabled == true) r.run?.let { it(); if (stage.top === this) refresh() }
            Key.B -> if (!repeat) { close(); onBack?.invoke() }
            Key.L -> kotlin.repeat(6) { if (at > 0) move(-1) }; Key.R -> kotlin.repeat(6) { if (at < rows.size - 1) move(1) }
            else -> Unit
        }
    }
    override fun tap(x: Float, y: Float) {
        if (x < box[0] || x > box[0] + box[2]) { close(); onBack?.invoke(); return }; if (y < box[1] || y > box[1] + box[3]) return
        val i = rows.indices.firstOrNull { y + scroll.v - box[1] < tops[it + 1] } ?: return; val r = rows[i]; if (!r.enabled) return; at = i; free = true
        if (r.side != null && x > box[0] + box[2] * .5f) r.side.invoke(if (x > box[0] + box[2] - 70) 1 else if (r.run != null) 1 else -1) else r.run?.invoke(); if (stage.top === this) refresh()
    }
    override fun drag(dx: Float, dy: Float, x: Float, y: Float) { free = true; scroll.snap((scroll.v - dy).coerceIn(0f, maxOf(0f, (tops.lastOrNull() ?: 0f) - box[3]))) }
    override fun wheel(d: Int) { free = true; scroll.to = (scroll.to + d * 90).coerceIn(0f, maxOf(0f, (tops.lastOrNull() ?: 0f) - box[3])) }
}
fun Stage.ask(title: String, message: String, yes: String, no: String = t("Abbrechen", "Cancel"), run: () -> Unit) { val s = arrayOfNulls<MenuScreen>(1); s[0] = MenuScreen(title, message) { listOf(Row(no) { s[0]!!.close() }, Row(yes) { s[0]!!.close(); run() }) }; push(s[0]!!) }
fun Stage.info(title: String, message: String) { val s = arrayOfNulls<MenuScreen>(1); s[0] = MenuScreen(title, message) { listOf(Row("OK") { s[0]!!.close() }) }; push(s[0]!!) }

// ---- Tastatur -------------------------------------------------------------------------------------------------

/** Bildschirmtastatur fuer Controller, Touch und echte Tastaturen. */
class KeyboardScreen(private val title: String, start: String = "", private val secret: Boolean = false, private val live: ((String) -> Unit)? = null, private val done: (String) -> Unit) : Screen() {
    override val overlay = true
    private var s = start; private var shift = false; private var sym = false; private var r = 1; private var col = 0; private var area = floatArrayOf(0f, 0f, 0f)
    private fun rows(): List<List<String>> = (if (sym) listOf("1234567890", "!?.,:;-_+=", "@#€$%&/\\()", "<>[]{}*'\"~") else if (App.german) listOf("1234567890", "qwertzuiop", "asdfghjklö", "yxcvbnmäüß") else listOf("1234567890", "qwertyuiop", "asdfghjkl'", "zxcvbnm,.-")).map { l -> l.map { if (shift && it != 'ß') it.uppercase() else it.toString() } } +
        listOf(listOf("⇧", if (sym) "abc" else "#+=", t("Leer", "Space"), "⌫", "OK"))
    override fun hints() = listOf(Key.A to t("Eingeben", "Type"), Key.Y to t("Löschen", "Delete"), Key.X to t("Leerzeichen", "Space"), Key.L to "Shift", Key.START to t("Fertig", "Done"), Key.B to t("Abbrechen", "Cancel"))
    override fun draw(g: Gfx) {
        val v = show.v; val h = 400f; val y = g.h - 40 - h * v; g.rect(0f, 0f, g.w, g.h, 0x66000000.alpha(v)); g.rect(0f, y, g.w, h + 40, 0xF516161A.toInt()); val w = 1000f; val x = (g.w - w) / 2
        g.text(title, x, y + 16, 18f, 0xFFB0B0BA.toInt()); g.rect(x, y + 42, w, 50f, 0xFF2A2A31.toInt(), 8f); val shown = if (secret) "•".repeat(s.length) else s; g.text((if (g.width(shown, 24f) > w - 60) "…" + shown.takeLast(50) else shown) + "|", x + 18, y + 55, 24f, Color.WHITE, max = w - 30); area = floatArrayOf(x, y + 104, w)
        rows().forEachIndexed { i, l -> val kw = w / l.size; l.forEachIndexed { n, t -> val on = i == r && n == col.coerceAtMost(l.size - 1); val kx = x + n * kw; val ky = y + 104 + i * 57; g.rect(kx + 3, ky + 3, kw - 6, 51f, if (on) g.th.accent else 0xFF33333B.toInt(), 7f); g.text(t, kx + kw / 2, ky + 18, 22f, Color.WHITE, align = 1) } }
    }
    private fun put(x: String) { s = if (x == "\b") s.dropLast(1) else (s + x).take(120); if (shift && x.length == 1 && x[0].isLetter()) shift = false; live?.invoke(s) }
    private fun hit(x: String) { when (x) { "⇧" -> shift = !shift; "abc", "#+=" -> sym = !sym; "⌫" -> put("\b"); "OK" -> finish(); t("Leer", "Space") -> put(" "); else -> put(x) } }
    private fun finish() { close(); done(s) }
    override fun key(k: Key, repeat: Boolean) {
        val l = rows(); when (k) {
            Key.UP, Key.DOWN -> { val o = l[r].size; r = (r + (if (k == Key.UP) -1 else 1) + l.size) % l.size; col = (col.coerceAtMost(o - 1) * l[r].size / o + if (o < l[r].size) l[r].size / o / 2 else 0).coerceIn(0, l[r].size - 1) }
            Key.LEFT -> col = (col.coerceAtMost(l[r].size - 1) - 1 + l[r].size) % l[r].size; Key.RIGHT -> col = (col + 1) % l[r].size
            Key.A -> hit(l[r][col.coerceAtMost(l[r].size - 1)]); Key.Y -> put("\b"); Key.X -> put(" "); Key.L -> if (!repeat) shift = !shift; Key.R -> if (!repeat) sym = !sym; Key.START -> finish(); Key.B -> { live?.invoke(""); close() }; else -> Unit
        }
    }
    override fun tap(x: Float, y: Float) { if (y < area[1] - 104) { close(); return }; val l = rows(); val i = ((y - area[1]) / 57).toInt(); if (y < area[1] || i !in l.indices || x < area[0] || x >= area[0] + area[2]) return; r = i; col = ((x - area[0]) / (area[2] / l[i].size)).toInt(); hit(l[i][col]) }
    override fun type(s: String): Boolean { if (s == "\n") finish() else put(s); return true }
}
