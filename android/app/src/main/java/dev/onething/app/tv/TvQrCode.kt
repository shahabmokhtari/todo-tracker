package dev.onething.app.tv

/**
 * A QR code for a short link (the page to make a token on, scanned with a phone): byte mode, error correction M, the
 * smallest of versions 2 to 6 that fits (up to 106 bytes). ISO/IEC 18004, only the parts such a link needs.
 */
class TvQrCode private constructor(val size: Int, private val dark: BooleanArray) {
    fun isDark(x: Int, y: Int): Boolean = dark[y * size + x]

    /** [data] codewords in all, in [blocks] equal blocks, each followed by [ecc] error correction codewords. */
    private class Version(val number: Int, val data: Int, val blocks: Int, val ecc: Int) {
        val size get() = 17 + 4 * number
    }

    companion object {
        private val versions = listOf(Version(2, 28, 1, 16), Version(3, 44, 1, 26), Version(4, 64, 2, 18), Version(5, 86, 2, 24), Version(6, 108, 4, 16))

        /** Null when [text] is too long. */
        fun of(text: String): TvQrCode? {
            val bytes = text.toByteArray(Charsets.UTF_8)
            // The mode (4 bits) and the length (8 bits) take two codewords with the end mark.
            val version = versions.firstOrNull { bytes.size + 2 <= it.data } ?: return null
            val drawing = Drawing(version)
            drawing.patterns()
            drawing.codewords(interleaved(version, encode(bytes, version.data)))
            return TvQrCode(version.size, drawing.bestMask())
        }

        /** The mode, the length, the text and the padding. */
        private fun encode(bytes: ByteArray, count: Int): IntArray {
            val bits = ArrayList<Boolean>()
            fun put(value: Int, length: Int) {
                for (i in length - 1 downTo 0) bits.add(value shr i and 1 == 1)
            }
            put(4, 4)
            put(bytes.size, 8)
            bytes.forEach { put(it.toInt() and 0xff, 8) }
            put(0, 4)
            val words = IntArray(count)
            bits.forEachIndexed { i, on -> if (on) words[i / 8] = words[i / 8] or (0x80 shr i % 8) }
            for ((n, i) in (bits.size / 8 until count).withIndex()) words[i] = if (n % 2 == 0) 0xEC else 0x11
            return words
        }

        private fun interleaved(version: Version, data: IntArray): List<Int> {
            val each = version.data / version.blocks
            val blocks = List(version.blocks) { data.copyOfRange(it * each, (it + 1) * each) }
            val checks = blocks.map { errorCorrection(it, version.ecc) }
            return (0 until each).flatMap { i -> blocks.map { it[i] } } + (0 until version.ecc).flatMap { i -> checks.map { it[i] } }
        }

        /** Multiplies in GF(256) with the QR polynomial. */
        internal fun multiply(a: Int, b: Int): Int {
            var product = 0
            for (i in 7 downTo 0) {
                product = product shl 1 xor (product ushr 7) * 0x11D
                product = product xor (b ushr i and 1) * a
            }
            return product
        }

        /** The Reed-Solomon remainder of [data] ([count] codewords). */
        internal fun errorCorrection(data: IntArray, count: Int): IntArray {
            val divisor = IntArray(count).also { it[count - 1] = 1 }
            var root = 1
            repeat(count) {
                for (j in 0 until count) divisor[j] = multiply(divisor[j], root) xor (if (j + 1 < count) divisor[j + 1] else 0)
                root = multiply(root, 2)
            }
            val rest = IntArray(count)
            for (word in data) {
                val factor = word xor rest[0]
                rest.copyInto(rest, 0, 1)
                rest[count - 1] = 0
                for (j in 0 until count) rest[j] = rest[j] xor multiply(divisor[j], factor)
            }
            return rest
        }

        internal fun masked(mask: Int, x: Int, y: Int): Boolean = when (mask) {
            0 -> (x + y) % 2 == 0
            1 -> y % 2 == 0
            2 -> x % 3 == 0
            3 -> (x + y) % 3 == 0
            4 -> (x / 3 + y / 2) % 2 == 0
            5 -> x * y % 2 + x * y % 3 == 0
            6 -> (x * y % 2 + x * y % 3) % 2 == 0
            else -> ((x + y) % 2 + x * y % 3) % 2 == 0
        }
    }

