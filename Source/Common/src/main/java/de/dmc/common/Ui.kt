package de.dmc.common

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.min

/**
 * Gemeinsames Design. Alle Masse beziehen sich auf eine 1280x720-Flaeche und werden mit [px] auf die
 * echte Aufloesung umgerechnet. So sieht die Oberflaeche im Handheld- und im Dock-Modus gleich aus.
 */
object Ui {
    const val BLACK = 0xFF0A0A0C.toInt()
    const val GREY = 0xFF141414.toInt()
    const val CARD = 0xFF24242B.toInt()
    const val CARD_HI = 0xFF34343D.toInt()
    const val TEXT = 0xFFFFFFFF.toInt()
    const val DIM = 0xFFA6A6AE.toInt()
    const val RED = 0xFFE50914.toInt()

    var scale = 1f
    var accent = RED
    var animations = true

    fun measure(a: Activity, userScale: Float = 1f) {
        val m = a.resources.displayMetrics
        val b = a.windowManager.currentWindowMetricsCompat(m.widthPixels, m.heightPixels)
        scale = min(maxOf(b.first, b.second) / 1280f, minOf(b.first, b.second) / 720f).coerceAtLeast(0.4f) * userScale
    }

    private fun android.view.WindowManager.currentWindowMetricsCompat(w: Int, h: Int): Pair<Int, Int> =
        if (android.os.Build.VERSION.SDK_INT >= 30) currentWindowMetrics.bounds.let { it.width() to it.height() } else w to h

    fun px(v: Number) = (v.toFloat() * scale + 0.5f).toInt()

    fun round(color: Int, radius: Number = 14, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = px(radius).toFloat()
        if (stroke > 0) setStroke(px(stroke).coerceAtLeast(1), strokeColor)
    }

    fun text(c: Context, s: CharSequence, size: Number, color: Int = TEXT, bold: Boolean = false) = TextView(c).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        includeFontPadding = false
    }

    fun row(c: Context) = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; clipChildren = false; clipToPadding = false }
    fun column(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }

    fun lp(w: Int, h: Int, weight: Float = 0f, l: Number = 0, t: Number = 0, r: Number = 0, b: Number = 0) =
        LinearLayout.LayoutParams(w, h, weight).apply { setMargins(px(l), px(t), px(r), px(b)) }

    /** Schaltflaeche mit deutlichem weissen Auswahlrahmen. */
    fun button(c: Context, label: CharSequence, size: Number = 18, onClick: () -> Unit) = FocusCard(c).apply {
        base = CARD; radius = 12; zoom = 1.03f
        addView(text(c, label, size).apply {
            gravity = Gravity.CENTER; setPadding(px(22), px(12), px(22), px(12)); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        contentDescription = label
        setOnClickListener { onClick() }
    }

    fun immersive(w: Window) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false)
            w.decorView.windowInsetsController?.apply {
                hide(WindowInsets.Type.systemBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else @Suppress("DEPRECATION") {
            w.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
    }
}

/** Fokussierbare Kachel: abgerundet, weisser Rahmen und leichte Vergroesserung bei Auswahl. */
open class FocusCard(c: Context) : FrameLayout(c) {
    var base = Ui.CARD
        set(v) { field = v; refresh() }
    var radius: Number = 16
        set(v) { field = v; refresh() }
    var zoom = 1.06f
    /** Hebt z. B. den aktiven Tab hervor, auch wenn er gerade nicht fokussiert ist. */
    var marked = false
        set(v) { field = v; invalidate() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }

    init {
        // Auch im Touch-Modus fokussierbar: nach dem Einschalten ist Android im Touch-Modus und zeigte sonst keine Auswahl.
        isFocusable = true; isFocusableInTouchMode = true; isClickable = true; clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, Ui.px(radius).toFloat())
        }
        defaultFocusHighlightEnabled = false
        refresh()
    }

    /** Zuerst fokussieren, damit schon das erste Antippen als Klick zaehlt. */
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN && !isFocused && isFocusable) requestFocusFromTouch()
        return super.onTouchEvent(e)
    }

    private fun refresh() { background = Ui.round(base, radius) }

    override fun onFocusChanged(gain: Boolean, dir: Int, prev: android.graphics.Rect?) {
        super.onFocusChanged(gain, dir, prev)
        val z = if (gain) zoom else 1f
        translationZ = if (gain) Ui.px(8).toFloat() else 0f
        if (Ui.animations) animate().scaleX(z).scaleY(z).setDuration(130).start() else { scaleX = z; scaleY = z }
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val r = Ui.px(radius).toFloat()
        if (isFocused) {
            val w = Ui.px(4).coerceAtLeast(2).toFloat(); ring.style = Paint.Style.STROKE; ring.strokeWidth = w; ring.color = Color.WHITE
            canvas.drawRoundRect(w / 2, w / 2, width - w / 2, height - w / 2, r - w / 2, r - w / 2, ring)
        } else if (marked) {
            ring.style = Paint.Style.FILL; ring.color = Ui.accent
            val h = Ui.px(4).toFloat()
            canvas.drawRoundRect(width * .28f, height - h * 1.6f, width * .72f, height - h * .6f, h, h, ring)
        }
    }
}

