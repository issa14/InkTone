package com.inktone.infrastructure.storage.dictionary

import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Projette [this] en mémoire : l'index d'un gros dictionnaire (30 Mo et plus) ne passe jamais par le tas. */
internal fun File.mapReadOnly(): ByteBuffer = RandomAccessFile(this, "r").use { file ->
    if (file.length() == 0L) ByteBuffer.allocate(0) else file.channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length())
}

/**
 * Compare deux mots terminés par un octet nul, sans tenir compte de la casse ASCII : l'ordre premier
 * d'un index StarDict (`stardict_strcmp`), où « Marche » et « marche » se suivent.
 */
private fun compareWords(a: ByteBuffer, aStart: Int, b: ByteBuffer, bStart: Int): Int {
    var i = 0
    while (true) {
        val x = a.lowerAt(aStart + i)
        val y = b.lowerAt(bStart + i)
        if (x != y) return x - y
        if (x == 0) return 0
        i++
    }
}

private fun ByteBuffer.lowerAt(index: Int): Int {
    val byte = get(index).toInt() and 0xff
    return if (byte in 'A'.code..'Z'.code) byte + 32 else byte
}

/**
 * Mots d'un fichier `.idx` ou `.syn`, chacun suivi d'un octet nul et de [payloadSize] octets, avec une
 * table de leurs positions dans l'ordre alphabétique ([tableFile]) pour y chercher par dichotomie.
 */
internal class SortedWordFile(wordsFile: File, tableFile: File) {
    private val words = wordsFile.mapReadOnly()
    private val table = tableFile.mapReadOnly()
    private val count = table.capacity() / Int.SIZE_BYTES

    /** Positions, dans le fichier, des mots égaux à [word] à la casse ASCII près. */
    fun find(word: String): List<Int> {
        val key = ByteBuffer.wrap(word.toByteArray() + 0)
        var low = 0
        var high = count
        while (low < high) {
            val middle = (low + high) ushr 1
            if (compareWords(words, positionAt(middle), key, 0) < 0) low = middle + 1 else high = middle
        }
        val found = mutableListOf<Int>()
        while (low < count && found.size < MAX_HOMOGRAPHS && compareWords(words, positionAt(low), key, 0) == 0) {
            found += positionAt(low++)
        }
        return found
    }

    fun wordAt(position: Int): String {
        val bytes = ByteArray(payloadAt(position) - 1 - position) { words.get(position + it) }
        return String(bytes, Charsets.UTF_8)
    }

    /** Position des octets qui suivent le mot et son octet nul. */
    fun payloadAt(position: Int): Int {
        var end = position
        while (words.get(end) != 0.toByte()) end++
        return end + 1
    }

    fun intAt(position: Int): Int = words.getInt(position)
    fun longAt(position: Int): Long = words.getLong(position)

    private fun positionAt(rank: Int): Int = table.getInt(rank * Int.SIZE_BYTES)

    companion object {
        private const val MAX_HOMOGRAPHS = 16

        /**
         * Écrit la table de [wordsFile] dans [tableFile]. Rend les positions dans l'ordre du fichier, que
         * les synonymes citent par rang.
         */
        fun buildTable(wordsFile: File, payloadSize: Int, expectedCount: Int, tableFile: File): IntArray {
            require(wordsFile.length() <= Int.MAX_VALUE) { "index trop volumineux" }
            val words = wordsFile.mapReadOnly()
            var positions = IntArray(expectedCount.coerceIn(16, MAX_INITIAL_CAPACITY))
            var count = 0
            var sorted = true
            var cursor = 0
            while (cursor < words.capacity()) {
                if (count == positions.size) positions = positions.copyOf(count * 2)
                positions[count] = cursor
                while (words.get(cursor) != 0.toByte()) cursor++
                cursor += 1 + payloadSize
                require(cursor <= words.capacity()) { "index tronqué" }
                if (sorted && count > 0 && compareWords(words, positions[count - 1], words, positions[count]) > 0) sorted = false
                count++
            }
            val original = positions.copyOf(count)
            // Certains outils trient selon une autre règle : la dichotomie manquerait alors des mots.
            val ordered = if (sorted) original else mergeSorted(original) { a, b -> compareWords(words, a, words, b) }
            DataOutputStream(BufferedOutputStream(tableFile.outputStream(), 1 shl 16)).use { out -> ordered.forEach(out::writeInt) }
            return original
        }

        private const val MAX_INITIAL_CAPACITY = 1 shl 20

        /** Tri stable sans emballer chaque entier : un index compte jusqu'à quelques millions de mots. */
        private inline fun mergeSorted(values: IntArray, compare: (Int, Int) -> Int): IntArray {
            var source = values.copyOf()
            var target = IntArray(values.size)
            var width = 1
            while (width < source.size) {
                var start = 0
                while (start < source.size) {
                    val middle = minOf(start + width, source.size)
                    val end = minOf(middle + width, source.size)
                    var left = start
                    var right = middle
                    for (i in start until end) {
                        target[i] = if (left < middle && (right >= end || compare(source[left], source[right]) <= 0)) source[left++] else source[right++]
                    }
                    start = end
                }
                source = target.also { target = source }
                width *= 2
            }
            return source
        }
    }
}
