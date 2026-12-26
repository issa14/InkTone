package com.inktone.infrastructure.parser.convert

import java.io.ByteArrayOutputStream

/** Livre Kindle ou document Word chiffré : seule son application peut l'ouvrir. */
internal class ProtectedDocumentException : Exception("Document chiffré")

/**
 * Conteneur d'un livre Kindle (`.mobi`, `.azw`, `.azw3`) : une base Palm dont le premier
 * enregistrement décrit le livre, suivi du texte compressé, des index et des images. Format non
 * publié par Amazon ; décalages et noms de champs sont ceux de KindleUnpack et du wiki MobileRead.
 */
internal class KindleFile(private val bytes: ByteArray) {

    private val records: List<IntRange>
    private val header: ByteArray
    val isUtf8: Boolean

    /** 8 et plus : KF8, le format des `.azw3` ; en dessous, le HTML d'origine des `.mobi`. */
    val version: Int
    private val metadata: Map<Int, List<ByteArray>>

    init {
        require(bytes.size > PALM_HEADER_SIZE && String(bytes, 60, 8, Charsets.ISO_8859_1) == "BOOKMOBI") { "Pas un livre Kindle" }
        val offsets = List(bytes.u16(76)) { bytes.u32(PALM_HEADER_SIZE + 8 * it) } + bytes.size
        records = offsets.zipWithNext { start, end -> start until end }
        header = record(0)
        if (header.u16(12) != 0) throw ProtectedDocumentException()
        isUtf8 = header.u32(28) == UTF_8_CODE
        version = header.u32(36)
        metadata = readMetadata()
    }

    val charset get() = if (isUtf8) Charsets.UTF_8 else charset("windows-1252")

    val title: String? get() = text(EXTH_TITLE).firstOrNull()
        ?: String(header, header.u32(84), header.u32(88), charset).trim().takeIf { it.isNotEmpty() }
    val authors: List<String> get() = text(EXTH_AUTHOR).flatMap { it.split(';', '&') }.map { it.trim() }.filter { it.isNotEmpty() }
    val publisher: String? get() = text(EXTH_PUBLISHER).firstOrNull()
    val description: String? get() = text(EXTH_DESCRIPTION).firstOrNull()
    val subjects: List<String> get() = text(EXTH_SUBJECT).flatMap { it.split(';') }.map { it.trim() }.filter { it.isNotEmpty() }
    val language: String? get() = text(EXTH_LANGUAGE).firstOrNull()

    /** Rang de la couverture parmi les images, à partir de 1 comme les renvois du texte. */
    val coverNumber: Int? get() = metadata[EXTH_COVER]?.firstOrNull()?.takeIf { it.size == 4 }?.u32(0)?.takeIf { it >= 0 }?.plus(1)

    /** Image de rang [number] (à partir de 1), avec l'extension que dit son contenu. */
    fun image(number: Int): Pair<String, ByteArray>? {
        val index = header.u32(108) + number - 1
        if (number < 1 || index !in records.indices) return null
        val image = record(index)
        val extension = when {
            image.startsWith(0xFF, 0xD8) -> "jpg"
            image.startsWith(0x89, 0x50) -> "png"
            image.startsWith(0x47, 0x49, 0x46) -> "gif"
            else -> return null
        }
        return extension to image
    }

    /** Texte entier du livre, décompressé. */
    fun rawText(): ByteArray {
        val unpack: (ByteArray) -> ByteArray = when (val compression = header.u16(0)) {
            1 -> { data -> data }
            2 -> ::unpackPalmDoc
            HUFF_CDIC -> HuffCdic(record(header.u32(112)), List((header.u32(116) - 1).also { check(it in records.indices) }) { record(header.u32(112) + 1 + it) })::unpack
            else -> error("Compression inconnue : $compression")
        }
        val flags = if (header.u32(20) >= 0xE4 && version >= 5) header.u16(242) else 0
        val out = ByteArrayOutputStream()
        for (index in 1..header.u16(8)) {
            out.write(unpack(withoutTrailer(record(index), flags)))
            check(out.size() <= MAX_TEXT_BYTES) { "Texte démesuré" }
        }
        return out.toByteArray()
    }