/** DMC-Bildmarke: ein D, dessen Innenraum das rote Play-Dreieck traegt (Koordinaten wie Assets/Logos/dmc_mark.svg). */
class LogoView(c: Context, var body: Int = Color.WHITE) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) = draw(canvas, p, 0f, 0f, min(width, height).toFloat(), body, Ui.RED, 1f)

    companion object {
        fun draw(c: Canvas, p: Paint, x: Float, y: Float, size: Float, body: Int, play: Int, playScale: Float) {
            c.save(); c.translate(x, y); c.scale(size / 512f, size / 512f)
            p.style = Paint.Style.FILL; p.color = body
            val d = Path().apply {
                fillType = Path.FillType.EVEN_ODD
                moveTo(112f, 72f); lineTo(248f, 72f); arcTo(64f, 72f, 432f, 440f, -90f, 180f, false)
                lineTo(112f, 440f); quadTo(88f, 440f, 88f, 416f); lineTo(88f, 96f); quadTo(88f, 72f, 112f, 72f); close()
                moveTo(156f, 140f); lineTo(248f, 140f); arcTo(132f, 140f, 364f, 372f, -90f, 180f, false); lineTo(156f, 372f); close()
            }
            c.drawPath(d, p)
            if (playScale > 0f) {
                c.scale(playScale, playScale, 246f, 256f)
                p.color = play; p.style = Paint.Style.FILL_AND_STROKE; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = 20f
                c.drawPath(Path().apply { moveTo(208f, 198f); lineTo(310f, 256f); lineTo(208f, 314f); close() }, p)
                p.style = Paint.Style.FILL; p.strokeWidth = 0f
            }
            c.restore()
        }
    }
}

class MenuItem(val label: String, val detail: String = "", val run: () -> Unit)

/** Activity-Basis: uebersetzt Controllertasten in DMC-Aktionen und schuetzt vor doppelter Verarbeitung. */
abstract class DmcActivity : Activity() {
    var keys = KeyMap()
    /** Wird gesetzt, solange eine Taste angelernt wird. */
    var capture: ((Int) -> Unit)? = null

