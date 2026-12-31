package de.dmc.tvos.remote

/** QR-Code Version 3, Fehlerkorrektur M, Byte-Modus: 29 x 29 Felder, bis 42 Zeichen. Genuegt fuer lokale Adressen. */
object Qr {
    const val SIZE = 29
    private const val DATA = 44
    private const val EC = 26

    fun encode(text: String): Array<BooleanArray> {
        val t = text.toByteArray(); require(t.size <= 42) { "QR-Text zu lang" }
        val bits = ArrayList<Boolean>()
        fun put(v: Int, n: Int) { for (i in n - 1 downTo 0) bits += v shr i and 1 == 1 }
        put(4, 4); put(t.size, 8); t.forEach { put(it.toInt() and 255, 8) }
        repeat(minOf(4, DATA * 8 - bits.size)) { bits += false }
        while (bits.size % 8 != 0) bits += false
        val data = bits.chunked(8).map { b -> b.fold(0) { a, x -> a * 2 + if (x) 1 else 0 } }.toMutableList()
        var pad = 0xEC; while (data.size < DATA) { data += pad; pad = pad xor 0xEC xor 0x11 }
        val all = data + ecc(data)
        // Alle acht Masken bauen und die mit der kleinsten Strafpunktzahl nehmen.
        return (0..7).map { build(all, it) }.minByOrNull(::penalty)!!
    }

    private fun mul(a: Int, b: Int): Int { var x = a; var y = b; var r = 0; while (y > 0) { if (y and 1 == 1) r = r xor x; x = x shl 1; if (x and 256 != 0) x = x xor 0x11D; y = y shr 1 }; return r }

    private fun ecc(data: List<Int>): List<Int> {
        var g = listOf(1); var root = 1
        repeat(EC) { val n = IntArray(g.size + 1); g.forEachIndexed { i, c -> n[i] = n[i] xor c; n[i + 1] = n[i + 1] xor mul(c, root) }; g = n.toList(); root = mul(root, 2) }
        val r = (data + List(EC) { 0 }).toIntArray()
        for (i in data.indices) { val f = r[i]; if (f != 0) g.forEachIndexed { j, c -> r[i + j] = r[i + j] xor mul(c, f) } }
        return r.drop(data.size)
    }

    private fun build(code: List<Int>, mask: Int): Array<BooleanArray> {
        val m = Array(SIZE) { BooleanArray(SIZE) }; val fixed = Array(SIZE) { BooleanArray(SIZE) }
        fun set(y: Int, x: Int, v: Boolean) { if (y in 0 until SIZE && x in 0 until SIZE) { m[y][x] = v; fixed[y][x] = true } }
        for (i in 0 until SIZE) { set(6, i, i % 2 == 0); set(i, 6, i % 2 == 0) }
        for ((cy, cx) in listOf(3 to 3, 3 to SIZE - 4, SIZE - 4 to 3)) for (dy in -4..4) for (dx in -4..4) maxOf(kotlin.math.abs(dy), kotlin.math.abs(dx)).let { set(cy + dy, cx + dx, it != 2 && it != 4) }
        for (dy in -2..2) for (dx in -2..2) set(22 + dy, 22 + dx, maxOf(kotlin.math.abs(dy), kotlin.math.abs(dx)) != 1)
        // Formatinformation: Stufe M (00) und Maske, BCH-gesichert.
        var rem = mask; repeat(10) { rem = rem shl 1 xor (rem shr 9) * 0x537 }
        val f = (mask shl 10 or rem) xor 0x5412
        fun bit(i: Int) = f shr i and 1 == 1
        for (i in 0..5) set(i, 8, bit(i)); set(7, 8, bit(6)); set(8, 8, bit(7)); set(8, 7, bit(8)); for (i in 9..14) set(8, 14 - i, bit(i))
        for (i in 0..7) set(8, SIZE - 1 - i, bit(i)); for (i in 8..14) set(SIZE - 15 + i, 8, bit(i)); set(SIZE - 8, 8, true)
        var n = 0; var x = SIZE - 1; var up = true
        while (x > 0) {
            if (x == 6) x--
            for (k in 0 until SIZE) { val y = if (up) SIZE - 1 - k else k
                for (c in intArrayOf(x, x - 1)) if (!fixed[y][c]) {
                    val v = n < code.size * 8 && code[n shr 3] shr (7 - (n and 7)) and 1 == 1; n++
                    val flip = when (mask) { 0 -> (y + c) % 2; 1 -> y % 2; 2 -> c % 3; 3 -> (y + c) % 3; 4 -> (y / 2 + c / 3) % 2; 5 -> y * c % 2 + y * c % 3; 6 -> (y * c % 2 + y * c % 3) % 2; else -> ((y + c) % 2 + y * c % 3) % 2 } == 0
                    m[y][c] = v != flip
                }
            }
            up = !up; x -= 2
        }
        return m
    }

    private fun penalty(m: Array<BooleanArray>): Int {
        var p = 0
        val lines = m.toList() + List(SIZE) { x -> BooleanArray(SIZE) { y -> m[y][x] } }
        val finder = listOf("10111010000", "00001011101")
        for (l in lines) {
            var run = 1; for (i in 1..SIZE) if (i < SIZE && l[i] == l[i - 1]) run++ else { if (run >= 5) p += run - 2; run = 1 }
            val s = l.joinToString("") { if (it) "1" else "0" }; finder.forEach { f -> p += 40 * s.windowed(11).count { it == f } }
        }
        for (y in 1 until SIZE) for (x in 1 until SIZE) if (m[y][x] == m[y - 1][x] && m[y][x] == m[y][x - 1] && m[y][x] == m[y - 1][x - 1]) p += 3
        return p + kotlin.math.abs(m.sumOf { r -> r.count { it } } * 20 / (SIZE * SIZE) - 10) * 10
    }
}
