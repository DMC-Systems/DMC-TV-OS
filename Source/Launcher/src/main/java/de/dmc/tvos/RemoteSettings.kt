package de.dmc.tvos

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import de.dmc.common.MenuItem
import de.dmc.common.Ui
import de.dmc.tvos.remote.PinOverlay
import de.dmc.tvos.remote.Qr
import de.dmc.tvos.remote.Remote
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Einstellungen, Bereich "Smartphone-Fernbedienung": Adresse, QR-Code, Kopplungscode und Geraete. */
class RemoteSettings(private val a: MainActivity, private val refresh: () -> Unit) {
    private val prefs = Remote.prefs(a)
    private val main = Handler(Looper.getMainLooper())
    private val update = Runnable { refresh() }
    private val on get() = prefs.getBoolean("on", true)
    private val remote get() = PowerService.remote

    init { Remote.listener = { main.removeCallbacks(update); main.postDelayed(update, 120) } }
    fun release() { Remote.listener = null; main.removeCallbacks(update) }

    fun header(): View? {
        val r = remote ?: return null; val url = r.url ?: return null; val pin = r.pairing.show()
        if (a.shown) r.hidePin()
        return Ui.row(a).apply {
            background = Ui.round(0xFF17171B.toInt(), 18); setPadding(Ui.px(22), Ui.px(18), Ui.px(22), Ui.px(18))
            // Der QR-Code enthaelt den Kopplungscode, damit ein Scan genuegt.
            addView(QrView(a, "$url/#$pin"), LinearLayout.LayoutParams(Ui.px(186), Ui.px(186)))
            addView(Ui.column(a).apply {
                addView(Ui.text(a, "Mit der Smartphone-Kamera scannen oder öffnen:", 15, Ui.DIM)); addView(Ui.text(a, url, 25, bold = true), Ui.lp(-2, -2, t = 6))
                r.hostUrl?.let { addView(Ui.text(a, "oder $it", 15, Ui.DIM), Ui.lp(-2, -2, t = 5)) }
                addView(Ui.text(a, "Kopplungscode", 15, Ui.DIM), Ui.lp(-2, -2, t = 16)); addView(Ui.text(a, PinOverlay.spaced(pin), 38, bold = true).apply { letterSpacing = .06f }, Ui.lp(-2, -2, t = 3))
            }, Ui.lp(0, -2, 1f, l = 26))
        }
    }

    fun rows(): List<SettingsPage.Row> {
        val r = remote; val l = ArrayList<SettingsPage.Row>()
        l += SettingsPage.Row("Fernbedienung", when { !on -> "Aus"; !PowerService.active -> "Systemdienst einschalten"; r?.port == 0 -> "Webserver startet nicht"; r?.ip == null -> "Kein Netzwerk"; else -> "Ein" }) { toggle() }
        if (r == null) return l + SettingsPage.Row("Anleitung") { help() }
        l += SettingsPage.Row("IP-Adresse", r.ip?.let { "${it.hostAddress}, Port ${r.port}" } ?: "Nicht verbunden") { a.go(Intent(Settings.ACTION_WIFI_SETTINGS)) }
        l += SettingsPage.Row("Neuen Kopplungscode erzeugen") { r.pairing.renew(); refresh() }
        val online = r.online(); val devices = r.pairing.devices
        l += SettingsPage.Row("Gekoppelte Geräte", if (devices.isEmpty()) "Keine" else "${devices.size}, davon ${online.size} verbunden") { devices(r) }
        devices.forEach { d ->
            l += SettingsPage.Row("     ${d.name}", if (d.id in online) "Verbunden" else "Zuletzt ${SimpleDateFormat("d.M., HH:mm", Locale.GERMANY).format(Date(d.seen))}") { device(r, d.id, d.name) }
        }
        l += SettingsPage.Row("Zum Home-Bildschirm hinzufügen", "Anleitung") { help() }
        l += SettingsPage.Row("Android-App herunterladen", "APK") { apk(r) }
        l += SettingsPage.Row("Im Standby erreichbar", if (prefs.getBoolean("wake", true)) "Ein, nur am Strom" else "Aus") { prefs.edit().putBoolean("wake", !prefs.getBoolean("wake", true)).apply(); r.standbyLocks(); refresh() }
        return l
    }

    private fun toggle() {
        if (!on || PowerService.active) { prefs.edit().putBoolean("on", !on).apply(); PowerService.apply(); refresh() }
        if (on && !PowerService.active && !Remote.enableService(a)) a.menu("Systemdienst einschalten", listOf(MenuItem("Bedienungshilfen öffnen") { a.go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, MenuItem("Abbrechen") {}),
            "Android erlaubt die Steuerung anderer Apps nur einem freigegebenen Dienst. Schalte dort „DMC Power-Menü und Fernbedienung“ ein. Der Dienst liest keine Bildschirminhalte.")
    }

    private fun devices(r: Remote) {
        val d = r.pairing.devices
        if (d.isEmpty()) return info("Gekoppelte Geräte", "Noch kein Smartphone gekoppelt. Scanne den QR-Code mit der Kamera.")
        a.menu("Gerät entfernen", d.map { x -> MenuItem(x.name) { device(r, x.id, x.name) } } + MenuItem("Alle entfernen") { a.confirm("Alle Geräte entfernen?") { d.forEach { r.remove(it.id) }; refresh() } })
    }
    private fun device(r: Remote, id: String, name: String) = a.menu(name, listOf(MenuItem("Schließen") {}, MenuItem("Gerät entfernen") { r.remove(id); refresh() }), "Ein entferntes Gerät muss neu gekoppelt werden.").let {}

    private fun info(t: String, m: String) { a.menu(t, listOf(MenuItem("Schließen") {}), m) }
    private fun help() = info("Zum Home-Bildschirm hinzufügen",
        "iPhone und iPad: Adresse in Safari öffnen, Teilen antippen, „Zum Home-Bildschirm“ wählen. DMC Remote vom Home-Bildschirm starten und erst dort koppeln.\n\n" +
        "Android: Adresse in Chrome öffnen, Menü ⋮, „Zum Startbildschirm hinzufügen“. Für Vollbild ohne Browserleiste die Android-App installieren.\n\nSmartphone und Fernseher müssen im selben WLAN sein.")
    private fun apk(r: Remote) {
        val u = r.url ?: return info("Android-App", "Kein Netzwerk.")
        val d = a.menu("Android-App", listOf(MenuItem("Schließen") {}), "Auf dem Android-Smartphone öffnen:\n$u/DMC-Remote.apk\n\nOder den QR-Code scannen. Android fragt einmal, ob der Browser Apps installieren darf.")
        // Der Dialog liegt mittig, der QR-Code rechts daneben.
        d.addContentView(QrView(a, "$u/DMC-Remote.apk"), android.widget.FrameLayout.LayoutParams(Ui.px(220), Ui.px(220), Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = Ui.px(70) })
    }
}

class QrView(c: android.content.Context, text: String) : View(c) {
    private val m = Qr.encode(text)
    private val p = Paint().apply { color = Color.BLACK }
    init { background = Ui.round(Color.WHITE, 10); contentDescription = "QR-Code" }
    override fun onDraw(canvas: Canvas) {
        // Ganze Pixel je Feld und vier Felder Ruhezone, damit Kameras den Code sicher lesen.
        val k = minOf(width, height) / (Qr.SIZE + 8); val o = ((width - k * Qr.SIZE) / 2).toFloat()
        for (y in m.indices) for (x in m.indices) if (m[y][x]) canvas.drawRect(o + x * k, o + y * k, o + (x + 1) * k, o + (y + 1) * k, p)
    }
}