    /** Entrées du sommaire ; vide si le livre n'en porte pas. */
    val tableOfContents: KindleIndex? get() = index(244)

    // Propres au KF8 : gabarits des fichiers, fragments à y insérer, bornes des flux (texte, styles).
    val skeletons: KindleIndex? get() = index(252)
    val fragments: KindleIndex? get() = index(248)
    fun flows(text: ByteArray): List<ByteArray> {
        val fdst = header.u32(192).takeIf { it in records.indices }?.let(::record)?.takeIf { it.hasMagic("FDST") } ?: return listOf(text)
        return List(fdst.count(8, entrySize = 8)) { text.copyOfRange(fdst.u32(12 + 8 * it), fdst.u32(16 + 8 * it)) }
    }

    private fun record(index: Int): ByteArray {
        val range = records[index]
        // Un début négatif ferait réserver deux gigaoctets avant d'échouer.
        check(range.first >= 0 && range.last < bytes.size) { "Enregistrement hors du fichier" }
        return bytes.copyOfRange(range.first, range.last + 1)
    }

    private fun index(headerOffset: Int): KindleIndex? {
        if (header.size < headerOffset + 4) return null
        val first = header.u32(headerOffset)
        if (first !in records.indices || !record(first).hasMagic("INDX")) return null
        return KindleIndex(first, charset, ::record)
    }

    private fun text(type: Int): List<String> = metadata[type].orEmpty().map { String(it, charset).trim() }.filter { it.isNotEmpty() }

    private fun readMetadata(): Map<Int, List<ByteArray>> {
        val start = 16 + header.u32(20)
        if (header.u32(128) and 0x40 == 0 || !header.hasMagic("EXTH", start)) return emptyMap()
        val fields = mutableMapOf<Int, MutableList<ByteArray>>()
        var position = start + 12
        repeat(header.u32(start + 8)) {
            val length = header.u32(position + 4)
            fields.getOrPut(header.u32(position)) { mutableListOf() } += header.copyOfRange(position + 8, position + length)
            position += length
        }
        return fields
    }

    private companion object {
        const val PALM_HEADER_SIZE = 78
        const val UTF_8_CODE = 65001
        const val HUFF_CDIC = 17480
        const val EXTH_AUTHOR = 100
        const val EXTH_PUBLISHER = 101
        const val EXTH_DESCRIPTION = 103
        const val EXTH_SUBJECT = 105
        const val EXTH_COVER = 201
        const val EXTH_TITLE = 503
        const val EXTH_LANGUAGE = 524
        const val MAX_TEXT_BYTES = 60 * 1024 * 1024
    }
}

/** Index d'un livre Kindle : des entrées nommées, chacune portant des listes de nombres par étiquette. */
internal class KindleIndex(first: Int, charset: java.nio.charset.Charset, record: (Int) -> ByteArray) {

    class Entry(val name: String, private val values: Map<Int, List<Int>>) {
        fun value(tag: Int, rank: Int = 0): Int? = values[tag]?.getOrNull(rank)
    }

    /** Une étiquette de l'index : combien de nombres elle porte, et quels bits en annoncent la présence. */
    private class Tag(val id: Int, val valuesPerEntry: Int, val mask: Int, val endsControlByte: Boolean)

    val entries: List<Entry>
    private val labels: Map<Int, String>

