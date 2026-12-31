package de.dmc.tvos.mapper

import android.content.Context
import android.content.SharedPreferences
import android.hardware.input.InputManager
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import de.dmc.common.Action
import de.dmc.common.KeyMap
import kotlin.math.hypot

/** Ruhelage und Ausschlag beider Sticks eines Controller-Modells, dazu die Grund-Deadzone. */
data class Calib(val c: FloatArray = FloatArray(4), val e: FloatArray = FloatArray(4) { 1f }, val dz: Float = .05f) {
    fun apply(i: Int, v: Float) = ((v - c[i]) / e[i]).coerceIn(-1f, 1f)
    fun encode() = (c.toList() + e.toList() + dz).joinToString(";")
    override fun equals(other: Any?) = other is Calib && encode() == other.encode()
    override fun hashCode() = encode().hashCode()
    companion object {
        fun decode(s: String?): Calib {
            val v = s?.split(";")?.mapNotNull { it.toFloatOrNull() } ?: return Calib(); if (v.size != 9) return Calib()
            return Calib(FloatArray(4) { v[it].coerceIn(-.5f, .5f) }, FloatArray(4) { v[4 + it].coerceIn(.3f, 1.5f) }, v[8].coerceIn(0f, .5f))
        }
    }
}

private val NAMES = listOf(Action.CONFIRM to "E", Action.BACK to "S", Action.MENU to "N", Action.SEARCH to "W")

/** Ein angeschlossener Controller mit vereinheitlichten Tasten und Achsen. */
class PadDevice(val dev: InputDevice, keyMap: KeyMap?) {
    /** Angelernte Belegung zaehlt nur, wenn sie genau die vier Haupttasten vertauscht. */
    private val learned = keyMap?.takeIf { k -> NAMES.map { k.keyOf(it.first) }.toSet() == NAMES.map { it.first.defaultKey }.toSet() }
    val id = dev.id
    val name: String = dev.name.orEmpty().ifEmpty { "Controller" }
    /** Kennung des Modells fuer Kalibrierung und controllerspezifische Anpassungen. */
    val model = "%04x:%04x".format(dev.vendorId, dev.productId)
    val family = when (dev.vendorId) { 0x057e -> Family.NINTENDO; 0x054c -> Family.PLAYSTATION; 0x045e -> Family.XBOX
        else -> name.lowercase().let { n -> when { "joy-con" in n || "nintendo" in n || "switch" in n -> Family.NINTENDO; "dualsense" in n || "dualshock" in n -> Family.PLAYSTATION; "xbox" in n || "x-box" in n -> Family.XBOX; else -> Family.GENERIC } } }
    private fun range(a: Int) = dev.getMotionRange(a, InputDevice.SOURCE_JOYSTICK) ?: dev.getMotionRange(a)
    private fun centered(a: Int) = range(a)?.let { it.min < -.1f } == true
    private val rightZ = centered(MotionEvent.AXIS_Z) && centered(MotionEvent.AXIS_RZ)
    private val rightR = !rightZ && centered(MotionEvent.AXIS_RX) && centered(MotionEvent.AXIS_RY)
    private val trigL = listOf(MotionEvent.AXIS_LTRIGGER, MotionEvent.AXIS_BRAKE).firstOrNull { range(it) != null } ?: MotionEvent.AXIS_Z.takeIf { rightR && range(it) != null }
    private val trigR = listOf(MotionEvent.AXIS_RTRIGGER, MotionEvent.AXIS_GAS).firstOrNull { range(it) != null } ?: MotionEvent.AXIS_RZ.takeIf { rightR && range(it) != null }
    val analogTriggers get() = trigL != null && trigR != null
    val keys = LinkedHashSet<String>()
    private val hat = LinkedHashSet<String>()
    /** Rohwerte: links x, y, rechts x, y. */
    val raw = FloatArray(4)
    var l2 = 0f; var r2 = 0f
    val pressed get() = keys + hat

