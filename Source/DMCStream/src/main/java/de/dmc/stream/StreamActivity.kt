package de.dmc.stream

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import de.dmc.common.Action
import de.dmc.common.DmcActivity
import de.dmc.common.FocusCard
import de.dmc.common.KeyMap
import de.dmc.common.LogoView
import de.dmc.common.MenuItem
import de.dmc.common.Ui

/** DMC Stream: Startseite mit Filme, Serien und Anime sowie der integrierte Browser. */
class StreamActivity : DmcActivity() {
    val prefs by lazy { getSharedPreferences("stream", MODE_PRIVATE) }
    private lateinit var root: FrameLayout
    private lateinit var home: View
    lateinit var browser: Browser
    private val options by lazy { Options(this) }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Ui.measure(this)
        readKeys(intent)
        root = FrameLayout(this).apply { setBackgroundColor(Ui.GREY) }
        browser = Browser(this)
        root.addView(browser, -1, -1)
        home = homeView(); root.addView(home, -1, -1)
        setContentView(root)
        browser.visibility = View.GONE
        val restored = b?.getBundle("web")?.let(browser::restore) ?: false
        if (restored && b?.getBoolean("browsing") == true) openBrowser()
        else if (!open(intent)) {
            home.requestFocus()
            if (prefs.getBoolean("resume", false)) prefs.getString("last", null)?.takeIf(Address::valid)?.let(::browse)
        }
    }

    private fun readKeys(i: Intent) {
        // Der DMC-TV-Launcher uebergibt die dort angelernte Tastenbelegung.
        i.getStringExtra("keys")?.let { prefs.edit().putString("keys", it).apply() }
        keys = KeyMap.decode(prefs.getString("keys", ""))
    }

    private fun open(i: Intent): Boolean {
        val u = i.dataString?.takeIf { i.action == Intent.ACTION_VIEW && Address.valid(it) } ?: return false
        browse(u); return true
    }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); readKeys(i); open(i) }
    override fun onPause() { browser.pause(); super.onPause() }
    override fun onResume() { super.onResume(); browser.resume() }
    override fun onDestroy() { browser.destroy(); super.onDestroy() }
    override fun onSaveInstanceState(o: Bundle) {
        super.onSaveInstanceState(o)
        o.putBundle("web", browser.save()); o.putBoolean("browsing", browsing)
    }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); Ui.measure(this); rebuildHome(); browser.layoutBar() }

    val browsing get() = browser.visibility == View.VISIBLE
    fun site(k: Site): String = prefs.getString(k.name, null)?.takeIf(Address::valid) ?: k.url
    private fun openBrowser() { browser.visibility = View.VISIBLE; home.visibility = View.GONE; browser.focusWeb() }
    fun browse(url: String) { openBrowser(); browser.load(url) }
    fun showHome() { browser.leave(); browser.visibility = View.GONE; home.visibility = View.VISIBLE; home.requestFocus() }
    fun showOptions() = options.show()

    private fun rebuildHome() {
        val visible = home.visibility; root.removeView(home)
        home = homeView().apply { visibility = visible }; root.addView(home, -1, -1)
        if (visible == View.VISIBLE) home.requestFocus()
    }

    private fun homeView(): View {
        val f = FrameLayout(this).apply { setBackgroundColor(Ui.GREY); clipChildren = false; isClickable = true; isFocusable = false }
        f.addView(Ui.row(this).apply {
            addView(LogoView(context), LinearLayout.LayoutParams(Ui.px(40), Ui.px(40)))
            addView(Ui.text(context, "DMC", 26, bold = true), Ui.lp(-2, -2, l = 8, r = 7)); addView(Ui.text(context, "Stream", 26, Ui.RED, true))
        }, FrameLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.px(40); topMargin = Ui.px(28) })
        val col = Ui.column(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(Ui.text(this, "Was möchtest du schauen?", 42), Ui.lp(-2, -2, b = 36))
        val size = Ui.px(250); val tiles = Ui.row(this).apply { gravity = Gravity.CENTER }
        val labels = ArrayList<android.widget.TextView>()
        Site.entries.forEach { s ->
            val label = Ui.text(this, s.label, 21, Ui.DIM).apply { gravity = Gravity.CENTER }; labels += label
            tiles.addView(Ui.column(this).apply {
                addView(FocusCard(context).apply {
                    radius = 10; zoom = 1.04f; contentDescription = s.label; tag = s.name
                    addView(ImageView(context).apply { setImageResource(s.image); scaleType = ImageView.ScaleType.CENTER_CROP; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, -1, -1)
                    onFocusChangeListener = View.OnFocusChangeListener { _, on -> label.setTextColor(if (on) Ui.TEXT else Ui.DIM) }
                    setOnClickListener { browse(site(s)) }
                    setOnLongClickListener { options.editSite(s); true }
                }, LinearLayout.LayoutParams(size, size))
                addView(label, Ui.lp(size, -2, t = 16))
            }, Ui.lp(-2, -2, l = 18, r = 18))
        }
        col.addView(tiles, Ui.lp(-2, -2))
        col.addView(Ui.button(this, "Einstellungen", 17) { showOptions() }.apply { base = 0xFF222226.toInt(); radius = 8 }, Ui.lp(-2, -2, t = 34))
        f.addView(col, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { topMargin = Ui.px(24) })
        return f
    }

    override fun onAction(a: Action): Boolean {
        if (browsing) return browser.onAction(a)
        when (a) {
            Action.SETTINGS, Action.QUICK -> showOptions()
            Action.MENU -> currentFocus?.performLongClick()
            Action.SEARCH -> { openBrowser(); browser.editAddress() }
            Action.BACK -> return false
            else -> return false
        }
        return true
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (browsing && capture == null && browser.onKey(e, keys.actionOf(e.keyCode))) return true
        return super.dispatchKeyEvent(e)
    }
    override fun onRemoteKey(code: Int) = super.onRemoteKey(code) || (browsing && browser.media(code))
    override fun dispatchGenericMotionEvent(e: MotionEvent) = (browsing && browser.onStick(e)) || super.dispatchGenericMotionEvent(e)

    fun external(u: Uri) = runCatching { startActivity(Intent(Intent.ACTION_VIEW, u)) }.onFailure { toast("Dafür ist keine App installiert.") }
    fun ask(q: String, detail: String, yes: () -> Unit, no: () -> Unit) {
        var answered = false
        menu(q, listOf(MenuItem("Nein") { answered = true; no() }, MenuItem("Ja") { answered = true; yes() }), detail).setOnDismissListener { root.post { if (!answered) no() } }
    }
}

/** Startadressen: nur offizielle, legale Angebote. In den Einstellungen frei aenderbar. */
enum class Site(val label: String, val url: String, val image: Int) {
    FILME("Filme", "https://www.ardmediathek.de/filme", R.drawable.tile_filme),
    SERIEN("Serien", "https://www.zdf.de/serien", R.drawable.tile_serien),
    ANIME("Anime", "https://www.crunchyroll.com/de", R.drawable.tile_anime),
}
