package com.inktone.feature.reader.rendering

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.zip.Inflater

/**
 * Police WOFF 1 rendue à sa forme TrueType ou OpenType, que lit `Typeface` : chaque table,
 * compressée en zlib, est décompressée et replacée derrière un en-tête sfnt. `null` pour un
 * fichier qui n'est pas un WOFF 1 valide (WOFF 2, compressé en Brotli, n'en est pas un).
 */
internal fun woffToSfnt(woff: ByteArray): ByteArray? = runCatching {
    val input = ByteBuffer.wrap(woff)
    if (input.getInt(0) != WOFF_SIGNATURE) return null
    val flavor = input.getInt(4)
    val numTables = input.getShort(12).toInt() and 0xFFFF
    if (numTables == 0 || WOFF_HEADER_SIZE + numTables * WOFF_TABLE_ENTRY_SIZE > woff.size) return null
    class Table(val tag: Int, val checksum: Int, val data: ByteArray)
    val tables = (0 until numTables).map { i ->
        val entry = WOFF_HEADER_SIZE + i * WOFF_TABLE_ENTRY_SIZE
        val offset = input.getInt(entry + 4)
        val compLength = input.getInt(entry + 8)
        val origLength = input.getInt(entry + 12)
        require(offset >= 0 && compLength >= 0 && offset + compLength <= woff.size && origLength >= compLength)
        val stored = woff.copyOfRange(offset, offset + compLength)
        val data = if (compLength == origLength) stored else inflate(stored, origLength)
        Table(input.getInt(entry), input.getInt(entry + 16), data)
    }.sortedBy { it.tag.toUInt() }

    var entrySelector = 0
    while (1 shl (entrySelector + 1) <= numTables) entrySelector++
    val searchRange = (1 shl entrySelector) * 16
    val directorySize = SFNT_HEADER_SIZE + numTables * SFNT_TABLE_ENTRY_SIZE
    val totalSize = directorySize + tables.sumOf { padded(it.data.size) }
    val output = ByteBuffer.allocate(totalSize)
    output.putInt(flavor)
    output.putShort(numTables.toShort())
    output.putShort(searchRange.toShort())
    output.putShort(entrySelector.toShort())
    output.putShort((numTables * 16 - searchRange).toShort())
    var dataOffset = directorySize
    for (table in tables) {
        output.putInt(table.tag)
        output.putInt(table.checksum)
        output.putInt(dataOffset)
        output.putInt(table.data.size)
        dataOffset += padded(table.data.size)
    }
    for (table in tables) {
        output.put(table.data)
        repeat(padded(table.data.size) - table.data.size) { output.put(0) }
    }
    output.array()
}.getOrNull()

private fun inflate(data: ByteArray, size: Int): ByteArray {
    val inflater = Inflater()
    try {
        inflater.setInput(data)
        val out = ByteArrayOutputStream(size)
        val buffer = ByteArray(8192)
        while (!inflater.finished()) {
            val n = inflater.inflate(buffer)
            if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            out.write(buffer, 0, n)
        }
        require(out.size() == size)
        return out.toByteArray()
    } finally {
        inflater.end()
    }
}

private fun padded(size: Int) = (size + 3) and 3.inv()

private const val WOFF_SIGNATURE = 0x774F4646 // "wOFF"
private const val WOFF_HEADER_SIZE = 44
private const val WOFF_TABLE_ENTRY_SIZE = 20
private const val SFNT_HEADER_SIZE = 12
private const val SFNT_TABLE_ENTRY_SIZE = 16