    override fun onCreate(b: Bundle?) {
        CrashLog.install(applicationContext)
        super.onCreate(b)
    }

    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); if (f) Ui.immersive(window) }

    private val remote = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: Context, i: android.content.Intent) { if (onRemoteKey(i.getIntExtra("key", 0)) && isOrderedBroadcast) resultCode = RemoteKeys.HANDLED }
    }
    // Nur waehrend die App sichtbar ist und nur fuer Absender mit der DMC-Signatur.
    override fun onResume() {
        super.onResume()
        val f = android.content.IntentFilter(RemoteKeys.ACTION)
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(remote, f, RemoteKeys.PERMISSION, null, Context.RECEIVER_EXPORTED)
        else @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag") registerReceiver(remote, f, RemoteKeys.PERMISSION, null)
    }
    override fun onPause() { unregisterReceiver(remote); super.onPause() }

    /** Tasten der Smartphone-Fernbedienung, die Android nicht selbst zustellt. true = verarbeitet. */
    open fun onRemoteKey(code: Int): Boolean {
        if (code != KeyEvent.KEYCODE_MENU) return false
        if (hasWindowFocus()) { dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
        return true
    }

    /** true = Aktion wurde verarbeitet. */
    open fun onAction(a: Action): Boolean = false

    override fun dispatchKeyEvent(e: KeyEvent): Boolean = translate(e, { super.dispatchKeyEvent(it) }, ::onAction)

    fun translate(e: KeyEvent, pass: (KeyEvent) -> Boolean, act: (Action) -> Boolean): Boolean {
        capture?.let { cb ->
            if (KeyMap.assignable(e.keyCode) && e.action == KeyEvent.ACTION_UP) { capture = null; cb(e.keyCode); return true }
            if (e.keyCode == KeyEvent.KEYCODE_BACK && e.action == KeyEvent.ACTION_UP) { capture = null; cb(0); return true }
            return KeyMap.assignable(e.keyCode) || e.keyCode == KeyEvent.KEYCODE_BACK
        }
        // In Textfeldern gehoeren Tastatureingaben dem Feld; nur echte Gamepad-Tasten werden uebersetzt.
        val a = keys.actionOf(e.keyCode) ?: return pass(e)
        return when (a) {
            Action.CONFIRM -> pass(recode(e, if (e.keyCode == KeyEvent.KEYCODE_ENTER) e.keyCode else KeyEvent.KEYCODE_DPAD_CENTER))
            Action.BACK -> {
                if (e.action == KeyEvent.ACTION_UP && !e.isCanceled && !act(a)) @Suppress("DEPRECATION") onBackPressed()
                true
            }
            else -> {
                if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) act(a)
                true
            }
        }
    }

    private fun recode(e: KeyEvent, code: Int) = if (e.keyCode == code) e else
        KeyEvent(e.downTime, e.eventTime, e.action, code, e.repeatCount, 0, e.deviceId, 0, e.flags, e.source)

    /** Zuletzt geoeffnetes Menue; die Home-Taste schliesst es. */
    var openMenu: Dialog? = null

    /** Menue im DMC-Design; vollstaendig per Steuerkreuz bedienbar. */
    fun menu(title: String, items: List<MenuItem>, message: String = ""): Dialog {
        val d = object : Dialog(this, android.R.style.Theme_Translucent_NoTitleBar) {
            override fun dispatchKeyEvent(e: KeyEvent) = translate(e, { super.dispatchKeyEvent(it) }) { a ->
                if (a == Action.BACK) dismiss(); true
            }
        }
        val box = Ui.column(this).apply {
            background = Ui.round(0xFF1B1B20.toInt(), 22, 1, 0xFF3A3A44.toInt()); elevation = Ui.px(20).toFloat()
            setPadding(Ui.px(26), Ui.px(24), Ui.px(26), Ui.px(18))
            addView(Ui.text(context, title, 24, bold = true), Ui.lp(-1, -2, b = if (message.isEmpty()) 14 else 8))
            if (message.isNotEmpty()) addView(Ui.text(context, message, 16, Ui.DIM).apply { setLineSpacing(0f, 1.2f) }, Ui.lp(-1, -2, b = 14))
        }
        val list = Ui.column(this).apply { setPadding(Ui.px(8), Ui.px(6), Ui.px(8), Ui.px(6)) }
        items.forEach { item ->
            list.addView(FocusCard(this).apply {
                radius = 12; zoom = 1.02f; contentDescription = item.label
                addView(Ui.row(context).apply {
                    setPadding(Ui.px(18), Ui.px(13), Ui.px(18), Ui.px(13))
                    addView(Ui.text(context, item.label, 18), LinearLayout.LayoutParams(0, -2, 1f))
                    if (item.detail.isNotEmpty()) addView(Ui.text(context, item.detail, 15, Ui.DIM))
                })
                setOnClickListener { d.dismiss(); item.run() }
            }, Ui.lp(-1, -2, b = 8))
        }
        box.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipToPadding = false; isFocusable = false; addView(list) },
            LinearLayout.LayoutParams(-1, -2, 1f))
        val root = FrameLayout(this).apply {
            setBackgroundColor(0xB0000000.toInt()); setOnClickListener { d.dismiss() }; isFocusable = false
            setPadding(0, Ui.px(40), 0, Ui.px(40))
            addView(box.apply { isClickable = true; isFocusable = false }, FrameLayout.LayoutParams(Ui.px(560), -2, Gravity.CENTER))
        }
        d.setContentView(root, ViewGroup.LayoutParams(-1, -1))
        d.window?.apply { setBackgroundDrawable(ColorDrawable(0)); setLayout(-1, -1); Ui.immersive(this) }
        d.show(); openMenu = d
        list.getChildAt(0)?.requestFocus()
        return d
    }

    fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()
}

fun View.tint(color: Int) { backgroundTintList = ColorStateList.valueOf(color) }
