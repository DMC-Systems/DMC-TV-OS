package de.dmc.stream

import org.junit.Assert.*
import org.junit.Test

class StreamTest {
    @Test fun filterRegeln() {
        val f = HostFilter(sequenceOf("# Kommentar", "ads.example", "||tracker.net^", "||nur-drittanbieter.com^\$third-party", "0.0.0.0 hosts.org", "@@||erlaubt.de^", "||pfad.de/ads^"))
        assertTrue(f.blocked("ads.example")); assertTrue(f.blocked("a.b.tracker.net")); assertTrue(f.blocked("hosts.org"))
        assertFalse(f.blocked("nottracker.net")); assertFalse(f.blocked("erlaubt.de")); assertFalse(f.blocked("nur-drittanbieter.com")); assertFalse(f.blocked("pfad.de")); assertFalse(f.blocked(null))
    }
    @Test fun adressen() {
        assertEquals("https://zdf.de", Address.fromInput(" zdf.de ")); assertEquals("http://192.168.1.5:8096", Address.fromInput("192.168.1.5:8096"))
        assertEquals("https://duckduckgo.com/?q=gute+filme", Address.fromInput("gute filme")); assertNull(Address.fromInput("javascript:alert(1)")); assertNull(Address.fromInput("file:///etc/passwd"))
        assertNull(Address.fromInput("")); assertFalse(Address.valid("ftp://x.de")); assertFalse(Address.valid("https://")); assertTrue(Address.valid("https://www.ardmediathek.de/filme"))
    }
}
