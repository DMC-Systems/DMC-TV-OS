package de.dmc.retro.smb

import java.io.File

/** Startet die Netzwerkfreigabe von RetroDMC auf dem PC, nur auf 127.0.0.1. Argumente: Ordner Port Sekunden */
fun main(a: Array<String>) {
    val md4 = Crypt.md4(ByteArray(0)).joinToString("") { "%02x".format(it) }; check(md4 == "31d6cfe0d16ae931b73c59d7e0c089c0") { md4 }
    val root = File(a[0]).apply { mkdirs() }
    val s = SmbServer(root, "RetroDMC", "RETRODMC", "retro", "Test-1234", a[1].toInt(), object : SmbServer.Events { override fun error(what: String, e: Throwable) { println("FEHLER $what"); e.printStackTrace() }; override fun changed(f: File) { println("geaendert ${f.name}") } }, "127.0.0.1")
    s.start(); println("bereit"); System.out.flush(); Thread.sleep(a[2].toLong() * 1000); s.stop(); System.exit(0)
}
