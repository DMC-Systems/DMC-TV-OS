package de.dmc.tvos

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.view.View
import de.dmc.common.CrashLog
import de.dmc.common.Ui

/** Ein Benutzer der DMC-Oberflaeche. */
class Person(val id: String, val name: String, val face: Int, val color: Int)

/**
 * Profile der DMC-Oberflaeche: eigene Favoriten, Reihenfolge, Zuletzt-Liste, ausgeblendete Apps und eigenes Design.
 * Apps, Anmeldungen und Geraeteeinstellungen gelten fuer alle. Die Profile sind kein Zugriffsschutz.
 * Das Hauptprofil benutzt die bisherige Datei "dmc", damit vorhandene Einstellungen ohne Umzug erhalten bleiben.
 */
object Profiles {
    const val MAIN = "1"
    const val MAX = 6
    const val BOOT_ONLY = -1
    val COLORS = listOf(Ui.RED, 0xFF2D6CDF.toInt(), 0xFF2E9E5B.toInt(), 0xFFE08A1E.toInt(), 0xFF8A4FD3.toInt(), 0xFF1797A6.toInt())

    /** true, solange die Frage "Wer schaut?" noch offen ist. */
    @Volatile var pending = false
    /** Steigt bei jeder Aenderung, damit sich der Startbildschirm neu aufbaut. */
    @Volatile var stamp = 0; private set
    private var registered = false
    private var offAt = 0L

    private fun device(c: Context) = c.getSharedPreferences("dmc", Context.MODE_PRIVATE)
    private fun file(id: String) = if (id == MAIN) "dmc" else "profile_$id"
    private fun prefs(c: Context, id: String): SharedPreferences = c.getSharedPreferences(file(id), Context.MODE_PRIVATE)
    /** Einstellungen des aktiven Profils. */
    fun prefs(c: Context) = prefs(c, current(c))

    fun ids(c: Context) = parse(device(c).getString("profiles", null))
    fun parse(s: String?) = listOf(MAIN) + s.orEmpty().split(",").filter { it.isNotEmpty() && it != MAIN && it.all(Char::isDigit) }.distinct().take(MAX - 1)
    fun current(c: Context) = device(c).getString("profile", MAIN)!!.let { if (it in ids(c)) it else MAIN }
    fun get(c: Context, id: String) = prefs(c, id).let { Person(id, it.getString("name", null) ?: if (id == MAIN) "DMC" else "Profil $id", it.getInt("face", 0), it.getInt("faceColor", COLORS[0])) }
    fun all(c: Context) = ids(c).map { get(c, it) }

    fun select(c: Context, id: String) { device(c).edit().putString("profile", id).apply(); pending = false; stamp++ }

    /** Kleinste freie Nummer oder null, wenn die Grenze erreicht ist. */
    fun nextId(used: List<String>) = (2..MAX).map(Int::toString).firstOrNull { it !in used }

    fun save(c: Context, p: Person) {
        if (p.id !in ids(c)) device(c).edit().putString("profiles", (ids(c) + p.id).joinToString(",")).apply()
        prefs(c, p.id).edit().putString("name", p.name).putInt("face", p.face).putInt("faceColor", p.color).apply(); stamp++
    }

    fun delete(c: Context, id: String) {
        if (id == MAIN) return
        val e = device(c).edit().putString("profiles", (ids(c) - id).joinToString(","))
        if (current(c) == id) e.putString("profile", MAIN)
        e.apply(); c.deleteSharedPreferences(file(id)); stamp++
    }

    // ---- Einschalten und Aufwecken -----------------------------------------------------------------

    /** Minuten Standby, nach denen gefragt wird; 0 = immer, [BOOT_ONLY] = nur nach dem Einschalten. */
    fun askAfter(c: Context) = device(c).getInt("askAfter", 5)
    fun askAfter(c: Context, v: Int) = device(c).edit().putInt("askAfter", v).apply()
    fun due(after: Int, offMs: Long) = after != BOOT_ONLY && offMs >= after * 60_000L

