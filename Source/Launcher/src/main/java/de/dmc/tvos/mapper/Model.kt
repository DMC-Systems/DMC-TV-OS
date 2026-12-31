package de.dmc.tvos.mapper

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

/** Controller-Hersteller, soweit er fuer Beschriftung und Tastenanordnung wichtig ist. */
enum class Family(val label: String) { NINTENDO("Nintendo"), PLAYSTATION("PlayStation"), XBOX("Xbox"), GENERIC("Standard") }

/**
 * Einheitliche Eingaben. Die vier Haupttasten heissen nach ihrer Lage (S unten, E rechts, W links, N oben),
 * damit ein Profil auf jedem Controller dieselbe Taste unter dem Daumen trifft.
 */
object In {
    const val LS = "LS"; const val RS = "RS"; const val DPAD = "DPAD"
    val FACE = listOf("S", "E", "W", "N")
    val DIRS = listOf("UP", "DOWN", "LEFT", "RIGHT")
    val BUTTONS = FACE + listOf("L1", "R1", "L2", "R2", "L3", "R3", "START", "SELECT") + DIRS
    val STICKS = listOf(LS, RS)
    fun trigger(i: String) = i == "L2" || i == "R2"
    fun button(i: String) = i in BUTTONS || Regex("K\\d{1,4}").matches(i)

    fun label(i: String, f: Family): String = when (i) {
        "" -> "Nicht belegt"
        LS -> "Linker Stick"; RS -> "Rechter Stick"; DPAD -> "Steuerkreuz"
        "UP" -> "Kreuz oben"; "DOWN" -> "Kreuz unten"; "LEFT" -> "Kreuz links"; "RIGHT" -> "Kreuz rechts"
        else -> short(i, f)
    }
    /** Kurze Beschriftung wie auf dem Controller aufgedruckt. */
    fun short(i: String, f: Family): String {
        val n = BUTTONS.indexOf(i)
        if (n in 0..11) return when (f) {
            Family.NINTENDO -> listOf("B", "A", "Y", "X", "L", "R", "ZL", "ZR", "L3", "R3", "+", "−")
            Family.PLAYSTATION -> listOf("✕", "○", "□", "△", "L1", "R1", "L2", "R2", "L3", "R3", "Options", "Share")
            Family.XBOX -> listOf("A", "B", "X", "Y", "LB", "RB", "LT", "RT", "L3", "R3", "Menü", "Ansicht")
            Family.GENERIC -> listOf("A", "B", "X", "Y", "L1", "R1", "L2", "R2", "L3", "R3", "Start", "Select")
        }[n]
        return when (i) { "UP" -> "▲"; "DOWN" -> "▼"; "LEFT" -> "◀"; "RIGHT" -> "▶"; LS -> "LS"; RS -> "RS"; DPAD -> "✚"; "" -> "?"; else -> i.replace("K", "Taste ") }
    }
}

enum class Kind(val label: String) { BUTTON("Button"), STICK("Analogstick"), DPAD("Steuerkreuz"), SWIPE("Wischgeste"), CAMERA("Kamera") }

/** Abweichung fuer ein bestimmtes Controller-Modell. null = Wert des Profils gilt. */
data class Alt(val input: String? = null, val dz: Float? = null, val sens: Float? = null)

/**
 * Ein Mapping-Element. x, y sind Anteile der Bildflaeche (0..1), Groessen und Radien Anteile der Bildhoehe.
 * Damit gelten sie im Handheld- und im Dock-Modus unveraendert.
 */
