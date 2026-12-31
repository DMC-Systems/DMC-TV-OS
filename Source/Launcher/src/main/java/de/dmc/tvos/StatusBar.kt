package de.dmc.tvos

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import de.dmc.common.Ui

enum class Glyph { SEARCH, POWER, WIFI, ETHERNET, OFFLINE, BLUETOOTH, BATTERY }

/** Kleine, selbst gezeichnete Symbole: scharf in jeder Aufloesung und ohne Bilddateien. */
class GlyphView(c: Context, var glyph: Glyph) : View(c) {
    var level = 100; var charging = false; var on = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val k = height / 24f; c.scale(k, k)
        p.color = if (on) Color.WHITE else 0xFF5A5A62.toInt(); p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        when (glyph) {
            Glyph.SEARCH -> { c.drawCircle(10.5f, 10.5f, 6.5f, p); c.drawLine(15.5f, 15.5f, 21f, 21f, p) }
            Glyph.POWER -> { c.drawArc(4f, 5f, 20f, 21f, -55f, 290f, false, p); c.drawLine(12f, 3f, 12f, 11f, p) }
            Glyph.WIFI, Glyph.OFFLINE -> {
                for (i in 1..3) { val r = i * 5.2f; c.drawArc(12 - r, 19 - r, 12 + r, 19 + r, -135f, 90f, false, p) }
                p.style = Paint.Style.FILL; c.drawCircle(12f, 19f, 1.7f, p); p.style = Paint.Style.STROKE
                if (glyph == Glyph.OFFLINE) { p.color = Ui.RED; c.drawLine(4f, 4f, 20f, 21f, p) }
            }
            Glyph.ETHERNET -> { c.drawRoundRect(4f, 5f, 20f, 18f, 2f, 2f, p); c.drawLine(8f, 18f, 8f, 13f, p); c.drawLine(12f, 18f, 12f, 13f, p); c.drawLine(16f, 18f, 16f, 13f, p) }
            Glyph.BLUETOOTH -> c.drawPath(Path().apply { moveTo(7f, 7.5f); lineTo(17f, 16.5f); lineTo(12f, 21f); lineTo(12f, 3f); lineTo(17f, 7.5f); lineTo(7f, 16.5f) }, p)
            Glyph.BATTERY -> {
                c.drawRoundRect(2f, 6f, 30f, 18f, 3f, 3f, p); p.style = Paint.Style.FILL; c.drawRoundRect(31.5f, 10f, 33.5f, 14f, 1f, 1f, p)
                p.color = if (charging) 0xFF3DDC84.toInt() else if (level <= 15) Ui.RED else Color.WHITE
                c.drawRoundRect(4.5f, 8.5f, 4.5f + 23f * level / 100f, 15.5f, 1.5f, 1.5f, p)
            }
        }
    }
}

class StatusBar(c: Context) : LinearLayout(c) {
    var network = "Offline"; private set
    var bluetooth = false; private set
    private val net = GlyphView(c, Glyph.OFFLINE)
    private val bt = GlyphView(c, Glyph.BLUETOOTH)
    private val bat = GlyphView(c, Glyph.BATTERY)
    private val pct = Ui.text(c, "", 14, Ui.DIM)
    private val clock = Ui.text(c, "", 21, bold = true)
    private val day = Ui.text(c, "", 12, Ui.DIM)
    private val cm = c.getSystemService(ConnectivityManager::class.java)
    private val cb = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(n: android.net.Network, x: NetworkCapabilities) { post { update() } }
        override fun onLost(n: android.net.Network) { post { update() } }
    }
    private val power = object : android.content.BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = update() }

    init {
        gravity = Gravity.CENTER_VERTICAL
        val g = Ui.px(20)
        addView(net, Ui.lp(g, g, r = 10)); addView(bt, Ui.lp(g, g, r = 10)); addView(bat, Ui.lp(g * 35 / 24, g, r = 6)); addView(pct, Ui.lp(-2, -2, r = 16))
        addView(Ui.column(c).apply { gravity = Gravity.END; addView(clock); addView(day, Ui.lp(-2, -2, t = 3)) })
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow(); cm.registerDefaultNetworkCallback(cb)
        context.registerReceiver(power, IntentFilter().apply { addAction(Intent.ACTION_BATTERY_CHANGED); addAction("android.bluetooth.adapter.action.STATE_CHANGED"); addAction(Intent.ACTION_TIME_CHANGED); addAction(Intent.ACTION_TIMEZONE_CHANGED) })
    }
    override fun onDetachedFromWindow() { cm.unregisterNetworkCallback(cb); context.unregisterReceiver(power); super.onDetachedFromWindow() }

    fun update() {
        clock.text = MainActivity.time(); day.text = MainActivity.date()
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val online = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val wifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        network = when { !online -> "Offline"; wifi -> "Verbunden"; else -> "LAN" }
        net.glyph = when { !online -> Glyph.OFFLINE; wifi -> Glyph.WIFI; else -> Glyph.ETHERNET }; net.contentDescription = "Netzwerk: $network"; net.invalidate()
        bluetooth = runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)
        bt.on = bluetooth; bt.contentDescription = if (bluetooth) "Bluetooth ein" else "Bluetooth aus"; bt.invalidate()
        val b = battery(context)
        bat.level = b.first; bat.charging = b.second; bat.invalidate(); pct.text = "${b.first} %"
        bat.contentDescription = "Akku ${b.first} Prozent" + if (b.second) ", lädt" else ""
    }

    companion object {
        fun battery(c: Context): Pair<Int, Boolean> {
            val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return 100 to false
            val s = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
            return i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1) to
                (s == BatteryManager.BATTERY_STATUS_CHARGING || s == BatteryManager.BATTERY_STATUS_FULL)
        }
    }
}
