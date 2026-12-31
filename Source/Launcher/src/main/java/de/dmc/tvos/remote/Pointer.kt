package de.dmc.tvos.remote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Mauszeiger ueber allen Apps. Klicks und Scrollen gehen als Beruehrungsgesten ueber die offizielle Android-Schnittstelle
 * dispatchGesture an die App unter dem Zeiger. Im Stillstand kostet er keine Rechenzeit, nach fuenf Sekunden verschwindet er.
 */
class Pointer(private val s: AccessibilityService) {
    private val wm = s.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val size = Point(1280, 720)
    private var x = -1f; private var y = -1f
    private var view: View? = null
    private var framePending = false
    private val hide = Runnable { remove() }
    private val params = WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT; title = "DMC Zeiger"
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (android.os.Build.VERSION.SDK_INT >= 30) setFitInsetsTypes(0)
    }

    private inner class Arrow(c: Context, val k: Float) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arrow = Path().apply { moveTo(0f, 0f); lineTo(0f, 25f); lineTo(6f, 19.5f); lineTo(10.5f, 29f); lineTo(15f, 27f); lineTo(10.8f, 17.8f); lineTo(18.5f, 17.8f); close() }
        override fun onDraw(c: Canvas) {
            c.scale(k, k); c.translate(1f, 1f); p.strokeJoin = Paint.Join.ROUND
            p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawPath(arrow, p); p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.color = Color.BLACK; c.drawPath(arrow, p)
        }
    }

    private fun measure() {
        @Suppress("DEPRECATION") s.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealSize(size)
        if (x < 0) { x = size.x / 2f; y = size.y / 2f }
        x = x.coerceIn(0f, size.x - 2f); y = y.coerceIn(0f, size.y - 2f)
    }

    private fun wake() {
        main.removeCallbacks(hide); main.postDelayed(hide, 5000)
        if (view != null) return
        measure()
        val k = minOf(size.x, size.y) / 720f * 1.3f
        params.width = (22 * k).toInt(); params.height = (33 * k).toInt(); params.x = x.toInt(); params.y = y.toInt()
        view = Arrow(s, k).also { v -> runCatching { wm.addView(v, params) }.onFailure { view = null } }
    }

    fun remove() { main.removeCallbacks(hide); view?.let { runCatching { wm.removeViewImmediate(it) } }; view = null }

    /** Bewegung in Einheiten einer 720 Zeilen hohen Flaeche, hoechstens eine Aktualisierung je Bild. */
    fun move(dx: Float, dy: Float) {
        wake(); val k = minOf(size.x, size.y) / 720f
        x = (x + dx * k).coerceIn(0f, size.x - 2f); y = (y + dy * k).coerceIn(0f, size.y - 2f)
        if (!framePending) { framePending = true; Choreographer.getInstance().postFrameCallback { framePending = false; view?.let { v -> params.x = x.toInt(); params.y = y.toInt(); runCatching { wm.updateViewLayout(v, params) } } } }
    }

    fun click(long: Boolean) {
        wake(); if (stroke != null || busy) stopScroll()
        val p = Path().apply { moveTo(x, y); lineTo(x, y) }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, if (long) 750 else 45)).build()
        s.dispatchGesture(g, null, null)
    }

    // ---- Scrollen: eine durchgehende Wischgeste, die in kurzen Abschnitten verlaengert wird -------------------

    private var stroke: GestureDescription.StrokeDescription? = null
    private var fx = 0f; private var fy = 0f; private var px = 0f; private var py = 0f
    private var busy = false; private var ending = false
    private var turn = 0
    private val timeout = Runnable { endScroll() }

    fun scroll(dx: Float, dy: Float) {
        wake(); val k = minOf(size.x, size.y) / 720f
        px += dx * k; py += dy * k; ending = false
        main.removeCallbacks(timeout); main.postDelayed(timeout, 250)
        if (!busy) pump()
    }

    fun endScroll() { main.removeCallbacks(timeout); if (stroke == null && !busy) { px = 0f; py = 0f; return }; ending = true; if (!busy) pump() }
    private fun stopScroll() { main.removeCallbacks(timeout); turn++; stroke = null; busy = false; ending = false; px = 0f; py = 0f }

    private fun pump() {
        val m = minOf(size.x, size.y) * .04f; val old = stroke
        if (old == null) { if (px == 0f && py == 0f) return; fx = x.coerceIn(m, size.x - m); fy = y.coerceIn(m, size.y - m) }
        val nx = (fx + px).coerceIn(m, size.x - m); val ny = (fy + py).coerceIn(m, size.y - m)
        // Am Bildschirmrand den Finger absetzen und an der Zeigerposition neu ansetzen.
        val edge = nx != fx + px || ny != fy + py
        px = fx + px - nx; py = fy + py - ny
        val p = Path().apply { moveTo(fx, fy); lineTo(nx, ny) }; fx = nx; fy = ny
        val go = !ending && !edge
        val next = if (old == null) GestureDescription.StrokeDescription(p, 0, STEP, go) else old.continueStroke(p, 0, STEP, go)
        if (ending) { px = 0f; py = 0f; ending = false }
        stroke = if (go) next else null; busy = true; val me = ++turn
        val ok = s.dispatchGesture(GestureDescription.Builder().addStroke(next).build(), object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) { if (me == turn) { busy = false; if (px != 0f || py != 0f || ending) pump() } }
            override fun onCancelled(g: GestureDescription?) { if (me == turn) stopScroll() }
        }, main)
        if (!ok) stopScroll()
    }

    private companion object { const val STEP = 24L }
}
