package de.dmc.tvos.remote

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import de.dmc.common.CrashLog
import de.dmc.common.RemoteKeys
import de.dmc.tvos.Catalog
import de.dmc.tvos.PowerService
import de.dmc.tvos.Store
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.Executors

/**
 * Smartphone-Fernbedienung. Laeuft im DMC-Systemdienst, den Android beim Hochfahren selbst startet.
 * Es gibt nur die in [command] aufgezaehlten Befehle, keine Shell und keinen Dateizugriff.
 */
class Remote(private val s: PowerService) : RemoteServer.Handler {
    private val prefs = prefs(s)
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val audio = s.getSystemService(AudioManager::class.java)
    private val power = s.getSystemService(PowerManager::class.java)
    private val cm = s.getSystemService(ConnectivityManager::class.java)
    private val server = RemoteServer(this)
    private val pointer = Pointer(s)
    private val pin = PinOverlay(s)
    private val store = Store(s)
    val pairing = Pairing(prefs.getString("devices", null)) { prefs.edit().putString("devices", it).apply() }
    var port = 0; private set
    @Volatile var ip: Inet4Address? = null; private set
    var hostName = false; private set
    private var mdns: Mdns? = null
    private var nsd: NsdManager.RegistrationListener? = null
    private var lastOverlay = 0L
    @SuppressLint("InvalidWakeLockTag") private val cpu = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "dmc:remote").apply { setReferenceCounted(false) }
    @Suppress("DEPRECATION") private val wifi = s.applicationContext.getSystemService(WifiManager::class.java)?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "dmc:remote")?.apply { setReferenceCounted(false) }
    private val multicast = s.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("dmc:remote")?.apply { setReferenceCounted(false) }

    private val events = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { if (i.action != "android.media.VOLUME_CHANGED_ACTION") standbyLocks(); pushState() }
    }
    private val net = object : ConnectivityManager.NetworkCallback() {
        override fun onLinkPropertiesChanged(n: Network, l: LinkProperties) { main.post { address(l) } }
        override fun onLost(n: Network) { main.post { address(cm.getLinkProperties(cm.activeNetwork)) } }
    }

    fun start() {
        try { port = server.start(PORTS) } catch (e: Exception) { CrashLog.add(s, "Fernbedienung: Server startet nicht", e); return }
        val f = IntentFilter().apply { listOf(Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_POWER_CONNECTED, Intent.ACTION_POWER_DISCONNECTED, "android.media.VOLUME_CHANGED_ACTION").forEach(::addAction) }
        if (Build.VERSION.SDK_INT >= 33) s.registerReceiver(events, f, Context.RECEIVER_NOT_EXPORTED) else @SuppressLint("UnspecifiedRegisterReceiverFlag") s.registerReceiver(events, f)
        cm.registerDefaultNetworkCallback(net)
        store.reload { changed() }
        changed()
    }

    fun stop() {
        server.stop(); runCatching { s.unregisterReceiver(events) }; runCatching { cm.unregisterNetworkCallback(net) }
        address(null); pointer.remove(); pin.hide(); cpu.release(); wifi?.release(); io.shutdown(); port = 0; changed()
    }

    // ---- Adresse und lokaler Name -----------------------------------------------------------------------

    private fun address(l: LinkProperties?) {
        val a = l?.linkAddresses?.map { it.address }?.filterIsInstance<Inet4Address>()?.firstOrNull(RemoteServer::local)
        if (a == ip && (a == null || mdns != null)) return
        mdns?.stop(); mdns = null; hostName = false; nsd?.let { runCatching { s.getSystemService(NsdManager::class.java).unregisterService(it) } }; nsd = null
        ip = a
        if (a == null || port == 0) { multicast?.release(); return changed() }
        multicast?.acquire()
        io.execute {
            val m = runCatching { Mdns(RemoteServer.HOST, a, NetworkInterface.getByInetAddress(a)).also { it.start() } }.onFailure { CrashLog.add(s, "Fernbedienung: ${RemoteServer.HOST} nicht verfuegbar", it) }.getOrNull()
            main.post { if (ip == a && port != 0) { mdns = m; hostName = m != null; changed() } else m?.stop() }
        }
        nsd = object : NsdManager.RegistrationListener {
            override fun onRegistrationFailed(i: NsdServiceInfo?, e: Int) = Unit
            override fun onUnregistrationFailed(i: NsdServiceInfo?, e: Int) = Unit
            override fun onServiceRegistered(i: NsdServiceInfo?) = Unit
            override fun onServiceUnregistered(i: NsdServiceInfo?) = Unit
        }.also { runCatching { s.getSystemService(NsdManager::class.java).registerService(NsdServiceInfo().apply { serviceName = "DMC TV OS"; serviceType = "_dmcremote._tcp"; setPort(this@Remote.port) }, NsdManager.PROTOCOL_DNS_SD, it) } }
        changed()
    }

    /** Nur im Emulator: Adresse des PCs, ueber die das Smartphone die Testumgebung erreicht (setzt remote_lan_proxy.py). */
    private val testUrl get() = if (emulator) Settings.Global.getString(s.contentResolver, "dmc_test_url")?.takeIf { it.startsWith("http://") && it.length < 28 } else null
    val url get() = testUrl ?: ip?.let { "http://${it.hostAddress}:$port" }
    val hostUrl get() = if (hostName && testUrl == null) "http://${RemoteServer.HOST}:$port" else null
    fun online() = server.clients.mapNotNull { it.device }.toSet()

    fun remove(id: String) { pairing.remove(id); server.clients.filter { it.device == id }.forEach { it.send("""{"t":"removed"}"""); it.close() }; changed() }

    // ---- Webserver ------------------------------------------------------------------------------------------

    override fun page(path: String): Response? {
        if (path == "/DMC-Remote.apk") return asset("DMC-Remote.apk", "application/vnd.android.package-archive", mapOf("Content-Disposition" to "attachment; filename=\"DMC Remote.apk\""))
        val (file, type) = PAGES[path] ?: return null
        return asset(file, type)
    }
    private fun asset(f: String, type: String, h: Map<String, String> = emptyMap()) = runCatching { s.assets.open("remote/$f").use { Response(200, type, it.readBytes(), h) } }.getOrNull()

    override fun closed(c: RemoteServer.Client) { main.post { if (c.device != null) changed() else if (server.clients.none { it.device == null }) pin.hide() } }

    override fun message(c: RemoteServer.Client, text: String) {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return c.close().let {}
        when (val t = o.optString("t")) {
            "ping" -> c.send("""{"t":"pong"}""")
            "hello" -> { c.name = Pairing.clean(o.optString("name")); val d = pairing.login(o.optString("token")); if (d != null) welcome(c, d) else c.send(hello("pair").toString()) }
            "show" -> main.post { showPin(c.name) }
            "pin" -> when (val r = pairing.pair(o.optString("pin"), c.name)) {
                is Pairing.Result.Ok -> { c.send(JSONObject().put("t", "paired").put("token", r.token).toString()); main.post { pin.hide() }; welcome(c, r.device) }
                is Pairing.Result.Wrong -> c.send("""{"t":"error","code":"wrong","left":${r.left}}""")
                is Pairing.Result.Locked -> { c.send("""{"t":"error","code":"locked","seconds":${r.seconds}}"""); main.post { pin.refresh(pairing); changed() } }
                Pairing.Result.Expired -> { c.send("""{"t":"error","code":"expired"}"""); main.post { showPin(c.name) } }
            }
            else -> if (c.device != null) main.post { runCatching { command(c, t, o) }.onFailure { CrashLog.add(s, "Fernbedienung: Befehl $t", it) } }
        }
    }

    private fun hello(t: String) = JSONObject().put("t", t).put("test", emulator).put("device", if (emulator) "Emulator" else Build.MODEL)
    private fun welcome(c: RemoteServer.Client, d: Device) { c.device = d.id; c.send(state(hello("welcome").put("name", d.name)).toString()); main.post { changed() } }

    fun hidePin() = pin.hide()
    private fun showPin(name: String) {
        val t = SystemClock.elapsedRealtime()
        if (t - lastOverlay < 3000) return // Schutz vor staendigem Aufblenden
        lastOverlay = t; if (!power.isInteractive) wake()
        if (!pageVisible) pin.show(name, pairing) else pairing.show(); changed()
    }

    // ---- Zustand --------------------------------------------------------------------------------------------

    private fun state(o: JSONObject): JSONObject {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return o.put("vol", audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / max).put("mute", audio.isStreamMute(AudioManager.STREAM_MUSIC)).put("fixed", audio.isVolumeFixed)
            .put("on", power.isInteractive).put("input", s.editor != null || PowerService.mapper?.naming == true)
    }
    fun pushState() { val m = state(JSONObject().put("t", "state")).toString(); toAll(m) }
    private fun toAll(m: String) = runCatching { io.execute { server.clients.forEach { if (it.device != null) it.send(m) } } }
    private fun tell(c: RemoteServer.Client, m: String) = runCatching { io.execute { c.send(JSONObject().put("t", "note").put("text", m).toString()) } }

    // ---- Befehle ----------------------------------------------------------------------------------------------

    private fun command(c: RemoteServer.Client, t: String, o: JSONObject) {
        when (t) {
            "key" -> key(c, o.optString("k"))
            "move" -> pointer.move(num(o, "x"), num(o, "y"))
            "click" -> pointer.click(o.optInt("b") == 2)
            "scroll" -> if (o.optBoolean("end")) pointer.endScroll() else pointer.scroll(num(o, "x"), num(o, "y"))
            "text" -> if (PowerService.mapper?.remoteText(o.optInt("del").coerceIn(0, 200), o.optString("s").take(500)) == true) Unit else if (Build.VERSION.SDK_INT < 33 || !type(o.optInt("del").coerceIn(0, 200), o.optString("s").take(500))) tell(c, "Am Fernseher ist kein Textfeld ausgewählt.")
            "apps" -> apps(c)
            "launch" -> launch(c, o.optString("id"))
            "power" -> when (o.optString("a")) {
                "standby" -> if (!PowerService.standby()) tell(c, "Standby wird nicht unterstützt.")
                "wake" -> wake()
                "off" -> shutdown()
            }
        }
    }
    private fun num(o: JSONObject, k: String) = o.optDouble(k, 0.0).let { if (it.isNaN()) 0f else it.toFloat().coerceIn(-1500f, 1500f) }

    private fun key(c: RemoteServer.Client, k: String) {
        if (!power.isInteractive && k !in setOf("volup", "voldown", "mute")) return wake()
        // Ein offener GameMapper-Editor oder die Profilauswahl nimmt die Tasten entgegen.
        if (PowerService.mapper?.remoteKey(k) == true) return
        when (k) {
            "up", "down", "left", "right", "ok" -> if (Build.VERSION.SDK_INT >= 33) dpad(k)
            "back" -> s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            "home" -> s.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            "menu" -> toApp(KeyEvent.KEYCODE_MENU) { tell(c, "Diese App hat kein Menü für die Fernbedienung. Nutze das Touchpad.") }
            "play" -> media(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            "rew" -> media(KeyEvent.KEYCODE_MEDIA_REWIND)
            "fwd" -> media(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)
            "volup" -> volume(AudioManager.ADJUST_RAISE)
            "voldown" -> volume(AudioManager.ADJUST_LOWER)
            "mute" -> volume(AudioManager.ADJUST_TOGGLE_MUTE)
            "enter" -> if (Build.VERSION.SDK_INT >= 33) enter()
        }
    }

    @TargetApi(33) private fun dpad(k: String) { pointer.remove(); s.performGlobalAction(when (k) {
        "up" -> AccessibilityService.GLOBAL_ACTION_DPAD_UP; "down" -> AccessibilityService.GLOBAL_ACTION_DPAD_DOWN
        "left" -> AccessibilityService.GLOBAL_ACTION_DPAD_LEFT; "right" -> AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT; else -> AccessibilityService.GLOBAL_ACTION_DPAD_CENTER
    }) }

    private fun volume(dir: Int) { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI); pushState() }

    /** Erst die sichtbare DMC-App fragen, dann die aktive Android-Mediensitzung (Netflix, YouTube, Spotify ...). */
    private fun media(code: Int) = toApp(code) {
        val t = SystemClock.uptimeMillis()
        audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)); audio.dispatchMediaKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }

    private fun toApp(code: Int, otherwise: () -> Unit) {
        s.sendOrderedBroadcast(Intent(RemoteKeys.ACTION).putExtra("key", code).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), RemoteKeys.PERMISSION, object : BroadcastReceiver() {
            override fun onReceive(x: Context, i: Intent) { if (resultCode != RemoteKeys.HANDLED) otherwise() }
        }, main, 0, null, null)
    }

    @TargetApi(33) private fun type(del: Int, text: String): Boolean {
        val i = s.inputMethod?.currentInputConnection ?: return false
        if (s.editor == null) return false
        repeat(del) { press(KeyEvent.KEYCODE_DEL) }
        if (text.isNotEmpty()) i.commitText(text, 1, null)
        return true
    }
    @TargetApi(33) private fun press(code: Int) { val i = s.inputMethod?.currentInputConnection ?: return; i.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); i.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)) }
    @TargetApi(33) private fun enter() {
        val e = s.editor ?: return; val a = e.imeOptions and EditorInfo.IME_MASK_ACTION
        if (e.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 && a != EditorInfo.IME_ACTION_NONE && a != EditorInfo.IME_ACTION_UNSPECIFIED) s.inputMethod?.currentInputConnection?.performEditorAction(a) else press(KeyEvent.KEYCODE_ENTER)
    }

    private fun apps(c: RemoteServer.Client) = store.reload {
        val l = (store.favoriteApps().filter { it.installed } + store.recentApps() + store.installedApps()).distinctBy { it.pkg }.take(40)
        val stream = store.find(Catalog.STREAM)?.takeIf { it.installed }
        io.execute {
            val a = JSONArray(); (listOfNotNull(stream) + l).distinctBy { it.pkg }.forEach { a.put(JSONObject().put("id", it.pkg).put("name", it.label).put("icon", icon(it.pkg))) }
            c.send(JSONObject().put("t", "apps").put("list", a).toString())
        }
    }
    private val icons = HashMap<String, String>()
    private fun icon(p: String) = icons.getOrPut(p) {
        runCatching {
            val b = Bitmap.createBitmap(112, 112, Bitmap.Config.ARGB_8888); s.packageManager.getApplicationIcon(p).apply { setBounds(0, 0, 112, 112); draw(Canvas(b)) }
            @Suppress("DEPRECATION") val f = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            "data:image/webp;base64," + Base64.encodeToString(ByteArrayOutputStream().also { b.compress(f, 82, it); b.recycle() }.toByteArray(), Base64.NO_WRAP)
        }.getOrDefault("")
    }

    /** Startet nur Apps, die auch der Launcher anzeigt. */
    private fun launch(c: RemoteServer.Client, id: String) = store.reload {
        val a = store.installedApps(true).firstOrNull { it.pkg == id } ?: return@reload Unit.also { tell(c, "App nicht gefunden.") }
        if (!power.isInteractive) wake()
        store.recents = listOf(a.pkg) + store.recents.filter { it != a.pkg }
        runCatching { s.startActivity(Intent(a.launch).apply { if (id == Catalog.STREAM || id == Catalog.RETRO) putExtra("keys", store.prefs.getString("keys", "")) }) }.onFailure { tell(c, "${a.label} konnte nicht gestartet werden.") }
    }

    // ---- Ein und aus --------------------------------------------------------------------------------------------

    private fun wake() { if (!power.isInteractive) runCatching { s.startActivity(Intent(s, WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) } }

    private fun shutdown() {
        val direct = s.checkSelfPermission("android.permission.SHUTDOWN") == PackageManager.PERMISSION_GRANTED
        if (!direct || runCatching { s.startActivity(Intent("com.android.internal.intent.action.REQUEST_SHUTDOWN").putExtra("android.intent.extra.KEY_CONFIRM", false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) PowerService.dialog()
    }

    /** Im Standby bleibt das Geraet nur am Strom erreichbar, damit der Akku unterwegs geschont wird. */
    fun standbyLocks() {
        val plugged = s.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        if (!power.isInteractive && plugged && prefs.getBoolean("wake", true)) { @SuppressLint("WakelockTimeout") cpu.acquire(); wifi?.acquire() } else { cpu.release(); wifi?.release() }
    }

    companion object {
        val PORTS = 8080..8085
        private val PAGES = mapOf(
            "/" to ("index.html" to "text/html; charset=utf-8"), "/manifest.webmanifest" to ("manifest.webmanifest" to "application/manifest+json"),
            "/icon-192.png" to ("icon-192.png" to "image/png"), "/icon-512.png" to ("icon-512.png" to "image/png"), "/icon-maskable.png" to ("icon-maskable.png" to "image/png"),
            "/apple-touch-icon.png" to ("apple-touch-icon.png" to "image/png"), "/favicon.ico" to ("icon-192.png" to "image/png"))
        val emulator = Build.HARDWARE in setOf("ranchu", "goldfish")

        fun prefs(c: Context) = c.getSharedPreferences("remote", Context.MODE_PRIVATE)
        /** Wird bei jeder Aenderung aufgerufen, damit die Einstellungsseite aktuell bleibt. */
        var listener: (() -> Unit)? = null
        /** Einstellungsseite mit Code ist offen: dann kein zusaetzliches Codefenster. */
        var pageVisible = false
        fun changed() { listener?.invoke() }

        /** Schaltet den Systemdienst ein. Geht nur mit der Berechtigung aus dem System-Add-on oder per USB-Skript. */
        fun enableService(c: Context): Boolean {
            if (c.checkSelfPermission(android.Manifest.permission.WRITE_SECURE_SETTINGS) != PackageManager.PERMISSION_GRANTED) return false
            val me = ComponentName(c, PowerService::class.java).flattenToString(); val r = c.contentResolver; val k = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            return runCatching {
                val now = Settings.Secure.getString(r, k).orEmpty().split(":").filter { it.isNotEmpty() && ComponentName.unflattenFromString(it) != ComponentName(c, PowerService::class.java) }
                Settings.Secure.putString(r, k, (now + me).joinToString(":")) && Settings.Secure.putInt(r, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            }.getOrDefault(false)
        }
    }
}
