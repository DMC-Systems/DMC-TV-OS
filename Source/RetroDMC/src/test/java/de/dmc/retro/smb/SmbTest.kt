package de.dmc.retro.smb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.net.Socket

class SmbTest {
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    /** Vergleichswerte aus RFC 1320 und der NTLM-Beschreibung von Microsoft (MS-NLMP 4.2). */
    @Test fun krypto() {
        assertEquals("31d6cfe0d16ae931b73c59d7e0c089c0", hex(Crypt.md4(ByteArray(0)))); assertEquals("a448017aaf21d8525fc10ae87aa6729d", hex(Crypt.md4("abc".toByteArray())))
        assertEquals("a4f49c406510bdcab6824ee7c30fd852", hex(Crypt.md4(Crypt.utf16("Password")))); assertEquals("bbf316e8d940af0ad3", hex(Crypt.rc4("Key".toByteArray(), "Plaintext".toByteArray())))
    }
    @Test fun nurHeimnetz() { for (a in listOf("192.168.1.5", "192.168.178.50", "172.20.0.3", "127.0.0.1")) assertTrue(a, SmbServer.local(InetAddress.getByName(a))); for (a in listOf("8.8.8.8", "172.40.0.1", "2001:db8::1")) assertFalse(a, SmbServer.local(InetAddress.getByName(a))) }
    @Test fun zeit() { val t = 1766676684000L; assertEquals(t, unixtime(filetime(t))) }

    private fun server(run: (Int, File) -> Unit) { val d = File.createTempFile("smb", "").apply { delete(); mkdirs() }; val p = java.net.ServerSocket(0).use { it.localPort }; val s = SmbServer(d, "RetroDMC", "TEST", "retro", "geheim", p, bind = "127.0.0.1"); s.start(); try { run(p, d) } finally { s.stop(); d.deleteRecursively() } }
    private fun talk(s: Socket, m: ByteArray): ByteArray { s.getOutputStream().write(byteArrayOf(0, 0, (m.size shr 8).toByte(), m.size.toByte()) + m); val i = java.io.DataInputStream(s.getInputStream()); val n = i.readInt(); return ByteArray(n).also { i.readFully(it) } }
    private fun head(cmd: Int, msg: Long, session: Long = 0, tree: Int = 0) = Out().u32(0x424d53fe).u16(64).u16(1).u32(0).u16(cmd).u16(1).u32(0).u32(0).u64(msg).u32(0).u32(tree).u64(session).zero(16)
    private fun negotiate(s: Socket) = talk(s, head(0, 0).u16(36).u16(1).u16(1).u16(0).u32(0).zero(16).u64(0).u16(0x210).bytes())
    /** Ohne Anmeldung darf keine Anfrage an Dateien kommen. */
    @Test fun ohneAnmeldungGesperrt() = server { p, _ -> Socket("127.0.0.1", p).use { s -> val n = negotiate(s); assertEquals(0, le32(n, 8)); assertEquals(0x210, le16(n, 68)); assertEquals(3, le16(n, 66)); val r = talk(s, head(5, 1, 77, 1).u16(57).zero(60).bytes()); assertEquals(0xC0000203.toInt(), le32(r, 8)) } }
    /** Muell und falsche Laengen duerfen den Server nicht beenden. */
    @Test fun muell() = server { p, _ -> val r = java.util.Random(5); repeat(60) { runCatching { Socket("127.0.0.1", p).use { s -> s.soTimeout = 300; if (it % 2 == 0) negotiate(s); val b = ByteArray(80 + r.nextInt(300)).also(r::nextBytes); if (it % 3 != 0) head(r.nextInt(19), 1).bytes().copyInto(b); s.getOutputStream().write(byteArrayOf(0, 0, (b.size shr 8).toByte(), b.size.toByte()) + b); s.getInputStream().read() } } }; Socket("127.0.0.1", p).use { assertEquals(0, le32(negotiate(it), 8)) } }
    @Test fun freigabeliste() { val o = Rpc.answer(byteArrayOf(5, 0, 0, 3, 16, 0, 0, 0, 24, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 15, 0), "RetroDMC", "TEST"); assertTrue(String(o, Charsets.UTF_16LE).contains("RetroDMC") || hex(o).contains(hex(Crypt.utf16("RetroDMC")))); assertArrayEquals(byteArrayOf(5, 0, 2), o.copyOf(3)) }
}
