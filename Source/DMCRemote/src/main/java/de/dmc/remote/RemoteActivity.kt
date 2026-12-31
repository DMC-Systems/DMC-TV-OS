package de.dmc.remote

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.net.Inet4Address
import java.net.InetAddress

/** DMC Remote fuer Android: sucht den Fernseher im WLAN und zeigt dessen Fernbedienung als Vollbild-App. */
class RemoteActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("remote", MODE_PRIVATE) }
    private lateinit var root: FrameLayout
    private lateinit var web: WebView
    private lateinit var setup: View
    private lateinit var found: LinearLayout
    private lateinit var info: TextView
    private var search: NsdManager.DiscoveryListener? = null
    private var host = ""
    private var failed = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        root = FrameLayout(this).apply { setBackgroundColor(BG) }
        web = WebView(this).apply {
            setBackgroundColor(BG); settings.javaScriptEnabled = true; settings.domStorageEnabled = true; settings.textZoom = 100
            settings.allowFileAccess = false; settings.allowContentAccess = false; settings.userAgentString += " DMCRemote"
            overScrollMode = View.OVER_SCROLL_NEVER; isVerticalScrollBarEnabled = false
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = r.url.authority != host
                override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) { if (r.isForMainFrame) { failed = true; connect("Fernseher nicht erreichbar. Ist er eingeschaltet und im selben WLAN?") } }
                override fun onPageFinished(v: WebView, u: String) { if (!failed && u.startsWith("http")) { prefs.edit().putString("host", host).apply(); stopSearch(); setup.visibility = View.GONE; web.visibility = View.VISIBLE } }
            }
        }
        root.addView(web, -1, -1); setup = setupView(); root.addView(setup, -1, -1)
        root.setOnApplyWindowInsetsListener { v, i ->
            if (Build.VERSION.SDK_INT >= 30) i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }
            else @Suppress("DEPRECATION") v.setPadding(i.systemWindowInsetLeft, i.systemWindowInsetTop, i.systemWindowInsetRight, i.systemWindowInsetBottom)
            if (Build.VERSION.SDK_INT >= 30) WindowInsets.CONSUMED else @Suppress("DEPRECATION") i.consumeSystemWindowInsets()
        }
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        setContentView(root)
        prefs.getString("host", null)?.let { open(it) } ?: connect("")
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun round(c: Int, stroke: Int = 0) = GradientDrawable().apply { setColor(c); cornerRadius = dp(16).toFloat(); if (stroke != 0) setStroke(dp(1), stroke) }
    private fun text(s: String, size: Float, c: Int = Color.WHITE, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(c); gravity = Gravity.CENTER; typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }
    private fun lp(t: Int, h: Int = -2) = LinearLayout.LayoutParams(-1, h).apply { topMargin = dp(t) }
    private fun button(s: String, c: Int, run: () -> Unit) = text(s, 16f, bold = true).apply { background = round(c); setPadding(dp(16), dp(15), dp(16), dp(15)); isClickable = true; isFocusable = true; setOnClickListener { run() } }

    private fun setupView() = ScrollView(this).apply { isFillViewport = true; visibility = View.GONE; setBackgroundColor(BG); addView(setupContent()) }
    private fun setupContent() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(28), 0, dp(28), dp(20))
        addView(ImageView(context).apply { setImageResource(R.drawable.ic_fg) }, LinearLayout.LayoutParams(dp(150), dp(150)))
        addView(text("DMC Remote", 25f, bold = true), lp(0)); info = text("", 15f, DIM); addView(info, lp(8))
        found = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }; addView(found, lp(16))
        val box = EditText(context).apply {
            hint = "IP-Adresse, z. B. 192.168.178.40"; setHintTextColor(DIM); setTextColor(Color.WHITE); background = round(CARD, 0xFF34343D.toInt()); setPadding(dp(16), dp(14), dp(16), dp(14))
            setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI; imeOptions = EditorInfo.IME_ACTION_GO; setText(prefs.getString("host", ""))
        }
        val go = { address(box.text.toString())?.let { open(it) } ?: run { info.text = "Bitte die Adresse aus den Fernseher-Einstellungen eingeben." } }
        box.setOnEditorActionListener { _, _, _ -> go(); true }
        addView(box, lp(14)); addView(button("Verbinden", RED) { go() }, lp(10))
    }

    private fun connect(message: String) {
        web.visibility = View.INVISIBLE; setup.visibility = View.VISIBLE; found.removeAllViews()
        info.text = message.ifEmpty { "Fernseher im WLAN wird gesucht …" }
        startSearch()
    }

    private fun open(h: String) { failed = false; host = h; web.loadUrl("http://$h/") }

    // ---- Suche im WLAN --------------------------------------------------------------------------------

    private val nsd get() = getSystemService(NsdManager::class.java)
    private fun startSearch() {
        stopSearch()
        val l = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(t: String?, e: Int) = Unit
            override fun onStopDiscoveryFailed(t: String?, e: Int) = Unit
            override fun onDiscoveryStarted(t: String?) = Unit
            override fun onDiscoveryStopped(t: String?) = Unit
            override fun onServiceLost(i: NsdServiceInfo) = Unit
            @Suppress("DEPRECATION") override fun onServiceFound(i: NsdServiceInfo) = nsd.resolveService(i, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo?, e: Int) = Unit
                override fun onServiceResolved(r: NsdServiceInfo) { val a = r.host as? Inet4Address ?: return; if (private(a)) runOnUiThread { offer("${a.hostAddress}:${r.port}") } }
            })
        }
        search = l; runCatching { nsd.discoverServices("_dmcremote._tcp", NsdManager.PROTOCOL_DNS_SD, l) }.onFailure { search = null }
    }
    private fun stopSearch() { search?.let { runCatching { nsd.stopServiceDiscovery(it) } }; search = null }
    private fun offer(h: String) {
        if (setup.visibility != View.VISIBLE || (0 until found.childCount).any { found.getChildAt(it).tag == h }) return
        info.text = "Gefunden"; found.addView(button("DMC TV OS   $h", CARD) { open(h) }.apply { tag = h }, lp(8))
    }
    private fun private(a: InetAddress) = a.isSiteLocalAddress || a.isLinkLocalAddress

    /** Nur Adressen im Heimnetz; ohne Port gilt 8080. */
    private fun address(s: String): String? {
        val m = Regex("^(?:http://)?([0-9.]{7,15}|dmctv\\.local|localhost)(?::(\\d{2,5}))?/?.*$", RegexOption.IGNORE_CASE).find(s.trim()) ?: return null
        val h = m.groupValues[1].lowercase()
        if (h[0].isDigit()) { val p = h.split("."); if (p.size != 4 || p.any { it.isEmpty() || it.toInt() > 255 }) return null; if (!private(InetAddress.getByName(h))) return null }
        return h + ":" + m.groupValues[2].ifEmpty { "8080" }
    }

    // ---- Bedienung --------------------------------------------------------------------------------------

    override fun onResume() { super.onResume(); web.onResume() }
    override fun onPause() { web.onPause(); super.onPause() }
    override fun onStop() { stopSearch(); super.onStop() }
    override fun onStart() { super.onStart(); if (setup.visibility == View.VISIBLE) startSearch() }
    override fun onDestroy() { root.removeView(web); web.destroy(); super.onDestroy() }

    @Deprecated("Plattform-API ohne AndroidX") override fun onBackPressed() {
        if (setup.visibility == View.VISIBLE) return finish()
        web.evaluateJavascript("dmcBack()") { if (it != "1") moveTaskToBack(true) }
    }
    /** Die Lautstaerketasten des Smartphones steuern den Fernseher. */
    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val k = when (e.keyCode) { KeyEvent.KEYCODE_VOLUME_UP -> "volup"; KeyEvent.KEYCODE_VOLUME_DOWN -> "voldown"; else -> null }
        if (k == null || setup.visibility == View.VISIBLE) return super.dispatchKeyEvent(e)
        if (e.action == KeyEvent.ACTION_DOWN) web.evaluateJavascript("dmcKey('$k')", null)
        return true
    }

    private companion object { const val BG = 0xFF0A0A0C.toInt(); const val CARD = 0xFF1B1B20.toInt(); const val DIM = 0xFFA6A6AE.toInt(); const val RED = 0xFFE50914.toInt() }
}