data class El(
    val kind: Kind, val input: String, val x: Float, val y: Float,
    val size: Float = .12f, val radius: Float = .16f, val dz: Float = .12f, val sens: Float = 1f, val curve: Float = 1f,
    val invX: Boolean = false, val invY: Boolean = false, val thr: Float = .35f,
    /** STICK: Richtung beim Loslassen halten. SWIPE: am Ziel halten. DPAD: vier einzelne Tasten. CAMERA: am Rand stehen bleiben. */
    val opt: Boolean = false,
    val x2: Float = x, val y2: Float = y, val ms: Int = 120,
    val alt: Map<String, Alt> = emptyMap(),
) {
    fun input(pad: String?) = alt[pad]?.input ?: input
    fun dz(pad: String?) = alt[pad]?.dz ?: dz
    fun sens(pad: String?) = alt[pad]?.sens ?: sens

    /** Begrenzt alle Werte, auch bei importierten Dateien. null = unbrauchbar. */
    fun checked(): El? {
        val nums = listOf(x, y, x2, y2, size, radius, dz, sens, curve, thr)
        if (nums.any { it.isNaN() || it.isInfinite() } || !valid(input)) return null
        return copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f), x2 = x2.coerceIn(0f, 1f), y2 = y2.coerceIn(0f, 1f), size = size.coerceIn(.04f, .5f), radius = radius.coerceIn(.03f, .6f),
            dz = dz.coerceIn(0f, .6f), sens = sens.coerceIn(.1f, 5f), curve = curve.coerceIn(.5f, 3f), thr = thr.coerceIn(.05f, .95f), ms = ms.coerceIn(30, 1000),
            alt = alt.entries.filter { (it.value.input == null || valid(it.value.input!!)) && it.key.length <= 16 }.take(12).associate { (k, a) -> k to Alt(a.input, a.dz?.takeIf { !it.isNaN() }?.coerceIn(0f, .6f), a.sens?.takeIf { !it.isNaN() }?.coerceIn(.1f, 5f)) })
    }
    private fun valid(i: String) = i.isEmpty() || when (kind) { Kind.BUTTON, Kind.SWIPE -> In.button(i); Kind.STICK, Kind.CAMERA -> i in In.STICKS; Kind.DPAD -> i == In.DPAD || i in In.STICKS }

    fun json() = JSONObject().apply {
        put("kind", kind.name); put("input", input); f("x", x); f("y", y); f("size", size); f("radius", radius); f("deadzone", dz); f("sens", sens); f("curve", curve)
        put("invX", invX); put("invY", invY); f("threshold", thr); put("option", opt); f("x2", x2); f("y2", y2); put("ms", ms)
        if (alt.isNotEmpty()) put("controllers", JSONObject().also { o -> alt.forEach { (k, a) ->
            o.put(k, JSONObject().apply { a.input?.let { put("input", it) }; a.dz?.let { f("deadzone", it) }; a.sens?.let { f("sens", it) } })
        } })
    }
    private fun JSONObject.f(k: String, v: Float) { put(k, Math.round(v * 100000) / 100000.0) }

    companion object {
        fun of(o: JSONObject): El? {
            val kind = Kind.entries.firstOrNull { it.name == o.optString("kind") } ?: return null
            val d = El(kind, "", .5f, .5f)
            fun JSONObject.f(k: String, v: Float) = optDouble(k, v.toDouble()).toFloat()
            val x = o.f("x", .5f); val y = o.f("y", .5f)
            val alt = o.optJSONObject("controllers")?.let { c -> c.keys().asSequence().mapNotNull { k -> c.optJSONObject(k)?.let { a ->
                k to Alt(if (a.has("input")) a.optString("input") else null, if (a.has("deadzone")) a.f("deadzone", 0f) else null, if (a.has("sens")) a.f("sens", 1f) else null) } }.toMap() } ?: emptyMap()
            return El(kind, o.optString("input"), x, y, o.f("size", d.size), o.f("radius", d.radius), o.f("deadzone", d.dz), o.f("sens", d.sens), o.f("curve", d.curve),
                o.optBoolean("invX"), o.optBoolean("invY"), o.f("threshold", d.thr), o.optBoolean("option"), o.f("x2", x), o.f("y2", y), o.optInt("ms", d.ms), alt).checked()
        }
    }
}

enum class Fit(val label: String) { ANCHOR("An den Rändern ausrichten"), STRETCH("Mitstrecken"), BOX("Schwarze Ränder (Seitenverhältnis beibehalten)") }

