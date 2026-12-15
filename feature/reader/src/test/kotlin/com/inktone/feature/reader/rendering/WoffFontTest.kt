package com.inktone.feature.reader.rendering

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.util.zip.Deflater

class WoffFontTest {

    private class Table(val tag: String, val checksum: Int, val data: ByteArray)

    private fun tag(name: String) = ByteBuffer.wrap(name.toByteArray(Charsets.US_ASCII)).int

    /** Police sfnt de [tables], dans l'ordre des étiquettes, chaque table alignée sur 4 octets. */
    private fun sfnt(tables: List<Table>): ByteArray {
        val sorted = tables.sortedBy { tag(it.tag).toUInt() }
        val directory = 12 + 16 * sorted.size
        val out = ByteBuffer.allocate(directory + sorted.sumOf { (it.data.size + 3) and 3.inv() })
        out.putInt(0x00010000).putShort(sorted.size.toShort())
        // Deux tables : searchRange 32, entrySelector 1, rangeShift 0.
        out.putShort(32).putShort(1).putShort(0)
        var offset = directory
        for (t in sorted) {
            out.putInt(tag(t.tag)).putInt(t.checksum).putInt(offset).putInt(t.data.size)
            offset += (t.data.size + 3) and 3.inv()
        }
        for (t in sorted) {
            out.put(t.data)
            repeat(((t.data.size + 3) and 3.inv()) - t.data.size) { out.put(0) }
        }
        return out.array()
    }

    /** Même police en WOFF : la première table compressée, la seconde laissée telle quelle. */
    private fun woff(tables: List<Table>): ByteArray {
        val stored = tables.mapIndexed { i, t ->
            if (i == 0) {
                val deflater = Deflater().apply { setInput(t.data); finish() }
                val buffer = ByteArray(t.data.size + 64)
                val n = deflater.deflate(buffer).also { deflater.end() }
                buffer.copyOf(n)
            } else {
                t.data
            }
        }
        val header = 44 + 20 * tables.size
        val out = ByteBuffer.allocate(header + stored.sumOf { (it.size + 3) and 3.inv() })
        out.putInt(0x774F4646).putInt(0x00010000).putInt(out.capacity()).putShort(tables.size.toShort()).putShort(0)
        out.putInt(0).putShort(1).putShort(0).putInt(0).putInt(0).putInt(0).putInt(0).putInt(0)
        var offset = header
        tables.forEachIndexed { i, t ->
            out.putInt(tag(t.tag)).putInt(offset).putInt(stored[i].size).putInt(t.data.size).putInt(t.checksum)
            offset += (stored[i].size + 3) and 3.inv()
        }
        stored.forEach { data ->
            out.put(data)
            repeat(((data.size + 3) and 3.inv()) - data.size) { out.put(0) }
        }
        return out.array()
    }

    @Test
    fun `un woff redevient la police truetype dont il est fait`() {
        val tables = listOf(
            Table("name", 7, ByteArray(300) { (it % 5).toByte() }),
            Table("head", 11, ByteArray(54) { it.toByte() }),
        )
        assertArrayEquals(sfnt(tables), woffToSfnt(woff(tables)))
    }

    @Test
    fun `un fichier qui n'est pas un woff 1 est refuse`() {
        assertNull(woffToSfnt("wOF2xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx".toByteArray()))
        assertNull(woffToSfnt(ByteArray(10)))
    }
}
