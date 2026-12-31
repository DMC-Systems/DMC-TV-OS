package de.dmc.stream

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Message
import android.os.SystemClock
import android.text.InputType
import android.view.Choreographer
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import de.dmc.common.Action
import de.dmc.common.CrashLog
import de.dmc.common.FocusCard
import de.dmc.common.MenuItem
import de.dmc.common.Ui
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import kotlin.math.abs

/**
 * Integrierter Browser auf Basis von Android System WebView.
 * Controller: linker Stick oder Steuerkreuz bewegt den Zeiger, A tippt, rechter Stick scrollt, L/R vor und zurueck,
 * Y Adresse, X Menue, Plus Leiste, Minus Verlauf, B zurueck.
 */
@SuppressLint("ViewConstructor", "SetJavaScriptEnabled")
class Browser(private val a: StreamActivity) : FrameLayout(a) {
    private var web: WebView = WebView(a)
    private val holder = FrameLayout(a)
    private val column = Ui.column(a)
    private lateinit var bar: LinearLayout
    private lateinit var address: EditText
    private lateinit var shield: FocusCard
    private val pointer = Pointer(a)
    private val progress = View(a)
    private val error = Ui.column(a)
    private var video: View? = null
    private var videoDone: WebChromeClient.CustomViewCallback? = null
    private var failedUrl: String? = null
    private var barFocus = false
    private var fullscreen = false
    @Volatile var filter: HostFilter = HostFilter(emptySequence())
    @Volatile private var filterOn = true
    @Volatile private var topHost: String? = null
    var blocked = 0; private set
    private val cm = a.getSystemService(ConnectivityManager::class.java)
    private val net = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) { post { if (failedUrl != null && a.browsing) retry() } }
    }

    init {
        setBackgroundColor(Ui.GREY)
        holder.addView(web, -1, -1); column.addView(holder, LinearLayout.LayoutParams(-1, 0, 1f)); addView(column, -1, -1)
        error.visibility = GONE; error.gravity = Gravity.CENTER; error.setBackgroundColor(Ui.GREY); holder.addView(error, -1, -1)
        progress.setBackgroundColor(Ui.RED); progress.pivotX = 0f; holder.addView(progress, LayoutParams(-1, Ui.px(3)))
        addView(pointer, -1, -1)
        layoutBar(); loadFilter(); setup(web)
        cm.registerDefaultNetworkCallback(net)
    }

    // ---- Leiste --------------------------------------------------------------------------------

    fun layoutBar() {
        if (::bar.isInitialized) column.removeView(bar)
        bar = Ui.row(a).apply { setBackgroundColor(0xFF101014.toInt()); setPadding(Ui.px(14), Ui.px(8), Ui.px(14), Ui.px(8)) }
        fun b(t: String, d: String, run: () -> Unit) = Ui.button(a, t, 16, run).apply { contentDescription = d; radius = 10; bar.addView(this, Ui.lp(-2, Ui.px(44), r = 8)) }
        b("Home", "DMC Stream Startseite") { a.showHome() }
        b("←", "Zurück") { if (web.canGoBack()) web.goBack() }
        b("→", "Vorwärts") { if (web.canGoForward()) web.goForward() }
        b("Neu laden", "Seite neu laden") { retry() }
        address = EditText(a).apply {
            setText(web.url.orEmpty()); setSingleLine(); setTextColor(Ui.TEXT); setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.px(17).toFloat())
            hint = "Adresse oder Suchbegriff"; setHintTextColor(Ui.DIM); setSelectAllOnFocus(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            setPadding(Ui.px(16), 0, Ui.px(16), 0)
            background = Ui.round(Ui.CARD, 10)
            setOnFocusChangeListener { v, f -> v.background = Ui.round(Ui.CARD, 10, if (f) 3 else 0, Color.WHITE) }
            setOnEditorActionListener { _, _, _ -> go(); true }
        }
        bar.addView(address, Ui.lp(0, Ui.px(44), 1f, r = 8))
        shield = b("Schutz: $blocked", "Schutz und blockierte Anfragen") { protection() }
        b("Vollbild", "Leiste ausblenden") { setFullscreen(true) }
        b("Menü", "Browsermenü") { browserMenu() }
        column.addView(bar, 0, LinearLayout.LayoutParams(-1, -2))
        bar.visibility = if (fullscreen) GONE else VISIBLE
    }

    private fun go() {
        hideKeyboard()
        val u = Address.fromInput(address.text.toString()) ?: return a.toast("Bitte eine gültige http- oder https-Adresse eingeben.")
        load(u); focusWeb()
    }
    private fun hideKeyboard() = a.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
    fun editAddress() { setFullscreen(false); barFocus = true; pointer.visibility = GONE; address.requestFocus(); address.selectAll(); a.getSystemService(InputMethodManager::class.java).showSoftInput(address, 0) }
    fun focusWeb() { barFocus = false; web.requestFocus(); pointer.wake() }
    private fun setFullscreen(on: Boolean) { fullscreen = on; bar.visibility = if (on) GONE else VISIBLE; if (on) focusWeb() }

    // ---- WebView -------------------------------------------------------------------------------

    private fun setup(w: WebView) {
        val p = a.prefs
        filterOn = p.getBoolean("filter", true)
        w.setBackgroundColor(Color.WHITE); w.isFocusableInTouchMode = true
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = !p.getBoolean("autoplay", true)
            useWideViewPort = true; loadWithOverviewMode = true; builtInZoomControls = true; displayZoomControls = false
            setSupportMultipleWindows(true); javaScriptCanOpenWindowsAutomatically = false
            // Sicherheitsfunktionen bleiben bewusst eingeschaltet.
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW; allowFileAccess = false; allowContentAccess = false; safeBrowsingEnabled = true
            setGeolocationEnabled(false)
            val mobile = WebSettings.getDefaultUserAgent(a)
            userAgentString = if (p.getBoolean("desktop", false)) desktopAgent(mobile) else mobile
        }
        CookieManager.getInstance().apply { setAcceptCookie(true); setAcceptThirdPartyCookies(w, p.getBoolean("thirdparty", false)) }
        w.webViewClient = Client(); w.webChromeClient = Chrome()
        w.setDownloadListener { _, _, _, _, _ -> a.toast("Downloads sind in DMC Stream deaktiviert.") }
    }

    private fun desktopAgent(ua: String): String {
        val v = Regex("""Chrome/([\d.]+)""").find(ua)?.groupValues?.get(1) ?: return ua
        return "Mozilla/5.0 (X11; Linux aarch64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$v Safari/537.36"
    }

    fun applySettings() { setup(web); if (web.url != null) web.reload() }

    fun load(url: String) {
        if (!Address.valid(url)) return a.toast("Ungültige Adresse.")
        failedUrl = null; error.visibility = GONE; address.setText(url); topHost = Uri.parse(url).host
        web.loadUrl(url)
    }
    private fun retry() { val u = failedUrl; if (u != null) load(u) else web.reload(); focusWeb() }

    private inner class Client : WebViewClient() {
        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
            val u = r.url
            if (u.scheme == "http" || u.scheme == "https") return false
            // Fremde App-Links nur nach Nutzereingabe und Rueckfrage oeffnen.
            if (r.hasGesture() && r.isForMainFrame && u.scheme in setOf("market", "mailto")) a.ask("Andere App öffnen?", "Die Webseite möchte DMC Stream verlassen: ${u.scheme}", { a.external(u) }, {})
            else count()
            return true
        }
        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? {
            val host = r.url.host
            if (!filterOn || r.isForMainFrame || host == topHost || !filter.blocked(host)) return null
            count()
            return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
        override fun onPageStarted(v: WebView, url: String, f: Bitmap?) {
            topHost = Uri.parse(url).host; if (!address.hasFocus()) address.setText(url.takeIf { it != "about:blank" }.orEmpty())
        }
        override fun onPageFinished(v: WebView, url: String) {
            if (failedUrl == null) error.visibility = GONE
            if (Address.valid(url) && failedUrl == null) { remember(v.title.orEmpty(), url); CookieManager.getInstance().flush() }
        }
        override fun doUpdateVisitedHistory(v: WebView, url: String, r: Boolean) { if (!address.hasFocus() && url != "about:blank") address.setText(url) }
        override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
            if (r.isForMainFrame) fail(r.url.toString(), if (online()) "Die Seite ist nicht erreichbar (${e.description})." else "Keine Internetverbindung. Sobald das Netz wieder da ist, lädt die Seite automatisch.")
        }
        override fun onReceivedHttpError(v: WebView, r: WebResourceRequest, e: WebResourceResponse) {
            if (r.isForMainFrame && e.statusCode >= 500) a.toast("Der Server meldet Fehler ${e.statusCode}.")
        }
        override fun onReceivedSslError(v: WebView, h: SslErrorHandler, e: SslError) {
            h.cancel(); if (e.url == v.url || Uri.parse(e.url).host == topHost) fail(e.url, "Das Sicherheitszertifikat dieser Seite ist ungültig. Die Verbindung wurde abgebrochen.")
        }
        override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
            CrashLog.add(a, "WebView-Prozess beendet, Absturz=${d.didCrash()}")
            val url = v.url ?: address.text.toString()
            closeVideo(); holder.removeView(v); v.destroy()
            web = WebView(a); setup(web); holder.addView(web, 0, LayoutParams(-1, -1))
            fail(url, "Die Seite brauchte zu viel Speicher und wurde beendet."); return true
        }
    }

    private inner class Chrome : WebChromeClient() {
        override fun onProgressChanged(v: WebView, p: Int) { progress.scaleX = p / 100f; progress.visibility = if (p in 1..99) VISIBLE else GONE }
        override fun onShowCustomView(v: View, cb: CustomViewCallback) {
            if (video != null) { cb.onCustomViewHidden(); return }
            video = v; videoDone = cb; v.setBackgroundColor(Color.BLACK); v.isFocusable = true
            addView(v, indexOfChild(pointer), LayoutParams(-1, -1)); column.visibility = INVISIBLE; v.requestFocus(); pointer.sleepSoon()
        }
        override fun onHideCustomView() = closeVideo()
        override fun onPermissionRequest(r: PermissionRequest) {
            // Kamera und Mikrofon nie. Geschuetzte Wiedergabe (Widevine) nur nach Zustimmung pro Seite.
            val drm = r.resources.filter { it == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }.toTypedArray()
            if (drm.isEmpty()) return r.deny()
            val key = "drm:${r.origin.host}"
            if (a.prefs.getBoolean(key, false)) return r.grant(drm)
            a.ask("Geschützte Wiedergabe erlauben?", "${r.origin.host} möchte den Kopierschutz (Widevine) dieses Geräts verwenden. Dabei kann der Anbieter das Gerät wiedererkennen.",
                { a.prefs.edit().putBoolean(key, true).apply(); r.grant(drm) }, { r.deny() })
        }
        override fun onCreateWindow(v: WebView, dialog: Boolean, gesture: Boolean, msg: Message): Boolean {
            if (!gesture || !a.prefs.getBoolean("popups", false)) {
                count(); if (gesture) a.toast("Popup blockiert. Erlauben: Einstellungen, Popups."); return false
            }
            // Erlaubte Popups laden im selben Fenster, damit nichts im Hintergrund offen bleibt.
            val tmp = WebView(a)
            tmp.webViewClient = object : WebViewClient() {
                private var used = false
                override fun shouldOverrideUrlLoading(x: WebView, r: WebResourceRequest) = true.also { take(x, r.url.toString()) }
                override fun onPageStarted(x: WebView, url: String, f: Bitmap?) { if (url != "about:blank") take(x, url) }
                private fun take(x: WebView, url: String) { if (used) return; used = true; x.stopLoading(); if (Address.valid(url)) load(url); post { x.destroy() } }
            }
            (msg.obj as WebView.WebViewTransport).webView = tmp; msg.sendToTarget(); return true
        }
        override fun getDefaultVideoPoster(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private fun closeVideo() {
        val v = video ?: return
        video = null; removeView(v); column.visibility = VISIBLE; videoDone?.onCustomViewHidden(); videoDone = null; Ui.immersive(a.window); focusWeb()
    }

    private fun online() = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

    private fun fail(url: String, why: String) {
        failedUrl = url; error.removeAllViews(); barFocus = true; pointer.visibility = GONE
        error.addView(Ui.text(a, "Seite konnte nicht geladen werden", 28, bold = true), Ui.lp(-2, -2)); error.addView(Ui.text(a, why, 17, Ui.DIM).apply { gravity = Gravity.CENTER; maxWidth = Ui.px(760) }, Ui.lp(-2, -2, t = 14, b = 26))
        val again = Ui.button(a, "Erneut versuchen") { retry() }
        error.addView(Ui.row(a).apply { addView(again, Ui.lp(-2, -2, r = 12)); addView(Ui.button(a, "Startseite") { a.showHome() }) }, Ui.lp(-2, -2))
        error.visibility = VISIBLE; closeVideo(); barFocus = true; pointer.visibility = GONE; again.requestFocus()
    }

    // ---- Filter und Verlauf ----------------------------------------------------------------------

    private fun count() { post { blocked++; ((shield.getChildAt(0)) as android.widget.TextView).text = "Schutz: $blocked" } }
    val listFile get() = File(a.filesDir, "easylist.txt")
    fun loadFilter() = Thread {
        val base = a.assets.open("blocklist.txt").bufferedReader().readLines()
        val extra = if (listFile.exists()) listFile.readLines() else emptyList()
        filter = HostFilter(base.asSequence() + extra.asSequence())
    }.start()

    private fun protection() = a.menu("Schutz", listOf(
        MenuItem("Werbe- und Trackerfilter", if (filterOn) "Ein" else "Aus") { a.prefs.edit().putBoolean("filter", !filterOn).apply(); applySettings() }, MenuItem("Schließen") {}),
        "In dieser Sitzung blockiert: $blocked\nDomainregeln: ${filter.size}")

    fun history(): JSONArray = runCatching { JSONArray(a.prefs.getString("history", "[]")) }.getOrDefault(JSONArray())
    private fun remember(title: String, url: String) {
        a.prefs.edit().putString("last", url).apply()
        if (!a.prefs.getBoolean("keephistory", true)) return
        val old = history(); val out = JSONArray().put(JSONObject().put("t", title.take(120)).put("u", url))
        for (i in 0 until old.length()) { val o = old.optJSONObject(i) ?: continue; if (o.optString("u") != url && out.length() < 200) out.put(o) }
        a.prefs.edit().putString("history", out.toString()).apply()
    }
    fun showHistory() {
        val h = history()
        val items = (0 until minOf(h.length(), 60)).map { h.getJSONObject(it) }.map { o -> MenuItem(o.getString("t").ifEmpty { o.getString("u") }.take(38), Uri.parse(o.getString("u")).host.orEmpty().take(24)) { a.browse(o.getString("u")) } }
        a.menu("Verlauf", items + MenuItem("Verlauf löschen") { clearHistory() }, if (items.isEmpty()) "Noch keine Seiten besucht." else "")
    }
    fun clearHistory() { a.prefs.edit().remove("history").remove("last").apply(); web.clearHistory(); a.toast("Verlauf gelöscht.") }
    fun clearCookies(sessionOnly: Boolean) = CookieManager.getInstance().run {
        if (sessionOnly) removeSessionCookies { flush() } else { removeAllCookies { flush() }; android.webkit.WebStorage.getInstance().deleteAllData() }
        a.toast(if (sessionOnly) "Sitzungs-Cookies gelöscht." else "Alle Cookies und Webseitendaten gelöscht.")
    }
    fun clearCache() { web.clearCache(true); a.toast("Cache geleert.") }

    private fun browserMenu() { a.menu("Browser", listOf(
        MenuItem("Startseite") { a.showHome() }, MenuItem("Adresse eingeben") { editAddress() }, MenuItem("Neu laden") { retry() },
        MenuItem("Zurück") { if (web.canGoBack()) web.goBack() }, MenuItem("Vorwärts") { if (web.canGoForward()) web.goForward() },
        MenuItem(if (fullscreen) "Leiste einblenden" else "Leiste ausblenden") { setFullscreen(!fullscreen) },
        MenuItem("Verlauf") { showHistory() }, MenuItem("Schutz", "$blocked blockiert") { protection() }, MenuItem("Einstellungen") { a.showOptions() })) }

    // ---- Lebenszyklus ------------------------------------------------------------------------------

    fun leave() { closeVideo(); web.stopLoading(); web.onPause(); failedUrl = null; error.visibility = GONE; web.loadUrl("about:blank"); web.onResume(); hideKeyboard() }
    fun pause() { web.onPause(); CookieManager.getInstance().flush() }
    fun resume() = web.onResume()
    fun save() = Bundle().also { web.saveState(it) }
    fun restore(b: Bundle) = web.restoreState(b) != null
    fun destroy() { cm.unregisterNetworkCallback(net); holder.removeView(web); web.destroy() }

    // ---- Controller ----------------------------------------------------------------------------------

    fun onAction(x: Action): Boolean {
        when (x) {
            Action.BACK -> when {
                video != null -> { closeVideo() }
                barFocus && error.visibility != VISIBLE -> { hideKeyboard(); focusWeb() }
                error.visibility != VISIBLE && web.canGoBack() && web.copyBackForwardList().let { it.getItemAtIndex(it.currentIndex - 1)?.url != "about:blank" } -> web.goBack()
                else -> a.showHome()
            }
            Action.PREV -> if (web.canGoBack()) web.goBack()
            Action.NEXT -> if (web.canGoForward()) web.goForward()
            Action.SEARCH -> editAddress()
            Action.MENU -> browserMenu()
            Action.QUICK -> showHistory()
            Action.SETTINGS -> if (video == null) { setFullscreen(false); if (barFocus) focusWeb() else { barFocus = true; pointer.visibility = GONE; bar.requestFocus() } }
            Action.CONFIRM -> return false
        }
        return true
    }

    /** Steuerkreuz und A steuern den Zeiger, solange nicht Leiste, Fehlerseite oder eine Hardware-Tastatur aktiv ist. */
    fun onKey(e: KeyEvent, action: Action?): Boolean {
        if (barFocus) {
            if (e.keyCode == KeyEvent.KEYCODE_DPAD_DOWN && error.visibility != VISIBLE && bar.hasFocus()) { if (e.action == KeyEvent.ACTION_DOWN) { hideKeyboard(); focusWeb() }; return true }
            return false
        }
        val keyboard = e.device?.let { it.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC && !it.isVirtual && !it.supportsSource(InputDevice.SOURCE_GAMEPAD) } ?: false
        if (keyboard) return false
        val dx = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_LEFT -> -1f; KeyEvent.KEYCODE_DPAD_RIGHT -> 1f; else -> 0f }
        val dy = when (e.keyCode) { KeyEvent.KEYCODE_DPAD_UP -> -1f; KeyEvent.KEYCODE_DPAD_DOWN -> 1f; else -> 0f }
        if (dx != 0f || dy != 0f) {
            // Im Vollbildvideo gehen die Pfeile an den Player (Spulen, Lautstaerke der Webseite).
            if (video != null) { web.dispatchKeyEvent(e); return true }
            if (e.action == KeyEvent.ACTION_DOWN) pointer.hold(dx, dy, e.repeatCount == 0) else pointer.hold(0f, 0f, false)
            return true
        }
        if (action == Action.CONFIRM) {
            if (e.action == KeyEvent.ACTION_DOWN && e.repeatCount == 0) tap(true) else if (e.action == KeyEvent.ACTION_UP) tap(false)
            return true
        }
        return false
    }

    /** Wiedergabe von der Fernbedienung aus: groesstes Video der Seite, sonst die Tasten des Vollbildplayers. */
    fun media(code: Int): Boolean {
        val act = when (code) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> "v.paused?v.play():v.pause()"
            KeyEvent.KEYCODE_MEDIA_REWIND -> "v.currentTime=Math.max(0,v.currentTime-10)"
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> "v.currentTime+=10"
            else -> return false
        }
        web.evaluateJavascript("(function(){var l=Array.from(document.querySelectorAll('video,audio')).filter(function(x){return x.readyState>0});" +
            "l.sort(function(a,b){return b.clientWidth*b.clientHeight-a.clientWidth*a.clientHeight});var v=l[0];if(!v)return 0;$act;return 1})()") { r ->
            if (r != "1" && video != null) {
                val k = when (code) { KeyEvent.KEYCODE_MEDIA_REWIND -> KeyEvent.KEYCODE_DPAD_LEFT; KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> KeyEvent.KEYCODE_DPAD_RIGHT; else -> KeyEvent.KEYCODE_SPACE }
                web.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, k)); web.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, k))
            }
        }
        return true
    }

    private var downAt = 0L
    private var pressed = false
    private fun tap(down: Boolean) {
        if (!down && !pressed) return
        pressed = down; pointer.wake()
        val t = SystemClock.uptimeMillis(); if (down) downAt = t
        val target = video ?: web; val at = IntArray(2); target.getLocationInWindow(at); val me = IntArray(2); getLocationInWindow(me)
        val e = MotionEvent.obtain(downAt, t, if (down) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_UP, pointer.x0 + me[0] - at[0], pointer.y0 + me[1] - at[1], 0)
        e.source = InputDevice.SOURCE_TOUCHSCREEN; target.dispatchTouchEvent(e); e.recycle()
    }

    fun onStick(e: MotionEvent): Boolean {
        if (!e.isFromSource(InputDevice.SOURCE_JOYSTICK) || e.action != MotionEvent.ACTION_MOVE || barFocus) return false
        fun v(axis: Int) = e.getAxisValue(axis).let { if (abs(it) < .18f) 0f else it }
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X); val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        if (video != null && (hx != 0f || hy != 0f)) return false
        pointer.stick(v(MotionEvent.AXIS_X) + hx * .55f, v(MotionEvent.AXIS_Y) + hy * .55f, v(MotionEvent.AXIS_Z), v(MotionEvent.AXIS_RZ))
        return true
    }

    /** Bildschirmzeiger. Laeuft nur, solange er bewegt wird, und kostet im Stillstand keine Rechenzeit. */
    private inner class Pointer(c: Context) : View(c), Choreographer.FrameCallback {
        var x0 = 0f; var y0 = 0f
        private var vx = 0f; private var vy = 0f; private var sx = 0f; private var sy = 0f; private var speed = 0f
        private var running = false; private var last = 0L
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arrow = Path().apply { moveTo(0f, 0f); lineTo(0f, 25f); lineTo(6f, 19.5f); lineTo(10.5f, 29f); lineTo(15f, 27f); lineTo(10.8f, 17.8f); lineTo(18.5f, 17.8f); close() }
        private val hide = Runnable { visibility = GONE }
        init { isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { if (ow == 0 || x0 > w || y0 > h) { x0 = w / 2f; y0 = h / 2f } }
        fun wake() { removeCallbacks(hide); visibility = VISIBLE; postDelayed(hide, 5000) }
        fun sleepSoon() { removeCallbacks(hide); postDelayed(hide, 1200) }
        private var tapAt = 0L; private var tapX = 0f; private var tapY = 0f; private var streak = 0
        /** Rasch wiederholte Einzelschritte (Fernbedienung) werden groesser, damit der Zeiger zuegig ans Ziel kommt. */
        fun hold(x: Float, y: Float, tap: Boolean) {
            if (tap) {
                val t = SystemClock.uptimeMillis(); streak = if (t - tapAt < 260 && x == tapX && y == tapY) (streak + 1).coerceAtMost(8) else 0; tapAt = t; tapX = x; tapY = y
                val step = Ui.px(10 + streak * 8); move(x * step, y * step); speed = .25f
            }
            vx = x; vy = y; start()
        }
        fun stick(x: Float, y: Float, rx: Float, ry: Float) { vx = x; vy = y; sx = rx; sy = ry; speed = 1f; start() }
        private fun start() { wake(); if (!running && (vx != 0f || vy != 0f || sx != 0f || sy != 0f)) { running = true; last = 0; Choreographer.getInstance().postFrameCallback(this) } }
        override fun doFrame(now: Long) {
            if (vx == 0f && vy == 0f && sx == 0f && sy == 0f) { running = false; return }
            val dt = if (last == 0L) .016f else ((now - last) / 1e9f).coerceAtMost(.05f); last = now
            speed = (speed + dt * 1.4f).coerceAtMost(1f)
            val v = Ui.px(720) * dt * speed
            move(vx * v, vy * v)
            if ((sx != 0f || sy != 0f) && video == null) web.scrollOrWheel(sx * Ui.px(1100) * dt, sy * Ui.px(1100) * dt)
            wake(); Choreographer.getInstance().postFrameCallback(this)
        }
        private fun move(dx: Float, dy: Float) {
            x0 = (x0 + dx).coerceIn(0f, width - 2f)
            val top = if (fullscreen || video != null) 0f else bar.height.toFloat()
            val y = y0 + dy
            // Am Rand scrollt die Seite weiter, damit das Steuerkreuz allein genuegt.
            if (video == null && ((y > height - 2f && dy > 0) || (y < top && dy < 0))) web.scrollOrWheel(0f, dy)
            y0 = y.coerceIn(top, height - 2f)
            if (pressed) pressed = false.also { cancelTap() }
            invalidate()
        }
        override fun onDraw(c: Canvas) {
            val k = Ui.scale * 1.15f; c.translate(x0, y0); c.scale(k, k)
            p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawPath(arrow, p); p.style = Paint.Style.STROKE; p.strokeWidth = 1.8f; p.color = Color.BLACK; c.drawPath(arrow, p)
        }
    }

    private fun cancelTap() { val t = SystemClock.uptimeMillis(); MotionEvent.obtain(downAt, t, MotionEvent.ACTION_CANCEL, 0f, 0f, 0).let { (video ?: web).dispatchTouchEvent(it); it.recycle() } }

    /** Mausrad-Ereignis an der Zeigerposition: scrollt auch innere Bereiche moderner Webseiten. */
    private fun WebView.scrollOrWheel(dx: Float, dy: Float) {
        val at = IntArray(2); getLocationInWindow(at); val me = IntArray(2); this@Browser.getLocationInWindow(me)
        val prop = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE })
        val factor = android.view.ViewConfiguration.get(context).scaledVerticalScrollFactor
        val pos = arrayOf(MotionEvent.PointerCoords().apply {
            x = pointer.x0 + me[0] - at[0]; y = pointer.y0 + me[1] - at[1]
            setAxisValue(MotionEvent.AXIS_VSCROLL, -dy / factor); setAxisValue(MotionEvent.AXIS_HSCROLL, dx / factor)
        })
        val t = SystemClock.uptimeMillis()
        val e = MotionEvent.obtain(t, t, MotionEvent.ACTION_SCROLL, 1, prop, pos, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        dispatchGenericMotionEvent(e); e.recycle()
    }
}
