package de.dmc.tvos

import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.View
import android.widget.EditText
import de.dmc.common.MenuItem
import de.dmc.common.Ui
import de.dmc.tvos.mapper.Calib
import de.dmc.tvos.mapper.GameMapper
import de.dmc.tvos.mapper.In
import de.dmc.tvos.mapper.MapperStore
import de.dmc.tvos.mapper.PadActivity
import de.dmc.tvos.mapper.Pads
import de.dmc.tvos.mapper.Profile
import de.dmc.tvos.remote.Remote
import kotlin.math.roundToInt

/** Einstellungen, Bereich "Gaming": DMC GameMapper. */
class MapperSettings(private val a: MainActivity, private val page: SettingsPage, private val refresh: () -> Unit) {
    private val own = MapperStore(a)
    private val m get() = PowerService.mapper
    private val store get() = m?.store ?: own
    private val prefs get() = own.prefs
    private val on get() = GameMapper.enabled(a)
    init { GameMapper.listener = { a.runOnUiThread { refresh() } } }
    fun release() { GameMapper.listener = null }
    private fun row(l: String, v: String = "", run: () -> Unit) = SettingsPage.Row(l, v, run)
    private fun flag(k: String, d: Boolean, then: () -> Unit = {}): () -> Unit = { prefs.edit().putBoolean(k, !prefs.getBoolean(k, d)).apply(); then(); refresh() }
    private fun yes(b: Boolean) = if (b) "Ein" else "Aus"
    private val family get() = Pads.all(a).firstOrNull()?.family ?: de.dmc.tvos.mapper.Family.NINTENDO

    fun header(): View = Ui.column(a).apply {
        background = Ui.round(0xFF17171B.toInt(), 18); setPadding(Ui.px(22), Ui.px(16), Ui.px(22), Ui.px(16)); val h = store.hotkeys; val f = family
        addView(Ui.text(a, "DMC GameMapper", 23, bold = true)); addView(Ui.text(a, "Touch-Spiele mit dem Controller spielen. Im Spiel:", 15, Ui.DIM), Ui.lp(-2, -2, t = 6, b = 8))
        fun line(k: String, v: String) = addView(Ui.row(context).apply { addView(Ui.text(context, k, 15, bold = true), Ui.lp(Ui.px(250), -2)); addView(Ui.text(context, v, 15, 0xFFD0D0D6.toInt())) }, Ui.lp(-1, -2, t = 4))
        if (h.editor.isNotEmpty()) line("${In.short(h.editor, f)} dreimal drücken", "Editor öffnen und schließen"); if (h.toggle.isNotEmpty()) line("${In.short(h.toggle, f)} dreimal drücken", "Mapping ein und aus")
        if (h.a.isNotEmpty() && h.b.isNotEmpty()) line("${In.short(h.a, f)} + ${In.short(h.b, f)} ${h.hold / 1000f} s halten".replace(".0 s", " s"), "Profil auswählen")
    }

