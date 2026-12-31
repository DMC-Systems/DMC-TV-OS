package de.dmc.tvos.remote

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

class Device(val id: String, val name: String, val hash: String, val added: Long, var seen: Long)

/**
 * Kopplung per sechsstelligem Code und dauerhaft gespeicherte Geraete. Gespeichert wird nur der Hash des Schluessels.
 * Ein Code gilt nur, solange er am Fernseher angezeigt wird, und wird nach fuenf Fehlversuchen ersetzt.
 */
class Pairing(stored: String?, private val now: () -> Long = System::currentTimeMillis, private val save: (String) -> Unit) {
    sealed interface Result { class Ok(val device: Device, val token: String) : Result; class Wrong(val left: Int) : Result; class Locked(val seconds: Long) : Result; object Expired : Result }

    private val random = SecureRandom()
    private val list = ArrayList<Device>()
    private var code = ""
    private var until = 0L
    private var fails = 0
    private var rounds = 0
    private var lockedUntil = 0L

    init {
        runCatching { JSONArray(stored ?: "[]") }.getOrDefault(JSONArray()).let { a ->
            for (i in 0 until a.length()) a.getJSONObject(i).let { list += Device(it.getString("id"), it.getString("name"), it.getString("hash"), it.getLong("added"), it.getLong("seen")) }
        }
    }

    @get:Synchronized val devices get() = list.sortedByDescending { it.seen }

    /** Code fuer die Anzeige am Fernseher; verlaengert die Gueltigkeit. */
    @Synchronized fun show(): String { if (code.isEmpty() || now() > until) renew(); until = now() + TTL; return code }
    @Synchronized fun renew(): String { code = "%06d".format(random.nextInt(1_000_000)); until = now() + TTL; fails = 0; return code }
    @Synchronized fun hide() { code = "" }

    @Synchronized fun pair(pin: String, name: String): Result {
        val t = now()
        if (t < lockedUntil) return Result.Locked((lockedUntil - t + 999) / 1000)
        if (code.isEmpty() || t > until) return Result.Expired
        if (!same(pin, code)) {
            if (++fails < TRIES) return Result.Wrong(TRIES - fails)
            lockedUntil = t + (30_000L shl rounds.coerceAtMost(5)); rounds++; renew()
            return Result.Locked((lockedUntil - t) / 1000)
        }
        rounds = 0; renew()
        val token = hex(ByteArray(32).also(random::nextBytes))
        val d = Device(hex(ByteArray(6).also(random::nextBytes)), clean(name), sha(token), t, t)
        while (list.size >= MAX) list.remove(list.minByOrNull { it.seen })
        list += d; store()
        return Result.Ok(d, token)
    }

    @Synchronized fun login(token: String): Device? {
        if (token.length != 64) return null
        val h = sha(token); val d = list.firstOrNull { same(it.hash, h) } ?: return null
        d.seen = now(); store(); return d
    }

    @Synchronized fun remove(id: String) { if (list.removeAll { it.id == id }) store() }

    private fun store() = save(JSONArray(list.map { JSONObject().put("id", it.id).put("name", it.name).put("hash", it.hash).put("added", it.added).put("seen", it.seen) }).toString())

    companion object {
        const val TTL = 5 * 60_000L; const val TRIES = 5; const val MAX = 16
        private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
        fun sha(s: String) = hex(MessageDigest.getInstance("SHA-256").digest(s.toByteArray()))
        private fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
        fun clean(s: String) = s.filter { it.isLetterOrDigit() || it in " .-_()+" }.trim().take(32).ifEmpty { "Smartphone" }
    }
}
