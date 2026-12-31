package de.dmc.tvos.mapper

import android.net.LocalSocket
import android.net.LocalSocketAddress
import kotlin.math.abs

/** Verbindung zum Touch-Dienst dmc_touchd aus dem System-Add-on. Bricht sie ab, laesst der Dienst alle Finger los. */
class TouchLink {
    private var socket: LocalSocket? = null
    var version = 0; private set
    val connected get() = socket != null

    fun connect(): Boolean {
        if (socket != null) return true
        val s = LocalSocket(LocalSocket.SOCKET_SEQPACKET)
        return runCatching {
            s.connect(LocalSocketAddress(NAME, LocalSocketAddress.Namespace.ABSTRACT)); s.soTimeout = 500
            s.outputStream.write(byteArrayOf('H'.code.toByte()))
            val b = ByteArray(8); val n = s.inputStream.read(b)
            check(n == 3 && b[0] == 'H'.code.toByte()); version = b[1].toInt(); socket = s
        }.onFailure { runCatching { s.close() } }.isSuccess
    }

    fun close() { runCatching { socket?.close() }; socket = null }

    /** Schaltet den Mausmodus des Joy-Con-Dienstes aus. Er leitet sonst rechten Stick und ZR an eine virtuelle Maus um, deren Klick laufende Beruehrungen abbricht. */
    fun mouse(off: Boolean) { if (version >= 2) runCatching { socket?.outputStream?.write(byteArrayOf('M'.code.toByte(), if (off) 1 else 0)) }.onFailure { close() } }

    /** x und y als Anteil 0..1 des Touch-Geraets. false: Verbindung verloren. */
    fun send(l: List<Finger>): Boolean {
        val s = socket ?: return false
        return runCatching {
            for (part in l.chunked(10)) {
                val b = ByteArray(2 + part.size * 6); b[0] = 'F'.code.toByte(); b[1] = part.size.toByte()
                part.forEachIndexed { i, f ->
                    val o = 2 + i * 6; val x = (f.x * RANGE + .5f).toInt().coerceIn(0, RANGE); val y = (f.y * RANGE + .5f).toInt().coerceIn(0, RANGE)
                    b[o] = f.slot.toByte(); b[o + 1] = if (f.down) 1 else 0; b[o + 2] = x.toByte(); b[o + 3] = (x shr 8).toByte(); b[o + 4] = y.toByte(); b[o + 5] = (y shr 8).toByte()
                }
                s.outputStream.write(b)
            }
        }.onFailure { close() }.isSuccess
    }

    companion object { const val NAME = "dmc_gamemapper"; const val DEVICE = "DMC GameMapper Touch"; const val RANGE = 32767 }
}

/** Lage des Touch-Geraets zum Bildschirm: Drehung, Spiegelung und Raender. Wird gemessen statt angenommen. */
class Align(private val swap: Boolean, private val kx: Float, private val ox: Float, private val ky: Float, private val oy: Float) {
    /** Bildschirm (0..1) -> Touch-Geraet (0..1). */
    fun device(u: Float, v: Float): Pair<Float, Float> { val a = if (swap) v else u; val b = if (swap) u else v; return kx * a + ox to ky * b + oy }
    fun encode() = "$swap;$kx;$ox;$ky;$oy"
    override fun toString(): String {
        val l = listOfNotNull("gedreht".takeIf { swap }, "gespiegelt".takeIf { kx < 0 || ky < 0 }, "mit Rand".takeIf { abs(abs(kx) - 1) > .02f || abs(abs(ky) - 1) > .02f })
        return l.joinToString(", ").ifEmpty { "deckungsgleich" }
    }

    companion object {
        fun decode(s: String?): Align? { val p = s?.split(";") ?: return null; val n = p.drop(1).mapNotNull { it.toFloatOrNull() }; return if (p.size == 5 && n.size == 4) Align(p[0] == "true", n[0], n[1], n[2], n[3]) else null }
        /** Drei Pruefpunkte im Touch-Geraet. Zwei bestimmen die Lage, der dritte schliesst Verwechslungen aus. */
        val PROBES = listOf(.30f to .24f, .62f to .40f, .42f to .74f)
        /** Sucht die Lage, die alle gemessenen Bildschirmpunkte erklaert. */
        fun find(seen: List<Pair<Float, Float>>): Align? {
            if (seen.size != PROBES.size) return null
            for (swap in listOf(false, true)) {
                fun a(i: Int) = if (swap) seen[i].second else seen[i].first
                fun b(i: Int) = if (swap) seen[i].first else seen[i].second
                if (abs(a(1) - a(0)) < .05f || abs(b(2) - b(0)) < .05f) continue
                val kx = (PROBES[1].first - PROBES[0].first) / (a(1) - a(0)); val ky = (PROBES[2].second - PROBES[0].second) / (b(2) - b(0))
                if (abs(kx) !in .4f..2.5f || abs(ky) !in .4f..2.5f) continue
                val r = Align(swap, kx, PROBES[0].first - kx * a(0), ky, PROBES[0].second - ky * b(0))
                if (seen.indices.all { i -> val d = r.device(seen[i].first, seen[i].second); abs(d.first - PROBES[i].first) < .015f && abs(d.second - PROBES[i].second) < .015f }) return r
            }
            return null
        }
    }
}
