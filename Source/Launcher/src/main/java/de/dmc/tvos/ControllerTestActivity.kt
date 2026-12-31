package de.dmc.tvos

import android.annotation.SuppressLint
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.TextView
import de.dmc.common.DmcActivity
import de.dmc.common.KeyMap
import de.dmc.common.Ui

/** Zeigt jede Taste und Achse live an. Zurueck: Taste B zweimal hintereinander. */
class ControllerTestActivity : DmcActivity() {
    private lateinit var last: TextView
    private lateinit var log: TextView
    private lateinit var axes: TextView
    private val lines = ArrayDeque<String>()
    private var backAt = 0L

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        keys = KeyMap.decode(getSharedPreferences("dmc", MODE_PRIVATE).getString("keys", ""))
        val root = Ui.column(this).apply { setBackgroundColor(Ui.BLACK); setPadding(Ui.px(60), Ui.px(44), Ui.px(60), Ui.px(30)) }
        root.addView(Ui.text(this, "Controller-Test", 30, bold = true))
        root.addView(Ui.text(this, "Drücke beliebige Tasten und bewege die Sticks. Zum Beenden zweimal Zurück drücken.", 16, Ui.DIM), Ui.lp(-1, -2, t = 8, b = 24))
        last = Ui.text(this, "Noch keine Taste gedrückt", 34, bold = true).also { root.addView(it) }
        axes = Ui.text(this, "", 18, Ui.DIM).also { root.addView(it, Ui.lp(-1, -2, t = 14, b = 20)) }
        log = Ui.text(this, "", 16, Ui.DIM).apply { setLineSpacing(0f, 1.3f) }.also { root.addView(it) }
        setContentView(root)
    }

    @SuppressLint("GestureBackNavigation")
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.keyCode in setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN)) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) {
            val a = keys.actionOf(e.keyCode)
            last.text = KeyEvent.keyCodeToString(e.keyCode).removePrefix("KEYCODE_") + (a?.let { "  =  ${it.label}" } ?: "")
            lines.addFirst("Code ${e.keyCode}, Scancode ${e.scanCode}, ${e.device?.name ?: "unbekannt"}")
            while (lines.size > 9) lines.removeLast()
            log.text = lines.joinToString("\n")
            if (a == de.dmc.common.Action.BACK) {
                if (e.eventTime - backAt < 1500) finish()
                backAt = e.eventTime
            }
        }
        return true
    }

    override fun dispatchGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            fun v(a: Int) = "%.2f".format(e.getAxisValue(a))
            axes.text = "Links ${v(MotionEvent.AXIS_X)} / ${v(MotionEvent.AXIS_Y)}    Rechts ${v(MotionEvent.AXIS_Z)} / ${v(MotionEvent.AXIS_RZ)}    " +
                "Kreuz ${v(MotionEvent.AXIS_HAT_X)} / ${v(MotionEvent.AXIS_HAT_Y)}"
            return true
        }
        return super.dispatchGenericMotionEvent(e)
    }
}
