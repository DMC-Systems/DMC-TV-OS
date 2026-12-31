package de.dmc.retro

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.LinkAddress
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.PowerManager
import de.dmc.retro.smb.SmbServer
import java.io.File
import java.net.Inet4Address

/** Netzwerkfreigabe und Web-Dateimanager. Laeuft sichtbar im Hintergrund, solange sie eingeschaltet ist. */
class ShareService : Service() {
    private var smb: SmbServer? = null; private var web: WebServer? = null; private var wake: PowerManager.WakeLock? = null; private var wifi: WifiManager.WifiLock? = null
    override fun onBind(i: Intent?): IBinder? = null
    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        App.init(this); getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("share", t("Netzwerkfreigabe", "Network sharing"), NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "share").setSmallIcon(R.drawable.ic_fg).setContentTitle(t("RetroDMC-Freigabe ist an", "RetroDMC sharing is on")).setContentText(address()).setOngoing(true).setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, RetroActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build()
        if (android.os.Build.VERSION.SDK_INT >= 34) startForeground(1, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        App.net.execute { restart() }; return START_STICKY
    }
    @Synchronized private fun restart() {
        smb?.stop(); web?.stop(); error = ""
        if (!Dirs.create()) { error = t("Kein Zugriff auf den Speicher", "No storage access"); stopSelf(); return }
        val ev = object : SmbServer.Events {
            override fun writing(f: File) { Library.busy += f.path }
            override fun changed(f: File) { Library.busy -= f.path; if (f.path.startsWith(Dirs.roms.path) || f.path.startsWith(Dirs.themes.path)) Library.scanSoon() }
            override fun clients(n: Int) { clients = n; lock(n > 0); Library.changed() }
            override fun error(what: String, e: Throwable) = App.log(what, e)
        }
        runCatching { smb = SmbServer(Dirs.root, "RetroDMC", "RETRODMC", user(), pass(), SMB, ev).also { it.start() } }.onFailure { error = "SMB: ${it.message}"; App.log("SMB", it) }
        runCatching { web = WebServer(Dirs.root, ::user, ::pass, WEB, ev).also { it.start() } }.onFailure { error += " Web: ${it.message}"; App.log("Web", it) }
        running = smb?.running == true || web?.running == true; Library.changed()
    }
    /** Nur waehrend jemand verbunden ist, bleibt das Geraet fuer die Uebertragung wach. */
    @Synchronized private fun lock(on: Boolean) {
        if (on && wake == null) { wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RetroDMC:share").also { it.acquire(3 * 3600_000L) }; @Suppress("DEPRECATION") runCatching { wifi = (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "RetroDMC:share").also { it.acquire() } } }
        else if (!on) { runCatching { wake?.release() }; runCatching { wifi?.release() }; wake = null; wifi = null }
    }
    override fun onDestroy() { running = false; clients = 0; val a = smb; val b = web; Thread { a?.stop(); b?.stop() }.start(); lock(false); Library.changed(); super.onDestroy() }

    companion object {
        const val SMB = 4450; const val WEB = 8085
        @Volatile var running = false; private set
        @Volatile var clients = 0; private set
        @Volatile var error = ""; private set
        /** Windows spricht nur Port 445 an. Den leitet die DMC-Systemdatei auf unseren Port um. */
        fun redirect() = File("/product/etc/init/dmc_retro.rc").exists()
        fun user() = App.str("shareUser", "retro")
        fun pass(): String { var p = App.str("sharePass"); if (p.isEmpty()) { val a = "abcdefghjkmnpqrstuvwxyz23456789"; val r = java.security.SecureRandom(); p = (1..10).map { a[r.nextInt(a.length)] }.joinToString(""); App.set("sharePass", p) }; return p }
        fun ip(): String? { val cm = App.c.getSystemService(ConnectivityManager::class.java); return (listOfNotNull(cm.activeNetwork) + @Suppress("DEPRECATION") cm.allNetworks).asSequence().mapNotNull { cm.getLinkProperties(it) }.flatMap { it.linkAddresses }.map(LinkAddress::getAddress).firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress }
        fun address() = ip()?.let { "\\\\$it\\RetroDMC" } ?: t("Kein Netzwerk", "No network")
        fun apply(c: Context) { val i = Intent(c, ShareService::class.java); if (App.on("share")) runCatching { c.startForegroundService(i) }.onFailure { App.log("Freigabe", it) } else { c.stopService(i) } }
    }
}

class BootReceiver : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) { App.init(c); if (App.on("share") && App.on("shareBoot", true)) ShareService.apply(c) } }