data class Profile(
    val id: String, val name: String, val app: String, val w: Int, val h: Int, val els: List<El> = emptyList(),
    val fit: Fit = Fit.ANCHOR, val note: String = "",
) {
    val portrait get() = h > w
    val aspect get() = w.toFloat() / h
    fun json() = JSONObject().put("id", id).put("name", name).put("app", app).put("orientation", if (portrait) "portrait" else "landscape")
        .put("width", w).put("height", h).put("fit", fit.name).put("note", note).put("elements", JSONArray().also { a -> els.forEach { a.put(it.json()) } })

    companion object {
        const val MAX_ELS = 48
        fun newId() = UUID.randomUUID().toString()
        fun name(s: String) = s.filter { !it.isISOControl() }.trim().take(40).ifEmpty { "Profil" }
        fun of(o: JSONObject): Profile? {
            val a = o.optJSONArray("elements") ?: return null
            val els = (0 until minOf(a.length(), MAX_ELS)).mapNotNull { i -> a.optJSONObject(i)?.let(El::of) }
            val w = o.optInt("width", 1280); val h = o.optInt("height", 720); if (w !in 100..10000 || h !in 100..10000) return null
            val id = o.optString("id").takeIf { Regex("[0-9a-f-]{36}").matches(it) } ?: newId()
            val app = o.optString("app").takeIf { Regex("[A-Za-z0-9_.]{0,200}").matches(it) } ?: ""
            return Profile(id, name(o.optString("name")), app, w, h, els, Fit.entries.firstOrNull { it.name == o.optString("fit") } ?: Fit.ANCHOR, o.optString("note").take(300))
        }

        private const val FORMAT = "dmc-gamemapper"
        fun export(l: List<Profile>): String = JSONObject().put("format", FORMAT).put("version", 1).put("profiles", JSONArray().also { a -> l.forEach { a.put(it.json()) } }).toString(2)
        /** Liest eine Exportdatei. Fremde oder beschaedigte Dateien ergeben eine leere Liste. */
        fun import(s: String): List<Profile> = runCatching {
            val o = JSONObject(s); if (o.optString("format") != FORMAT) return emptyList()
            val a = o.getJSONArray("profiles"); (0 until minOf(a.length(), 100)).mapNotNull { i -> a.optJSONObject(i)?.let(::of) }
        }.getOrDefault(emptyList())
    }
}

/** Rechnet Profilpositionen in Bildschirmpixel um: andere Aufloesung, anderes Seitenverhaeltnis, schwarze Raender. */
class Geo(p: Profile, val sw: Int, val sh: Int) {
    private val pa = p.aspect; private val fit = p.fit
    private val left: Float; private val top: Float; private val w: Float
    /** Hoehe der Bildflaeche; Bezug fuer Groessen und Radien. */
    val h: Float
    init {
        val sa = sw.toFloat() / sh
        if (fit == Fit.BOX) { if (sa > pa) { h = sh.toFloat(); w = h * pa } else { w = sw.toFloat(); h = w / pa }; left = (sw - w) / 2; top = (sh - h) / 2 }
        else { w = sw.toFloat(); h = sh.toFloat(); left = 0f; top = 0f }
    }
    private val same = fit != Fit.ANCHOR || abs(w / h - pa) < .01f * pa
    /** false: Profil gehoert zur anderen Bildschirmausrichtung. */
    val usable = p.portrait == (sh > sw)
    fun x(u: Float): Float = left + if (same) u * w else when {
        u < 1 / 3f -> u * pa * h
        u > 2 / 3f -> w - (1 - u) * pa * h
        else -> w / 2 + (u - .5f) * pa * h
    }
    fun y(v: Float) = top + v * h
    fun u(px: Float) = ((px - left) / w).coerceIn(0f, 1f)
    fun v(py: Float) = ((py - top) / h).coerceIn(0f, 1f)

    companion object {
        /** Uebertraegt ein Profil auf den aktuellen Bildschirm, damit der Editor ohne Verzerrung arbeitet. */
        fun rebase(p: Profile, sw: Int, sh: Int): Profile {
            val g = Geo(p, sw, sh); if (p.fit == Fit.BOX || !g.usable) return p
            return p.copy(w = sw, h = sh, els = p.els.map { it.copy(x = g.x(it.x) / sw, y = g.y(it.y) / sh, x2 = g.x(it.x2) / sw, y2 = g.y(it.y2) / sh).checked()!! })
        }
    }
}
