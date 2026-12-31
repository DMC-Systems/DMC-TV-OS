package de.dmc.tvos

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.view.animation.LinearInterpolator
import de.dmc.common.LogoView
import de.dmc.common.Ui

/** Startanimation (2,4 s): Logo, rote Linie, Schriftzug, Ladebalken, Ueberblendung. Jede Taste ueberspringt sie. */
class SplashView(c: Context, private val done: () -> Unit) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var finished = false
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2400; interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidate(); if (t >= 1f) finish() }
    }

    init { setBackgroundColor(Color.BLACK); isClickable = true; setOnClickListener { finish() } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }

    fun finish() {
        if (finished) return
        finished = true
        animate().alpha(0f).setDuration(260).withEndAction(done).start()
    }

    private fun phase(from: Float, to: Float): Float {
        val x = ((t - from) / (to - from)).coerceIn(0f, 1f); return 1 - (1 - x) * (1 - x) * (1 - x)
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val u = Ui.scale
        val a = phase(.04f, .30f); val size = 190 * u * (.9f + .1f * a)
        val body = Color.argb((255 * a).toInt(), 255, 255, 255)
        LogoView.draw(c, p, cx - size / 2, cy - 150 * u - (size - 190 * u) / 2, size, body, Ui.RED, phase(.22f, .42f))
        val line = phase(.34f, .56f) * 150 * u
        p.color = Ui.RED; p.style = Paint.Style.FILL
        c.drawRoundRect(cx - line, cy + 62 * u, cx + line, cy + 65 * u, 2 * u, 2 * u, p)
        p.color = Color.WHITE; p.alpha = (255 * phase(.46f, .66f)).toInt(); p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); p.textSize = 44 * u; p.letterSpacing = .14f
        c.drawText("DMC TV OS", cx, cy + 122 * u, p); p.letterSpacing = 0f
        val load = phase(.62f, .98f)
        p.color = 0xFF2A2A30.toInt(); p.alpha = (255 * phase(.58f, .68f)).toInt()
        c.drawRoundRect(cx - 90 * u, cy + 170 * u, cx + 90 * u, cy + 174 * u, 2 * u, 2 * u, p)
        p.color = Ui.RED; c.drawRoundRect(cx - 90 * u, cy + 170 * u, cx - 90 * u + 180 * u * load, cy + 174 * u, 2 * u, 2 * u, p)
    }
}
