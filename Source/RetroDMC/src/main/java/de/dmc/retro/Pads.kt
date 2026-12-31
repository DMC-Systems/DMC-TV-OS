package de.dmc.retro

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import de.dmc.common.Action
import de.dmc.common.KeyMap
import kotlin.math.abs

/** Knoepfe nach ihrer Lage: S unten, E rechts, W links, N oben. Damit liegt jedes Spiel auf jedem Controller gleich unter dem Daumen. */
enum class B { S, E, W, N, L1, R1, L2, R2, L3, R3, START, SELECT, UP, DOWN, LEFT, RIGHT }

/** Ein Controller. Einzelne Joy-Cons werden quer gehalten und deshalb gedreht. */
class PadIn(val dev: InputDevice) {
    val id = dev.id; val name: String = dev.name.orEmpty().ifEmpty { "Controller" }; private val low = name.lowercase()
    val solo = when { dev.vendorId != 0x057e && "joy-con" !in low -> 0; dev.productId == 0x2006 || "left joy-con" in low || "joy-con (l)" in low -> -1; dev.productId == 0x2007 || "right joy-con" in low || "joy-con (r)" in low -> 1; else -> 0 }
    val family = when { dev.vendorId == 0x057e || "nintendo" in low || "joy-con" in low -> "nintendo"; dev.vendorId == 0x054c || "dualsense" in low || "dualshock" in low -> "playstation"; dev.vendorId == 0x045e || "xbox" in low -> "xbox"; else -> "generic" }
    private fun range(a: Int) = dev.getMotionRange(a, InputDevice.SOURCE_JOYSTICK) ?: dev.getMotionRange(a)
    private fun centered(a: Int) = range(a)?.let { it.min < -.1f } == true
    private val rz = centered(MotionEvent.AXIS_Z) && centered(MotionEvent.AXIS_RZ); private val rr = !rz && centered(MotionEvent.AXIS_RX) && centered(MotionEvent.AXIS_RY)
    private val tl = listOf(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE).firstOrNull { range(it) != null }; private val tr = listOf(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS).firstOrNull { range(it) != null }
    val keys = java.util.EnumSet.noneOf(B::class.java)!!; private val hat = java.util.EnumSet.noneOf(B::class.java)
    /** links x, y, rechts x, y */
    val axis = FloatArray(4); var l2 = 0f; var r2 = 0f
    val pressed: Set<B> get() = if (hat.isEmpty()) keys else keys + hat

