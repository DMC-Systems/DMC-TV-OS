package de.dmc.retro.smb

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** NTLMv2-Anmeldung der Server-Seite samt SPNEGO-Huelle. Aeltere Verfahren (LM, NTLMv1) und Gaeste werden abgelehnt. */
internal object Crypt {
    fun hmac(alg: String, key: ByteArray, vararg d: ByteArray): ByteArray = Mac.getInstance(alg).run { init(SecretKeySpec(key, alg)); d.forEach { update(it) }; doFinal() }
    fun rc4(key: ByteArray, d: ByteArray): ByteArray { val s = IntArray(256) { it }; var j = 0; for (i in 0..255) { j = (j + s[i] + (key[i % key.size].toInt() and 255)) and 255; val t = s[i]; s[i] = s[j]; s[j] = t }; var a = 0; var b = 0; return ByteArray(d.size) { a = (a + 1) and 255; b = (b + s[a]) and 255; val t = s[a]; s[a] = s[b]; s[b] = t; (d[it].toInt() xor s[(s[a] + s[b]) and 255]).toByte() } }
    /** Wird nur fuer den NTLM-Kennwortwert gebraucht, Java bringt MD4 nicht mit. */
    fun md4(m: ByteArray): ByteArray {
        val n = (m.size + 8) / 64 * 64 + 64; val p = m.copyOf(n); p[m.size] = 0x80.toByte(); val bits = m.size * 8L; for (i in 0..7) p[n - 8 + i] = (bits ushr (8 * i)).toByte()
        var a = 0x67452301; var b = 0xefcdab89.toInt(); var c = 0x98badcfe.toInt(); var d = 0x10325476
        for (o in 0 until n step 64) {
            val x = IntArray(16) { (p[o + it * 4].toInt() and 255) or ((p[o + it * 4 + 1].toInt() and 255) shl 8) or ((p[o + it * 4 + 2].toInt() and 255) shl 16) or ((p[o + it * 4 + 3].toInt() and 255) shl 24) }; val a0 = a; val b0 = b; val c0 = c; val d0 = d
            fun r(f: Int, k: Int, s: Int, add: Int) { val t = (a + f + x[k] + add).rotateLeft(s); a = d; d = c; c = b; b = t }
            val s1 = intArrayOf(3, 7, 11, 19); val s2 = intArrayOf(3, 5, 9, 13); val s3 = intArrayOf(3, 9, 11, 15); val k3 = intArrayOf(0, 8, 4, 12, 2, 10, 6, 14, 1, 9, 5, 13, 3, 11, 7, 15)
            for (i in 0..15) r((b and c) or (b.inv() and d), i, s1[i % 4], 0); for (i in 0..15) r((b and c) or (b and d) or (c and d), i / 4 + i % 4 * 4, s2[i % 4], 0x5a827999); for (i in 0..15) r(b xor c xor d, k3[i], s3[i % 4], 0x6ed9eba1)
            a += a0; b += b0; c += c0; d += d0
        }
        return ByteArray(16) { (intArrayOf(a, b, c, d)[it / 4] ushr (it % 4 * 8)).toByte() }
    }
    fun utf16(s: String) = s.toByteArray(Charsets.UTF_16LE)
    fun random(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
}

/** Eine laufende Anmeldung. [step] nimmt das Paket des Clients und liefert die Antwort. */
internal class Ntlm(private val host: String, private val user: String, private val pass: String) {
    val key = ByteArray(16); var done = false; private set; var failed = false; private set
    private val challenge = Crypt.random(8); private var t1 = ByteArray(0); private var t2 = ByteArray(0); private var wrapped = false

    fun step(b: ByteArray): ByteArray {
        val i = find(b); if (i < 0) { failed = true; return ByteArray(0) }; wrapped = wrapped || i > 0; val m = b.copyOfRange(i, b.size)
        return when (le32(m, 8)) {
            1 -> { t1 = if (i > 0) m.copyOf(octets(b, i)) else m; t2 = type2(le32(m, 12)); if (wrapped) wrap(t2, 1) else t2 }
            3 -> { if (check(if (i > 0) m.copyOf(octets(b, i)) else m)) { done = true; if (wrapped) wrap(null, 0) else ByteArray(0) } else { failed = true; ByteArray(0) } }
            else -> { failed = true; ByteArray(0) }
        }
    }
    private fun find(b: ByteArray): Int { val s = "NTLMSSP\u0000".toByteArray(); for (i in 0..b.size - s.size) if (s.indices.all { b[i + it] == s[it] }) return i; return -1 }
    /** Laenge des umgebenden OCTET STRING, damit der Pruefwert (MIC) genau ueber die Nachricht geht. */
    private fun octets(b: ByteArray, i: Int): Int { for (k in 1..5) { val p = i - k; if (p < 1) break; if (b[p - 1 + 0].toInt() == 4) { val f = b[p].toInt() and 255; if (f < 128 && k == 1) return minOf(f, b.size - i); if (f > 128 && f - 128 == k - 1) { var n = 0; for (q in 1 until k) n = n shl 8 or (b[p + q].toInt() and 255); return minOf(n, b.size - i) } } }; return b.size - i }

