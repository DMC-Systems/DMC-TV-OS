package de.dmc.tvos.mapper

import org.junit.Assert.*
import org.junit.Test

class MapperTest {
    private val log = ArrayList<List<Finger>>()
    private val down = HashMap<Int, Pair<Float, Float>>()
    private val e = Engine { l -> log += l; l.forEach { if (it.down) down[it.slot] = it.x to it.y else down -= it.slot } }
    private fun profile(vararg l: El, w: Int = 1280, h: Int = 720, fit: Fit = Fit.ANCHOR) = Profile(Profile.newId(), "Test", "a.b", w, h, l.toList(), fit)
    private fun start(vararg l: El, pad: Pad = Pad()) { val p = profile(*l); e.start(p, Geo(p, 1280, 720), pad) }
    private fun near(a: Float, b: Float, d: Float = 1f) = assertEquals(a, b, d)

    @Test fun dreiFingerGleichzeitig() {
        start(El(Kind.STICK, "LS", .15f, .7f), El(Kind.STICK, "RS", .85f, .7f), El(Kind.BUTTON, "R1", .5f, .9f))
        e.update(Pad(lx = 1f), 0); e.update(Pad(lx = 1f, ry = -1f), 10); e.update(Pad(lx = 1f, ry = -1f, keys = setOf("R1")), 20)
        assertEquals(3, down.size); assertEquals(3, down.keys.toSet().size)
        assertTrue(down.values.any { it.first > .15f * 1280 + 100 }); assertTrue(down.values.any { it.second < .7f * 720 - 100 }); assertTrue(down.values.contains(.5f * 1280 to .9f * 720))
        // Ein Finger geht, die anderen bleiben liegen
        e.update(Pad(lx = 1f, ry = -1f), 100); assertEquals(2, down.size); e.update(Pad(), 200); assertTrue(down.isEmpty()); assertFalse(e.touching)
    }
    @Test fun stickSetztInDerMitteAnUndLoestSichInDerRuhelage() {
        start(El(Kind.STICK, "LS", .5f, .5f, radius = .2f, dz = .1f))
        e.update(Pad(lx = .05f), 0); assertTrue(log.isEmpty())
        e.update(Pad(lx = 1f), 5); assertEquals(Finger(0, true, 640f, 360f), log[0][0]); near(640f + 144f, log[1][0].x)
        e.update(Pad(lx = .7071f, ly = .7071f), 10); near(640f + 101.8f, down[0]!!.first); near(360f + 101.8f, down[0]!!.second)
        e.update(Pad(), 50); assertTrue(down.isEmpty())
    }
    @Test fun invertierungUndEmpfindlichkeitJeController() {
        start(El(Kind.STICK, "LS", .5f, .5f, radius = .1f, dz = 0f, sens = .5f, invX = true, alt = mapOf("057e:2009" to Alt(input = "RS", sens = 1f))))
        e.update(Pad(lx = 1f), 0); near(640f - 36f, down[0]!!.first); e.update(Pad(), 50)
        e.update(Pad(lx = 1f, id = "057e:2009"), 60); assertTrue(down.isEmpty()); e.update(Pad(rx = 1f, id = "057e:2009"), 70); near(640f - 72f, down[0]!!.first)
    }
    @Test fun kurzerDruckBleibtLangGenugLiegen() {
        start(El(Kind.BUTTON, "S", .5f, .5f)); e.update(Pad(keys = setOf("S")), 0); assertTrue(e.update(Pad(), 5) > 0); assertEquals(1, down.size); e.update(Pad(), 40); assertTrue(down.isEmpty())
    }
    @Test fun triggerSchwelle() {
        start(El(Kind.BUTTON, "R2", .5f, .5f, thr = .5f)); e.update(Pad(r2 = .4f), 0); assertTrue(down.isEmpty()); e.update(Pad(r2 = .51f), 10); assertEquals(1, down.size)
        e.update(Pad(r2 = .47f), 60); assertEquals(1, down.size); e.update(Pad(r2 = .4f), 70); assertTrue(down.isEmpty())
    }
    @Test fun gehalteneTasteBeimAktivierenWirktErstNachLoslassen() {
        start(El(Kind.BUTTON, "S", .5f, .5f), pad = Pad(keys = setOf("S"))); e.update(Pad(keys = setOf("S")), 0); assertTrue(down.isEmpty()); e.update(Pad(), 10); e.update(Pad(keys = setOf("S")), 20); assertEquals(1, down.size)
    }
    @Test fun stopLaesstAllesLos() {
        start(El(Kind.STICK, "LS", .2f, .5f), El(Kind.BUTTON, "S", .5f, .5f), El(Kind.DPAD, "DPAD", .7f, .5f, opt = true), El(Kind.CAMERA, "RS", .8f, .3f), El(Kind.SWIPE, "N", .4f, .4f, x2 = .6f, y2 = .4f))
        e.update(Pad(lx = 1f, rx = 1f, keys = setOf("S", "UP", "LEFT", "N")), 0); assertEquals(6, down.size); e.stop(); assertTrue(down.isEmpty()); assertFalse(e.touching); assertEquals(0L, e.update(Pad(lx = 1f), 10)); assertTrue(down.isEmpty())
    }
    @Test fun steuerkreuz() {
        start(El(Kind.DPAD, "DPAD", .5f, .5f, radius = .1f)); e.update(Pad(keys = setOf("UP", "RIGHT")), 0); assertEquals(1, down.size); near(640f + 50.9f, down[0]!!.first); near(360f - 50.9f, down[0]!!.second); e.update(Pad(), 50); assertTrue(down.isEmpty())
        start(El(Kind.DPAD, "DPAD", .5f, .5f, radius = .1f, opt = true)); e.update(Pad(keys = setOf("UP", "RIGHT")), 100); assertEquals(setOf(712f to 360f, 640f to 288f), down.values.toSet())
    }
    @Test fun wischenGenauEinmalProDruck() {
        start(El(Kind.SWIPE, "N", .25f, .5f, x2 = .75f, y2 = .5f, ms = 100)); val on = Pad(keys = setOf("N"))
        e.update(on, 0); near(320f, down[0]!!.first); e.update(on, 50); near(640f, down[0]!!.first); e.update(on, 100); near(960f, down[0]!!.first); e.update(on, 110); assertTrue(down.isEmpty())
        e.update(on, 200); assertTrue(down.isEmpty()); e.update(Pad(), 210); e.update(on, 220); assertEquals(1, down.size)
    }
    @Test fun kameraFasstAmRandNach() {
        start(El(Kind.CAMERA, "RS", .5f, .5f, radius = .1f, dz = .1f)); var ups = 0; var t = 0L
        repeat(100) { assertTrue(e.update(Pad(rx = 1f), t) > 0); t += 8; down[0]?.let { assertTrue(it.first in 560f..720f) } }
        ups = log.flatten().count { !it.down }; assertTrue("$ups", ups in 5..20); e.update(Pad(), t + 50); assertTrue(down.isEmpty())
    }
    @Test fun zielrichtungBleibtBeimZurueckfedern() {
        val a = El(Kind.STICK, "RS", .5f, .5f, radius = .2f, dz = .1f, opt = true)
        start(a); e.update(Pad(rx = 1f), 0); e.update(Pad(rx = .6f), 100); e.update(Pad(rx = .25f), 120); e.update(Pad(), 135); near(784f, log.last().last().x); assertTrue(down.isEmpty())
        // langsam zur Mitte ziehen bewegt den Finger mit
        start(a); var t = 1000L; for (v in listOf(1f, .8f, .8f, .5f, .5f, .3f, .3f)) { e.update(Pad(rx = v), t); t += 80 }; assertTrue(down[0]!!.first < 640 + 50)
    }
    @Test fun mehrAlsZehnFingerSindUngefaehrlich() {
        val k = In.BUTTONS.filter { !In.trigger(it) }; start(*k.map { El(Kind.BUTTON, it, .5f, .5f) }.toTypedArray()); e.update(Pad(keys = k.toSet()), 0); assertEquals(10, down.size); e.update(Pad(), 50); assertTrue(down.isEmpty())
    }