    fun button(code: Int): B? {
        val b = when (code) {
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y -> face(code)
            KeyEvent.KEYCODE_BUTTON_L1 -> B.L1; KeyEvent.KEYCODE_BUTTON_R1 -> B.R1; KeyEvent.KEYCODE_BUTTON_L2 -> B.L2; KeyEvent.KEYCODE_BUTTON_R2 -> B.R2; KeyEvent.KEYCODE_BUTTON_THUMBL -> B.L3; KeyEvent.KEYCODE_BUTTON_THUMBR -> B.R3
            KeyEvent.KEYCODE_BUTTON_START -> B.START; KeyEvent.KEYCODE_BUTTON_SELECT -> B.SELECT; KeyEvent.KEYCODE_DPAD_UP -> B.UP; KeyEvent.KEYCODE_DPAD_DOWN -> B.DOWN; KeyEvent.KEYCODE_DPAD_LEFT -> B.LEFT; KeyEvent.KEYCODE_DPAD_RIGHT -> B.RIGHT
            else -> null
        } ?: return null
        return when (solo) { -1 -> LEFT[b] ?: b; 1 -> RIGHT[b] ?: b; else -> b }
    }
    private fun face(code: Int): B {
        if (family == "nintendo") return NAMES.first { (learned?.keyOf(it.first) ?: it.first.defaultKey) == code }.second
        return when (code) { KeyEvent.KEYCODE_BUTTON_A -> B.S; KeyEvent.KEYCODE_BUTTON_B -> B.E; KeyEvent.KEYCODE_BUTTON_X -> B.W; else -> B.N }
    }
    fun key(b: B, down: Boolean) { if (down) keys += b else keys -= b; if (b == B.L2 && tl == null) l2 = if (down) 1f else 0f; if (b == B.R2 && tr == null) r2 = if (down) 1f else 0f }
    fun motion(e: MotionEvent) {
        var x = e.getAxisValue(MotionEvent.AXIS_X); var y = e.getAxisValue(MotionEvent.AXIS_Y); var u = 0f; var v = 0f
        if (rz) { u = e.getAxisValue(MotionEvent.AXIS_Z); v = e.getAxisValue(MotionEvent.AXIS_RZ) } else if (rr) { u = e.getAxisValue(MotionEvent.AXIS_RX); v = e.getAxisValue(MotionEvent.AXIS_RY) }
        if (solo == -1) { val o = x; x = y; y = -o } else if (solo == 1) { if (abs(u) + abs(v) < .001f) { u = x; v = y }; x = -v; y = u; u = 0f; v = 0f }
        dead(x, y, 0); dead(u, v, 2); tl?.let { l2 = norm(it, e) }; tr?.let { r2 = norm(it, e) }
        if (tl != null) { if (l2 > .4f) keys += B.L2 else if (l2 < .3f) keys -= B.L2 }; if (tr != null) { if (r2 > .4f) keys += B.R2 else if (r2 < .3f) keys -= B.R2 }
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y); hat.clear(); if (hx < -.5f) hat += B.LEFT; if (hx > .5f) hat += B.RIGHT; if (hy < -.5f) hat += B.UP; if (hy > .5f) hat += B.DOWN
    }
    private fun dead(x: Float, y: Float, i: Int) { val m = kotlin.math.hypot(x, y); val d = deadzone; if (m < d) { axis[i] = 0f; axis[i + 1] = 0f } else { val k = minOf(1f, (m - d) / (.95f - d)) / m; axis[i] = x * k; axis[i + 1] = y * k } }
    private fun norm(a: Int, e: MotionEvent): Float { val r = range(a) ?: return 0f; return if (r.max > r.min) ((e.getAxisValue(a) - r.min) / (r.max - r.min)).coerceIn(0f, 1f) else 0f }

    companion object {
        private val NAMES = listOf(Action.CONFIRM to B.E, Action.BACK to B.S, Action.MENU to B.N, Action.SEARCH to B.W)
        private val LEFT = mapOf(B.LEFT to B.S, B.UP to B.W, B.RIGHT to B.N, B.DOWN to B.E, B.L3 to B.L3); private val RIGHT = mapOf(B.E to B.S, B.N to B.E, B.W to B.N, B.S to B.W, B.R3 to B.L3)
        /** Im Launcher angelernte Tasten. Gilt nur, wenn genau die vier Haupttasten vertauscht sind. */
        var learned: KeyMap? = null
        var deadzone = .14f
        fun load() { learned = App.str("keys").takeIf { it.isNotEmpty() }?.let(KeyMap::decode)?.takeIf { k -> NAMES.map { k.keyOf(it.first) }.toSet() == NAMES.map { it.first.defaultKey }.toSet() }; deadzone = App.int("deadzone", 14) / 100f }
        fun isPad(d: InputDevice) = !d.isVirtual && d.name != "DMC GameMapper Touch" && (d.supportsSource(InputDevice.SOURCE_GAMEPAD) || d.supportsSource(InputDevice.SOURCE_JOYSTICK))
        fun all() = InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).filter(::isPad).map(::PadIn)
        /** Lage zu Taste der Oberflaeche: A liegt bei Nintendo rechts, bei anderen Controllern bestaetigt die untere Taste. */
        fun ui(b: B, family: String): Key? = when (b) {
            B.E -> if (family == "nintendo") Key.A else Key.B; B.S -> if (family == "nintendo") Key.B else Key.A; B.N -> Key.X; B.W -> Key.Y; B.L1 -> Key.L; B.R1 -> Key.R; B.L2 -> Key.ZL; B.R2 -> Key.ZR; B.START -> Key.START; B.SELECT -> Key.SELECT
            B.UP -> Key.UP; B.DOWN -> Key.DOWN; B.LEFT -> Key.LEFT; B.RIGHT -> Key.RIGHT; else -> null }
        fun keyboard(code: Int): Key? = when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> Key.UP; KeyEvent.KEYCODE_DPAD_DOWN -> Key.DOWN; KeyEvent.KEYCODE_DPAD_LEFT -> Key.LEFT; KeyEvent.KEYCODE_DPAD_RIGHT -> Key.RIGHT
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> Key.A; KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BACK -> Key.B; KeyEvent.KEYCODE_F2 -> Key.X; KeyEvent.KEYCODE_F3, KeyEvent.KEYCODE_SEARCH -> Key.Y
            KeyEvent.KEYCODE_PAGE_UP -> Key.L; KeyEvent.KEYCODE_PAGE_DOWN -> Key.R; KeyEvent.KEYCODE_MOVE_HOME -> Key.ZL; KeyEvent.KEYCODE_MOVE_END -> Key.ZR; KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_MENU -> Key.START; KeyEvent.KEYCODE_F4 -> Key.SELECT; else -> null }
    }
}

