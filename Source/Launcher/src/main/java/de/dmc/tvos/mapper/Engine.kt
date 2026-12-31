package de.dmc.tvos.mapper

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow

/** Zustand aller Controller zusammen: Sticks -1..1, Trigger 0..1, gedrueckte Tasten. */
class Pad(val lx: Float = 0f, val ly: Float = 0f, val rx: Float = 0f, val ry: Float = 0f, val l2: Float = 0f, val r2: Float = 0f, val keys: Set<String> = emptySet(), val id: String? = null) {
    fun value(i: String) = when (i) { "L2" -> l2; "R2" -> r2; else -> if (i in keys) 1f else 0f }
}

/** Ein Finger in einem Touch-Paket. */
data class Finger(val slot: Int, val down: Boolean, val x: Float, val y: Float)

/**
 * Uebersetzt Controller-Eingaben in Finger. Jedes aktive Element besitzt einen eigenen Finger.
 * Reine Logik ohne Android, damit sie vollstaendig pruefbar ist. Es entstehen nur Beruehrungen, die der Benutzer gerade selbst ausloest.
 */
class Engine(private val out: (List<Finger>) -> Unit) {
    private class Touch(val slot: Int, var x: Float, var y: Float, val at: Long)
    private class State {
        val touches = HashMap<Int, Touch>()
        var on = false; var start = 0L; var last = 0L
        var peak = 0f; var holdAt = 0L; var hx = 0f; var hy = 0f
    }

    private var profile: Profile? = null
    private var geo: Geo? = null
    private var states = emptyList<State>()
    private val slots = BooleanArray(SLOTS)
    private val frame = ArrayList<Finger>()
    /** Tasten, die schon vor dem Aktivieren gedrueckt waren. Sie wirken erst nach dem Loslassen. */
    private var ignore = emptySet<String>()
    val touching get() = slots.any { it }

    fun start(p: Profile, g: Geo, pad: Pad) { stop(); profile = p; geo = g; states = p.els.map { State() }; ignore = pressed(pad) }

    /** Laesst alle Finger los. */
    fun stop() {
        for (s in states) { s.touches.values.forEach { up(it) }; s.touches.clear() }
        profile = null; geo = null; states = emptyList(); flush()
    }

    private fun pressed(p: Pad) = p.keys + listOfNotNull("L2".takeIf { p.l2 > .05f }, "R2".takeIf { p.r2 > .05f })

    /** Verarbeitet den aktuellen Zustand. Ergebnis: Millisekunden bis zum naechsten noetigen Aufruf, 0 = keiner. */
    fun update(pad: Pad, now: Long): Long {
        val p = profile ?: return 0; val g = geo ?: return 0
        ignore = ignore intersect pressed(pad)
        var next = 0L
        fun again(ms: Long) { next = if (next == 0L) ms else minOf(next, ms) }
        for (i in p.els.indices) {
            val e = p.els[i]; val s = states[i]
            when (e.kind) {
                Kind.BUTTON -> key(s, 0, active(e, s, 0, pad), g.x(e.x), g.y(e.y), now, ::again)
                Kind.STICK -> stick(e, s, pad, g, now, ::again)
                Kind.DPAD -> dpad(e, s, pad, g, now, ::again)
                Kind.SWIPE -> swipe(e, s, pad, g, now, ::again)
                Kind.CAMERA -> camera(e, s, pad, g, now, ::again)
            }
        }
        flush()
        return next
    }

    private fun active(e: El, s: State, sub: Int, pad: Pad): Boolean {
        val i = e.input(pad.id); if (i.isEmpty() || i in ignore) return false
        val v = pad.value(i)
        // Kleiner Abstand zwischen Druecken und Loslassen, damit ein Trigger an der Schwelle nicht flattert.
        return if (In.trigger(i)) v >= (if (s.touches[sub] != null || s.on) e.thr - .06f else e.thr).coerceAtLeast(.02f) else v > 0f
    }

    private fun key(s: State, sub: Int, on: Boolean, x: Float, y: Float, now: Long, again: (Long) -> Unit) {
        val t = s.touches[sub]
        if (on) { if (t == null) down(s, sub, x, y, now) }
        else if (t != null) { val left = t.at + MIN_TAP - now; if (left > 0) again(left) else { up(t); s.touches.remove(sub) } }
    }

    /** Stickwert nach Deadzone, Kurve und Empfindlichkeit. null = Ruhelage. */
    private fun vector(e: El, pad: Pad, touching: Boolean): FloatArray? {
        val input = e.input(pad.id)
        var x: Float; var y: Float
        when (input) { In.LS -> { x = pad.lx; y = pad.ly }; In.RS -> { x = pad.rx; y = pad.ry }; else -> return null }
        val m = hypot(x, y); val dz = e.dz(pad.id)
        if (m <= (if (touching) dz * .85f else dz) || m < .01f) return null
        val f = (((m - dz) / (1 - dz)).coerceIn(.001f, 1f).pow(e.curve) * (if (e.kind == Kind.CAMERA) 1f else e.sens(pad.id))).coerceAtMost(1f) / m
        x *= f; y *= f
        return floatArrayOf(if (e.invX) -x else x, if (e.invY) -y else y)
    }

