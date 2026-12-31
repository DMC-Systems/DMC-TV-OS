package de.dmc.tvos

import android.app.ActivityManager
import android.app.Dialog
import android.app.role.RoleManager
import android.content.Intent
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import de.dmc.common.Action
import de.dmc.common.CrashLog
import de.dmc.common.FocusCard
import de.dmc.common.MenuItem
import de.dmc.common.Ui
import kotlin.math.roundToInt

/** Einstellungen. Was Android einer normalen App nicht direkt erlaubt, oeffnet die passende offizielle Systemseite. */
class SettingsPage(private val a: MainActivity) {
    private enum class Section(val label: String) {
        NETWORK("Netzwerk"), CONTROLLER("Controller"), GAMING("Gaming"), SCREEN("Bildschirm"), AUDIO("Audio"), APPS("Anwendungen"),
        REMOTE("Smartphone-Fernbedienung"), STORAGE("Speicher"), DESIGN("Design"), PROFILES("Profile"), SYSTEM("System"), UPDATES("Updates")
    }
    class Row(val label: String, val value: String = "", val run: () -> Unit)
    private var section = Section.NETWORK
    private val prefs get() = a.prefs
    private val audio get() = a.getSystemService(AudioManager::class.java)
    private var fillPanel: () -> Unit = {}
    private val remote = RemoteSettings(a) { if (a.shown && a.tab == Tab.SETTINGS && section == Section.REMOTE) fillPanel() }

    private val gaming = MapperSettings(a, this) { if (a.shown && a.tab == Tab.SETTINGS && section == Section.GAMING) fillPanel() }

    fun release() { remote.release(); gaming.release() }
    fun openRemote() { section = Section.REMOTE }
    fun importProfiles(u: Uri) = gaming.import(u)
    fun openGaming() { section = Section.GAMING }
    /** Zuletzt gewaehlte Kategorie, die beim Oeffnen wieder ausgewaehlt wird. */
    val startTag get() = "sec:${section.name}"

    fun view(): View {
        val row = Ui.row(a).apply { gravity = Gravity.TOP; clipChildren = true; /* lange Listen nicht ueber die Kopfzeile zeichnen */ setPadding(Ui.px(44), Ui.px(12), Ui.px(44), 0) }
        val nav = Ui.column(a).apply { setPadding(Ui.px(6), Ui.px(6), Ui.px(6), Ui.px(24)) }
        val panel = Ui.column(a).apply { setPadding(Ui.px(8), Ui.px(6), Ui.px(8), Ui.px(24)) }
        val buttons = mutableMapOf<Section, FocusCard>()
        fillPanel = {
            val keep = panel.findFocus()?.tag
            panel.removeAllViews()
            buttons.forEach { (s, b) -> b.base = if (s == section) Ui.CARD_HI else 0xFF17171B.toInt() }
            de.dmc.tvos.remote.Remote.pageVisible = a.shown && section == Section.REMOTE
            if (section == Section.REMOTE) remote.header()?.let { panel.addView(it, Ui.lp(-1, -2, b = 14)) }
            if (section == Section.GAMING) panel.addView(gaming.header(), Ui.lp(-1, -2, b = 14))
            rows(section).forEach { panel.addView(item(it), Ui.lp(-1, -2, b = 8)) }
            keep?.let { panel.findViewWithTag<View>(it)?.requestFocus() ?: panel.requestFocus(View.FOCUS_DOWN) }
        }
        Section.entries.forEach { s ->
            val b = Ui.button(a, s.label, if (s == Section.REMOTE) 15 else 18) { panel.requestFocus(View.FOCUS_DOWN) }.apply { tag = "sec:${s.name}"; zoom = 1.02f }
            b.onFocusChangeListener = View.OnFocusChangeListener { _, f -> if (f && section != s) { section = s; fillPanel() } }
            // Nach rechts immer auf den ersten Eintrag, nicht auf den geometrisch naechsten.
            b.setOnKeyListener { _, k, e -> if (k == KeyEvent.KEYCODE_DPAD_RIGHT) { if (e.action == KeyEvent.ACTION_DOWN) panel.requestFocus(View.FOCUS_DOWN); true } else false }
            buttons[s] = b; nav.addView(b, Ui.lp(-1, -2, b = 6))
        }
        fun scroll(v: View) = ScrollView(a).apply { isVerticalScrollBarEnabled = false; isFocusable = false; clipToPadding = false; addView(v) }
        row.addView(scroll(nav), LinearLayout.LayoutParams(Ui.px(250), -1)); row.addView(scroll(panel), Ui.lp(0, -1, 1f, l = 26))
        fillPanel()
        return row
    }