    // ---- Bildschirm ------------------------------------------------------------------------------------------------
    @Test fun gleichesBildInHandheldUndDock() {
        val p = profile(El(Kind.BUTTON, "S", .85f, .7f)); val a = Geo(p, 1280, 720); val b = Geo(p, 1920, 1080); near(a.x(.85f) * 1.5f, b.x(.85f)); near(a.y(.7f) * 1.5f, b.y(.7f)); near(a.h * 1.5f, b.h)
    }
    @Test fun andereSeitenverhaeltnisse() {
        val p = profile(); val wide = Geo(p, 2400, 1080) // Abstand zum Rand bleibt in Hoehen gemessen gleich
        near(.1f * 1920, wide.x(.1f)); near(2400 - .1f * 1920, wide.x(.9f)); near(1200f, wide.x(.5f))
        val box = Geo(p.copy(fit = Fit.BOX), 2400, 1080); near(240f, box.x(0f)); near(2160f, box.x(1f)); val tall = Geo(p.copy(fit = Fit.BOX), 1600, 1200); near(150f, tall.y(0f)); near(900f, tall.h); near(.25f, box.u(box.x(.25f)), .001f)
        assertFalse(Geo(p, 720, 1280).usable); val r = Geo.rebase(profile(El(Kind.BUTTON, "S", .9f, .5f)), 2400, 1080); near(wide.x(.9f), Geo(r, 2400, 1080).x(r.els[0].x), 1.5f)
    }
    @Test fun lageDesTouchGeraets() {
        // gemessener Bildschirmpunkt = Geraetepunkt nach Tausch, Spiegelung und Rand
        for (s in listOf(false, true)) for (x in listOf(false, true)) for (y in listOf(false, true)) for (k in listOf(1f, 4 / 3f)) {
            fun screen(d: Pair<Float, Float>): Pair<Float, Float> { val a = .5f + (d.first - .5f) * (if (x) -k else k); val b = if (y) 1 - d.second else d.second; return if (s) b to a else a to b }
            val f = Align.find(Align.PROBES.map(::screen))!!
            assertEquals(f.encode(), Align.decode(f.encode())!!.encode()); assertNull(Align.decode("x;1;2"))
            for (d in listOf(.2f to .7f, .5f to .5f, .8f to .1f)) { val p = screen(d); val r = f.device(p.first, p.second); near(d.first, r.first, .002f); near(d.second, r.second, .002f) }
        }
        assertNull(Align.find(listOf(.5f to .5f, .5f to .5f, .5f to .5f))); assertNull(Align.find(emptyList()))
    }