    fun rows(): List<SettingsPage.Row> {
        val l = ArrayList<SettingsPage.Row>(); val s = store; val pads = Pads.all(a)
        l += row("GameMapper", when { !on -> "Aus"; !PowerService.active -> "Systemdienst einschalten"; m?.link?.connect() != true -> "Touch-Dienst fehlt"; else -> "Ein" }) { toggle() }
        l += row("Geladenes Profil", m?.profile?.let { "${it.name}${if (m?.active == true) ", aktiv" else ""}" } ?: "Keines") { profiles() }
        l += row("Profile verwalten", "${s.profiles.size}") { profiles() }
        l += row("Automatische Profilauswahl", yes(prefs.getBoolean("auto", true)), flag("auto", true))
        l += row("Mapping beim Start der App einschalten", yes(prefs.getBoolean("autoOn", false)), flag("autoOn", false))
        l += row("Standardprofil", s.get(s.default)?.name ?: "Keines") { a.menu("Standardprofil", listOf(MenuItem("Keines") { s.default = null; refresh() }) + s.profiles.map { p -> MenuItem(p.name) { s.default = p.id; refresh() } }, "Gilt beim Einschalten in Apps ohne eigenes Profil.") }
        l += row("Controller", pads.joinToString { it.name }.ifEmpty { "Keiner verbunden" }) { controllers() }
        l += row("Controller-Test", "Tasten, Sticks, Trigger") { a.startActivity(Intent(a, PadActivity::class.java)) }
        l += row("Analogsticks kalibrieren") { if (pads.isEmpty()) page.info("Kalibrierung", "Verbinde zuerst einen Controller.") else a.startActivity(Intent(a, PadActivity::class.java).putExtra("calibrate", true)) }
        l += row("Deadzone", pads.firstOrNull()?.let { "${(calib(it.model).dz * 100).roundToInt()} %" } ?: "Kein Controller") { deadzone(pads.map { it.model to it.name }) }
        l += row("Tastenkombinationen", "Tasten und Tempo") { hotkeys() }
        l += row("Overlay und Hinweise") { overlay() }
        l += row("Profile importieren", "Datei wählen") { page.pick("*/*", SettingsPage.PICK_PROFILE, Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2FDMC%20GameMapper")) }
        l += row("Alle Profile exportieren", "Downloads") { export(s.profiles) }
        l += row("Diagnose") { diagnose() }
        return l
    }

    private fun toggle() {
        if (on && PowerService.active && m?.link?.connect() != true) { a.menu("Touch-Dienst fehlt", listOf(MenuItem("Schließen") {}, MenuItem("GameMapper ausschalten") { set(false) }), MISSING); return }
        if (on && !PowerService.active) { if (!Remote.enableService(a)) a.menu("Systemdienst einschalten", listOf(MenuItem("Bedienungshilfen öffnen") { a.go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, MenuItem("Abbrechen") {}), "Schalte dort „DMC Power-Menü und Fernbedienung“ ein. Der Dienst liest keine Bildschirminhalte."); return }
        set(!on)
    }
    private fun set(v: Boolean) { prefs.edit().putBoolean("on", v).apply(); PowerService.apply(); refresh() }

    // ---- Profile ------------------------------------------------------------------------------------------------

    private fun changed() { m?.reloadProfiles(); refresh() }
    private fun appName(p: Profile) = if (p.app.isEmpty()) "Alle Apps" else a.store.find(p.app)?.label ?: m?.label(p.app) ?: p.app
    private fun profiles() { a.menu("Profile", listOf(MenuItem("+ Neues Profil") { pickApp("Für welche App?") { app -> create(app) } }) + store.profiles.map { p -> MenuItem(p.name, appName(p)) { profile(p) } }) }

    private fun profile(p: Profile) {
        val s = store
        val l = ArrayList<MenuItem>()
        if (p.app.isNotEmpty()) l += MenuItem("Im Spiel bearbeiten", "Startet die App") { if (m?.editIn(p) != true) page.info("Bearbeiten", "${appName(p)} ist nicht installiert oder der GameMapper ist aus.") }
        l += MenuItem("Laden") { if (p.app.isNotEmpty()) s.remember(p.app, p); m?.load(p); refresh() }
        l += MenuItem("Umbenennen") { name("Profilname", p.name) { s.save(p.copy(name = it)); changed() } }
        l += MenuItem("App zuweisen", appName(p)) { pickApp("App zuweisen", true) { s.save(p.copy(app = it)); changed() } }
        l += MenuItem("Duplizieren") { s.duplicate(p); changed(); profiles() }
        l += MenuItem("Als Standardprofil", if (s.default == p.id) "●" else "") { s.default = p.id; refresh() }
        l += MenuItem("Exportieren") { export(listOf(p)) }
        l += MenuItem("Löschen") { a.confirm("„${p.name}“ löschen?") { s.delete(p); changed() } }
        a.menu(p.name, l, "${appName(p)}, ${p.els.size} Elemente, ${p.w} × ${p.h}${if (p.note.isNotEmpty()) "\n${p.note}" else ""}")
    }
    private fun create(app: String) {
        val d = a.resources.displayMetrics; val b = maxOf(d.widthPixels, d.heightPixels); val p = Profile(Profile.newId(), store.unique(a.store.find(app)?.label ?: "Profil"), app, b, minOf(d.widthPixels, d.heightPixels))
        store.save(p); changed(); if (app.isEmpty() || m?.editIn(p) != true) profile(p)
    }
    private fun pickApp(t: String, all: Boolean = true, done: (String) -> Unit) {
        val apps = a.store.installedApps(true).sortedBy { if (it.category == Category.GAMES) 0 else 1 }
        a.menu(t, (if (all) listOf(MenuItem("Alle Apps") { done("") }) else emptyList()) + apps.map { x -> MenuItem(x.label, if (x.category == Category.GAMES) "Spiel" else "") { done(x.pkg) } })
    }
    private fun name(t: String, v: String, done: (String) -> Unit) {
        val e = EditText(a).apply { setText(v); setSingleLine(); filters = arrayOf(android.text.InputFilter.LengthFilter(40)); setSelection(text.length) }
        AlertDialog.Builder(a).setTitle(t).setView(e).setPositiveButton("Speichern") { _, _ -> done(Profile.name(e.text.toString())) }.setNegativeButton("Abbrechen", null).show()
    }
    private fun export(l: List<Profile>) { if (l.isEmpty()) return a.toast("Keine Profile vorhanden."); val n = store.export(l); page.info("Export", if (n == null) "Die Datei konnte nicht geschrieben werden." else "Gespeichert unter Downloads/DMC GameMapper:\n$n") }
    fun import(u: Uri) { val n = store.import(u); changed(); page.info("Import", if (n == 0) "Die Datei enthält keine gültigen GameMapper-Profile." else if (n == 1) "Ein Profil importiert." else "$n Profile importiert.") }

    // ---- Controller -----------------------------------------------------------------------------------------------

    private fun calib(model: String) = Calib.decode(prefs.getString("cal:$model", null))
    private fun controllers() = page.info("Controller", Pads.all(a).joinToString("\n\n") { p -> "${p.name}\n${Pads.connection(a, p)}, verbunden\nAkku: ${Pads.battery(p)?.let { "$it %" } ?: "nicht gemeldet"}\nTyp: ${p.family.label}, Kennung ${p.model}, Trigger ${if (p.analogTriggers) "analog" else "digital"}" }.ifEmpty { "Kein Controller erkannt. Koppeln: Einstellungen, Controller, Controller koppeln." })
    private fun deadzone(l: List<Pair<String, String>>) {
        if (l.isEmpty()) return page.info("Deadzone", "Verbinde zuerst einen Controller."); val (model, n) = l.first()
        a.menu("Deadzone für $n", listOf(0, 3, 5, 8, 10, 15, 20, 30).map { v -> MenuItem("$v %", if ((calib(model).dz * 100).roundToInt() == v) "●" else "") { prefs.edit().putString("cal:$model", calib(model).copy(dz = v / 100f).encode()).apply(); changed() } }, "Bewegungen unterhalb dieses Werts gelten als Ruhelage. Zusätzlich hat jedes Mapping-Element eine eigene Deadzone.")
    }

    // ---- Tastenkombinationen und Overlay -------------------------------------------------------------------------------

    private fun hotkeys() {
        val h = store.hotkeys; val f = family; val keys = listOf("", "L3", "R3", "SELECT", "START", "L1", "R1")
        fun label(i: String) = if (i.isEmpty()) "Aus" else In.short(i, f)
        fun put(x: de.dmc.tvos.mapper.HotkeyConfig) { own.hotkeys = x; changed(); hotkeys() }
        fun pick(t: String, no: String, set: (String) -> de.dmc.tvos.mapper.HotkeyConfig) = a.menu(t, keys.filter { it.isEmpty() || it != no }.map { k -> MenuItem(label(k)) { put(set(k)) } }).let {}
        a.menu("Tastenkombinationen", listOf(
            MenuItem("Editor: dreimal", label(h.editor)) { pick("Editor öffnen: Taste", h.toggle) { h.copy(editor = it) } },
            MenuItem("Mapping ein/aus: dreimal", label(h.toggle)) { pick("Mapping ein/aus: Taste", h.editor) { h.copy(toggle = it) } },
            MenuItem("Profilauswahl: halten", if (h.a.isEmpty() || h.b.isEmpty()) "Aus" else "${label(h.a)} + ${label(h.b)}") {
                a.menu("Profilauswahl", listOf("L3" to "R3", "SELECT" to "START", "L1" to "R1", "" to "").map { (x, y) -> MenuItem(if (x.isEmpty()) "Aus" else "${label(x)} + ${label(y)}") { put(h.copy(a = x, b = y)) } }) },
            MenuItem("Haltedauer", "${h.hold / 1000f} s") { a.menu("Haltedauer", listOf(1000, 1500, 2000, 3000).map { v -> MenuItem("${v / 1000f} s") { put(h.copy(hold = v)) } }) },
            MenuItem("Tempo beim Dreifachdruck", TEMPO.firstOrNull { it.second == h.gap }?.first ?: "") { a.menu("Höchste Pause zwischen zwei Drücken", TEMPO.map { (n, v) -> MenuItem(n, "$v ms") { put(h.copy(gap = v)) } }) },
            MenuItem("Standard wiederherstellen") { put(de.dmc.tvos.mapper.HotkeyConfig()) },
        ), "Eine andere Taste dazwischen oder langes Drücken bricht die Erkennung ab.")
    }

    private fun overlay() {
        val p = prefs; fun again() { m?.refreshBadge(); refresh(); overlay() }
        fun choose(t: String, k: String, o: List<Pair<String, Int>>) = a.menu(t, o.map { (n, v) -> MenuItem(n) { p.edit().putInt(k, v).apply(); again() } }).let {}
        a.menu("Overlay und Hinweise", listOf(
            MenuItem("Statussymbol bei aktivem Mapping", yes(p.getBoolean("badge", true)), flag("badge", true, ::again)),
            MenuItem("Ecke des Statussymbols", CORNERS[p.getInt("badgeCorner", 1)]) { choose("Ecke", "badgeCorner", CORNERS.mapIndexed { i, s -> s to i }) },
            MenuItem("Tasten im Spiel einblenden", yes(p.getBoolean("labels", false)), flag("labels", false, ::again)),
            MenuItem("Deckkraft der Tasten", "${p.getInt("labelAlpha", 45)} %") { choose("Deckkraft", "labelAlpha", listOf(20, 30, 45, 60, 80).map { "$it %" to it }) },
            MenuItem("Hinweise beim Ein- und Ausschalten", yes(p.getBoolean("toasts", true)), flag("toasts", true, ::again)),
            MenuItem("Abdunklung im Editor", "${p.getInt("dim", 40)} %") { choose("Abdunklung", "dim", listOf(0, 20, 40, 60).map { "$it %" to it }) },
        ), "Eingeblendete Tasten kosten etwas Grafikleistung.")
    }

    // ---- Diagnose ----------------------------------------------------------------------------------------------------------

    private fun diagnose(test: String = "") {
        val g = m; val s = g?.windows?.size()
        a.menu("Diagnose", listOf(MenuItem("Selbsttest starten") { if (g == null || !g.link.connect()) diagnose("Selbsttest: Touch-Dienst nicht erreichbar.") else g.aligned(force = true) { ok -> diagnose(if (ok) "Selbsttest bestanden: Touch erreicht den Bildschirm, Lage ${g.alignment}." else "Selbsttest fehlgeschlagen: Touch kommt nicht am Bildschirm an.") } }, MenuItem("Schließen") {}),
            listOfNotNull(test.ifEmpty { null }, "Systemdienst: ${if (PowerService.active) "aktiv" else "aus"}", "Touch-Dienst: ${if (g?.link?.connect() == true) "verbunden, Version ${g.link.version}" else "nicht erreichbar"}",
                s?.let { "Bildschirm: ${it.x} × ${it.y}, Touch-Lage: ${g.alignment ?: "noch nicht gemessen"}" }, "Controller: ${Pads.all(a).joinToString { "${it.name} (${it.model})" }.ifEmpty { "keiner" }}",
                g?.let { "Verarbeitete Eingaben: ${it.delays}" + if (it.delays > 0) ", Verzögerung bis zum Dienst im Mittel ${"%.1f".format(it.delaySum.toFloat() / it.delays)} ms, höchstens ${it.delayMax} ms" else "" },
                if (g?.link?.connected == true) null else MISSING).joinToString("\n"))
    }

    private companion object {
        const val MISSING = "Der Touch-Dienst gehört zum System-Add-on 1.2. Installiere es mit UPDATE_SWITCH.bat oder über die Recovery, siehe Documentation/UPDATE_1.2.md. Nach einem LineageOS-Update muss es erneut installiert werden."
        val TEMPO = listOf("Schnell" to 280, "Normal" to 400, "Langsam" to 600); val CORNERS = listOf("Oben links", "Oben rechts", "Unten links", "Unten rechts")
    }
}
