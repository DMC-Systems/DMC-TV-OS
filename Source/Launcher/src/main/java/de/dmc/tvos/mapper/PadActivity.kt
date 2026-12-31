package de.dmc.tvos.mapper

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import de.dmc.common.DmcActivity
import de.dmc.common.KeyMap
import de.dmc.common.Ui
import de.dmc.tvos.PowerService
import kotlin.math.hypot

/** Controller-Test des GameMapper und Kalibrierung der Analogsticks. */
class PadActivity : DmcActivity() {
    private lateinit var pads: Pads
    private lateinit var head: TextView; private lateinit var info: TextView; private lateinit var keysText: TextView; private lateinit var view: Sticks
    private val main = Handler(Looper.getMainLooper())
    private var backAt = 0L
    /** 0 Test, 1 Ruhelage bestaetigen, 2 Ruhelage messen, 3 Sticks kreisen, 4 fertig. */
    private var step = 0
    private val sum = FloatArray(4); private var samples = 0; private val min = FloatArray(4); private val max = FloatArray(4); private val center = FloatArray(4)

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        keys = KeyMap.decode(getSharedPreferences("dmc", MODE_PRIVATE).getString("keys", ""))
        pads = Pads(this) { _, _ -> show() }
        val root = Ui.column(this).apply { setBackgroundColor(Ui.BLACK); setPadding(Ui.px(60), Ui.px(36), Ui.px(60), Ui.px(26)) }
        head = Ui.text(this, "", 28, bold = true).also { root.addView(it) }; info = Ui.text(this, "", 16, Ui.DIM).apply { setLineSpacing(0f, 1.2f) }.also { root.addView(it, Ui.lp(-1, -2, t = 8, b = 10)) }
        view = Sticks().also { root.addView(it, LinearLayout.LayoutParams(-1, 0, 1f)) }; keysText = Ui.text(this, "", 18).also { root.addView(it, Ui.lp(-1, -2, t = 10)) }
        setContentView(root); Ui.immersive(window); if (intent.getBooleanExtra("calibrate", false)) step = 1
    }
    override fun onStart() { super.onStart(); pads.start(); show() }
    override fun onStop() { pads.stop(); main.removeCallbacksAndMessages(null); super.onStop() }

    private fun show() {
        val p = pads.current; val ok = m(p, "E", "S"); head.text = if (step == 0) "Controller-Test" else "Analogsticks kalibrieren"
        info.text = if (p == null) "Kein Controller verbunden." else when (step) {
            0 -> pads.list.joinToString("\n") { "${it.name}: ${Pads.connection(this, it)}, verbunden, Akku ${Pads.battery(it)?.let { n -> "$n %" } ?: "nicht gemeldet"}, ${it.family.label} (${it.model})" } + "\nZum Beenden zweimal ${m(p, "S", "E")} drücken."
            1 -> "Schritt 1 von 2: Lass beide Sticks los und drücke $ok."
            2 -> "Ruhelage wird gemessen. Sticks nicht berühren."
            3 -> "Schritt 2 von 2: Drehe beide Sticks mehrmals am Rand im Kreis und drücke danach $ok."
            else -> "Gespeichert für ${p.name}. Mit $ok beenden."
        }
        draw()
    }
    private fun m(p: PadDevice?, nintendo: String, other: String) = In.short(if (p?.family == Family.NINTENDO) nintendo else other, p?.family ?: Family.GENERIC)
    private fun draw() { val s = pads.state(); keysText.text = "Tasten: " + (s.keys.joinToString("  ") { In.short(it, pads.family) }.ifEmpty { "keine gedrückt" }); view.invalidate() }

    @SuppressLint("GestureBackNavigation") override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val p = pads.of(e.deviceId); val i = p?.input(e.keyCode)
        if (p == null || i == null) return if (e.keyCode == KeyEvent.KEYCODE_BACK) { if (e.action == KeyEvent.ACTION_UP) finish(); true } else super.dispatchKeyEvent(e)
        if (e.repeatCount == 0) {
            pads.use(p); p.key(i, e.action == KeyEvent.ACTION_DOWN)
            if (e.action == KeyEvent.ACTION_DOWN) { val nin = p.family == Family.NINTENDO; if (i == (if (nin) "S" else "E")) { if (step != 0 || e.eventTime - backAt < 1500) finish(); backAt = e.eventTime } else if (i == (if (nin) "E" else "S")) next(p) }
            draw()
        }
        return true
    }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        val p = pads.of(e.deviceId) ?: return super.dispatchGenericMotionEvent(e); p.motion(e); pads.use(p)
        if (step == 3) for (n in 0..3) { min[n] = minOf(min[n], p.raw[n]); max[n] = maxOf(max[n], p.raw[n]) }
        draw(); return true
    }

    private fun next(p: PadDevice) { when (step) {
        1 -> { step = 2; sum.fill(0f); samples = 0; show(); main.postDelayed(object : Runnable { override fun run() {
            for (n in 0..3) sum[n] += p.raw[n]
            if (++samples < 30) main.postDelayed(this, 30) else { for (n in 0..3) { center[n] = (sum[n] / samples).coerceIn(-.5f, .5f); min[n] = center[n]; max[n] = center[n] }; step = 3; show() } } }, 200) }
        3 -> {
            val old = pads.calib(p)
            // Wurde ein Stick nicht bewegt, bleibt sein bisheriger Ausschlag erhalten.
            val ext = FloatArray(4) { n -> minOf(max[n] - center[n], center[n] - min[n]).let { if (it < .4f) old.e[n] else it } }
            pads.prefs.edit().putString("cal:${p.model}", Calib(center.copyOf(), ext, old.dz).encode()).apply(); pads.reload(); PowerService.mapper?.reloadProfiles(); step = 4; show()
        }
        4 -> finish()
    } }

    private inner class Sticks : View(this) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(c: Canvas) {
            val s = pads.state(); val r = minOf(height * .40f, width * .16f); val cy = height * .48f; val dz = pads.current?.let { pads.calib(it).dz } ?: 0f
            fun stick(cx: Float, x: Float, y: Float, click: Boolean, l: String) {
                p.style = Paint.Style.FILL; p.color = 0xFF1C1C21.toInt(); c.drawCircle(cx, cy, r, p); p.style = Paint.Style.STROKE; p.strokeWidth = Ui.px(2).toFloat(); p.color = 0xFF50505A.toInt(); c.drawCircle(cx, cy, r, p); c.drawCircle(cx, cy, r * dz, p)
                p.style = Paint.Style.FILL; p.color = if (click) Color.WHITE else Ui.accent; c.drawCircle(cx + x * r, cy + y * r, r * .13f, p)
                p.color = Ui.DIM; p.textAlign = Paint.Align.CENTER; p.textSize = Ui.px(16).toFloat(); c.drawText("$l   %.2f / %.2f   (%d %%)".format(x, y, (hypot(x, y).coerceAtMost(1f) * 100).toInt()), cx, cy + r + Ui.px(26), p)
            }
            stick(width * .27f, s.lx, s.ly, "L3" in s.keys, "Links"); stick(width * .73f, s.rx, s.ry, "R3" in s.keys, "Rechts")
            fun trigger(cx: Float, v: Float, l: String) { val h = r * 1.6f; val w = Ui.px(30).toFloat(); val t = cy - h / 2; p.style = Paint.Style.FILL; p.color = 0xFF1C1C21.toInt(); c.drawRoundRect(cx - w / 2, t, cx + w / 2, t + h, 8f, 8f, p); p.color = Ui.accent; c.drawRoundRect(cx - w / 2, t + h * (1 - v), cx + w / 2, t + h, 8f, 8f, p); p.color = Ui.DIM; c.drawText("$l ${(v * 100).toInt()} %", cx, t + h + Ui.px(26), p) }
            p.textAlign = Paint.Align.CENTER; trigger(width * .45f, s.l2, In.short("L2", pads.family)); trigger(width * .55f, s.r2, In.short("R2", pads.family))
        }
    }
}
