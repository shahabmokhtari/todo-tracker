package dev.onething.app.tv

import dev.onething.app.SyncHub
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** The code to scan on the Sync screen reads back as the link it was made from. */
class TvQrCodeTest {
    @Test
    fun `the token page's code reads back as its address`() = assertEquals(SyncHub.NEW_TOKEN_URL, read(TvQrCode.of(SyncHub.NEW_TOKEN_URL)!!))

    @Test
    fun `every size reads back`() {
        for (length in listOf(1, 26, 27, 42, 43, 62, 63, 84, 85, 106)) {
            val text = "https://onething.awesomehq.app/".repeat(4).take(length)
            assertEquals(text, read(TvQrCode.of(text)!!))
        }
    }

    @Test
    fun `a text that's too long has no code`() {
        assertNotNull(TvQrCode.of("x".repeat(106)))
        assertNull(TvQrCode.of("x".repeat(107)))
    }

    @Test
    fun `error correction is the standard's`() {
        // ISO/IEC 18004's worked example (version 1-M, "01234567").
        val data = intArrayOf(0x10, 0x20, 0x0C, 0x56, 0x61, 0x80, 0xEC, 0x11, 0xEC, 0x11, 0xEC, 0x11, 0xEC, 0x11, 0xEC, 0x11)
        assertArrayEquals(intArrayOf(0xA5, 0x24, 0xD4, 0xC1, 0xED, 0x36, 0xC7, 0x87, 0x2C, 0x55), TvQrCode.errorCorrection(data, 10))
    }

    /** Reads a clean code as a phone does: the format, the mask, the words, then the text (checking the error correction). */
    private fun read(code: TvQrCode): String {
        val size = code.size
        val number = (size - 17) / 4
        val (blocks, ecc) = mapOf(2 to (1 to 16), 3 to (1 to 26), 4 to (2 to 18), 5 to (2 to 24), 6 to (4 to 16)).getValue(number)
        val format = (14 downTo 9).fold(0) { v, i -> v shl 1 or bit(code, 14 - i, 8) } shl 9 or (bit(code, 7, 8) shl 8) or (bit(code, 8, 8) shl 7) or
            (bit(code, 8, 7) shl 6) or (5 downTo 0).fold(0) { v, i -> v shl 1 or bit(code, 8, i) }
        val plain = format xor 0x5412
        assertEquals("error correction M", 0, plain shr 13)
        val mask = plain shr 10 and 7
        val at = 4 * number + 10
        fun reserved(x: Int, y: Int) = x == 6 || y == 6 || (x < 9 && y < 9) || (x > size - 9 && y < 9) || (x < 9 && y > size - 9) || (x in at - 2..at + 2 && y in at - 2..at + 2)
        val bits = StringBuilder()
        var up = true
        var column = size - 1
        while (column > 0) {
            if (column == 6) column--
            for (y in if (up) size - 1 downTo 0 else 0 until size) for (x in listOf(column, column - 1)) {
                if (!reserved(x, y)) bits.append(if (code.isDark(x, y) xor TvQrCode.masked(mask, x, y)) '1' else '0')
            }
            up = !up
            column -= 2
        }
        val words = bits.chunked(8).filter { it.length == 8 }.map { it.toInt(2) }
        val each = words.size / blocks - ecc
        val data = (0 until blocks).flatMap { b ->
            val block = List(each) { words[it * blocks + b] }
            assertArrayEquals(List(ecc) { words[(each + it) * blocks + b] }.toIntArray(), TvQrCode.errorCorrection(block.toIntArray(), ecc))
            block
        }
        assertEquals("byte mode", 4, data[0] shr 4)
        val length = data[0] and 15 shl 4 or (data[1] shr 4)
        return String(ByteArray(length) { (data[1 + it] and 15 shl 4 or (data[2 + it] shr 4)).toByte() }, Charsets.UTF_8)
    }

    private fun bit(code: TvQrCode, x: Int, y: Int) = if (code.isDark(x, y)) 1 else 0
}