    private fun item(r: Row) = FocusCard(a).apply {
        radius = 14; zoom = 1.01f; base = 0xFF1C1C21.toInt(); tag = "set:${r.label}"; contentDescription = "${r.label} ${r.value}"
        addView(Ui.row(a).apply {
            setPadding(Ui.px(22), Ui.px(15), Ui.px(22), Ui.px(15))
            addView(Ui.text(a, r.label, 18), Ui.lp(-2, -2, r = 20))
            addView(Ui.text(a, r.value, 15, Ui.DIM).apply { gravity = Gravity.END; maxLines = 2 }, LinearLayout.LayoutParams(0, -2, 1f))
        })
        // Links fuehrt immer zurueck zur aktuellen Kategorie.
        setOnKeyListener { v, k, e ->
            if (k == KeyEvent.KEYCODE_DPAD_LEFT) { if (e.action == KeyEvent.ACTION_DOWN) v.rootView.findViewWithTag<View>("sec:${section.name}")?.requestFocus(); true } else false
        }
        setOnClickListener { r.run() }
    }

    private fun sys(action: String) = { a.go(Intent(action), Intent(Settings.ACTION_SETTINGS)) }
    private fun mine(k: String, v: Int) { a.store.mine.edit().putInt(k, v).apply(); a.restyle() }
    private fun set(k: String, v: Int) { prefs.edit().putInt(k, v).apply(); a.restyle() }