    private fun type2(client: Int): ByteArray {
        val name = Crypt.utf16(host.uppercase()); val o = Out(); fun av(id: Int, v: ByteArray) { o.u16(id); o.u16(v.size); o.raw(v) }
        av(2, name); av(1, name); av(4, Crypt.utf16(host)); av(3, Crypt.utf16(host)); val t = Out(); t.u64(filetime(System.currentTimeMillis())); av(7, t.bytes()); av(0, ByteArray(0)); val info = o.bytes()
        // Unicode, Signieren, NTLM, erweiterte Sicherheit, TargetInfo, 128 Bit, Schluesselaustausch
        val flags = 0x00000001 or 0x00000004 or 0x00000010 or 0x00000200 or 0x00008000 or 0x00020000 or 0x00080000 or 0x00800000 or 0x02000000 or 0x20000000 or 0x40000000 or 0x80000000.toInt(); val f = flags and (client or 0x00820000 or 0x00000200 or 0x00000005 or 0x00080000)
        return Out().apply { raw("NTLMSSP\u0000".toByteArray()); u32(2); u16(name.size); u16(name.size); u32(56); u32(f); raw(challenge); u64(0); u16(info.size); u16(info.size); u32(56 + name.size); raw(byteArrayOf(10, 0, 0, 0, 0, 0, 0, 15)); raw(name); raw(info) }.bytes()
    }
    private fun check(m: ByteArray): Boolean {
        fun field(at: Int): ByteArray { val n = le16(m, at); val o = le32(m, at + 4); return if (n == 0) ByteArray(0) else m.copyOfRange(o, o + n) }
        val nt = field(20); val dom = field(28); val u = field(36); val sk = field(52); val flags = le32(m, 60); val name = String(u, Charsets.UTF_16LE); if (nt.size < 44 || !name.equals(user, true)) return false
        val own = Crypt.hmac("HmacMD5", Crypt.md4(Crypt.utf16(pass)), Crypt.utf16(name.uppercase()), dom); val blob = nt.copyOfRange(16, nt.size); val proof = Crypt.hmac("HmacMD5", own, challenge, blob); if (!MessageDigest.isEqual(proof, nt.copyOf(16))) return false
        val base = Crypt.hmac("HmacMD5", own, proof); val k = if (flags and 0x40000000 != 0 && sk.size == 16) Crypt.rc4(base, sk) else base; k.copyInto(key)
        // MIC pruefen, wenn der Client ihn ankuendigt: So faellt ein veraenderter Verbindungsaufbau auf.
        var p = 28; var mic = false; while (p + 4 <= blob.size) { val id = le16(blob, p); val n = le16(blob, p + 2); if (id == 0) break; if (id == 6 && n == 4) mic = le32(blob, p + 4) and 2 != 0; p += 4 + n }
        if (mic && m.size >= 88) { val z = m.copyOf(); for (i in 72 until 88) z[i] = 0; if (!MessageDigest.isEqual(Crypt.hmac("HmacMD5", k, t1, t2, z), m.copyOfRange(72, 88))) return false }
        return true
    }

    companion object {
        private val OID = byteArrayOf(6, 10, 43, 6, 1, 4, 1, 0x82.toByte(), 0x37, 2, 2, 10)
        private fun der(tag: Int, vararg v: ByteArray): ByteArray { val n = v.sumOf { it.size }; val l = when { n < 128 -> byteArrayOf(n.toByte()); n < 256 -> byteArrayOf(0x81.toByte(), n.toByte()); else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte()) }; return byteArrayOf(tag.toByte()) + l + v.fold(ByteArray(0)) { a, b -> a + b } }
        /** Erstes Angebot des Servers: nur NTLM. */
        fun offer() = der(0x60, byteArrayOf(6, 6, 43, 6, 1, 5, 5, 2), der(0xa0, der(0x30, der(0xa0, der(0x30, OID)))))
        private fun wrap(t: ByteArray?, state: Int): ByteArray = if (t == null) der(0xa1, der(0x30, der(0xa0, der(10, byteArrayOf(state.toByte()))))) else der(0xa1, der(0x30, der(0xa0, der(10, byteArrayOf(state.toByte()))), der(0xa1, OID), der(0xa2, der(4, t))))
    }
}

internal fun le16(b: ByteArray, i: Int) = (b[i].toInt() and 255) or ((b[i + 1].toInt() and 255) shl 8)
internal fun le32(b: ByteArray, i: Int) = le16(b, i) or (le16(b, i + 2) shl 16)
internal fun le64(b: ByteArray, i: Int) = (le32(b, i).toLong() and 0xffffffffL) or (le32(b, i + 4).toLong() shl 32)
internal fun filetime(ms: Long) = if (ms <= 0) 0 else (ms + 11644473600000L) * 10000
internal fun unixtime(f: Long) = f / 10000 - 11644473600000L

/** Schreibpuffer in kleiner Bytefolge. */
internal class Out(n: Int = 256) {
    private var b = ByteArray(n); var size = 0; private set
    private fun need(n: Int) { if (size + n > b.size) b = b.copyOf(maxOf(b.size * 2, size + n)) }
    fun u8(v: Int): Out { need(1); b[size++] = v.toByte(); return this }
    fun u16(v: Int) = u8(v).u8(v shr 8)
    fun u32(v: Int) = u16(v).u16(v shr 16)
    fun u64(v: Long) = u32(v.toInt()).u32((v shr 32).toInt())
    fun raw(v: ByteArray, o: Int = 0, n: Int = v.size): Out { need(n); System.arraycopy(v, o, b, size, n); size += n; return this }
    fun zero(n: Int): Out { need(n); b.fill(0, size, size + n); size += n; return this }
    fun align(n: Int, base: Int = 0): Out { while ((size - base) % n != 0) u8(0); return this }
    fun set32(at: Int, v: Int) { for (i in 0..3) b[at + i] = (v shr (8 * i)).toByte() }
    fun set16(at: Int, v: Int) { b[at] = v.toByte(); b[at + 1] = (v shr 8).toByte() }
    fun bytes() = b.copyOf(size)
}