    // ---- Profile -------------------------------------------------------------------------------------------------------
    @Test fun exportUndImport() {
        val p = profile(El(Kind.STICK, "LS", .15f, .7f, alt = mapOf("054c:0ce6" to Alt(sens = 2f))), El(Kind.SWIPE, "K188", .2f, .3f, x2 = .4f, y2 = .5f, ms = 300)).copy(name = "Ähm \"x\"", note = "n")
        assertEquals(listOf(p), Profile.import(Profile.export(listOf(p))))
    }
    @Test fun kaputteDateienWerdenAbgewiesen() {
        for (s in listOf("", "{}", "[1]", "{\"format\":\"dmc-gamemapper\"}", "{\"format\":\"x\",\"profiles\":[]}")) assertTrue(Profile.import(s).isEmpty())
        val bad = """{"format":"dmc-gamemapper","profiles":[{"id":"../../x","name":"a","app":"x/../y","elements":[{"kind":"BUTTON","input":"rm -rf","x":0,"y":0},{"kind":"BUTTON","input":"S","x":9,"y":-3,"size":1e9},{"kind":"Q"},5]}]}"""
        val p = Profile.import(bad).single(); assertTrue(Regex("[0-9a-f-]{36}").matches(p.id)); assertEquals("", p.app); val x = p.els.single(); assertEquals(1f, x.x); assertEquals(0f, x.y); assertEquals(.5f, x.size)
    }
    @Test fun vorlageIstGueltig() { val p = Profile.import(java.io.File("src/main/assets/gamemapper/brawlstars.json").readText()).single(); assertEquals(5, p.els.size); assertEquals("com.supercell.brawlstars", p.app); assertTrue(p.note.startsWith("Ungetestete")) }

    // ---- Tastenkombinationen ----------------------------------------------------------------------------------------------
    private fun Hotkeys.tap(k: String, t: Long, len: Long = 80): Hotkeys.Hit? { down(k, t); return up(k, t + len) }
    @Test fun dreimalDruecken() {
        val h = Hotkeys(); assertNull(h.tap("R3", 0)); assertNull(h.tap("R3", 200)); assertEquals(Hotkeys.Hit.EDITOR, h.tap("R3", 400)); assertNull(h.tap("R3", 600))
        h.reset(); h.tap("L3", 0); h.tap("L3", 200); assertEquals(Hotkeys.Hit.TOGGLE, h.tap("L3", 400))
    }
    @Test fun keinVersehentlichesAusloesen() {
        val h = Hotkeys(); h.tap("R3", 0); h.tap("R3", 200); assertNull("Pause", h.tap("R3", 900))
        h.reset(); h.tap("R3", 0); h.tap("S", 100); h.tap("R3", 200); assertNull("andere Taste", h.tap("R3", 350))
        h.reset(); h.tap("R3", 0); h.tap("R3", 200); assertNull("langer Druck", h.tap("R3", 400, 500))
        h.reset(); h.down("S", 0); h.tap("R3", 10); h.tap("R3", 200); assertNull("waehrend S gehalten wird", h.tap("R3", 400))
    }
    @Test fun beideHalten() {
        val h = Hotkeys(); h.down("L3", 0); assertEquals(0L, h.due(0)); h.down("R3", 100); assertEquals(2000L, h.due(100)); assertNull(h.check(1500)); assertEquals(Hotkeys.Hit.PROFILES, h.check(2100)); assertNull(h.check(2200)); assertNull(h.up("L3", 2300)); assertNull(h.up("R3", 2300))
        assertNull(h.tap("R3", 2400)); h.tap("R3", 2600); assertEquals(Hotkeys.Hit.EDITOR, h.tap("R3", 2800))
        val g = Hotkeys(HotkeyConfig(editor = "", a = "")); repeat(5) { assertNull(g.tap("R3", it * 200L)) }; g.down("L3", 5000); g.down("R3", 5000); assertEquals(0L, g.due(5000))
    }
    @Test fun kalibrierung() { val c = Calib(floatArrayOf(.1f, 0f, 0f, 0f), floatArrayOf(.8f, 1f, 1f, 1f), .08f); assertEquals(c, Calib.decode(c.encode())); near(0f, c.apply(0, .1f), .001f); near(1f, c.apply(0, .9f), .001f); assertEquals(Calib(), Calib.decode("Unsinn")) }
}