    init {
        val main = record(first)
        val recordCount = main.u32(24)
        val tagStart = main.u32(4)
        check(main.hasMagic("TAGX", tagStart)) { "Index sans étiquettes" }
        val controlByteCount = main.u32(tagStart + 8)
        val tags = (tagStart + 12 until tagStart + main.u32(tagStart + 4) step 4).map {
            Tag(main.u8(it), main.u8(it + 1), main.u8(it + 2), main.u8(it + 3) == 1)
        }
        entries = (1..recordCount).flatMap { number ->
            val data = record(first + number)
            val table = data.u32(20)
            val starts = List(data.count(24, entrySize = 2)) { data.u16(table + 4 + 2 * it) } + table
            starts.zipWithNext { start, end ->
                val nameEnd = start + 1 + data.u8(start)
                Entry(String(data, start + 1, nameEnd - start - 1, charset), readValues(data, nameEnd, end, controlByteCount, tags))
            }
        }
        labels = buildMap {
            repeat(main.u32(52)) { number ->
                val data = record(first + recordCount + 1 + number)
                val reader = VarIntReader(data, 0)
                while (reader.position < data.size && data[reader.position] != 0.toByte()) {
                    val offset = reader.position
                    val length = reader.next()
                    if (reader.position + length > data.size) break
                    put(number * LABEL_RECORD_SIZE + offset, String(data, reader.position, length, charset))
                    reader.position += length
                }
            }
        }
    }

    fun label(offset: Int): String? = labels[offset]

    private fun readValues(data: ByteArray, start: Int, end: Int, controlByteCount: Int, tags: List<Tag>): Map<Int, List<Int>> {
        val reader = VarIntReader(data, start + controlByteCount)
        var control = start
        // D'abord l'annonce de chaque étiquette, en nombre de valeurs ou en octets ; les valeurs viennent toutes ensuite.
        val announced = mutableListOf<Triple<Tag, Int?, Int?>>()
        for (tag in tags) {
            if (tag.endsControlByte) {
                control++
                continue
            }
            val bits = data.u8(control) and tag.mask
            when {
                bits == 0 -> Unit
                bits == tag.mask && Integer.bitCount(tag.mask) > 1 -> announced += Triple(tag, null, reader.next())
                else -> announced += Triple(tag, bits shr Integer.numberOfTrailingZeros(tag.mask), null)
            }
        }
        return announced.associate { (tag, count, byteCount) ->
            tag.id to if (count != null) {
                List(count * tag.valuesPerEntry) { reader.next() }
            } else {
                val limit = minOf(reader.position + byteCount!!, end)
                buildList { while (reader.position < limit) add(reader.next()) }
            }
        }
    }

    private companion object {
        const val LABEL_RECORD_SIZE = 0x10000
    }
}

/** Entiers de longueur variable : sept bits par octet, le bit de poids fort marquant le dernier. */
private class VarIntReader(private val data: ByteArray, var position: Int) {
    fun next(): Int {
        var value = 0
        while (true) {
            val byte = data.u8(position++)
            value = (value shl 7) or (byte and 0x7F)
            if (byte and 0x80 != 0) return value
        }
    }
}

/** Retire les octets de service ajoutés à la fin d'un enregistrement de texte, un bloc par bit de [flags]. */
private fun withoutTrailer(data: ByteArray, flags: Int): ByteArray {
    var end = data.size
    repeat(Integer.bitCount(flags shr 1)) {
        var size = 0
        for (index in maxOf(0, end - 4) until end) {
            val byte = data.u8(index)
            if (byte and 0x80 != 0) size = 0
            size = (size shl 7) or (byte and 0x7F)
        }
        end = (end - size).coerceAtLeast(0)
    }
    if (flags and 1 != 0 && end > 0) end -= (data.u8(end - 1) and 3) + 1
    return data.copyOf(end.coerceAtLeast(0))
}

internal fun unpackPalmDoc(data: ByteArray): ByteArray {
    var out = ByteArray(data.size * 3 + 16)
    var size = 0
    fun put(byte: Int) {
        if (size == out.size) out = out.copyOf(size * 2)
        out[size++] = byte.toByte()
    }
    var index = 0
    while (index < data.size) {
        val code = data.u8(index++)
        when {
            code in 1..8 -> repeat(minOf(code, data.size - index)) { put(data.u8(index++)) }
            code < 0x80 -> put(code)
            code >= 0xC0 -> {
                put(' '.code)
                put(code xor 0x80)
            }
            index < data.size -> {
                val pair = (code shl 8) or data.u8(index++)
                val distance = (pair shr 3) and 0x7FF
                check(distance in 1..size) { "Texte Kindle abîmé" }
                repeat((pair and 7) + 3) { put(out[size - distance].toInt()) }
            }
        }
    }
    return out.copyOf(size)
}

