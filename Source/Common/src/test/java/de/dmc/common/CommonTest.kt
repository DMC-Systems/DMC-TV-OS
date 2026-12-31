package de.dmc.common

import android.view.KeyEvent.*
import org.junit.Assert.*
import org.junit.Test

class CommonTest {
    @Test fun standardbelegung() {
        val k = KeyMap()
        assertEquals(Action.CONFIRM, k.actionOf(KEYCODE_BUTTON_A)); assertEquals(Action.BACK, k.actionOf(KEYCODE_BUTTON_B))
        assertEquals(Action.CONFIRM, k.actionOf(KEYCODE_ENTER)); assertEquals(Action.BACK, k.actionOf(KEYCODE_ESCAPE)); assertNull(k.actionOf(KEYCODE_DPAD_UP))
    }
    @Test fun nintendoAnordnungTauschtTasten() {
        val k = KeyMap().with(Action.CONFIRM, KEYCODE_BUTTON_B)
        assertEquals(Action.CONFIRM, k.actionOf(KEYCODE_BUTTON_B)); assertEquals(Action.BACK, k.actionOf(KEYCODE_BUTTON_A))
    }
    @Test fun jedeAktionBehaeltEineEigeneTaste() {
        val k = KeyMap().with(Action.CONFIRM, KEYCODE_BUTTON_B).with(Action.BACK, KEYCODE_BUTTON_A).with(Action.MENU, KEYCODE_BUTTON_Y).with(Action.SEARCH, KEYCODE_BUTTON_X)
        assertEquals(Action.entries.size, Action.entries.map(k::keyOf).toSet().size)
    }
    @Test fun speichernUndLaden() {
        val k = KeyMap().with(Action.QUICK, KEYCODE_BUTTON_THUMBL); val r = KeyMap.decode(k.encode())
        Action.entries.forEach { assertEquals(k.keyOf(it), r.keyOf(it)) }
        assertEquals(KEYCODE_BUTTON_A, KeyMap.decode("kaputt,=,CONFIRM=x").keyOf(Action.CONFIRM))
    }
    @Test fun serienErkennung() {
        assertTrue(MediaNames.isEpisode("Dark_S01E03.mkv", "Movies/")); assertTrue(MediaNames.isEpisode("Teil 1.mp4", "Movies/Serien/Dark/"))
        assertTrue(MediaNames.isEpisode("Show 2x04.mkv", "")); assertFalse(MediaNames.isEpisode("Metropolis 1927 1920x1080.mkv", "Movies/")); assertFalse(MediaNames.isEpisode("Se7en.mkv", "Movies/"))
    }
}