    private fun rows(s: Section): List<Row> = when (s) {
        Section.NETWORK -> listOf(
            Row("WLAN-Netzwerke anzeigen und verbinden", "", sys(Settings.ACTION_WIFI_SETTINGS)),
            Row("Netzwerkstatus", network()) { info("Netzwerkstatus", network(true)) },
            Row("Bluetooth-Geräte verbinden", "", sys(Settings.ACTION_BLUETOOTH_SETTINGS)),
            Row("Weitere Netzwerkeinstellungen", "Android", sys(Settings.ACTION_WIRELESS_SETTINGS)),
        )
        Section.CONTROLLER -> listOf(
            Row("Verbundene Controller", controllers().joinToString { it.name }.ifEmpty { "Keine" }) { info("Verbundene Controller", controllers().joinToString("\n") { "${it.name} (Hersteller %04x, Produkt %04x)".format(it.vendorId, it.productId) }.ifEmpty { "Kein Controller erkannt." }) },
            Row("Controller koppeln", "Über Bluetooth", sys(Settings.ACTION_BLUETOOTH_SETTINGS)),
            Row("Tasten neu anlernen", "A, B, X, Y") { learnKeys(listOf(Action.CONFIRM, Action.BACK, Action.MENU, Action.SEARCH)) },
            Row("Tastenbelegung ändern") { mapping() },
            Row("Tastenbelegung zurücksetzen") { a.confirm("Standardbelegung wiederherstellen?") { prefs.edit().remove("keys").apply(); a.restyle() } },
            Row("Controller-Tastatur", if (keyboardOn()) "Aktiv" else "Einrichten") { keyboard() },
            Row("Controller-Test") { a.startActivity(Intent(a, ControllerTestActivity::class.java)) },
        )
        Section.SCREEN -> {
            val d = a.windowManager.let { a.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY) }
            val ext = a.getSystemService(DisplayManager::class.java).displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            listOf(
                Row("Helligkeit") { brightness() },
                Row("Auflösung", "${d.mode.physicalWidth} × ${d.mode.physicalHeight}, ${d.mode.refreshRate.roundToInt()} Hz", sys(Settings.ACTION_DISPLAY_SETTINGS)),
                Row("Bildschirmrand anpassen", "${prefs.getInt("margin", 0)} %") { choose("Bildschirmrand", listOf(0, 2, 3, 5).map { "$it %" to it }) { set("margin", it) } },
                Row("UI-Skalierung", "${prefs.getInt("scale", 100)} %") { choose("UI-Skalierung", listOf(85, 100, 110, 120).map { "$it %" to it }) { set("scale", it) } },
                Row("Dock-Modus", if (ext != null) "Externer Bildschirm: ${ext.mode.physicalWidth} × ${ext.mode.physicalHeight}" else "Kein externer Bildschirm", sys(Settings.ACTION_DISPLAY_SETTINGS)),
                Row("Energiesparmodus", if (a.getSystemService(PowerManager::class.java).isPowerSaveMode) "Ein" else "Aus", sys(Settings.ACTION_BATTERY_SAVER_SETTINGS)),
            )
        }
        Section.AUDIO -> listOf(
            Row("Lautstärke", "${volumePercent()} %") { volume() },
            Row("Audioausgabe", outputs().joinToString()) { info("Verfügbare Ausgabegeräte", outputs().joinToString("\n") + "\n\nAndroid wählt automatisch das zuletzt verbundene Gerät.") },
            Row("HDMI-Audio", if (audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type == AudioDeviceInfo.TYPE_HDMI }) "Verbunden" else "Nicht verbunden", sys(Settings.ACTION_SOUND_SETTINGS)),
            Row("Bluetooth-Audio verbinden", "", sys(Settings.ACTION_BLUETOOTH_SETTINGS)),
            Row("Weitere Audioeinstellungen", "Android", sys(Settings.ACTION_SOUND_SETTINGS)),
        )
        Section.APPS -> listOf(
            Row("Installierte Apps verwalten", "${a.store.installedApps(true).size} Apps", sys(Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS)),
            Row("App-Berechtigungen", "", sys(Settings.ACTION_PRIVACY_SETTINGS)),
            Row("Standardanwendungen", "", sys(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)),
            Row("DMC TV OS als Startbildschirm", if (isHome()) "Aktiv" else "Nicht aktiv") { makeHome() },
            Row("APK-Datei installieren") { pickApk() },
            Row("Power-Dienst", if (PowerService.active) "Aktiv" else "Nicht aktiv", sys(Settings.ACTION_ACCESSIBILITY_SETTINGS)),
        )
        Section.REMOTE -> remote.rows()
        Section.GAMING -> gaming.rows()
        Section.STORAGE -> listOf(
            Row("Interner Speicher", storage()) { info("Speicherplatz", storage()) },
            Row("App-Speicher und Aufräumen", "Android", sys(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)),
        )
        Section.DESIGN -> listOf(
            Row("Hintergrund", when (val w = a.store.mine.getString("wall", "black")!!) { "black" -> "Schwarz"; "grey" -> "Dunkelgrau"; "red" -> "Dunkelrot"; else -> if (w.startsWith("content")) "Eigenes Bild" else w }) {
                fun wall(v: String) { a.store.mine.edit().putString("wall", v).apply(); a.restyle() }
                a.menu("Hintergrund", listOf(MenuItem("Schwarz") { wall("black") }, MenuItem("Dunkelgrau") { wall("grey") }, MenuItem("Dunkelrot") { wall("red") }, MenuItem("Eigenes Bild wählen …") { pick("image/*", PICK_WALL) }))
            },
            Row("Akzentfarbe", ACCENTS.firstOrNull { it.second == Ui.accent }?.first ?: "") { choose("Akzentfarbe", ACCENTS) { mine("accent", it) } },
            Row("Kachelgröße", listOf("Klein", "Mittel", "Groß")[a.store.mine.getInt("tile", 1)]) { choose("Kachelgröße", listOf("Klein" to 0, "Mittel" to 1, "Groß" to 2)) { mine("tile", it) } },
            Row("Favoriten bearbeiten", "Kachel lange drücken oder X") { favorites() },
            Row("Animationen", if (Ui.animations) "Ein" else "Aus") { prefs.edit().putBoolean("anim", !Ui.animations).apply(); a.restyle() },
            Row("Startanimation", if (prefs.getBoolean("splash", true)) "Ein" else "Aus") { prefs.edit().putBoolean("splash", !prefs.getBoolean("splash", true)).apply(); fillPanel() },
        )
        Section.PROFILES -> {
            val me = Profiles.get(a, Profiles.current(a)); val secure = a.getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure
            listOf(
                Row("Profil wechseln", "${Profiles.ids(a).size} von ${Profiles.MAX} Profilen") { a.startActivity(Profiles.choose(a)) },
                Row("Aktives Profil bearbeiten", me.name) { a.startActivity(Profiles.edit(a, me.id)) },
                Row("Nach dem Aufwecken fragen", ASK.firstOrNull { it.second == Profiles.askAfter(a) }?.first ?: "") { choose("Nach dem Aufwecken „Wer schaut?“ zeigen", ASK) { Profiles.askAfter(a, it); fillPanel() } },
                Row("Code-Abfrage von Android", if (secure) "Aktiv" else "Aus") { if (secure) ProfileActivity.removeLock(a) else info("Code-Abfrage von Android", "Es ist kein Code gesetzt. Die Switch startet direkt mit der Profilauswahl.") },
                Row("Was ist getrennt?", "Info") { info("Profile", "Jedes Profil hat eigene Favoriten, eine eigene Reihenfolge, eigene zuletzt verwendete und ausgeblendete Apps sowie eigenen Hintergrund, Akzentfarbe und Kachelgröße.\n\nApps und Anmeldungen, zum Beispiel bei Netflix, gelten für alle Profile. Profile sind nicht durch einen Code geschützt.") },
            )
        }
        Section.SYSTEM -> listOf(
            Row("DMC TV OS", "Version ${BuildConfig.VERSION_NAME}") { info("DMC TV OS ${BuildConfig.VERSION_NAME}", "Technische Basis: Android mit LineageOS und Switchroot.\nAndroid ${Build.VERSION.RELEASE}, Build ${Build.DISPLAY}") },
            Row("Android-Version", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), Patch ${Build.VERSION.SECURITY_PATCH}", sys(Settings.ACTION_DEVICE_INFO_SETTINGS)),
            Row("Hardware", "${Build.MANUFACTURER} ${Build.MODEL}, ${Build.SUPPORTED_ABIS.first()}") { info("Hardware", hardware()) },
            Row("Akku", StatusBar.battery(a).let { "${it.first} %" + if (it.second) ", lädt" else "" }, sys(Intent.ACTION_POWER_USAGE_SUMMARY)),
            Row("Fehlerprotokolle", if (CrashLog.read(a).isEmpty()) "Keine Fehler" else "Vorhanden") { logs() },
            Row("Power-Menü") { a.powerMenu() },
            Row("Android-Einstellungen", "Erweitert", sys(Settings.ACTION_SETTINGS)),
        )
        Section.UPDATES -> listOf(
            Row("Updates über WLAN", if (!WlanUpdate.installed) "Nicht eingerichtet" else if (WlanUpdate.on(a)) "Ein" else "Aus") {
                if (!WlanUpdate.installed) info("Updates über WLAN", "Der Update-Dienst fehlt noch. Er wird einmal per USB-Kabel eingerichtet: SETUP_WLAN_UPDATE.bat am PC.")
                else if (WlanUpdate.on(a)) a.confirm("Updates über WLAN ausschalten?") { WlanUpdate.set(a, false); fillPanel() } else { WlanUpdate.set(a, true); fillPanel() }
            },
            Row("Android-Systemupdate", "LineageOS", sys("android.settings.SYSTEM_UPDATE_SETTINGS")),
            Row("DMC-App aus APK aktualisieren", "Version ${BuildConfig.VERSION_NAME}") { pickApk() },
            Row("Apps im Play Store aktualisieren") { a.go(Intent("com.google.android.finsky.VIEW_MY_DOWNLOADS"), Intent(Intent.ACTION_MAIN).setPackage("com.android.vending").addCategory(Intent.CATEGORY_LAUNCHER), failed = "Der Play Store ist nicht installiert.") },
        )
    }

    // ---- Dialoge -------------------------------------------------------------------------------

    fun info(t: String, m: String) { a.menu(t, listOf(MenuItem("Schließen") {}), m) }
    fun choose(t: String, o: List<Pair<String, Int>>, pick: (Int) -> Unit) { a.menu(t, o.map { (l, v) -> MenuItem(l) { pick(v) } }) }

    /** Schieberegler fuer Steuerkreuz und Touch. */
    private fun slider(title: String, start: Int, step: Int, change: (Int) -> Unit) {
        var v = start
        val d = object : Dialog(a, android.R.style.Theme_Translucent_NoTitleBar) {
            override fun dispatchKeyEvent(e: KeyEvent) = a.translate(e, { super.dispatchKeyEvent(it) }) { x -> if (x == Action.BACK) dismiss(); true }
        }
        val label = Ui.text(a, "", 24, bold = true)
        val fill = View(a).apply { background = Ui.round(Ui.accent, 6) }
        val width = Ui.px(460)
        fun show() { label.text = "$title  $v %"; fill.layoutParams = FrameLayout.LayoutParams(width * v / 100, -1) }
        fun by(n: Int) { v = (v + n).coerceIn(0, 100); change(v); show() }
        fun knob(t: String, n: Int) = Ui.button(a, t, 24) { by(n) }.apply {
            contentDescription = if (n < 0) "$title verringern" else "$title erhöhen"
            setOnKeyListener { _, k, e ->
                val dir = when (k) { KeyEvent.KEYCODE_DPAD_LEFT -> -step; KeyEvent.KEYCODE_DPAD_RIGHT -> step; else -> return@setOnKeyListener false }
                if (e.action == KeyEvent.ACTION_DOWN) by(dir); true
            }
        }
        val plus = knob("+", step)
        val box = Ui.column(a).apply {
            gravity = Gravity.CENTER_HORIZONTAL; background = Ui.round(0xFF1B1B20.toInt(), 22); setPadding(Ui.px(34), Ui.px(28), Ui.px(34), Ui.px(28)); isClickable = true; isFocusable = false
            addView(label, Ui.lp(-2, -2)); addView(FrameLayout(a).apply { background = Ui.round(0xFF35353D.toInt(), 6); addView(fill) }, Ui.lp(width, Ui.px(12), t = 22, b = 22))
            addView(Ui.row(a).apply { addView(knob("–", -step), Ui.lp(Ui.px(90), -2, r = 16)); addView(plus, Ui.lp(Ui.px(90), -2)) }, Ui.lp(-2, -2))
            addView(Ui.text(a, "Links und rechts ändern den Wert, B schließt.", 14, Ui.DIM), Ui.lp(-2, -2, t = 18))
        }
        show()
        d.setContentView(FrameLayout(a).apply { setBackgroundColor(0x99000000.toInt()); setOnClickListener { d.dismiss() }; isFocusable = false; addView(box, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }, ViewGroup.LayoutParams(-1, -1))
        d.window?.let { it.setLayout(-1, -1); Ui.immersive(it) }
        d.setOnDismissListener { if (a.tab == Tab.SETTINGS) fillPanel() }
        d.show(); plus.requestFocus()
    }

    private fun volumePercent() = audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    fun volume() {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        slider("Lautstärke", volumePercent(), 5) { audio.setStreamVolume(AudioManager.STREAM_MUSIC, (it * max / 100f).roundToInt(), 0) }
    }

    fun brightness() {
        if (!Settings.System.canWrite(a)) {
            a.menu("Helligkeit", listOf(MenuItem("Berechtigung erteilen") { a.go(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${a.packageName}"))) },
                MenuItem("Android-Bildschirmeinstellungen") { a.go(Intent(Settings.ACTION_DISPLAY_SETTINGS)) }), "Damit DMC TV OS die Helligkeit direkt ändern kann, muss Android das einmal erlauben.")
            return
        }
        val now = Settings.System.getInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) * 100 / 255
        slider("Helligkeit", now, 5) {
            Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            Settings.System.putInt(a.contentResolver, Settings.System.SCREEN_BRIGHTNESS, (it * 255 / 100).coerceAtLeast(5))
        }
    }

    private fun favorites() {
        a.menu("Favoriten", (a.store.installedApps() + a.store.apps.filter { !it.installed }).map { x ->
            MenuItem(x.label, if (a.store.isFavorite(x)) "★ Favorit" else "") { a.store.toggleFavorite(x); favorites() }
        })
    }

    private fun logs() {
        val t = CrashLog.read(a)
        if (t.isEmpty()) return info("Fehlerprotokolle", "Es wurden keine Fehler aufgezeichnet.")
        a.menu("Fehlerprotokolle", listOf(MenuItem("Schließen") {}, MenuItem("Teilen …") { a.go(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t.takeLast(50_000)), "Protokoll teilen")) }, MenuItem("Löschen") { CrashLog.clear(a); fillPanel() }), t.takeLast(900))
    }

    fun learnKeys(todo: List<Action>) {
        val act = todo.firstOrNull() ?: run { prefs.edit().putString("keys", a.keys.encode()).apply(); a.toast("Tastenbelegung gespeichert."); if (a.tab == Tab.SETTINGS) fillPanel(); return }
        val d = object : Dialog(a, android.R.style.Theme_Translucent_NoTitleBar) {
            override fun dispatchKeyEvent(e: KeyEvent) = a.translate(e, { true }, { true })
        }
        d.setContentView(FrameLayout(a).apply {
            setBackgroundColor(0xE6000000.toInt())
            addView(Ui.column(a).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                addView(Ui.text(a, "Drücke jetzt die Taste", 22, Ui.DIM), Ui.lp(-2, -2)); addView(Ui.text(a, act.button, 84, bold = true), Ui.lp(-2, -2, t = 14, b = 14))
                addView(Ui.text(a, "Funktion: ${act.label}", 20), Ui.lp(-2, -2))
                addView(Ui.button(a, "Überspringen", 16) { a.capture = null; d.dismiss(); learnKeys(todo.drop(1)) }.apply { isFocusable = false }, Ui.lp(-2, -2, t = 30))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }, ViewGroup.LayoutParams(-1, -1))
        d.window?.let { it.setLayout(-1, -1); Ui.immersive(it) }
        d.setCancelable(false)
        a.capture = { code -> d.dismiss(); if (code != 0) a.keys = a.keys.with(act, code); learnKeys(todo.drop(1)) }
        d.show()
    }

    private fun mapping() { a.menu("Tastenbelegung", Action.entries.map { x -> MenuItem("${x.label} (${x.button})", KeyEvent.keyCodeToString(a.keys.keyOf(x)).removePrefix("KEYCODE_")) { learnKeys(listOf(x)) } }, "Wähle eine Funktion und drücke danach die gewünschte Taste.") }

    // ---- Systeminformationen ----------------------------------------------------------------------

    fun controllers() = InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).filter { !it.isVirtual && it.supportsSource(InputDevice.SOURCE_GAMEPAD) }

    private fun outputs() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).mapNotNull {
        when (it.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Lautsprecher"; AudioDeviceInfo.TYPE_HDMI -> "HDMI"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth: ${it.productName}"; AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Kopfhörer"
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET -> "USB: ${it.productName}"; else -> null
        }
    }.distinct()

    private fun network(long: Boolean = false): String {
        val cm = a.getSystemService(ConnectivityManager::class.java); val n = cm.activeNetwork ?: return "Nicht verbunden"
        val caps = cm.getNetworkCapabilities(n) ?: return "Nicht verbunden"
        val type = if (caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) "WLAN" else "LAN"
        if (!long) return "$type verbunden"
        val ip = cm.getLinkProperties(n)?.linkAddresses?.joinToString("\n") { it.address.hostAddress.orEmpty() }.orEmpty()
        return "$type verbunden\nInternet geprüft: ${if (caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)) "ja" else "nein"}\nDownload laut Android: ${caps.linkDownstreamBandwidthKbps / 1000} Mbit/s\n$ip"
    }

    private fun gb(b: Long) = "%.1f GB".format(b / 1e9)
    private fun storage() = StatFs(Environment.getDataDirectory().path).let { "${gb(it.availableBytes)} frei von ${gb(it.totalBytes)}" }
    private fun hardware(): String {
        val m = ActivityManager.MemoryInfo().also { a.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return "Gerät: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})\nCPU: ${Build.SUPPORTED_ABIS.joinToString()}, ${Runtime.getRuntime().availableProcessors()} Kerne\n" +
            "RAM: ${gb(m.availMem)} frei von ${gb(m.totalMem)}\nSpeicher: ${storage()}\nLaufzeit: ${SystemClock.elapsedRealtime() / 60000} Minuten"
    }

    private fun keyboardOn() = Settings.Secure.getString(a.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.startsWith(a.packageName) == true
    private fun keyboard() {
        val imm = a.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        a.menu("Controller-Tastatur", listOf(
            MenuItem("1. Tastatur erlauben", if (imm.enabledInputMethodList.any { it.packageName == a.packageName }) "Erledigt" else "") { a.go(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) },
            MenuItem("2. Tastatur auswählen", if (keyboardOn()) "Erledigt" else "") { a.window.decorView.postDelayed({ imm.showInputMethodPicker() }, 250) }, MenuItem("Schließen") {}),
            "Damit kannst du in allen Apps per Controller tippen, auch im Dock. Die Tastatur speichert und überträgt keine Eingaben.")
    }

    fun isHome() = a.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    private fun makeHome() {
        val rm = a.getSystemService(RoleManager::class.java)
        if (isHome()) return a.toast("DMC TV OS ist bereits der Startbildschirm.")
        @Suppress("DEPRECATION") if (rm.isRoleAvailable(RoleManager.ROLE_HOME)) a.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 3)
        else a.go(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    fun pick(type: String, code: Int, folder: Uri? = null) {
        try { @Suppress("DEPRECATION") a.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).apply { folder?.let { putExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI, it) } }, code) }
        catch (_: android.content.ActivityNotFoundException) { a.toast("Kein Dateibrowser gefunden.") }
    }
    fun pickApk() = pick("application/vnd.android.package-archive", PICK_APK)

    companion object {
        const val PICK_WALL = 1; const val PICK_APK = 2; const val PICK_PROFILE = 4
        val ASK = listOf("Immer" to 0, "Nach 5 Minuten Standby" to 5, "Nach 30 Minuten Standby" to 30, "Nach 2 Stunden Standby" to 120, "Nur nach dem Einschalten" to Profiles.BOOT_ONLY)
        val ACCENTS = listOf("Rot" to Ui.RED, "Dunkelrot" to 0xFFA3121B.toInt(), "Blau" to 0xFF2D6CDF.toInt(), "Grün" to 0xFF2E9E5B.toInt(), "Grau" to 0xFF6B6B75.toInt())
    }
}
