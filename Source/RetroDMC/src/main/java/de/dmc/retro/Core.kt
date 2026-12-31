package de.dmc.retro

import android.view.Surface

/** Verbindung zur Laufzeit in retro.cpp. [run] laeuft auf einem eigenen Thread bis zum Spielende. */
object Core {
    interface Listener { fun message(s: String, ms: Int); fun rumble(port: Int, strong: Int, weak: Int); fun ready(states: Boolean, disks: Int) }
    var listener: Listener? = null
    init { System.loadLibrary("retrodmc"); init() }
    @JvmStatic external fun init()
    @JvmStatic external fun run(core: String, game: String, memory: Boolean, sys: String, save: String, assets: String, sram: String, opts: Array<String>, state: String?): String?
    @JvmStatic external fun surface(s: Surface?, hz: Float)
    @JvmStatic external fun input(port: Int, buttons: Int, lx: Int, ly: Int, rx: Int, ry: Int, l2: Int, r2: Int)
    @JvmStatic external fun touch(x: Float, y: Float, down: Boolean)
    @JvmStatic external fun pause(p: Boolean)
    @JvmStatic external fun quit()
    @JvmStatic external fun video(shader: Int, aspect: Int, integer: Boolean, vsync: Int, speed: Int, skip: Int, volume: Int, limit: Int)
    @JvmStatic external fun save(p: String): Int
    @JvmStatic external fun load(p: String): Int
    @JvmStatic external fun reset(): Int
    @JvmStatic external fun flush(): Int
    @JvmStatic external fun redraw(): Int
    @JvmStatic external fun diskSet(i: Int): Int
    @JvmStatic external fun diskGet(): Int
    @JvmStatic external fun shot(): IntArray?
    @JvmStatic external fun stats(): DoubleArray
    @JvmStatic external fun options(): Array<ByteArray>
    @JvmStatic external fun option(k: String, v: String)
    @JvmStatic fun onMessage(b: ByteArray, ms: Int) { listener?.message(String(b), ms) }
    @JvmStatic fun onRumble(p: Int, s: Int, w: Int) { listener?.rumble(p, s, w) }
    @JvmStatic fun onReady(s: Boolean, d: Int) { listener?.ready(s, d) }
    class Opt(val key: String, val group: String, val label: String, val info: String, val value: String, val def: String, val values: List<Pair<String, String>>)
    fun opts() = options().map { String(it).split('\u001f') }.filter { it.size >= 8 }.map { f -> Opt(f[0], f[1], f[2], f[3], f[4], f[5], f.drop(6).chunked(2).filter { it.size == 2 }.map { it[0] to it[1] }) }
}
