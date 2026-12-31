package de.dmc.common

import android.view.KeyEvent

/** Aktionen der DMC-Oberflaeche. `defaultKey` ist der Android-Keycode, den die Taste im Normalfall liefert. */
enum class Action(val label: String, val button: String, val defaultKey: Int) {
    CONFIRM("Bestätigen", "A", KeyEvent.KEYCODE_BUTTON_A),
    BACK("Zurück", "B", KeyEvent.KEYCODE_BUTTON_B),
    MENU("Kontextmenü", "X", KeyEvent.KEYCODE_BUTTON_X),
    SEARCH("Suche", "Y", KeyEvent.KEYCODE_BUTTON_Y),
    PREV("Vorherige Kategorie", "L", KeyEvent.KEYCODE_BUTTON_L1),
    NEXT("Nächste Kategorie", "R", KeyEvent.KEYCODE_BUTTON_R1),
    SETTINGS("Einstellungen", "Plus", KeyEvent.KEYCODE_BUTTON_START),
    QUICK("Schnellmenü", "Minus", KeyEvent.KEYCODE_BUTTON_SELECT),
}

/**
 * Tastenbelegung. Nintendo vertauscht A/B und X/Y gegenueber der Xbox-Anordnung, und je nach
 * Controller-Treiber meldet Android die Beschriftung oder die Position. Deshalb wird die Belegung
 * beim ersten Start angelernt statt geraten.
 */
class KeyMap(private val map: Map<Action, Int> = emptyMap()) {
    fun keyOf(a: Action) = map[a] ?: a.defaultKey

    fun actionOf(keyCode: Int): Action? =
        Action.entries.firstOrNull { keyOf(it) == keyCode } ?: when (keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> Action.CONFIRM
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> Action.BACK
            KeyEvent.KEYCODE_MENU -> Action.MENU
            KeyEvent.KEYCODE_SEARCH, KeyEvent.KEYCODE_F3 -> Action.SEARCH
            KeyEvent.KEYCODE_PAGE_UP -> Action.PREV
            KeyEvent.KEYCODE_PAGE_DOWN -> Action.NEXT
            KeyEvent.KEYCODE_SETTINGS -> Action.SETTINGS
            else -> null
        }

    /** Belegt eine Aktion neu. War die Taste schon vergeben, werden beide Tasten getauscht. */
    fun with(a: Action, keyCode: Int): KeyMap {
        val old = keyOf(a)
        val next = Action.entries.associateWith { keyOf(it) }.toMutableMap()
        Action.entries.firstOrNull { it != a && keyOf(it) == keyCode }?.let { next[it] = old }
        next[a] = keyCode
        return KeyMap(next)
    }

    fun encode() = Action.entries.joinToString(",") { "${it.name}=${keyOf(it)}" }

    companion object {
        fun decode(s: String?): KeyMap = KeyMap(
            s.orEmpty().split(",").mapNotNull { part ->
                val (n, c) = part.split("=").takeIf { it.size == 2 } ?: return@mapNotNull null
                val a = Action.entries.firstOrNull { it.name == n } ?: return@mapNotNull null
                c.toIntOrNull()?.let { a to it }
            }.toMap()
        )

        /** Tasten, die nie belegt werden duerfen, weil sie zur Navigation oder zum System gehoeren. */
        fun assignable(k: Int) = k !in setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_UNKNOWN, KeyEvent.KEYCODE_BACK
        )
    }
}
