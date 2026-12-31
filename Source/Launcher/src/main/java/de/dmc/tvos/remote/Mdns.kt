package de.dmc.tvos.remote

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import kotlin.concurrent.thread

/** Beantwortet im lokalen Netz nur die Frage nach der IPv4-Adresse von [name] (mDNS, RFC 6762). */
class Mdns(private val name: String, private val ip: Inet4Address, private val iface: NetworkInterface, private val port: Int = 5353) {
    private var socket: MulticastSocket? = null

    @Throws(IOException::class) fun start() {
        val s = MulticastSocket(null as java.net.SocketAddress?).apply { reuseAddress = true; bind(InetSocketAddress(this@Mdns.port)); networkInterface = iface; timeToLive = 255; joinGroup(InetSocketAddress(GROUP, this@Mdns.port), iface) }
        socket = s
        thread(name = "dmc-mdns", isDaemon = true) {
            val b = ByteArray(1500)
            try {
                val hello = answer(name, ip, 0, null)
                repeat(2) { s.send(DatagramPacket(hello, hello.size, GROUP, port)) }
                while (true) {
                    val p = DatagramPacket(b, b.size); s.receive(p)
                    if (!RemoteServer.local(p.address)) continue
                    val q = question(b, p.length, name) ?: continue
                    // Einfache Resolver fragen von einem anderen Port und erwarten eine direkte Antwort.
                    val legacy = p.port != port
                    val a = answer(name, ip, if (legacy) q.id else 0, if (legacy) q.raw else null)
                    if (legacy || q.unicast) s.send(DatagramPacket(a, a.size, p.address, p.port)) else s.send(DatagramPacket(a, a.size, GROUP, port))
                }
            } catch (_: IOException) {}
        }
    }

    fun stop() { socket?.close(); socket = null }

    class Question(val id: Int, val unicast: Boolean, val raw: ByteArray)

    companion object {
        val GROUP: InetAddress = InetAddress.getByAddress(byteArrayOf(224.toByte(), 0, 0, 251.toByte()))

        private fun label(name: String) = ByteArrayOutputStream().apply { name.split(".").forEach { write(it.length); write(it.toByteArray()) }; write(0) }.toByteArray()

        /** Liefert die passende A- oder ANY-Frage aus einem DNS-Paket, sonst null. */
        fun question(b: ByteArray, len: Int, name: String): Question? {
            fun u8(i: Int) = b[i].toInt() and 255
            fun u16(i: Int) = u8(i) shl 8 or u8(i + 1)
            if (len < 12 || u8(2) and 0x80 != 0) return null
            var i = 12
            repeat(u16(4).coerceAtMost(32)) {
                val start = i; val parts = ArrayList<String>(); var end = -1; var hops = 0
                while (true) {
                    if (i >= len) return null
                    val n = u8(i)
                    if (n and 0xC0 == 0xC0) { if (i + 1 >= len || ++hops > 8) return null; if (end < 0) end = i + 2; i = u16(i) and 0x3FFF; continue }
                    if (n == 0) { i++; break }
                    if (n > 63 || i + 1 + n > len) return null
                    parts += String(b, i + 1, n); i += n + 1
                }
                if (end >= 0) i = end
                if (i + 4 > len) return null
                val type = u16(i); val cls = u16(i + 2); i += 4
                if ((type == 1 || type == 255) && cls and 0x7FFF == 1 && parts.joinToString(".").equals(name, true)) return Question(u16(0), cls and 0x8000 != 0, label(name) + byteArrayOf(0, type.toByte(), 0, 1))
                if (i <= start && end < 0) return null
            }
            return null
        }

        fun answer(name: String, ip: Inet4Address, id: Int, question: ByteArray?): ByteArray {
            val o = ByteArrayOutputStream()
            o.write(byteArrayOf((id shr 8).toByte(), id.toByte(), 0x84.toByte(), 0, 0, if (question == null) 0 else 1, 0, 1, 0, 0, 0, 0))
            question?.let(o::write)
            o.write(label(name)); o.write(byteArrayOf(0, 1, if (question == null) 0x80.toByte() else 0, 1, 0, 0, 0, 120, 0, 4)); o.write(ip.address)
            return o.toByteArray()
        }
    }
}