/** Uebersetzt Android-Eingaben fuer eine [Stage]: Controller, Stick als Steuerkreuz, Tastatur. */
class UiInput(private val stage: Stage) {
    private val pads = HashMap<Int, PadIn>(); private val sticks = HashMap<Int, Key?>()
    private fun pad(id: Int) = pads[id] ?: InputDevice.getDevice(id)?.takeIf(PadIn::isPad)?.let { d -> PadIn(d).also { pads[id] = it } }
    fun reset() { pads.clear(); sticks.clear(); stage.stopRepeat() }
    /** Auf Xbox- und PlayStation-Controllern heisst "unten" bestaetigen, deshalb passt die Beschriftung zur Familie. */
    fun key(e: KeyEvent): Boolean {
        val p = pad(e.deviceId); val b = p?.button(e.keyCode); val down = e.action == KeyEvent.ACTION_DOWN
        val k = if (b != null) { p.key(b, down); stage.family = p.family; PadIn.ui(b, p.family) } else {
            if (p == null && down && stage.top is KeyboardScreen && (e.keyCode == KeyEvent.KEYCODE_DEL || e.unicodeChar >= 32)) return stage.typed(e)
            if (p == null && stage.top is KeyboardScreen && e.keyCode == KeyEvent.KEYCODE_ENTER) { if (down && e.repeatCount == 0) stage.top?.type("\n"); return true }
            PadIn.keyboard(e.keyCode)?.also { if (p == null && e.device?.isVirtual == false && e.device?.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC) stage.family = "keyboard" } } ?: return b != null
        if (down) { if (e.repeatCount == 0) stage.down(k) } else stage.up(k)
        return true
    }
    fun motion(e: MotionEvent): Boolean {
        if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.actionMasked != MotionEvent.ACTION_MOVE) return false; val p = pad(e.deviceId) ?: return false; val old = p.pressed.toSet(); p.motion(e); val now = p.pressed
        (now - old).forEach { b -> PadIn.ui(b, p.family)?.let(stage::down) }; (old - now).forEach { b -> PadIn.ui(b, p.family)?.let(stage::up) }
        val x = p.axis[0]; val y = p.axis[1]; val s = when { y < -.55f && abs(y) >= abs(x) -> Key.UP; y > .55f && abs(y) >= abs(x) -> Key.DOWN; x < -.55f -> Key.LEFT; x > .55f -> Key.RIGHT; else -> null }; val o = sticks[p.id]
        if (s != o && (s != null || maxOf(abs(x), abs(y)) < .35f)) { o?.let(stage::up); s?.let { stage.family = p.family; stage.down(it) }; sticks[p.id] = s }
        return true
    }
}
