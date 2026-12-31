package de.dmc.tvos.mapper

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import de.dmc.common.Ui
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Zeichnet Mapping-Elemente halbtransparent, damit die Bedienelemente des Spiels darunter sichtbar bleiben. */
object Draw {
    private val medium = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
    /** Sichtbarer Radius eines Elements in Pixeln. */
    fun radius(e: El, g: Geo) = (if (e.kind == Kind.BUTTON || e.kind == Kind.SWIPE) e.size / 2 else e.radius) * g.h
    private fun a(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    fun element(c: Canvas, p: Paint, e: El, g: Geo, f: Family, model: String?, selected: Boolean, labels: Boolean = true, body: Boolean = true, end: Boolean = false) {
        val x = g.x(e.x); val y = g.y(e.y); val r = radius(e, g); val line = Ui.px(if (selected) 4 else 2).coerceAtLeast(2).toFloat()
        val color = if (selected) Ui.accent else Color.WHITE; val input = e.input(model)
        fun disc(x: Float, y: Float, r: Float, fill: Int, on: Boolean = selected) {
            p.style = Paint.Style.FILL; p.color = a(if (on) Ui.accent else Color.BLACK, fill); c.drawCircle(x, y, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = line; p.color = a(if (on) color else Color.WHITE, if (on) 255 else 190); c.drawCircle(x, y, r, p)
        }
        fun label(s: String, x: Float, y: Float, max: Float) {
            if (!labels) return
            p.style = Paint.Style.FILL; p.typeface = medium; p.textAlign = Paint.Align.CENTER
            var size = max * .95f; p.textSize = size; val w = p.measureText(s); if (w > max * 1.5f) { size *= max * 1.5f / w; p.textSize = size }
            val by = y - (p.ascent() + p.descent()) / 2; p.color = 0xB0000000.toInt(); c.drawText(s, x + 1.5f, by + 1.5f, p); p.color = Color.WHITE; c.drawText(s, x, by, p)
        }
        val fill = if (!body) 60 else if (selected) 90 else 70
        when (e.kind) {
            Kind.BUTTON -> { disc(x, y, r, fill); label(In.short(input, f), x, y, r) }
            Kind.STICK, Kind.CAMERA -> {
                if (body) { disc(x, y, r, fill / 2); p.style = Paint.Style.STROKE; p.strokeWidth = Ui.px(1).coerceAtLeast(1).toFloat(); p.color = 0x90FFFFFF.toInt(); c.drawCircle(x, y, r * e.dz(model), p) }
                val k = minOf(r * .42f, g.h * .06f); disc(x, y, k, 110)
                label(if (e.kind == Kind.CAMERA) "${In.short(input, f)}⟳" else In.short(input, f), x, y, k)
            }
            Kind.DPAD -> {
                if (e.opt) { val k = (r * .4f).coerceAtMost(g.h * .05f); In.DIRS.zip(listOf(0f to -r, 0f to r, -r to 0f, r to 0f)).forEach { (d, o) -> disc(x + o.first, y + o.second, k, fill); label(In.short(d, f), x + o.first, y + o.second, k) } }
                else { if (body) disc(x, y, r, fill / 2)
                    val k = r * .3f; val l = r * .8f; val path = Path().apply { moveTo(x - k, y - l); lineTo(x + k, y - l); lineTo(x + k, y - k); lineTo(x + l, y - k); lineTo(x + l, y + k); lineTo(x + k, y + k); lineTo(x + k, y + l); lineTo(x - k, y + l); lineTo(x - k, y + k); lineTo(x - l, y + k); lineTo(x - l, y - k); lineTo(x - k, y - k); close() }
                    p.style = Paint.Style.FILL; p.color = 0x70101014; c.drawPath(path, p); p.style = Paint.Style.STROKE; p.strokeWidth = line; p.color = a(color, 210); c.drawPath(path, p)
                    if (input != In.DPAD) label(In.short(input, f), x, y, k) }
            }
            Kind.SWIPE -> {
                val x2 = g.x(e.x2); val y2 = g.y(e.y2); val d = hypot(x2 - x, y2 - y)
                if (d > r) { val w = atan2(y2 - y, x2 - x); val tip = r * .55f
                    p.style = Paint.Style.STROKE; p.strokeWidth = Ui.px(5).toFloat(); p.color = a(color, 170); c.drawLine(x + cos(w) * r, y + sin(w) * r, x2 - cos(w) * tip, y2 - sin(w) * tip, p)
                    p.style = Paint.Style.FILL; c.drawPath(Path().apply { moveTo(x2, y2); lineTo(x2 - cos(w - .45f) * tip * 1.6f, y2 - sin(w - .45f) * tip * 1.6f); lineTo(x2 - cos(w + .45f) * tip * 1.6f, y2 - sin(w + .45f) * tip * 1.6f); close() }, p) }
                disc(x, y, r, fill, selected && !end); label(In.short(input, f), x, y, r)
                if (body) disc(x2, y2, r * .5f, fill / 2, selected && end)
            }
        }
    }

    /** Controller-Symbol. */
    fun pad(c: Canvas, p: Paint, x: Float, y: Float, r: Float, color: Int) {
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        c.drawRoundRect(RectF(x - r, y - r * .5f, x + r, y + r * .45f), r * .45f, r * .45f, p)
        c.drawCircle(x - r * .68f, y + r * .35f, r * .34f, p); c.drawCircle(x + r * .68f, y + r * .35f, r * .34f, p)
        p.color = color; c.drawCircle(x - r * .48f, y - r * .02f, r * .2f, p); c.drawCircle(x + r * .48f, y - r * .02f, r * .2f, p)
    }
}
