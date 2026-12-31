package de.dmc.stream

import android.app.AlertDialog
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import de.dmc.common.CrashLog
import de.dmc.common.MenuItem
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class Options(private val a: StreamActivity) {
    private val p get() = a.prefs
    private fun flag(label: String, key: String, def: Boolean, browser: Boolean = true) = MenuItem(label, if (p.getBoolean(key, def)) "Ein" else "Aus") {
        p.edit().putBoolean(key, !p.getBoolean(key, def)).apply(); if (browser) a.browser.applySettings(); show()
    }

    fun show() {
        val v = a.packageManager.getPackageInfo(a.packageName, 0).versionName
        a.menu("Einstellungen", Site.entries.map { s -> MenuItem("${s.label}-Webseite", a.site(s).removePrefix("https://").take(30)) { editSite(s) } } + listOf(
            flag("Werbe- und Trackerfilter", "filter", true),
            MenuItem("Filterliste aktualisieren", "${a.browser.filter.size} Regeln") { updateList() },
            flag("Popups nach eigener Eingabe erlauben", "popups", false),
            flag("Cookies von Drittanbietern", "thirdparty", false),
            flag("Desktop-Ansicht", "desktop", false),
            flag("Videos automatisch starten", "autoplay", true),
            flag("Letzte Sitzung fortsetzen", "resume", false, false),
            flag("Verlauf speichern", "keephistory", true, false),
            MenuItem("Verlauf anzeigen") { a.browser.showHistory() },
            MenuItem("Daten löschen …") { data() },
            MenuItem("Fehlerprotokoll") { a.menu("Fehlerprotokoll", listOf(MenuItem("Schließen") {}, MenuItem("Löschen") { CrashLog.clear(a) }), CrashLog.read(a).takeLast(900).ifEmpty { "Keine Fehler aufgezeichnet." }) },
        ), "DMC Stream $v")
    }

    private fun data() { a.menu("Daten löschen", listOf(
        MenuItem("Abbrechen") {}, MenuItem("Sitzungs-Cookies") { a.browser.clearCookies(true) }, MenuItem("Alle Cookies und Webseitendaten") { a.browser.clearCookies(false) },
        MenuItem("Cache") { a.browser.clearCache() }, MenuItem("Verlauf") { a.browser.clearHistory() }), "Nach dem Löschen aller Cookies musst du dich auf Webseiten neu anmelden.") }

    fun editSite(s: Site) {
        val e = EditText(a).apply { setText(a.site(s)); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI }
        AlertDialog.Builder(a).setTitle("Webseite für ${s.label}").setMessage("Trage nur Angebote ein, die du rechtmäßig nutzen darfst.").setView(e)
            .setPositiveButton("Speichern") { _, _ ->
                val t = e.text.toString().trim(); val u = if (Address.valid(t)) t else "https://$t"
                if (t.contains('.') && !t.contains(' ') && Address.valid(u)) p.edit().putString(s.name, u).apply() else a.toast("Ungültige Adresse, nichts geändert.")
            }
            .setNeutralButton("Standard") { _, _ -> p.edit().remove(s.name).apply() }.setNegativeButton("Abbrechen", null).show()
    }

    private fun updateList() {
        a.toast("EasyList wird geladen …")
        thread {
            val r = runCatching {
                val c = URL("https://easylist.to/easylist/easylist.txt").openConnection() as HttpURLConnection
                c.connectTimeout = 15_000; c.readTimeout = 30_000
                check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
                val hosts = c.inputStream.bufferedReader().useLines { l -> l.filter { it.startsWith("||") }.mapNotNull(HostFilter::parse).take(150_000).toList() }
                check(hosts.size > 1000) { "Liste unvollständig" }
                a.browser.listFile.writeText(hosts.joinToString("\n")); hosts.size
            }
            a.runOnUiThread { r.onSuccess { a.browser.loadFilter(); a.toast("Filterliste aktualisiert: $it Domains.") }.onFailure { a.toast("Aktualisierung fehlgeschlagen: ${it.message}") } }
        }
    }
}