    fun choose(c: Context) = Intent(c, ProfileActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    fun edit(c: Context, id: String) = choose(c).putExtra("edit", id)

    /** Ueberspringt den Wisch-Bildschirm ohne Code. Ein gesetzter Code bleibt immer wirksam. */
    fun skipSwipe(c: Context) {
        val k = c.getSystemService(KeyguardManager::class.java)
        if (k.isKeyguardLocked && !k.isKeyguardSecure) runCatching { c.startActivity(Intent(c, de.dmc.tvos.remote.WakeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
    }

    /** Einmal je Prozess; aufgerufen vom Startbildschirm und vom DMC-Systemdienst. */
    fun watch(any: Context) {
        if (registered) return
        registered = true
        val c = any.applicationContext
        val r = object : BroadcastReceiver() {
            override fun onReceive(x: Context, i: Intent) {
                if (i.action == Intent.ACTION_SCREEN_OFF) { offAt = SystemClock.elapsedRealtime(); return }
                if (offAt != 0L && due(askAfter(c), SystemClock.elapsedRealtime() - offAt)) pending = true
                offAt = 0L
                runCatching { if (pending) c.startActivity(choose(c)) else skipSwipe(c) }
                    .onFailure { CrashLog.add(c, "Profilauswahl nach dem Aufwecken", it) }
            }
        }
        val f = IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) }
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED) else @SuppressLint("UnspecifiedRegisterReceiverFlag") c.registerReceiver(r, f)
    }
}

/** Selbst gezeichnetes Profilbild: Anfangsbuchstabe oder eine von fuenf Figuren auf farbigem Grund. */
class AvatarView(c: Context, var person: Person) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        c.drawColor(person.color)
        val s = minOf(width, height) / 100f
        c.translate((width - 100 * s) / 2, (height - 100 * s) / 2); c.scale(s, s)
        val bg = person.color
        fun white() { p.style = Paint.Style.FILL; p.color = Color.WHITE }
        fun ink() { p.style = Paint.Style.FILL; p.color = bg }
        fun eyes(y: Float, r: Float = 5f) { ink(); c.drawCircle(39f, y, r, p); c.drawCircle(61f, y, r, p) }
        white()
        when (person.face) {
            1 -> { // Roboter
                c.drawRoundRect(24f, 34f, 76f, 78f, 10f, 10f, p); c.drawRect(48f, 22f, 52f, 36f, p); c.drawCircle(50f, 20f, 5f, p)
                c.drawRoundRect(15f, 47f, 21f, 65f, 3f, 3f, p); c.drawRoundRect(79f, 47f, 85f, 65f, 3f, 3f, p)
                eyes(51f, 6f); c.drawRoundRect(36f, 65f, 64f, 70f, 2f, 2f, p)
            }
            2 -> { // Katze
                c.drawPath(Path().apply { moveTo(25f, 52f); lineTo(25f, 20f); lineTo(46f, 36f); lineTo(54f, 36f); lineTo(75f, 20f); lineTo(75f, 52f); close() }, p)
                c.drawOval(22f, 32f, 78f, 80f, p); eyes(54f)
                c.drawPath(Path().apply { moveTo(45f, 63f); lineTo(55f, 63f); lineTo(50f, 69f); close() }, p)
            }
            3 -> { // Geist
                c.drawPath(Path().apply {
                    moveTo(26f, 80f); lineTo(26f, 45f); arcTo(26f, 20f, 74f, 68f, 180f, 180f, false); lineTo(74f, 80f)
                    lineTo(66f, 72f); lineTo(58f, 80f); lineTo(50f, 72f); lineTo(42f, 80f); lineTo(34f, 72f); close()
                }, p); eyes(46f, 6f)
            }
            4 -> { // Gamepad
                c.drawRoundRect(16f, 34f, 84f, 66f, 16f, 16f, p); c.drawCircle(27f, 62f, 11f, p); c.drawCircle(73f, 62f, 11f, p)
                ink(); c.drawRect(26f, 46f, 42f, 51f, p); c.drawRect(31.5f, 40.5f, 36.5f, 56.5f, p); c.drawCircle(62f, 52f, 4f, p); c.drawCircle(71f, 44f, 4f, p)
            }
            5 -> { // Stern
                c.drawPath(Path().apply {
                    for (i in 0 until 10) { val r = if (i % 2 == 0) 34.0 else 15.0; val a = Math.PI * i / 5 - Math.PI / 2; val x = (50 + r * Math.cos(a)).toFloat(); val y = (52 + r * Math.sin(a)).toFloat(); if (i == 0) moveTo(x, y) else lineTo(x, y) }
                    close()
                }, p)
            }
            else -> {
                p.textAlign = Paint.Align.CENTER; p.textSize = 54f; p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                c.drawText(person.name.trim().take(1).uppercase(), 50f, 50f - (p.ascent() + p.descent()) / 2, p)
            }
        }
    }
    companion object { const val FACES = 6 }
}
