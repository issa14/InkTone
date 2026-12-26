package com.inktone.infrastructure.storage.dictionary

import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Texte des articles, lu par plages : brut, ou compressé par `dictzip` sans tout décompresser. */
internal interface DictionaryData : Closeable {
    fun read(offset: Long, size: Int): ByteArray
}

internal class PlainDictionaryData(file: File) : DictionaryData {
    private val source = RandomAccessFile(file, "r")

    override fun read(offset: Long, size: Int): ByteArray {
        if (offset < 0 || size < 0 || offset + size > source.length()) throw EOFException("article hors du fichier")
        return ByteArray(size).also {
            source.seek(offset)
            source.readFully(it)
        }
    }

    override fun close() = source.close()
}

/**
 * Fichier `.dict.dz` : un gzip dont le champ `RA` de l'en-tête donne la taille de blocs décompressables
 * chacun à part. Un article de quelques centaines d'octets ne coûte que son bloc.
 */
internal class DictZipFile private constructor(
    private val source: RandomAccessFile,
    private val chunkLength: Int,
    /** Début de chaque bloc compressé ; une borne de plus que de blocs. */
    private val chunkStarts: LongArray,
) : DictionaryData {

    override fun read(offset: Long, size: Int): ByteArray {
        if (offset < 0 || size < 0) throw EOFException("article hors du fichier")
        val result = ByteArray(size)
        var copied = 0
        while (copied < size) {
            val position = offset + copied
            val chunk = inflate(Math.toIntExact(position / chunkLength))
            val from = (position % chunkLength).toInt()
            val count = minOf(size - copied, chunk.size - from)
            if (count <= 0) throw EOFException("article hors du fichier")
            chunk.copyInto(result, copied, from, from + count)
            copied += count
        }
        return result
    }

    private fun inflate(index: Int): ByteArray {
        if (index !in 0 until chunkStarts.lastIndex) throw EOFException("bloc $index absent")
        val compressed = ByteArray((chunkStarts[index + 1] - chunkStarts[index]).toInt())
        source.seek(chunkStarts[index])
        source.readFully(compressed)
        val inflater = Inflater(true)
        try {
            inflater.setInput(compressed)
            val out = ByteArray(chunkLength)
            var length = 0
            while (length < out.size) {
                val count = inflater.inflate(out, length, out.size - length)
                if (count == 0) break
                length += count
            }
            return if (length == out.size) out else out.copyOf(length)
        } catch (e: DataFormatException) {
            throw java.io.IOException("bloc $index illisible", e)
        } finally {
            inflater.end()
        }
    }

    override fun close() = source.close()

    companion object {
        private const val FLAG_HEADER_CRC = 2
        private const val FLAG_EXTRA = 4
        private const val FLAG_NAME = 8
        private const val FLAG_COMMENT = 16

        /** `null` pour un gzip ordinaire, sans table de blocs : il faut alors le décompresser en entier. */
        fun open(file: File): DictZipFile? {
            val source = RandomAccessFile(file, "r")
            var opened = false
            try {
                fun byte(): Int = source.readUnsignedByte()
                fun short(): Int = byte() or (byte() shl 8)
                if (byte() != 0x1f || byte() != 0x8b || byte() != 8) return null
                val flags = byte()
                source.skipBytes(6)
                if (flags and FLAG_EXTRA == 0) return null

                var chunkLength = 0
                var sizes: IntArray? = null
                val extraEnd = short().let { source.filePointer + it }
                while (source.filePointer + 4 <= extraEnd) {
                    val id = byte() shl 8 or byte()
                    val end = short().let { source.filePointer + it }
                    if (id == ('R'.code shl 8 or 'A'.code)) {
                        short() // version
                        chunkLength = short()
                        sizes = IntArray(short()) { short() }
                    }
                    source.seek(end)
                }
                source.seek(extraEnd)
                if (flags and FLAG_NAME != 0) while (byte() != 0) Unit
                if (flags and FLAG_COMMENT != 0) while (byte() != 0) Unit
                if (flags and FLAG_HEADER_CRC != 0) short()

                val chunkSizes = sizes ?: return null
                if (chunkLength == 0) return null
                val starts = LongArray(chunkSizes.size + 1)
                starts[0] = source.filePointer
                chunkSizes.forEachIndexed { i, size -> starts[i + 1] = starts[i] + size }
                if (starts.last() > source.length()) throw EOFException("dictzip tronqué")
                opened = true
                return DictZipFile(source, chunkLength, starts)
            } finally {
                if (!opened) source.close()
            }
        }
    }
}
