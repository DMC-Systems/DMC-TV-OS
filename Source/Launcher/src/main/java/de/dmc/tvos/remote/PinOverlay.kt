package de.dmc.tvos.remote

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/** Zeigt den Kopplungscode ueber der laufenden App, bis das Smartphone gekoppelt ist oder die Zeit ablaeuft. */
class PinOverlay(private val s: AccessibilityService) {
    private val wm = s.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var box: LinearLayout? = null
    private var code: TextView? = null
    private val end = Runnable { hide() }

    fun show(name: String, p: Pairing) {
        hide()
        val m = s.resources.displayMetrics; val k = minOf(m.widthPixels, m.heightPixels) / 720f
        fun px(v: Int) = (v * k).toInt()
        fun text(t: String, size: Int, color: Int, bold: Boolean = false) = TextView(s).apply {
            text = t; gravity = Gravity.CENTER; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k); typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        }
        val c = text(spaced(p.show()), 58, 0xFFFFFFFF.toInt(), true).apply { letterSpacing = .08f }; code = c
        val v = LinearLayout(s).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(px(38), px(24), px(38), px(26))
            background = GradientDrawable().apply { setColor(0xF21B1B20.toInt()); cornerRadius = 24 * k; setStroke(px(2), 0xFFE50914.toInt()) }
            addView(text("Fernbedienung koppeln", 18, 0xFFA6A6AE.toInt())); addView(c); addView(text(name, 18, 0xFFE4E4E8.toInt()))
        }
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = px(40); title = "DMC Kopplung"
        }
        runCatching { wm.addView(v, lp); box = v }
        main.postDelayed(end, 120_000)
    }

    fun refresh(p: Pairing) { if (box != null) code?.text = spaced(p.show()) }
    fun hide() { main.removeCallbacks(end); box?.let { runCatching { wm.removeViewImmediate(it) } }; box = null; code = null }

    companion object { fun spaced(c: String) = c.take(3) + " " + c.drop(3) }
}
