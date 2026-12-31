package de.dmc.tvos

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.util.concurrent.Executors

class AppEntry(val pkg: String, val label: String, val launch: Intent?, val category: Category, val service: Service?, val system: Boolean) {
    val installed get() = launch != null
}

class Art(val icon: Drawable?, val banner: Drawable?, val color: Int)

/** Einstellungen, Reihenfolgen und installierte Apps. */
class Store(private val c: Context) {
    val prefs = c.getSharedPreferences("dmc", Context.MODE_PRIVATE)
    /** Einstellungen des aktiven Profils; [prefs] gilt fuer das ganze Geraet. */
    val mine get() = Profiles.prefs(c)
    private val io = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val art = LruCache<String, Art>(80)
    var apps: List<AppEntry> = emptyList(); private set

    private fun list(k: String) = mine.getString(k, "").orEmpty().split(",").filter { it.isNotEmpty() }
    private fun save(k: String, v: List<String>) = mine.edit().putString(k, v.joinToString(",")).apply()

    var favorites: List<String>
        get() = if (mine.contains("fav")) list("fav") else listOf("com.netflix.mediaclient", "com.google.android.youtube", "com.disney.disneyplus", "com.spotify.music", "com.crunchyroll.crunchyroid")
        set(v) = save("fav", v)
    var hidden: List<String> get() = list("hidden"); set(v) = save("hidden", v)
    var recents: List<String> get() = list("recent"); set(v) = save("recent", v.take(12))
    var order: List<String> get() = list("order"); set(v) = save("order", v)

    fun find(pkg: String) = apps.firstOrNull { it.pkg == pkg } ?: Catalog.of(pkg)?.let { s -> apps.firstOrNull { it.service === s } }
    fun favoriteApps() = favorites.mapNotNull(::find).distinct()
    fun recentApps() = recents.mapNotNull(::find).filter { it.installed && it.pkg !in hidden }
    fun installedApps(withHidden: Boolean = false): List<AppEntry> {
        val o = order.withIndex().associate { it.value to it.index }
        return apps.filter { it.installed && (withHidden || it.pkg !in hidden) }
            .sortedWith(compareBy<AppEntry> { o[it.pkg] ?: Int.MAX_VALUE }.thenBy { it.label.lowercase() })
    }
    fun services(cat: Category) = Catalog.services.filter { it.category == cat }.mapNotNull { find(it.pkg) }.filter { it.pkg !in hidden }

    fun isFavorite(a: AppEntry) = favoriteApps().any { it.pkg == a.pkg }
    fun toggleFavorite(a: AppEntry) {
        val now = favoriteApps().map { it.pkg }
        favorites = if (a.pkg in now) now - a.pkg else now + a.pkg
    }
    /** Verschiebt eine App um eine Position in der angezeigten Liste. */
    fun move(a: AppEntry, by: Int, inFavorites: Boolean) {
        val l = (if (inFavorites) favoriteApps() else installedApps()).map { it.pkg }.toMutableList()
        val i = l.indexOf(a.pkg); val j = i + by
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i))
        if (inFavorites) favorites = l else order = l
    }

    fun reload(done: () -> Unit) = io.execute {
        val pm = c.packageManager
        val found = LinkedHashMap<String, AppEntry>()
        for (cat in listOf(Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER)) {
            for (r in pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0)) {
                val i = r.activityInfo
                if (i.packageName == c.packageName || i.packageName in found) continue
                val s = Catalog.of(i.packageName)
                val launch = Intent(Intent.ACTION_MAIN).addCategory(cat).setClassName(i.packageName, i.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                found[i.packageName] = AppEntry(i.packageName, r.loadLabel(pm).toString(), launch, s?.category ?: guess(i.applicationInfo), s,
                    i.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0)
            }
        }
        val missing = Catalog.services.filter { s -> found.values.none { it.service === s } }
            .map { AppEntry(it.pkg, it.name, null, it.category, it, false) }
        val all = found.values + missing
        ui.post { apps = all; done() }
    }

    private fun guess(i: ApplicationInfo) = when (i.category) {
        ApplicationInfo.CATEGORY_GAME -> Category.GAMES
        ApplicationInfo.CATEGORY_VIDEO -> Category.VIDEO
        ApplicationInfo.CATEGORY_AUDIO -> Category.MUSIC
        else -> Category.OTHER
    }

    fun forget(pkg: String) { art.remove(pkg) }

    fun art(a: AppEntry, done: (Art) -> Unit) {
        art[a.pkg]?.let { done(it); return }
        io.execute {
            val pm = c.packageManager
            val icon = try { pm.getApplicationIcon(a.pkg) } catch (_: PackageManager.NameNotFoundException) { null }
            val banner = try { a.launch?.let { pm.getActivityBanner(it) } ?: pm.getApplicationBanner(a.pkg) } catch (_: PackageManager.NameNotFoundException) { null }
            val v = Art(icon, banner, icon?.let(::tone) ?: 0xFF24242B.toInt())
            ui.post { art.put(a.pkg, v); done(v) }
        }
    }

    /** Dunkle, zum Icon passende Kachelfarbe. */
    private fun tone(d: Drawable): Int {
        val b = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 24, 24); d.draw(Canvas(b))
        var best = 0f; val hsv = FloatArray(3); var hue = 0f; var sat = 0f
        for (y in 0 until 24 step 2) for (x in 0 until 24 step 2) {
            val p = b.getPixel(x, y); if (Color.alpha(p) < 200) continue
            Color.colorToHSV(p, hsv)
            if (hsv[1] * hsv[2] > best) { best = hsv[1] * hsv[2]; hue = hsv[0]; sat = hsv[1] }
        }
        b.recycle()
        return if (best < .25f) 0xFF2A2A32.toInt() else Color.HSVToColor(floatArrayOf(hue, sat * .75f, .30f))
    }
}