    fun input(code: Int): String? = when (code) {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_Y -> face(code)
        KeyEvent.KEYCODE_BUTTON_L1 -> "L1"; KeyEvent.KEYCODE_BUTTON_R1 -> "R1"; KeyEvent.KEYCODE_BUTTON_L2 -> "L2"; KeyEvent.KEYCODE_BUTTON_R2 -> "R2"
        KeyEvent.KEYCODE_BUTTON_THUMBL -> "L3"; KeyEvent.KEYCODE_BUTTON_THUMBR -> "R3"; KeyEvent.KEYCODE_BUTTON_START -> "START"; KeyEvent.KEYCODE_BUTTON_SELECT -> "SELECT"
        KeyEvent.KEYCODE_DPAD_UP -> "UP"; KeyEvent.KEYCODE_DPAD_DOWN -> "DOWN"; KeyEvent.KEYCODE_DPAD_LEFT -> "LEFT"; KeyEvent.KEYCODE_DPAD_RIGHT -> "RIGHT"
        // HOME, Lautstaerke und andere Systemtasten bleiben immer beim System.
        in KeyEvent.KEYCODE_BUTTON_1..KeyEvent.KEYCODE_BUTTON_16, KeyEvent.KEYCODE_BUTTON_C, KeyEvent.KEYCODE_BUTTON_Z, KeyEvent.KEYCODE_BUTTON_MODE -> "K$code"
        else -> null
    }

    /** Auf Nintendo-Controllern liegt A rechts und X oben. Eine angelernte Belegung geht vor. */
    private fun face(code: Int): String {
        if (family == Family.NINTENDO) {
            val a = NAMES.firstOrNull { learned?.keyOf(it.first) == code } ?: NAMES.first { it.first.defaultKey == code }
            return a.second
        }
        return when (code) { KeyEvent.KEYCODE_BUTTON_A -> "S"; KeyEvent.KEYCODE_BUTTON_B -> "E"; KeyEvent.KEYCODE_BUTTON_X -> "W"; else -> "N" }
    }

    fun key(i: String, down: Boolean) {
        if (down) keys += i else keys -= i
        // Digitale Trigger melden sich nur als Taste. Bei analogen zaehlt allein die Achse, sonst griffe die Schwelle nicht.
        if (i == "L2" && trigL == null) l2 = if (down) 1f else 0f
        if (i == "R2" && trigR == null) r2 = if (down) 1f else 0f
    }

    fun motion(e: MotionEvent) {
        raw[0] = e.getAxisValue(MotionEvent.AXIS_X); raw[1] = e.getAxisValue(MotionEvent.AXIS_Y)
        if (rightZ) { raw[2] = e.getAxisValue(MotionEvent.AXIS_Z); raw[3] = e.getAxisValue(MotionEvent.AXIS_RZ) }
        else if (rightR) { raw[2] = e.getAxisValue(MotionEvent.AXIS_RX); raw[3] = e.getAxisValue(MotionEvent.AXIS_RY) }
        trigL?.let { l2 = norm(it, e) }; trigR?.let { r2 = norm(it, e) }
        val x = e.getAxisValue(MotionEvent.AXIS_HAT_X); val y = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        hat.clear(); if (x < -.5f) hat += "LEFT"; if (x > .5f) hat += "RIGHT"; if (y < -.5f) hat += "UP"; if (y > .5f) hat += "DOWN"
    }
    private fun norm(a: Int, e: MotionEvent): Float { val r = range(a) ?: return 0f; return if (r.max > r.min) ((e.getAxisValue(a) - r.min) / (r.max - r.min)).coerceIn(0f, 1f) else 0f }

    fun clear() { keys.clear(); clearAxes() }
    fun clearAxes() { hat.clear(); raw.fill(0f); if (trigL != null) l2 = 0f; if (trigR != null) r2 = 0f }

}

/** Erkennt Controller automatisch und fasst alle zu einem Zustand zusammen (auch getrennt gemeldete Joy-Cons). */
class Pads(private val c: Context, private val changed: (added: PadDevice?, removed: PadDevice?) -> Unit) : InputManager.InputDeviceListener {
    private val im = c.getSystemService(InputManager::class.java)
    val prefs: SharedPreferences = MapperStore.prefs(c)
    val list = ArrayList<PadDevice>()
    /** Zuletzt benutzter Controller; bestimmt Beschriftung und controllerspezifische Werte. */
    var current: PadDevice? = null; private set
    private val calib = HashMap<String, Calib>()

