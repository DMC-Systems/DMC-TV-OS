package de.dmc.tvos

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView
import de.dmc.common.Action
import de.dmc.common.KeyMap
import de.dmc.common.Ui

/**
 * Bildschirmtastatur fuer Controller und Touch, damit im Dock-Modus ohne USB-Tastatur getippt werden kann.
 * Steuerkreuz waehlt, A tippt, B schliesst, X loescht, Y Leerzeichen, L Umschalt, R Symbole, Plus bestaetigt.
 * Speichert und uebertraegt keine Eingaben.
 */
class DmcKeyboard : InputMethodService() {
    private val letters = listOf("1234567890", "qwertzuiopü", "asdfghjklöä", "yxcvbnmß@.")
    private val symbols = listOf("1234567890", "!\"§$%&/()=?", "+-*#'_:;,<>", "€\\|[]{}~^@")
    private val actions = listOf("Umschalt", "?123", "Leerzeichen", "Löschen", "Fertig")
    private var shift = false
    private var sym = false
    private var row = 1
    private var col = 0
    private var keys = KeyMap()
    private val views = ArrayList<List<TextView>>()
    private var root: LinearLayout? = null

    override fun onEvaluateFullscreenMode() = false
    override fun onEvaluateInputViewShown(): Boolean { super.onEvaluateInputViewShown(); return true }

    override fun onCreateInputView(): View {
        val m = resources.displayMetrics
        Ui.scale = minOf(m.widthPixels / 1280f, m.heightPixels / 720f).coerceAtLeast(.4f)
        return Ui.column(this).apply { setBackgroundColor(0xFF101014.toInt()); setPadding(0, Ui.px(12), 0, Ui.px(14)); gravity = Gravity.CENTER_HORIZONTAL; root = this; fill() }
    }

    override fun onStartInputView(i: EditorInfo, restarting: Boolean) {
        keys = KeyMap.decode(getSharedPreferences("dmc", MODE_PRIVATE).getString("keys", ""))
        sym = i.inputType and InputType.TYPE_MASK_CLASS in setOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE)
        shift = false; if (!restarting) { row = if (sym) 0 else 1; col = 0 }; fill()
    }

    private fun lines() = (if (sym) symbols else letters).map { l -> l.map { c -> if (shift && !sym) c.toString().let { if (it == "ß") it else it.uppercase() } else c.toString() } } + listOf(actions)

    private fun fill() {
        val r = root ?: return
        r.removeAllViews(); views.clear()
        lines().forEachIndexed { y, l ->
            val line = Ui.row(this).apply { gravity = Gravity.CENTER }
            views += l.mapIndexed { x, s ->
                Ui.text(this, s, if (y == 4) 16 else 21).apply {
                    gravity = Gravity.CENTER; setOnClickListener { row = y; col = x; press() }
                    isFocusable = false
                }.also { line.addView(it, Ui.lp(Ui.px(if (y == 4) (if (x == 2) 260 else 130) else 72), Ui.px(46), l = 3, r = 3, t = 3, b = 3)) }
            }
            r.addView(line)
        }
        r.addView(Ui.text(this, "A tippen   X löschen   Y Leerzeichen   L Umschalt   R Symbole   Plus fertig   B schließen", 13, Ui.DIM).apply { gravity = Gravity.CENTER }, Ui.lp(-1, -2, t = 6))
        paint()
    }

    private fun paint() {
        row = row.coerceIn(0, views.lastIndex); col = col.coerceIn(0, views[row].lastIndex)
        views.forEachIndexed { y, l -> l.forEachIndexed { x, v ->
            val on = y == row && x == col; val lit = y == 4 && ((x == 0 && shift) || (x == 1 && sym)) || (y == 4 && x == 4)
            v.background = Ui.round(if (lit) Ui.accent else 0xFF27272E.toInt(), 9, if (on) 4 else 0, 0xFFFFFFFF.toInt())
        } }
    }

    private fun type(s: String) { currentInputConnection?.commitText(s, 1); if (shift) { shift = false; fill() } }
    private fun delete() = sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    private fun done() { if (!sendDefaultEditorAction(true)) requestHideSelf(0) }
    private fun press() {
        if (row < 4) return type(lines()[row][col]).also { paint() }
        when (col) { 0 -> { shift = !shift; fill() }; 1 -> { sym = !sym; fill() }; 2 -> type(" "); 3 -> delete(); 4 -> done() }
    }

    /** Beim Wechsel zwischen Tastenreihen und breiter Aktionsreihe die Spalte ungefaehr beibehalten. */
    private fun vertical(by: Int) {
        val next = (row + by).coerceIn(0, views.lastIndex); if (next == row) return
        col = ((col + .5f) / views[row].size * views[next].size).toInt(); row = next; paint()
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (!isInputViewShown) return super.onKeyDown(code, e)
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> { col = if (col == 0) views[row].lastIndex else col - 1; paint(); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { col = (col + 1) % views[row].size; paint(); return true }
            KeyEvent.KEYCODE_DPAD_UP -> { vertical(-1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { vertical(1); return true }
            // Tasten einer echten Tastatur unveraendert durchlassen.
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> return super.onKeyDown(code, e)
        }
        when (keys.actionOf(code)) {
            Action.CONFIRM -> press(); Action.BACK -> if (e.repeatCount == 0) requestHideSelf(0)
            Action.MENU -> delete(); Action.SEARCH -> type(" ")
            Action.PREV -> { shift = !shift; fill() }; Action.NEXT -> { sym = !sym; fill() }
            Action.SETTINGS -> if (e.repeatCount == 0) done()
            else -> return super.onKeyDown(code, e)
        }
        return true
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        if (!isInputViewShown || code in setOf(KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE)) return super.onKeyUp(code, e)
        return code in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT || keys.actionOf(code) != null || super.onKeyUp(code, e)
    }
}
