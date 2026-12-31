package de.dmc.tvos

import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import de.dmc.common.Action
import de.dmc.common.DmcActivity
import de.dmc.common.FocusCard
import de.dmc.common.KeyMap
import de.dmc.common.LogoView
import de.dmc.common.MenuItem
import de.dmc.common.Ui
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Tab(val label: String) { HOME("Home"), APPS("Apps"), MEDIA("Mediathek"), SETTINGS("Einstellungen") }

class MainActivity : DmcActivity() {
    lateinit var store: Store
    val prefs get() = store.prefs
    var tab = Tab.HOME
    private lateinit var root: FrameLayout
    private lateinit var page: FrameLayout
    private lateinit var status: StatusBar
    private val tabs = mutableMapOf<Tab, FocusCard>()
    private var splash: SplashView? = null
    private var filter: Category? = null
    private var showHidden = false
    /** App, die gerade per Steuerkreuz verschoben wird. */
    private var moving: AppEntry? = null
    private var movingFav = false
    private var focusPending = false
    /** Stand der Profile, fuer den die Oberflaeche gebaut ist. */
    private var seen = 0; private var seenId = ""
    private val clock = Handler(Looper.getMainLooper())
    private val settings by lazy { SettingsPage(this) }
    private val media by lazy { MediaPage(this) }

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { i.data?.schemeSpecificPart?.let(store::forget); store.reload { render() } }
    }
    private val tick = object : Runnable {
        // Ein sichtbarer Kopplungscode bleibt gueltig, solange die Seite offen ist.
        override fun run() { status.update(); if (de.dmc.tvos.remote.Remote.pageVisible) PowerService.remote?.pairing?.show(); clock.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000) }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        store = Store(this)
        val boot = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)
        val started = b == null && prefs.getInt("boot", -1) != boot
        Profiles.watch(this); if (started) { Profiles.pending = true; Profiles.skipSwipe(this) }
        seen = Profiles.stamp; seenId = Profiles.current(this)
        applyDesign()
        build()
        registerReceiver(packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package")
        })
        // Startanimation nur einmal pro Systemstart, nicht bei jedem Druck auf HOME.
        if (started && prefs.getBoolean("splash", true)) {
            splash = SplashView(this) { root.removeView(splash); splash = null; afterStart() }.also { root.addView(it, -1, -1) }
        }
        prefs.edit().putInt("boot", boot).apply()
        store.reload { render(focus = true); if (splash == null) afterStart() }
        if (b == null) enableRemote(intent)
    }

    private fun afterStart() {
        if (Profiles.pending) { if (shown) startActivity(Profiles.choose(this)); return }
        if (!prefs.contains("keys") && capture == null && settings.controllers().isNotEmpty()) settings.learnKeys(listOf(Action.CONFIRM, Action.BACK, Action.MENU, Action.SEARCH))
    }

    /** Launcher ist im Vordergrund. */
    var shown = false; private set
    override fun onResume() { super.onResume(); shown = true; clock.post(tick); profileChanged(); if (page.childCount > 0 && (tab == Tab.HOME || tab == Tab.SETTINGS)) render(); if (splash == null && (Profiles.pending || store.apps.isNotEmpty())) afterStart() }
    /** Nach der Profilauswahl die Oberflaeche des gewaehlten Profils zeigen. Solange die Auswahl offen ist, bleibt sie verdeckt. */
    private fun profileChanged() {
        val id = Profiles.current(this); val v = root.getChildAt(0)
        if (seen != Profiles.stamp) { if (id != seenId) { tab = Tab.HOME; filter = null; showHidden = false; moving = null }; seen = Profiles.stamp; seenId = id; restyle() }
        else if (v.visibility != View.VISIBLE && !Profiles.pending) { v.visibility = View.VISIBLE; render(focus = true) }
    }
    override fun onPause() { shown = false; de.dmc.tvos.remote.Remote.pageVisible = false; clock.removeCallbacks(tick); super.onPause() }
    override fun onDestroy() { settings.release(); unregisterReceiver(packages); super.onDestroy() }
    /** Von UPDATE_SWITCH.bat: schaltet den Systemdienst ein, falls das Skript die Berechtigung erteilt hat, und zeigt die Seite. */
    private fun enableRemote(i: Intent) { if (i.action == "de.dmc.action.ENABLE_REMOTE" || i.action == "de.dmc.action.ENABLE_GAMEMAPPER") { if (!PowerService.active) de.dmc.tvos.remote.Remote.enableService(this); if (i.action == "de.dmc.action.ENABLE_GAMEMAPPER") settings.openGaming() else settings.openRemote(); show(Tab.SETTINGS) } }

    override fun onNewIntent(i: Intent) { super.onNewIntent(i); if (Profiles.pending) endSplash(); enableRemote(i); moving = null; if (i.hasCategory(Intent.CATEGORY_HOME)) { openMenu?.takeIf { it.isShowing && capture == null }?.dismiss(); show(Tab.HOME) } }
    override fun onConfigurationChanged(c: Configuration) { super.onConfigurationChanged(c); applyDesign(); build(); render(focus = true); if (endSplash()) afterStart() }
    /** Ein Neuaufbau der Oberflaeche entfernt die Startanimation, ohne dass sie ihr Ende meldet. true = sie lief noch. */
    private fun endSplash(): Boolean { val s = splash ?: return false; splash = null; (s.parent as? ViewGroup)?.removeView(s); return true }
    @Deprecated("Der Startbildschirm wird nie beendet") override fun onBackPressed() { if (tab != Tab.HOME) show(Tab.HOME) else page.requestFocus() }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); render(focus = true) }

    fun applyDesign() {
        Ui.measure(this, prefs.getInt("scale", 100) / 100f)
        Ui.accent = store.mine.getInt("accent", Ui.RED)
        Ui.animations = prefs.getBoolean("anim", true)
        keys = KeyMap.decode(prefs.getString("keys", ""))
    }

    fun restyle() { applyDesign(); build(); render(focus = true) }

    // ---- Aufbau -------------------------------------------------------------------------------

    private fun build() {
        root = FrameLayout(this).apply { background = wallpaper(); clipChildren = false }
        val margin = prefs.getInt("margin", 0) / 100f
        val col = Ui.column(this).apply {
            val m = resources.displayMetrics
            setPadding((m.widthPixels * margin).toInt(), (m.heightPixels * margin).toInt(), (m.widthPixels * margin).toInt(), (m.heightPixels * margin).toInt())
        }
        col.addView(header(), LinearLayout.LayoutParams(-1, Ui.px(84)))
        page = FrameLayout(this).apply { clipChildren = false; descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS }
        col.addView(page, LinearLayout.LayoutParams(-1, 0, 1f))
        col.visibility = if (Profiles.pending) View.INVISIBLE else View.VISIBLE
        root.addView(col, -1, -1)
        setContentView(root)
        status.update()
    }

    private fun wallpaper(): android.graphics.drawable.Drawable {
        val w = store.mine.getString("wall", "black")!!
        if (w.startsWith("content:")) runCatching {
            // Auf Bildschirmgroesse verkleinert laden, damit ein grosses Foto keinen RAM verschwendet.
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(Uri.parse(w)).use { BitmapFactory.decodeStream(it, null, o) }
            o.inSampleSize = maxOf(1, minOf(o.outWidth / 1280, o.outHeight / 720)); o.inJustDecodeBounds = false
            val bmp = contentResolver.openInputStream(Uri.parse(w)).use { BitmapFactory.decodeStream(it, null, o) }!!
            return android.graphics.drawable.LayerDrawable(arrayOf(
                android.graphics.drawable.BitmapDrawable(resources, bmp).apply { gravity = Gravity.FILL }, ColorDrawable(0x99000000.toInt())))
        }
        val c = when (w) {
            "red" -> intArrayOf(0xFF1E0A0C.toInt(), 0xFF0C0A0B.toInt(), Ui.BLACK)
            "grey" -> intArrayOf(0xFF25252B.toInt(), 0xFF17171A.toInt(), 0xFF101012.toInt())
            else -> intArrayOf(0xFF121215.toInt(), Ui.BLACK, Ui.BLACK)
        }
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, c)
    }

    private fun header(): View {
        val r = Ui.row(this).apply { setPadding(Ui.px(44), Ui.px(12), Ui.px(44), 0) }
        r.addView(LogoView(this), LinearLayout.LayoutParams(Ui.px(42), Ui.px(42)))
        r.addView(Ui.text(this, "DMC TV OS", 20, bold = true).apply { letterSpacing = .06f }, Ui.lp(-2, -2, l = 8, r = 26))
        tabs.clear()
        Tab.entries.forEach { t ->
            val b = Ui.button(this, t.label, 17) { show(t, focus = true) }.apply { base = Color.TRANSPARENT; radius = 20; id = View.generateViewId() }
            tabs[t] = b; r.addView(b, Ui.lp(-2, Ui.px(42), r = 4))
        }
        r.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        r.addView(iconButton("Suche", Glyph.SEARCH) { search() }, Ui.lp(Ui.px(42), Ui.px(42), r = 6))
        r.addView(iconButton("Schnellmenü", Glyph.POWER) { quickMenu() }, Ui.lp(Ui.px(42), Ui.px(42), r = 14))
        status = StatusBar(this)
        r.addView(status, LinearLayout.LayoutParams(-2, -2))
        val me = Profiles.get(this, Profiles.current(this))
        r.addView(FocusCard(this).apply {
            base = Ui.accent; radius = 21; contentDescription = "Profil ${me.name}, wechseln"
            addView(AvatarView(context, me), -1, -1)
            setOnClickListener { startActivity(Profiles.choose(context)) }
        }, Ui.lp(Ui.px(42), Ui.px(42), l = 16))
        return r
    }

    private fun iconButton(label: String, g: Glyph, run: () -> Unit) = FocusCard(this).apply {
        base = 0xFF1C1C21.toInt(); radius = 21; contentDescription = label
        addView(GlyphView(context, g), FrameLayout.LayoutParams(Ui.px(22), Ui.px(22), Gravity.CENTER)); setOnClickListener { run() }
    }

    // ---- Navigation ---------------------------------------------------------------------------

    fun show(t: Tab, focus: Boolean = true) { tab = t; de.dmc.tvos.remote.Remote.pageVisible = false; moving = null; page.removeAllViews(); render(focus) }

    /** Baut die Seite neu auf und stellt die vorherige Auswahl ueber den View-Tag wieder her. */
    fun render(focus: Boolean = false) {
        tabs.forEach { (t, v) -> v.marked = t == tab }
        val tag = page.findFocus()?.tag
        val hadFocus = page.hasFocus()
        val old = page.getChildAt(0)?.let { (it as? ScrollView)?.scrollY ?: 0 } ?: 0
        val v = when (tab) { Tab.HOME -> home(); Tab.APPS -> appsPage(); Tab.MEDIA -> media.view(); Tab.SETTINGS -> settings.view() }
        page.removeAllViews(); page.addView(v, -1, -1)
        if (focus || hadFocus || focusPending) {
            val target = (tag ?: settings.startTag.takeIf { tab == Tab.SETTINGS })?.let { v.findViewWithTag<View>(it) }
            if (target != null) { (v as? ScrollView)?.let { s -> s.post { s.scrollTo(0, old) } }; target.requestFocus() } else focusFirst(v)
        }
    }

    /** ScrollViews suchen den Fokus ueber Koordinaten, deshalb erst nach dem Layout. */
    private fun focusFirst(v: View) { focusPending = true; v.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(x: View, a: Int, b: Int, c: Int, d: Int, e: Int, f: Int, g: Int, h: Int) {
            x.removeOnLayoutChangeListener(this); x.post { if (x.isAttachedToWindow) { focusPending = false; if (!x.hasFocus()) x.requestFocus(View.FOCUS_DOWN) } }
        }
    }) }

    /** Am Zeilenende stehen bleiben, statt in eine andere Zeile zu springen. */
    private fun edges(row: ViewGroup) {
        for (i in listOf(0, row.childCount - 1)) row.getChildAt(i)?.let { if (it.id == View.NO_ID) it.id = View.generateViewId() }
        row.getChildAt(0)?.let { it.nextFocusLeftId = it.id }
        row.getChildAt(row.childCount - 1)?.let { it.nextFocusRightId = it.id }
    }

    override fun onAction(a: Action): Boolean {
        splash?.let { it.finish(); return true }
        val i = tab.ordinal
        when (a) {
            Action.PREV -> show(Tab.entries[(i + Tab.entries.size - 1) % Tab.entries.size])
            Action.NEXT -> show(Tab.entries[(i + 1) % Tab.entries.size])
            Action.SEARCH -> search()
            Action.SETTINGS -> show(Tab.SETTINGS)
            Action.QUICK -> quickMenu()
            Action.MENU -> currentFocus?.performLongClick()
            Action.BACK -> if (moving != null) { moving = null; render() } else return false
            Action.CONFIRM -> return false
        }
        return true
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        splash?.let { if (e.action == KeyEvent.ACTION_DOWN) it.finish(); return true }
        val m = moving
        if (m != null && e.action == KeyEvent.ACTION_DOWN) {
            val cols = if (movingFav) 0 else columns()
            val by = when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> -1; KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                KeyEvent.KEYCODE_DPAD_UP -> -cols; KeyEvent.KEYCODE_DPAD_DOWN -> cols; else -> null
            }
            if (by != null) { if (by != 0) { store.move(m, by, movingFav); render() }; return true }
        }
        return super.dispatchKeyEvent(e)
    }

    // ---- Home ---------------------------------------------------------------------------------

    private fun home(): View {
        val col = Ui.column(this).apply { setPadding(0, Ui.px(10), 0, Ui.px(30)) }
        col.addView(hero(), Ui.lp(-1, Ui.px(178), l = 44, r = 44, b = 16))
        section(col, "Favoriten", store.favoriteApps(), "fav")
        section(col, "Zuletzt verwendet", store.recentApps(), "rec")
        listOf(Category.MOVIES, Category.ANIME, Category.VIDEO, Category.MUSIC, Category.MEDIA).forEach { section(col, it.label, store.services(it), it.name) }
        return ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(col) }
    }

    private fun hero() = FocusCard(this).apply {
        tag = "hero"; id = View.generateViewId(); nextFocusLeftId = id; nextFocusRightId = id; radius = 22; zoom = 1.015f; contentDescription = "DMC Stream öffnen"
        background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFF1F1F25.toInt(), 0xFF2A1215.toInt(), 0xFF5A0A10.toInt())).apply { cornerRadius = Ui.px(22).toFloat() }
        val text = Ui.column(context).apply {
            addView(Ui.text(context, "DMC Stream", 34, bold = true))
            addView(Ui.text(context, "Filme, Serien und Anime im eigenen Browser", 17, 0xFFD0D0D6.toInt()), Ui.lp(-2, -2, t = 8, b = 18))
            addView(Ui.text(context, if (store.find(Catalog.STREAM)?.installed == true) "Öffnen" else "Nicht installiert", 16, Ui.BLACK, true).apply {
                background = Ui.round(Color.WHITE, 18); setPadding(Ui.px(20), Ui.px(8), Ui.px(20), Ui.px(8))
            }, LinearLayout.LayoutParams(-2, -2))
        }
        addView(text, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL).apply { leftMargin = Ui.px(36) })
        addView(LogoView(context), FrameLayout.LayoutParams(Ui.px(132), Ui.px(132), Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = Ui.px(48) })
        setOnClickListener { store.find(Catalog.STREAM)?.let(::open) }
        setOnLongClickListener { store.find(Catalog.STREAM)?.let { appMenu(it, false) }; true }
    }

    private fun section(col: LinearLayout, title: String, apps: List<AppEntry>, key: String) {
        if (apps.isEmpty()) return
        col.addView(Ui.text(this, title, 19, 0xFFE4E4E8.toInt(), true), Ui.lp(-1, -2, l = 46, t = 10, b = 2))
        val row = Ui.row(this).apply { setPadding(Ui.px(44), Ui.px(12), Ui.px(30), Ui.px(12)) }
        apps.forEach { a -> row.addView(tile(a, key), Ui.lp(tileW(), tileH(), r = 16)) }
        edges(row)
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; isFocusable = false; clipToPadding = false; clipChildren = false; addView(row)
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun tileW() = Ui.px(when (store.mine.getInt("tile", 1)) { 0 -> 172; 2 -> 260; else -> 214 })
    private fun tileH() = tileW() * 9 / 16
    private fun columns() = maxOf(1, (resources.displayMetrics.widthPixels * (1 - 2 * prefs.getInt("margin", 0) / 100f) - Ui.px(88)).toInt() / (tileW() + Ui.px(16)))

    fun tile(a: AppEntry, key: String): FocusCard = FocusCard(this).apply {
        tag = "$key:${a.pkg}"; contentDescription = if (a.installed) a.label else "${a.label}, nicht installiert"
        val grab = moving === a && key == (if (movingFav) "fav" else "app")
        if (!a.installed) {
            base = 0xFF1A1A1F.toInt()
            addView(Ui.column(context).apply {
                gravity = Gravity.CENTER
                addView(Ui.text(context, a.label, 19, 0xFFC8C8CE.toInt(), true).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                addView(Ui.text(context, "Nicht installiert", 13, Ui.DIM).apply { gravity = Gravity.CENTER }, Ui.lp(-1, -2, t = 6))
            }, -1, -1)
        } else {
            val img = ImageView(context).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
            val name = Ui.text(context, a.label, 14).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
            addView(img); addView(name, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(Ui.px(8), 0, Ui.px(8), Ui.px(10)) })
            store.art(a) { art ->
                base = art.color
                if (art.banner != null) {
                    img.layoutParams = FrameLayout.LayoutParams(-1, -1); img.scaleType = ImageView.ScaleType.CENTER_CROP; img.setImageDrawable(art.banner); name.visibility = View.GONE
                } else {
                    val s = tileH() * 52 / 100
                    img.layoutParams = FrameLayout.LayoutParams(s, s, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = tileH() * 14 / 100 }; img.setImageDrawable(art.icon)
                }
            }
        }
        if (grab) addView(Ui.text(context, "◀  Verschieben  ▶", 14, bold = true).apply { gravity = Gravity.CENTER; setBackgroundColor(Ui.accent); setPadding(0, Ui.px(4), 0, Ui.px(4)) }, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        setOnClickListener { if (moving != null) { moving = null; render() } else open(a) }
        setOnLongClickListener { appMenu(a, key == "fav"); true }
    }

    // ---- Apps ---------------------------------------------------------------------------------

    private fun appsPage(): View {
        val col = Ui.column(this).apply { setPadding(Ui.px(44), Ui.px(8), Ui.px(28), Ui.px(30)) }
        val installed = store.installedApps(showHidden)
        val chips = Ui.row(this).apply { setPadding(0, Ui.px(6), 0, Ui.px(10)) }
        fun chip(label: String, key: String, on: Boolean, run: () -> Unit) = chips.addView(Ui.button(this, label, 15) { run(); render(focus = true) }.apply {
            tag = "chip:$key"; radius = 20; base = if (on) Ui.accent else 0xFF1E1E24.toInt()
        }, Ui.lp(-2, -2, r = 8))
        chip("Alle", "all", filter == null) { filter = null }
        Category.entries.filter { c -> installed.any { it.category == c } }.forEach { c -> chip(c.label, c.name, filter == c) { filter = c } }
        if (store.hidden.isNotEmpty()) chip(if (showHidden) "Ausgeblendete verbergen" else "Ausgeblendete zeigen", "hidden", showHidden) { showHidden = !showHidden }
        col.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isFocusable = false; clipChildren = false; clipToPadding = false; addView(chips) })
        grid(col, installed.filter { filter == null || it.category == filter }, "app")
        val missing = store.apps.filter { !it.installed && it.pkg != Catalog.STREAM && it.pkg != Catalog.RETRO && (filter == null || it.category == filter) }
        if (missing.isNotEmpty()) {
            col.addView(Ui.text(this, "Verfügbare Streaming-Apps", 19, bold = true), Ui.lp(-1, -2, t = 16, b = 8))
            grid(col, missing, "get")
        }
        col.addView(Ui.button(this, "APK-Datei installieren …", 16) { settings.pickApk() }.apply { tag = "apk" }, Ui.lp(-2, -2, t = 18))
        return ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(col) }
    }

    private fun grid(col: LinearLayout, apps: List<AppEntry>, key: String) = apps.chunked(columns()).forEach { line ->
        col.addView(Ui.row(this).apply { line.forEach { addView(tile(it, key), Ui.lp(tileW(), tileH(), r = 16, t = 7, b = 7)) }; edges(this) })
    }

    fun open(a: AppEntry) {
        if (!a.installed) return install(a)
        store.recents = listOf(a.pkg) + store.recents.filter { it != a.pkg }
        val i = Intent(a.launch)
        if (a.pkg == Catalog.STREAM || a.pkg == Catalog.RETRO) i.putExtra("keys", keys.encode())
        go(i, failed = "${a.label} konnte nicht gestartet werden.")
    }

    private fun install(a: AppEntry) {
        val s = a.service ?: return
        if (s.pkg == Catalog.RETRO) return toast("RetroDMC fehlt. Es kommt über das DMC-WLAN-Update vom PC.")
        if (s.pkg == Catalog.STREAM) return toast("DMC Stream fehlt. Installiere DMC-Stream.apk über Apps, „APK-Datei installieren“.")
        val play = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${s.pkg}")).setPackage("com.android.vending")
        val items = mutableListOf<MenuItem>()
        if (packageManager.resolveActivity(play, 0) != null) items += MenuItem("Im Google Play Store öffnen") { go(play) }
        if (store.find(Catalog.STREAM)?.installed == true) items += MenuItem("Offizielle Webseite in DMC Stream öffnen") {
            go(Intent(Intent.ACTION_VIEW, Uri.parse(s.web)).setPackage(Catalog.STREAM).putExtra("keys", keys.encode()))
        }
        items += MenuItem("Offizielle Webseite im Browser öffnen") { go(Intent(Intent.ACTION_VIEW, Uri.parse(s.web))) }
        menu("${a.label} ist nicht installiert", items, "Installation nur aus offizieller Quelle. Ob die App auf der Switch vollständig läuft, hängt vom Anbieter ab.")
    }

    private fun appMenu(a: AppEntry, fav: Boolean) {
        val items = mutableListOf(MenuItem(if (a.installed) "Öffnen" else "Installieren") { open(a) })
        items += MenuItem(if (store.isFavorite(a)) "Aus Favoriten entfernen" else "Zu Favoriten hinzufügen") { store.toggleFavorite(a); render(focus = true) }
        if (fav || (tab == Tab.APPS && a.installed && filter == null && !showHidden)) items += MenuItem("Verschieben") {
            moving = a; movingFav = fav; render(focus = true); toast("Mit dem Steuerkreuz verschieben, mit A bestätigen.")
        }
        val hidden = a.pkg in store.hidden
        items += MenuItem(if (hidden) "Wieder einblenden" else "Ausblenden") {
            store.hidden = if (hidden) store.hidden - a.pkg else store.hidden + a.pkg; render(focus = true)
        }
        if (a.installed) {
            items += MenuItem("App-Info und Berechtigungen") { go(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}"))) }
            if (!a.system) items += MenuItem("Deinstallieren") { go(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}"))) }
        }
        menu(a.label, items)
    }

    // ---- Suche --------------------------------------------------------------------------------

    fun search() {
        val d = object : Dialog(this, android.R.style.Theme_Translucent_NoTitleBar) {
            override fun dispatchKeyEvent(e: KeyEvent) = translate(e, { super.dispatchKeyEvent(it) }) { a -> if (a == Action.BACK) dismiss(); a == Action.BACK }
        }
        val results = Ui.column(this).apply { setPadding(0, Ui.px(12), 0, Ui.px(20)) }
        val box = EditText(this).apply {
            hint = "Apps und Streaming-Dienste suchen"; setTextColor(Ui.TEXT); setHintTextColor(Ui.DIM); textSize = 1f
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.px(24).toFloat()); setSingleLine(); inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            background = Ui.round(0xFF1E1E24.toInt(), 16, 2, 0xFF50505A.toInt()); setPadding(Ui.px(24), Ui.px(14), Ui.px(24), Ui.px(14))
            setOnFocusChangeListener { v, f -> v.background = Ui.round(0xFF1E1E24.toInt(), 16, 3, if (f) Color.WHITE else 0xFF50505A.toInt()) }
        }
        fun fill() {
            results.removeAllViews()
            val q = box.text.toString().trim()
            val hits = (store.installedApps(true) + store.apps.filter { !it.installed }).filter { q.isEmpty() || it.label.contains(q, true) || it.category.label.contains(q, true) }
            if (hits.isEmpty()) results.addView(Ui.text(this, "Keine Treffer für „$q“", 18, Ui.DIM))
            hits.take(24).chunked(columns()).forEach { line ->
                results.addView(Ui.row(this).apply {
                    line.forEach { a -> addView(tile(a, "find").apply { setOnClickListener { d.dismiss(); open(a) } }, Ui.lp(tileW(), tileH(), r = 16, t = 7, b = 7)) }
                })
            }
        }
        box.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = fill()
        })
        box.setOnEditorActionListener { v, _, _ ->
            getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0); results.requestFocus(View.FOCUS_DOWN); true
        }
        fill()
        d.setContentView(Ui.column(this).apply {
            setBackgroundColor(0xF20A0A0C.toInt()); setPadding(Ui.px(44), Ui.px(36), Ui.px(28), 0)
            addView(box, Ui.lp(-1, -2, r = 16)); addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; isFocusable = false; addView(results) }, LinearLayout.LayoutParams(-1, 0, 1f))
        }, ViewGroup.LayoutParams(-1, -1))
        d.window?.apply { setLayout(-1, -1); setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) }
        d.show(); box.requestFocus()
    }

    // ---- Schnell- und Power-Menue ---------------------------------------------------------------

    fun quickMenu() {
        menu("Schnellmenü", listOf(
            MenuItem("Lautstärke") { settings.volume() },
            MenuItem("Helligkeit") { settings.brightness() },
            MenuItem("WLAN", status.network) { go(Intent(Settings.ACTION_WIFI_SETTINGS)) },
            MenuItem("Bluetooth", if (status.bluetooth) "Ein" else "Aus") { go(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
            MenuItem("Power-Menü") { powerMenu() },
        ))
    }

    fun powerMenu() {
        val privileged = checkSelfPermission(android.Manifest.permission.REBOOT) == android.content.pm.PackageManager.PERMISSION_GRANTED
        fun viaService(run: () -> Boolean) { if (!run()) askForPowerService() }
        val items = mutableListOf(MenuItem("Standby") { viaService(PowerService::standby) })
        if (privileged) {
            items += MenuItem("Neustart") { confirm("Jetzt neu starten?") { reboot(null) } }
            items += MenuItem("Herunterfahren") {
                confirm("Jetzt herunterfahren?") {
                    go(Intent("com.android.internal.intent.action.REQUEST_SHUTDOWN").putExtra("android.intent.extra.KEY_CONFIRM", false).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        } else items += MenuItem("Neustart / Herunterfahren", "Android-Menü") { viaService(PowerService::dialog) }
        items += MenuItem("Android-Einstellungen") { go(Intent(Settings.ACTION_SETTINGS)) }
        menu("Power-Menü", items, "Zu Hekate: Neustart wählen und dabei die Leiser-Taste gedrückt halten.")
    }

    private fun reboot(reason: String?) {
        runCatching { getSystemService(android.os.PowerManager::class.java).reboot(reason) }.onFailure { toast("Neustart wurde von Android abgelehnt.") }
    }

    private fun askForPowerService() {
        menu("Power-Menü einrichten", listOf(MenuItem("Bedienungshilfen öffnen") { go(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, MenuItem("Abbrechen") {}),
            "Android erlaubt Standby und das Power-Menü nur über einen freigegebenen Dienst. Schalte „DMC Power-Menü und Fernbedienung“ in den Bedienungshilfen ein. Der Dienst liest keine Bildschirminhalte.")
    }

    fun confirm(q: String, yes: () -> Unit) { menu(q, listOf(MenuItem("Abbrechen") {}, MenuItem("Ja") { yes() })) }

    /** Startet die erste verfuegbare Zielseite und meldet Fehler, statt still nichts zu tun. */
    fun go(vararg targets: Intent, failed: String = "Diese Funktion ist auf diesem Gerät nicht verfügbar.") {
        for (i in targets) try { startActivity(i); return } catch (_: android.content.ActivityNotFoundException) {} catch (e: SecurityException) { de.dmc.common.CrashLog.add(this, "Start abgelehnt: $i", e) }
        toast(failed)
    }

    @Deprecated("Plattform-API ohne AndroidX")
    override fun onActivityResult(q: Int, r: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(q, r, data)
        val u = data?.data ?: return
        if (r != RESULT_OK) return
        when (q) {
            SettingsPage.PICK_WALL -> {
                runCatching { contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
                store.mine.edit().putString("wall", u.toString()).apply(); restyle()
            }
            SettingsPage.PICK_PROFILE -> settings.importProfiles(u)
            SettingsPage.PICK_APK -> go(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }

    companion object {
        fun time(): String = SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date())
        fun date(): String = SimpleDateFormat("EEE, d. MMM", Locale.GERMANY).format(Date())
        val sdk get() = Build.VERSION.SDK_INT
    }
}