/** Compression à dictionnaire des livres d'Amazon : un code de Huffman par phrase, elle-même compressée ou non. */
internal class HuffCdic(huff: ByteArray, dictionaries: List<ByteArray>) {

    private class Phrase(var bytes: ByteArray, var isPlain: Boolean)

    private val shortCodes = IntArray(256) { huff.u32(huff.u32(8) + 4 * it) }
    private val minCodes = LongArray(33)
    private val maxCodes = LongArray(33)
    private val phrases = mutableListOf<Phrase>()

    init {
        check(huff.hasMagic("HUFF"))
        val limits = huff.u32(12)
        for (length in 1..32) {
            minCodes[length] = huff.u32Long(limits + 8 * (length - 1)) shl (32 - length)
            maxCodes[length] = ((huff.u32Long(limits + 8 * (length - 1) + 4) + 1) shl (32 - length)) - 1
        }
        for (dictionary in dictionaries) {
            check(dictionary.hasMagic("CDIC"))
            val count = minOf(1 shl dictionary.u32(12), dictionary.u32(8) - phrases.size)
            repeat(count) {
                val start = 16 + dictionary.u16(16 + 2 * it)
                val length = dictionary.u16(start)
                phrases += Phrase(dictionary.copyOfRange(start + 2, start + 2 + (length and 0x7FFF)), isPlain = length and 0x8000 != 0)
            }
        }
    }

    fun unpack(data: ByteArray): ByteArray = unpack(data, depth = 0)

    private fun unpack(data: ByteArray, depth: Int): ByteArray {
        check(depth < MAX_DEPTH) { "Dictionnaire Kindle circulaire" }
        val out = ByteArrayOutputStream()
        var bit = 0
        val bitCount = data.size * 8
        while (bit < bitCount) {
            val code = bitsAt(data, bit)
            val short = shortCodes[(code ushr 24).toInt()]
            var length = short and 0x1F
            var maxCode = (((short ushr 8).toLong() + 1) shl (32 - length)) - 1
            if (short and 0x80 == 0) {
                while (code < minCodes[length]) length++
                maxCode = maxCodes[length]
            }
            bit += length
            if (length == 0 || bit > bitCount) break
            val phrase = phrases[((maxCode - code) shr (32 - length)).toInt()]
            if (!phrase.isPlain) {
                phrase.bytes = unpack(phrase.bytes, depth + 1)
                phrase.isPlain = true
            }
            out.write(phrase.bytes)
        }
        return out.toByteArray()
    }

    /** Les 32 bits à partir de [bit], complétés de zéros à la fin des données. */
    private fun bitsAt(data: ByteArray, bit: Int): Long {
        var value = 0L
        for (index in bit / 8..bit / 8 + 4) value = (value shl 8) or (if (index < data.size) data.u8(index).toLong() else 0L)
        return (value ushr (8 - bit % 8)) and 0xFFFFFFFFL
    }

    private companion object {
        const val MAX_DEPTH = 32
    }
}

private fun ByteArray.u8(offset: Int): Int = this[offset].toInt() and 0xFF
private fun ByteArray.u16(offset: Int): Int = (u8(offset) shl 8) or u8(offset + 1)
private fun ByteArray.u32(offset: Int): Int = (u16(offset) shl 16) or u16(offset + 2)
private fun ByteArray.u32Long(offset: Int): Long = u32(offset).toLong() and 0xFFFFFFFFL

/** Nombre d'éléments annoncé en [offset] : un fichier abîmé en annonce des milliards, qui réserveraient d'emblée leur place. */
private fun ByteArray.count(offset: Int, entrySize: Int): Int =
    u32(offset).also { check(it in 0..size / entrySize) { "Nombre d'éléments impossible : $it" } }

private fun ByteArray.startsWith(vararg prefix: Int): Boolean = size >= prefix.size && prefix.indices.all { u8(it) == prefix[it] }
private fun ByteArray.hasMagic(magic: String, offset: Int = 0): Boolean =
    offset >= 0 && size >= offset + magic.length && magic.indices.all { u8(offset + it) == magic[it].code }
