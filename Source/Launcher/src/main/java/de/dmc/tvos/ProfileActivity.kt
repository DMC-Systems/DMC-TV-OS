package de.dmc.tvos

import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import de.dmc.common.Action
import de.dmc.common.DmcActivity
import de.dmc.common.FocusCard
import de.dmc.common.KeyMap
import de.dmc.common.LogoView
import de.dmc.common.MenuItem
import de.dmc.common.Ui

/**
 * "Wer schaut?" nach dem Einschalten und Aufwecken, dazu Anlegen, Bearbeiten und Loeschen von Profilen.
 * Eigene Seite ueber der laufenden App: Wer dasselbe Profil waehlt, landet wieder genau dort, wo er war.
 */
class ProfileActivity : DmcActivity() {
    private var managing = false
    private var editing: Person? = null
    /** Direkt aus den Einstellungen geoeffnet: nach dem Speichern dorthin zurueck. */
    private var direct = false
    /** Nach dem Speichern liegt die Auswahl auf dem gerade bearbeiteten Profil. */
    private var last: String? = null
    private var secure = false

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val d = getSharedPreferences("dmc", MODE_PRIVATE)
        Ui.measure(this, d.getInt("scale", 100) / 100f)
        Ui.animations = d.getBoolean("anim", true); Ui.accent = Profiles.prefs(this).getInt("accent", Ui.RED)
        keys = KeyMap.decode(d.getString("keys", ""))
        open(intent)
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); open(i) }

    private fun open(i: Intent) {
        val k = getSystemService(KeyguardManager::class.java)
        if (k.isKeyguardLocked && !k.isKeyguardSecure) { setShowWhenLocked(true); k.requestDismissKeyguard(this, null) }
        managing = false; last = null
        editing = i.getStringExtra("edit")?.let { Profiles.get(this, it) }; direct = editing != null
        draw()
    }

    /** Zurueck aus den Android-Einstellungen: Ist der Code weg, verschwindet auch die Schaltflaeche dafuer. */
    override fun onResume() { super.onResume(); if (editing == null && secure != locked()) draw() }
    private fun locked() = getSystemService(KeyguardManager::class.java).isDeviceSecure

    @Deprecated("Plattform-API ohne AndroidX")
    override fun onBackPressed() {
        when {
            editing != null && !direct -> { editing = null; draw() }
            managing -> { managing = false; draw() }
            !Profiles.pending -> finish()
        }
    }
    /** Schultertasten, Plus und Minus haben hier keine Funktion. */
    override fun onAction(a: Action) = a != Action.BACK

    private fun draw() { editing?.let(::editor) ?: chooser() }

    private fun page(content: View, top: Int = 0) = setContentView(FrameLayout(this).apply {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF17171B.toInt(), Ui.BLACK, Ui.BLACK)); clipChildren = false
        addView(LogoView(context), FrameLayout.LayoutParams(Ui.px(46), Ui.px(46)).apply { leftMargin = Ui.px(44); topMargin = Ui.px(30) })
        addView(content, FrameLayout.LayoutParams(-1, -2, if (top > 0) Gravity.TOP else Gravity.CENTER).apply { topMargin = Ui.px(top) })
    })

    // ---- Auswahl -------------------------------------------------------------------------------------

    private fun chooser() {
        val people = Profiles.all(this); val now = Profiles.current(this)
        val add = people.size < Profiles.MAX
        val n = people.size + if (add) 1 else 0
        val size = minOf(Ui.px(160), (resources.displayMetrics.widthPixels * 88 / 100) / n - Ui.px(32))
        var start: View? = null
        val row = Ui.row(this).apply { gravity = Gravity.CENTER }
        fun tile(content: View, label: String, spoken: String, run: () -> Unit): FocusCard {
            val card = FocusCard(this).apply { radius = 18; zoom = 1.08f; contentDescription = spoken; addView(content, -1, -1); setOnClickListener { run() } }
            row.addView(Ui.column(this).apply {
                gravity = Gravity.CENTER_HORIZONTAL; addView(card, LinearLayout.LayoutParams(size, size))
                addView(Ui.text(context, label, 19, 0xFFD6D6DC.toInt()).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, Ui.lp(size, -2, t = 18))
            }, Ui.lp(-2, -2, l = 16, r = 16))
            return card
        }
        people.forEach { p ->
            val v = tile(AvatarView(this, p), if (managing) "✎  ${p.name}" else p.name, if (managing) "${p.name} bearbeiten" else p.name) { if (managing) { editing = p; draw() } else pick(p) }
            if (p.id == (last ?: now)) start = v
        }
        if (add) tile(Ui.text(this, "+", 74, 0xFFB8B8C0.toInt()).apply { gravity = Gravity.CENTER }, "Hinzufügen", "Profil hinzufügen") { create() }
        val foot = Ui.row(this).apply { gravity = Gravity.CENTER }
        foot.addView(Ui.button(this, if (managing) "Fertig" else "Profile verwalten", 17) { managing = !managing; draw() }, Ui.lp(-2, -2, l = 8, r = 8))
        secure = locked()
        if (!managing && secure) foot.addView(Ui.button(this, "Code-Abfrage entfernen", 17) { removeLock(this) }, Ui.lp(-2, -2, l = 8, r = 8))
        page(Ui.column(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(Ui.text(context, if (managing) "Profile verwalten" else "Wer schaut?", 44, bold = true), Ui.lp(-2, -2, b = 46))
            addView(row, LinearLayout.LayoutParams(-1, -2)); addView(foot, Ui.lp(-1, -2, t = 50))
        })
        start?.requestFocus()
    }

    private fun pick(p: Person) {
        val switched = p.id != Profiles.current(this)
        Profiles.select(this, p.id)
        // Ein anderes Profil beginnt auf dem Startbildschirm, dasselbe macht dort weiter, wo es aufgehoert hat.
        if (switched) startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    private fun create() {
        val id = Profiles.nextId(Profiles.ids(this)) ?: return
        val n = id.toInt() - 1
        editing = Person(id, "Profil $id", n % AvatarView.FACES, Profiles.COLORS[n % Profiles.COLORS.size]); draw()
    }

    // ---- Bearbeiten ----------------------------------------------------------------------------------

    private fun editor(start: Person) {
        val fresh = start.id !in Profiles.ids(this)
        var p = start
        val big = AvatarView(this, p)
        val faces = ArrayList<Pair<AvatarView, FocusCard>>(); val colors = ArrayList<FocusCard>()
        val name = EditText(this).apply {
            setText(if (fresh) "" else p.name); setSelection(text.length); hint = "Name eingeben"; setTextColor(Ui.TEXT); setHintTextColor(Ui.DIM); setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.px(24).toFloat()); setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS; filters = arrayOf(InputFilter.LengthFilter(20)); contentDescription = "Profilname"
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            background = Ui.round(0xFF1E1E24.toInt(), 14, 2, 0xFF50505A.toInt()); setPadding(Ui.px(22), Ui.px(13), Ui.px(22), Ui.px(13))
            setOnFocusChangeListener { v, f -> v.background = Ui.round(0xFF1E1E24.toInt(), 14, 3, if (f) Color.WHITE else 0xFF50505A.toInt()) }
        }
        fun update() {
            p = Person(p.id, name.text.toString().trim().ifEmpty { start.name }, p.face, p.color)
            big.person = p; big.invalidate()
            faces.forEachIndexed { i, (v, card) -> v.person = Person(p.id, p.name, i, p.color); v.invalidate(); card.alpha = if (i == p.face) 1f else .5f }
            colors.forEachIndexed { i, card -> card.alpha = if (Profiles.COLORS[i] == p.color) 1f else .5f }
        }
        name.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = update()
        })
        val faceRow = Ui.row(this); val colorRow = Ui.row(this)
        repeat(AvatarView.FACES) { i ->
            val v = AvatarView(this, Person(p.id, p.name, i, p.color))
            val card = FocusCard(this).apply { radius = 14; contentDescription = "Bild ${i + 1}"; addView(v, -1, -1); setOnClickListener { p = Person(p.id, p.name, i, p.color); update() } }
            faces += v to card; faceRow.addView(card, Ui.lp(Ui.px(76), Ui.px(76), r = 14))
        }
        Profiles.COLORS.forEachIndexed { i, c ->
            val card = FocusCard(this).apply { radius = 23; base = c; contentDescription = "Farbe ${i + 1}"; setOnClickListener { p = Person(p.id, p.name, p.face, c); update() } }
            colors += card; colorRow.addView(card, Ui.lp(Ui.px(46), Ui.px(46), r = 14))
        }
        fun close() {
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(name.windowToken, 0)
            if (direct) finish() else { editing = null; draw() }
        }
        val save = Ui.button(this, "Speichern", 18) { update(); Profiles.save(this, p); last = p.id; close() }.apply { base = Ui.accent }
        name.setOnEditorActionListener { v, _, _ -> getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0); save.requestFocus(); true }
        val buttons = Ui.row(this).apply {
            addView(save, Ui.lp(-2, -2, r = 12)); addView(Ui.button(context, "Abbrechen", 18) { close() }, Ui.lp(-2, -2, r = 12))
            if (!fresh && p.id != Profiles.MAIN) addView(Ui.button(context, "Löschen", 18) {
                menu("„${start.name}“ löschen?", listOf(MenuItem("Abbrechen") {}, MenuItem("Profil löschen") { Profiles.delete(this@ProfileActivity, p.id); last = null; close() }),
                    "Favoriten, Reihenfolge und Design dieses Profils gehen verloren. Apps und Anmeldungen bleiben.")
            }, Ui.lp(-2, -2))
        }
        val right = Ui.column(this).apply {
            addView(name, Ui.lp(Ui.px(526), -2, b = 22)); addView(faceRow, Ui.lp(-2, -2, b = 20)); addView(colorRow, Ui.lp(-2, -2, b = 28)); addView(buttons, Ui.lp(-2, -2))
        }
        page(Ui.column(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            addView(Ui.text(context, if (fresh) "Neues Profil" else "Profil bearbeiten", 34, bold = true), Ui.lp(-2, -2, b = 34))
            addView(Ui.row(context).apply {
                gravity = Gravity.CENTER
                addView(FrameLayout(context).apply { background = Ui.round(0, 24); clipToOutline = true; addView(big, -1, -1) }, Ui.lp(Ui.px(210), Ui.px(210), r = 48)); addView(right)
            }, LinearLayout.LayoutParams(-1, -2))
        }, top = 84) // oben, damit die Bildschirmtastatur das Namensfeld nicht verdeckt
        update(); (if (fresh) name else save).requestFocus()
    }

    companion object {
        /** Den Code kann nur der Benutzer selbst entfernen; Android fragt ihn dabei ein letztes Mal ab. */
        fun removeLock(a: DmcActivity) {
            a.menu("Code-Abfrage entfernen", listOf(MenuItem("Weiter zu Android") {
                for (i in listOf(Intent("android.app.action.SET_NEW_PASSWORD"), Intent(Settings.ACTION_SECURITY_SETTINGS), Intent(Settings.ACTION_SETTINGS))) try { a.startActivity(i); break } catch (_: android.content.ActivityNotFoundException) {} catch (_: SecurityException) {}
            }, MenuItem("Abbrechen") {}), "Gib deinen Code ein letztes Mal ein und wähle dann „Keine“. Danach kann jeder, der die Switch in der Hand hat, sie ohne Code benutzen.")
        }
    }
}
