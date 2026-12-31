package de.dmc.touchtest

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View

/** Spielattrappe mit Touch-Bedienelementen. Protokolliert alles, was bei einer App ankommt (logcat, Kennung DMCTT). */
class MainActivity : Activity() {
    private val fingers = HashMap<Int, Pair<Float, Float>>()
    private lateinit var v: View
    private fun log(s: String) { Log.i("DMCTT", s) }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); log("create")
        v = object : View(this) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                c.drawColor(0xFF2E6B3A.toInt()); p.style = Paint.Style.FILL; p.color = 0xFF3C8549.toInt()
                for (y in 0..9) for (x in 0..17) if ((x + y) % 2 == 0) c.drawRect(x * width / 18f, y * height / 10f, (x + 1) * width / 18f, (y + 1) * height / 10f, p)
                fun knob(u: Float, w: Float, r: Float, col: Int) { p.color = col; c.drawCircle(u * width, w * height, r * height, p) }
                knob(.15f, .72f, .13f, 0x802D6CDF.toInt()); knob(.86f, .68f, .13f, 0x80E5342A.toInt()); knob(.755f, .81f, .06f, 0xA0E8C22E.toInt()); knob(.85f, .9f, .05f, 0xA036B556.toInt()); knob(.69f, .91f, .05f, 0xA0A045D8.toInt())
                p.color = Color.WHITE; fingers.values.forEach { (x, y) -> c.drawCircle(x, y, height * .03f, p) }
            }
        }
        setContentView(v)
    }
    override fun onResume() { super.onResume(); log("resume") }
    override fun onPause() { log("pause"); super.onPause() }
    override fun onWindowFocusChanged(f: Boolean) { super.onWindowFocusChanged(f); log("focus $f") }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean { log("key ${if (e.action == 0) "down" else "up"} ${KeyEvent.keyCodeToString(e.keyCode)}"); return super.dispatchKeyEvent(e) }
    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean { log("stick %.2f %.2f".format(e.getAxisValue(0), e.getAxisValue(1))); return super.dispatchGenericMotionEvent(e) }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val a = when (e.actionMasked) { MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> "down"; MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> "up"; MotionEvent.ACTION_CANCEL -> "cancel"; else -> "move" }
        fingers.clear(); if (e.actionMasked != MotionEvent.ACTION_UP && e.actionMasked != MotionEvent.ACTION_CANCEL) for (i in 0 until e.pointerCount) if (a != "up" || i != e.actionIndex) fingers[e.getPointerId(i)] = e.getX(i) to e.getY(i)
        log("touch $a ${e.getPointerId(e.actionIndex)} t${e.eventTime} l${android.os.SystemClock.uptimeMillis() - e.eventTime} " + (0 until e.pointerCount).joinToString(" ") { "${e.getPointerId(it)}:${(e.getRawX(it) / v.width * 1000).toInt()},${(e.getRawY(it) / v.height * 1000).toInt()}" })
        v.invalidate(); return true
    }
}
