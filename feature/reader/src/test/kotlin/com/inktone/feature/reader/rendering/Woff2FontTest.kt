package com.inktone.feature.reader.rendering

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

/**
 * Polices d'essai : DejaVu Serif réduite à quelques glyphes, dont deux composites (é, Ç), puis
 * compressée en WOFF 2 par fontTools, avec glyf et loca transformées, et hmtx aussi pour l'une.
 */
class Woff2FontTest {

    private val reference = resource("dejavu-subset.ttf")

    @Test
    fun `un WOFF 2 a glyf transformee redonne la police d'origine`() {
        assertSameFont(reference, woff2ToSfnt(resource("dejavu-subset.woff2"))!!)
    }

    @Test
    fun `un WOFF 2 a hmtx transformee redonne aussi ses approches laterales`() {
        assertSameFont(reference, woff2ToSfnt(resource("dejavu-subset-hmtx.woff2"))!!)
    }

    @Test
    fun `les sommes de controle du fichier reconstruit sont justes`() {
        val font = woff2ToSfnt(resource("dejavu-subset.woff2"))!!
        val tables = tablesOf(font)
        var total = 0
        for (i in font.indices step 4) total += ByteBuffer.wrap(font.copyOf(font.size + 3)).getInt(i)
        assertEquals("checkSumAdjustment", 0xB1B0AFBA.toInt(), total)
        assertEquals(tables.size, ByteBuffer.wrap(font).getShort(4).toInt())
    }

    @Test
    fun `un fichier qui n'est pas un WOFF 2 lisible est refuse`() {
        assertNull(woff2ToSfnt(reference))
        assertNull(woff2ToSfnt(ByteArray(10)))
        val truncated = resource("dejavu-subset.woff2").let { it.copyOf(it.size - 200) }
        assertNull(woff2ToSfnt(truncated))
    }

    private fun assertSameFont(expected: ByteArray, actual: ByteArray) {
        val want = tablesOf(expected)
        val got = tablesOf(actual)
        assertEquals(want.keys, got.keys)
        for ((tag, bytes) in want) {
            when (tag) {
                "glyf", "loca" -> Unit
                // Somme de contrôle et drapeaux de head changent avec la compression.
                "head" -> assertArrayEquals(tag, masked(bytes), masked(got.getValue(tag)))
                else -> assertArrayEquals(tag, bytes, got.getValue(tag))
            }
        }
        val wantGlyphs = glyphsOf(want)
        assertEquals(wantGlyphs, glyphsOf(got))
        assertEquals(12, wantGlyphs.size)
    }

    private fun masked(head: ByteArray) = head.copyOf().also { for (i in listOf(8, 9, 10, 11, 16, 17)) it[i] = 0 }

    private fun tablesOf(font: ByteArray): Map<String, ByteArray> {
        val buffer = ByteBuffer.wrap(font)
        return (0 until buffer.getShort(4).toInt()).associate { i ->
            val entry = 12 + i * 16
            val tag = String(font, entry, 4, Charsets.ISO_8859_1)
            val offset = buffer.getInt(entry + 8)
            tag to font.copyOfRange(offset, offset + buffer.getInt(entry + 12))
        }
    }

    /** Chaque glyphe sous une forme indépendante de son codage : contours, points absolus, instructions. */
    private fun glyphsOf(tables: Map<String, ByteArray>): List<String> {
        val longLoca = ByteBuffer.wrap(tables.getValue("head")).getShort(50).toInt() == 1
        val loca = ByteBuffer.wrap(tables.getValue("loca"))
        val glyf = tables.getValue("glyf")
        val count = tables.getValue("loca").size / (if (longLoca) 4 else 2) - 1
        fun offset(i: Int) = if (longLoca) loca.getInt(i * 4) else (loca.getShort(i * 2).toInt() and 0xFFFF) * 2
        return (0 until count).map { i ->
            val start = offset(i)
            if (offset(i + 1) == start) return@map "vide"
            val g = ByteBuffer.wrap(glyf, start, offset(i + 1) - start).slice()
            val contours = g.getShort(0).toInt()
            val bbox = (0 until 4).map { g.getShort(2 + it * 2) }
            if (contours < 0) {
                var p = 10
                do {
                    val flags = g.getShort(p).toInt() and 0xFFFF
                    p += 4 + (if (flags and 1 != 0) 4 else 2) +
                        when { flags and 8 != 0 -> 2; flags and 0x40 != 0 -> 4; flags and 0x80 != 0 -> 8; else -> 0 }
                    val more = flags and 0x20 != 0
                    if (!more && flags and 0x100 != 0) p += 2 + (g.getShort(p).toInt() and 0xFFFF)
                } while (more)
                return@map "composite $bbox " + (0 until p).joinToString(",") { g.get(it).toString() }
            }
            val ends = (0 until contours).map { g.getShort(10 + it * 2).toInt() and 0xFFFF }
            val points = ends.last() + 1
            var p = 10 + contours * 2
            val instructionLength = g.getShort(p).toInt() and 0xFFFF
            val instructions = (0 until instructionLength).map { g.get(p + 2 + it) }
            p += 2 + instructionLength
            val flags = ArrayList<Int>()
            while (flags.size < points) {
                val flag = g.get(p++).toInt() and 0xFF
                flags += flag
                if (flag and 8 != 0) repeat(g.get(p++).toInt() and 0xFF) { flags += flag }
            }
            fun coordinates(short: Int, same: Int): List<Int> {
                var value = 0
                return flags.map { flag ->
                    value += when {
                        flag and short != 0 -> (g.get(p++).toInt() and 0xFF).let { if (flag and same != 0) it else -it }
                        flag and same != 0 -> 0
                        else -> g.getShort(p).toInt().also { p += 2 }
                    }
                    value
                }
            }
            val xs = coordinates(2, 0x10)
            val ys = coordinates(4, 0x20)
            "simple $bbox $ends $instructions " + flags.map { it and 1 } + xs.zip(ys)
        }
    }

    private fun resource(name: String): ByteArray = javaClass.getResourceAsStream("/woff2/$name")!!.readBytes()
}