    private class Drawing(version: Version) {
        private val number = version.number
        private val size = version.size
        private val dark = BooleanArray(size * size)
        private val fixed = BooleanArray(size * size)

        private fun set(x: Int, y: Int, on: Boolean) {
            dark[y * size + x] = on
            fixed[y * size + x] = true
        }

        /** The three corners, the small square, the dotted lines, and room for the format. */
        fun patterns() {
            for (i in 0 until size) {
                set(6, i, i % 2 == 0)
                set(i, 6, i % 2 == 0)
            }
            for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) {
                for (dy in -4..4) for (dx in -4..4) {
                    val ring = maxOf(Math.abs(dx), Math.abs(dy))
                    if (cx + dx in 0 until size && cy + dy in 0 until size) set(cx + dx, cy + dy, ring != 2 && ring != 4)
                }
            }
            val at = 4 * number + 10
            for (dy in -2..2) for (dx in -2..2) set(at + dx, at + dy, maxOf(Math.abs(dx), Math.abs(dy)) != 1)
            format(dark, 0)
        }

        /** The words, two columns at a time from the right, up and down in turns. */
        fun codewords(words: List<Int>) {
            var bit = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (step in 0 until size) for (x in listOf(right, right - 1)) {
                    val y = if (right + 1 and 2 == 0) size - 1 - step else step
                    if (!fixed[y * size + x] && bit < words.size * 8) {
                        dark[y * size + x] = words[bit / 8] shr (7 - bit % 8) and 1 == 1
                        bit++
                    }
                }
                right -= 2
            }
        }

        /** Error correction M and the mask, twice (and the module that's always dark). */
        private fun format(on: BooleanArray, mask: Int) {
            var rest = mask
            repeat(10) { rest = rest shl 1 xor (rest ushr 9) * 0x537 }
            val bits = (mask shl 10 or rest) xor 0x5412
            fun put(x: Int, y: Int, i: Int) {
                on[y * size + x] = bits shr i and 1 == 1
                fixed[y * size + x] = true
            }
            for (i in 0..5) put(8, i, i)
            put(8, 7, 6)
            put(8, 8, 7)
            put(7, 8, 8)
            for (i in 9..14) put(14 - i, 8, i)
            for (i in 0..7) put(size - 1 - i, 8, i)
            for (i in 8..14) put(8, size - 15 + i, i)
            on[(size - 8) * size + 8] = true
            fixed[(size - 8) * size + 8] = true
        }

        /** The mask that's easiest to scan (the fewest runs, blocks and corner look-alikes, and an even mix). */
        fun bestMask(): BooleanArray = (0..7).map { mask ->
            BooleanArray(size * size) { i -> dark[i] xor (!fixed[i] && masked(mask, i % size, i / size)) }.also { format(it, mask) }
        }.minBy(::penalty)

        private fun penalty(on: BooleanArray): Int {
            var points = 0
            val lookalike = listOf("10111010000", "00001011101")
            for (line in 0 until size) for (row in listOf(true, false)) {
                val text = String(CharArray(size) { i -> if (on[if (row) line * size + i else i * size + line]) '1' else '0' })
                Regex("0{5,}|1{5,}").findAll(text).forEach { points += it.value.length - 2 }
                for (start in 0..size - 11) if (lookalike.any { text.startsWith(it, start) }) points += 40
            }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val i = y * size + x
                if (on[i] == on[i + 1] && on[i] == on[i + size] && on[i] == on[i + size + 1]) points += 3
            }
            return points + Math.abs(on.count { it } * 20 - on.size * 10) / on.size * 10
        }
    }
}
