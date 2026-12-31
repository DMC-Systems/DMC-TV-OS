package de.dmc.tvos.mapper

/** Einstellbare Tastenkombinationen. Leere Taste = ausgeschaltet. */
data class HotkeyConfig(val editor: String = "R3", val toggle: String = "L3", val a: String = "L3", val b: String = "R3", val gap: Int = 400, val hold: Int = 2000)

/**
 * Erkennt "dreimal kurz druecken" und "beide zwei Sekunden halten".
 * Eine andere Taste dazwischen, langes Druecken oder eine Pause brechen ab, damit nichts versehentlich ausloest.
 */
class Hotkeys(var config: HotkeyConfig = HotkeyConfig()) {
    enum class Hit { EDITOR, TOGGLE, PROFILES }
    private val down = LinkedHashMap<String, Long>()
    private var key = ""; private var count = 0; private var last = 0L
    private var fired = false

    fun reset() { count = 0; key = ""; down.clear(); fired = false }

    fun down(i: String, t: Long) {
        if (down.isEmpty()) fired = false
        down[i] = t
        if (i != key || t - last > config.gap || down.size > 1) { key = i; count = 0 }
    }

    /** Loest erst beim dritten Loslassen aus: Dann haengt keine Taste und das Halten beider Sticks bleibt eindeutig. */
    fun up(i: String, t: Long): Hit? {
        val at = down.remove(i) ?: return null
        if (fired || i != key || down.isNotEmpty() || t - at > MAX_PRESS) { count = 0; key = ""; return null }
        last = t
        if (++count < 3) return null
        count = 0; key = ""
        return when (i) { config.editor -> Hit.EDITOR; config.toggle -> Hit.TOGGLE; else -> null }
    }

    /** Millisekunden, bis [check] die gehaltene Kombination pruefen soll. 0 = Kombination nicht gedrueckt. */
    fun due(t: Long): Long { val s = held() ?: return 0; return (s + config.hold - t).coerceAtLeast(1) }
    fun check(t: Long): Hit? { val s = held() ?: return null; if (t - s < config.hold) return null; fired = true; count = 0; key = ""; return Hit.PROFILES }
    private fun held(): Long? {
        if (fired || config.a.isEmpty() || config.b.isEmpty() || config.a == config.b || down.size != 2) return null
        return maxOf(down[config.a] ?: return null, down[config.b] ?: return null)
    }

    companion object { const val MAX_PRESS = 350L }
}