    private fun stick(e: El, s: State, pad: Pad, g: Geo, now: Long, again: (Long) -> Unit) {
        val cx = g.x(e.x); val cy = g.y(e.y); val r = e.radius * g.h; val t = s.touches[0]
        val v = vector(e, pad, t != null)
        if (v == null) { if (t != null) { val left = t.at + MIN_TAP - now; if (left > 0) again(left) else { up(t); s.touches.remove(0); s.peak = 0f; s.holdAt = 0 } }; return }
        val m = hypot(v[0], v[1])
        if (t == null) { down(s, 0, cx, cy, now); flush(); s.peak = 0f; s.holdAt = 0 }
        if (e.opt) {
            // Federt der Stick zurueck, bleibt die letzte Richtung kurz stehen. Wer langsam zur Mitte zieht, kann weiterhin abbrechen.
            if (s.holdAt == 0L && m < s.peak - .12f) s.holdAt = now
            if (s.holdAt != 0L) {
                if (now - s.holdAt < LATCH && m <= s.peak - .05f) { again(LATCH - (now - s.holdAt)); return }
                if (m > s.peak - .05f) s.holdAt = 0 else { s.holdAt = 0; s.peak = m }
            }
            s.peak = if (m > s.peak) m else maxOf(m, s.peak - .02f)
        }
        move(s.touches[0]!!, cx + v[0] * r, cy + v[1] * r)
    }

    private fun dpad(e: El, s: State, pad: Pad, g: Geo, now: Long, again: (Long) -> Unit) {
        val input = e.input(pad.id); var dx = 0f; var dy = 0f
        if (input == In.DPAD) {
            fun on(k: String) = k in pad.keys && k !in ignore
            if (on("LEFT")) dx -= 1; if (on("RIGHT")) dx += 1; if (on("UP")) dy -= 1; if (on("DOWN")) dy += 1
        } else vector(e.copy(sens = 1f, curve = 1f), pad, s.touches.isNotEmpty())?.let { v -> val m = hypot(v[0], v[1]); if (abs(v[0]) > m * .38f) dx = if (v[0] > 0) 1f else -1f; if (abs(v[1]) > m * .38f) dy = if (v[1] > 0) 1f else -1f }
        if (e.invX) dx = -dx; if (e.invY) dy = -dy
        val cx = g.x(e.x); val cy = g.y(e.y); val r = e.radius * g.h
        if (e.opt) {
            key(s, 1, dx < 0, cx - r, cy, now, again); key(s, 2, dx > 0, cx + r, cy, now, again)
            key(s, 3, dy < 0, cx, cy - r, now, again); key(s, 4, dy > 0, cx, cy + r, now, again)
        } else {
            val on = dx != 0f || dy != 0f
            if (on && s.touches[0] == null) { down(s, 0, cx, cy, now); flush() }
            if (on) { val m = hypot(dx, dy); s.touches[0]?.let { move(it, cx + dx / m * r, cy + dy / m * r) } } else key(s, 0, false, 0f, 0f, now, again)
        }
    }

    private fun swipe(e: El, s: State, pad: Pad, g: Geo, now: Long, again: (Long) -> Unit) {
        val on = active(e, s, 0, pad); val t = s.touches[0]
        if (t == null) {
            if (on && !s.on) { s.on = true; s.start = now; down(s, 0, g.x(e.x), g.y(e.y), now); again(TICK) } else if (!on) s.on = false
            return
        }
        // Ein Tastendruck ergibt genau eine Wischbewegung.
        val k = ((now - s.start).toFloat() / e.ms).coerceIn(0f, 1f)
        move(t, g.x(e.x) + (g.x(e.x2) - g.x(e.x)) * k, g.y(e.y) + (g.y(e.y2) - g.y(e.y)) * k)
        if (k < 1f) again(TICK)
        else if (!e.opt || !on) { val left = s.start + e.ms + TICK - now; if (left > 0) again(left) else { up(t); s.touches.remove(0); if (!on) s.on = false } }
    }

    private fun camera(e: El, s: State, pad: Pad, g: Geo, now: Long, again: (Long) -> Unit) {
        val cx = g.x(e.x); val cy = g.y(e.y); val r = e.radius * g.h; var t = s.touches[0]
        val v = vector(e, pad, t != null)
        if (v == null) { if (t != null) { val left = t.at + MIN_TAP - now; if (left > 0) again(left) else { up(t); s.touches.remove(0) } }; s.on = false; return }
        again(TICK)
        if (t == null) { down(s, 0, cx, cy, now); s.last = now; return }
        val dt = (now - s.last).coerceIn(0, 40) / 1000f; s.last = now
        val speed = e.sens(pad.id) * g.h * 1.5f
        var x = t.x + v[0] * speed * dt; var y = t.y + v[1] * speed * dt
        val d = hypot(x - cx, y - cy)
        if (d > r) {
            if (e.opt) { x = cx + (x - cx) / d * r; y = cy + (y - cy) / d * r }
            // Am Rand den Finger absetzen und gegenueber neu ansetzen, damit die Drehung weiterlaeuft.
            else { up(t); s.touches.remove(0); flush(); val m = hypot(v[0], v[1]).coerceAtLeast(.001f); down(s, 0, cx - v[0] / m * r * .6f, cy - v[1] / m * r * .6f, now); return }
        }
        move(t, x, y)
    }

    // ---- Finger ------------------------------------------------------------------------------------------------

    private fun down(s: State, sub: Int, x: Float, y: Float, now: Long) {
        val n = slots.indexOfFirst { !it }; if (n < 0) return
        slots[n] = true; s.touches[sub] = Touch(n, x, y, now); frame += Finger(n, true, x, y)
    }
    private fun move(t: Touch, x: Float, y: Float) { if (abs(t.x - x) < .3f && abs(t.y - y) < .3f) return; t.x = x; t.y = y; frame += Finger(t.slot, true, x, y) }
    private fun up(t: Touch) { slots[t.slot] = false; frame += Finger(t.slot, false, t.x, t.y) }
    private fun flush() { if (frame.isNotEmpty()) { out(ArrayList(frame)); frame.clear() } }

    companion object { const val SLOTS = 10; const val MIN_TAP = 32L; const val TICK = 8L; const val LATCH = 70L }
}