    fun start() { im.registerInputDeviceListener(this, Handler(Looper.getMainLooper())); reload() }
    fun stop() { im.unregisterInputDeviceListener(this); list.clear(); current = null }

    fun reload() { calib.clear(); list.clear(); InputDevice.getDeviceIds().forEach { i -> open(i)?.let(list::add) }; current = list.firstOrNull { it.id == current?.id } ?: list.firstOrNull() }
    private fun open(i: Int): PadDevice? { val d = InputDevice.getDevice(i) ?: return null; return if (isPad(d)) PadDevice(d, learned(c)) else null }

    override fun onInputDeviceAdded(i: Int) { if (list.any { it.id == i }) return; val p = open(i) ?: return changed(null, null); list += p; if (current == null) current = p; changed(p, null) }
    override fun onInputDeviceRemoved(i: Int) { val p = list.firstOrNull { it.id == i } ?: return; list -= p; if (current === p) current = list.firstOrNull(); changed(null, p) }
    override fun onInputDeviceChanged(i: Int) { val k = list.indexOfFirst { it.id == i }; val p = open(i); if (k >= 0 && p != null) { list[k] = p; if (current?.id == i) current = p; changed(null, null) } else if (k >= 0) onInputDeviceRemoved(i) else onInputDeviceAdded(i) }

    fun of(id: Int) = list.firstOrNull { it.id == id }
    fun use(p: PadDevice) { current = p }
    fun calib(p: PadDevice) = calib.getOrPut(p.model) { Calib.decode(prefs.getString("cal:${p.model}", null)) }
    fun clear() = list.forEach { it.clear() }
    fun clearAxes() = list.forEach { it.clearAxes() }
    val family get() = current?.family ?: Family.GENERIC

    fun state(): Pad {
        val s = FloatArray(4); var l2 = 0f; var r2 = 0f; val keys = LinkedHashSet<String>()
        for (p in list) {
            val k = calib(p)
            for (n in 0..1) {
                var x = k.apply(n * 2, p.raw[n * 2]); var y = k.apply(n * 2 + 1, p.raw[n * 2 + 1])
                if (hypot(x, y) < k.dz) { x = 0f; y = 0f }
                if (hypot(x, y) > hypot(s[n * 2], s[n * 2 + 1])) { s[n * 2] = x; s[n * 2 + 1] = y }
            }
            l2 = maxOf(l2, p.l2); r2 = maxOf(r2, p.r2); keys += p.pressed
        }
        return Pad(s[0], s[1], s[2], s[3], l2, r2, keys, current?.model)
    }

    companion object {
        fun learned(c: Context): KeyMap? = c.getSharedPreferences("dmc", Context.MODE_PRIVATE).getString("keys", null)?.let(KeyMap::decode)
        fun isPad(d: InputDevice) = !d.isVirtual && d.name != TouchLink.DEVICE && (d.supportsSource(InputDevice.SOURCE_GAMEPAD) || d.supportsSource(InputDevice.SOURCE_JOYSTICK))
        fun all(c: Context) = InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).filter(::isPad).map { PadDevice(it, learned(c)) }

        /** Android nennt den Anschluss nicht direkt. USB wird ueber die USB-Geraeteliste erkannt, alles andere Externe ist kabellos. */
        fun connection(c: Context, p: PadDevice): String {
            val usb = runCatching { c.getSystemService(UsbManager::class.java).deviceList.values.any { it.vendorId == p.dev.vendorId && it.productId == p.dev.productId } }.getOrDefault(false)
            return when { usb -> "USB"; p.family == Family.NINTENDO && !p.dev.isExternal -> "Joy-Con-Dienst (angesteckt oder Bluetooth)"; !p.dev.isExternal -> "Intern"; else -> "Bluetooth" }
        }
        /** Akkustand in Prozent oder null, wenn der Controller keinen meldet. */
        fun battery(p: PadDevice): Int? = if (Build.VERSION.SDK_INT >= 31) runCatching { p.dev.batteryState.takeIf { it.isPresent }?.capacity?.takeIf { !it.isNaN() && it >= 0 }?.let { (it * 100).toInt() } }.getOrNull() else null
        fun describe(c: Context, p: PadDevice) = p.name + " · " + connection(c, p) + (battery(p)?.let { " · Akku $it %" } ?: "")
    }
}
