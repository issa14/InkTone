package com.inktone.feature.reader.rendering

import org.brotli.dec.BrotliInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer

/**
 * Police WOFF 2 rendue à sa forme TrueType ou OpenType, que lit `Typeface` (spécification W3C
 * WOFF 2.0) : les tables, compressées ensemble en Brotli, sont décompressées ; `glyf`, `loca` et
 * `hmtx`, transformées pour mieux se compresser, sont reconstruites. `null` pour un fichier qui
 * n'est pas un WOFF 2 lisible, ou pour une collection de polices.
 */
internal fun woff2ToSfnt(woff2: ByteArray): ByteArray? = try {
    decodeWoff2(woff2)
} catch (e: Exception) {
    null
}

private class Woff2Table(val tag: Int, val transformed: Boolean, val origLength: Int, val length: Int)

private fun decodeWoff2(data: ByteArray): ByteArray? {
    if (data.size < WOFF2_HEADER_SIZE) return null
    val header = ByteBuffer.wrap(data)
    if (header.getInt(0) != WOFF2_SIGNATURE) return null
    val flavor = header.getInt(4)
    if (flavor == TTC_FLAVOR) return null
    val numTables = header.getShort(12).toInt() and 0xFFFF
    val compressedSize = header.getInt(20)
    val directory = FontStream(data, WOFF2_HEADER_SIZE, data.size)
    val entries = List(numTables) {
        val flags = directory.u8()
        val tag = if (flags and 0x3F == 0x3F) directory.u32() else KNOWN_TAGS[flags and 0x3F]
        val version = flags shr 6
        val origLength = directory.base128()
        // Version 0 transforme glyf et loca, mais laisse les autres tables telles quelles.
        val transformed = if (tag == GLYF || tag == LOCA) version == 0 else version != 0
        Woff2Table(tag, transformed, origLength, if (transformed) directory.base128() else origLength)
    }
    require(compressedSize >= 0 && directory.position + compressedSize <= data.size)
    val total = entries.sumOf { it.length.toLong() }
    require(total <= MAX_FONT_BYTES)
    val stream = ByteArray(total.toInt())
    BrotliInputStream(ByteArrayInputStream(data, directory.position, compressedSize)).use { input ->
        var read = 0
        while (read < stream.size) {
            val n = input.read(stream, read, stream.size - read)
            require(n > 0) { "flux Brotli tronqué" }
            read += n
        }
    }

    val tables = sortedMapOf<UInt, ByteArray>()
    var offset = 0
    val transformed = HashMap<Int, ByteArray>()
    for (entry in entries) {
        val bytes = stream.copyOfRange(offset, offset + entry.length)
        offset += entry.length
        if (entry.transformed) transformed[entry.tag] = bytes else tables[entry.tag.toUInt()] = bytes
    }
    var xMins: IntArray? = null
    transformed[GLYF]?.let { glyf ->
        require(LOCA in transformed)
        val glyphs = reconstructGlyf(glyf)
        tables[GLYF.toUInt()] = glyphs.glyf
        tables[LOCA.toUInt()] = glyphs.loca
        xMins = glyphs.xMins
        // head doit annoncer le format de loca tel qu'il a été reconstruit.
        tables[HEAD.toUInt()]?.let { head -> ByteBuffer.wrap(head).putShort(HEAD_INDEX_TO_LOC_FORMAT, glyphs.indexFormat.toShort()) }
    }
    transformed[HMTX]?.let { hmtx ->
        val hhea = requireNotNull(tables[HHEA.toUInt()])
        val numHMetrics = ByteBuffer.wrap(hhea).getShort(HHEA_NUMBER_OF_HMETRICS).toInt() and 0xFFFF
        tables[HMTX.toUInt()] = reconstructHmtx(hmtx, numHMetrics, requireNotNull(xMins))
    }
    require(transformed.keys.all { it == GLYF || it == LOCA || it == HMTX })
    return assembleSfnt(flavor, tables)
}

private class Glyphs(val glyf: ByteArray, val loca: ByteArray, val xMins: IntArray, val indexFormat: Int)

/** Tables glyf et loca reconstruites depuis la forme transformée de glyf (WOFF 2.0, §5.1). */
private fun reconstructGlyf(data: ByteArray): Glyphs {
    val header = ByteBuffer.wrap(data)
    val optionFlags = header.getShort(2).toInt() and 0xFFFF
    val numGlyphs = header.getShort(4).toInt() and 0xFFFF
    val indexFormat = header.getShort(6).toInt() and 0xFFFF
    var position = GLYF_HEADER_SIZE
    fun nextStream(sizeOffset: Int): FontStream {
        val size = header.getInt(sizeOffset)
        require(size >= 0 && position + size <= data.size)
        return FontStream(data, position, position + size).also { position += size }
    }
    val contours = nextStream(8)
    val points = nextStream(12)
    val flags = nextStream(16)
    val glyphStream = nextStream(20)
    val composites = nextStream(24)
    val bboxes = nextStream(28)
    val instructions = nextStream(32)
    val overlap = if (optionFlags and 1 != 0) data.copyOfRange(position, position + (numGlyphs + 7) / 8) else null
    val bboxBitmap = bboxes.bytes(4 * ((numGlyphs + 31) / 32))

    val glyf = ByteArrayOutputStream()
    val out = DataOutputStream(glyf)
    val offsets = IntArray(numGlyphs + 1)
    val xMins = IntArray(numGlyphs)
    for (glyph in 0 until numGlyphs) {
        offsets[glyph] = glyf.size()
        val nContours = contours.i16()
        val explicitBbox = bboxBitmap[glyph shr 3].toInt() and (0x80 shr (glyph and 7)) != 0
        when {
            nContours == 0 -> require(!explicitBbox)
            nContours == -1 -> {
                require(explicitBbox)
                val bbox = bboxes.bytes(8)
                val start = composites.position
                var haveInstructions = false
                do {
                    val componentFlags = composites.u16()
                    composites.skip(2 + (if (componentFlags and ARG_1_AND_2_ARE_WORDS != 0) 4 else 2))
                    composites.skip(
                        when {
                            componentFlags and WE_HAVE_A_SCALE != 0 -> 2
                            componentFlags and WE_HAVE_AN_X_AND_Y_SCALE != 0 -> 4
                            componentFlags and WE_HAVE_A_TWO_BY_TWO != 0 -> 8
                            else -> 0
                        },
                    )
                    if (componentFlags and WE_HAVE_INSTRUCTIONS != 0) haveInstructions = true
                } while (componentFlags and MORE_COMPONENTS != 0)
                out.writeShort(-1)
                out.write(bbox)
                out.write(data, start, composites.position - start)
                if (haveInstructions) {
                    val length = glyphStream.u255()
                    out.writeShort(length)
                    out.write(instructions.bytes(length))
                }
                xMins[glyph] = ByteBuffer.wrap(bbox).getShort(0).toInt()
            }
            nContours > 0 -> {
                var total = 0
                val endPoints = IntArray(nContours) {
                    total += points.u255()
                    total - 1
                }
                val dx = IntArray(total)
                val dy = IntArray(total)
                val onCurve = BooleanArray(total)
                for (point in 0 until total) {
                    val flag = flags.u8()
                    onCurve[point] = flag and 0x80 == 0
                    decodeTriplet(flag and 0x7F, glyphStream, dx, dy, point)
                }
                val instructionLength = glyphStream.u255()
                var x = 0
                var y = 0
                var xMin = Int.MAX_VALUE
                var yMin = Int.MAX_VALUE
                var xMax = Int.MIN_VALUE
                var yMax = Int.MIN_VALUE
                for (point in 0 until total) {
                    x += dx[point]
                    y += dy[point]
                    xMin = minOf(xMin, x); xMax = maxOf(xMax, x)
                    yMin = minOf(yMin, y); yMax = maxOf(yMax, y)
                }
                if (explicitBbox) {
                    xMin = bboxes.i16(); yMin = bboxes.i16(); xMax = bboxes.i16(); yMax = bboxes.i16()
                } else if (total == 0) {
                    xMin = 0; yMin = 0; xMax = 0; yMax = 0
                }
                out.writeShort(nContours)
                out.writeShort(xMin); out.writeShort(yMin); out.writeShort(xMax); out.writeShort(yMax)
                endPoints.forEach { out.writeShort(it) }
                out.writeShort(instructionLength)
                out.write(instructions.bytes(instructionLength))
                val overlapping = overlap != null && overlap[glyph shr 3].toInt() and (0x80 shr (glyph and 7)) != 0
                for (point in 0 until total) {
                    var flag = if (onCurve[point]) ON_CURVE_POINT else 0
                    if (point == 0 && overlapping) flag = flag or OVERLAP_SIMPLE
                    flag = flag or coordinateFlag(dx[point], X_SHORT_VECTOR, X_IS_SAME_OR_POSITIVE)
                    flag = flag or coordinateFlag(dy[point], Y_SHORT_VECTOR, Y_IS_SAME_OR_POSITIVE)
                    out.writeByte(flag)
                }
                dx.forEach { writeCoordinate(out, it) }
                dy.forEach { writeCoordinate(out, it) }
                xMins[glyph] = xMin
            }
            else -> error("nombre de contours invalide : $nContours")
        }
        while (glyf.size() % 4 != 0) out.writeByte(0)
    }
    offsets[numGlyphs] = glyf.size()

    val loca = ByteArrayOutputStream()
    val locaOut = DataOutputStream(loca)
    for (value in offsets) {
        if (indexFormat == 0) locaOut.writeShort(value / 2) else locaOut.writeInt(value)
    }
    require(indexFormat == 1 || glyf.size() / 2 <= 0xFFFF)
    return Glyphs(glyf.toByteArray(), loca.toByteArray(), xMins, indexFormat)
}

/** Déplacement d'un point codé en triplet (WOFF 2.0, §5.2) ; [flag] sans son bit de point hors courbe. */
private fun decodeTriplet(flag: Int, stream: FontStream, dx: IntArray, dy: IntArray, point: Int) {
    fun withSign(sign: Int, value: Int) = if (sign and 1 != 0) value else -value
    when {
        flag < 10 -> {
            dx[point] = 0
            dy[point] = withSign(flag, ((flag and 14) shl 7) + stream.u8())
        }
        flag < 20 -> {
            dx[point] = withSign(flag, (((flag - 10) and 14) shl 7) + stream.u8())
            dy[point] = 0
        }
        flag < 84 -> {
            val b0 = flag - 20
            val b1 = stream.u8()
            dx[point] = withSign(flag, 1 + (b0 and 0x30) + (b1 shr 4))
            dy[point] = withSign(flag shr 1, 1 + ((b0 and 0x0C) shl 2) + (b1 and 0x0F))
        }
        flag < 120 -> {
            val b0 = flag - 84
            dx[point] = withSign(flag, 1 + ((b0 / 12) shl 8) + stream.u8())
            dy[point] = withSign(flag shr 1, 1 + (((b0 % 12) shr 2) shl 8) + stream.u8())
        }
        flag < 124 -> {
            val b0 = stream.u8()
            val b1 = stream.u8()
            dx[point] = withSign(flag, (b0 shl 4) + (b1 shr 4))
            dy[point] = withSign(flag shr 1, ((b1 and 0x0F) shl 8) + stream.u8())
        }
        else -> {
            dx[point] = withSign(flag, stream.u16())
            dy[point] = withSign(flag shr 1, stream.u16())
        }
    }
}

/** Bits d'un point TrueType pour un déplacement : nul, court (un octet et son signe) ou long. */
private fun coordinateFlag(delta: Int, short: Int, sameOrPositive: Int): Int = when {
    delta == 0 -> sameOrPositive
    delta in -255..255 -> short or (if (delta > 0) sameOrPositive else 0)
    else -> 0
}

private fun writeCoordinate(out: DataOutputStream, delta: Int) {
    when {
        delta == 0 -> Unit
        delta in -255..255 -> out.writeByte(kotlin.math.abs(delta))
        else -> out.writeShort(delta)
    }
}

/** Table hmtx reconstruite : les approches latérales omises sont le xMin de chaque glyphe (§5.4). */
private fun reconstructHmtx(data: ByteArray, numHMetrics: Int, xMins: IntArray): ByteArray {
    val stream = FontStream(data, 0, data.size)
    val flags = stream.u8()
    require(numHMetrics in 1..xMins.size)
    val advances = IntArray(numHMetrics) { stream.u16() }
    val bearings = IntArray(xMins.size) { glyph ->
        val omitted = if (glyph < numHMetrics) flags and 1 != 0 else flags and 2 != 0
        if (omitted) xMins[glyph] else 0
    }
    for (glyph in 0 until numHMetrics) if (flags and 1 == 0) bearings[glyph] = stream.i16()
    for (glyph in numHMetrics until xMins.size) if (flags and 2 == 0) bearings[glyph] = stream.i16()
    val bytes = ByteArrayOutputStream()
    val out = DataOutputStream(bytes)
    for (glyph in xMins.indices) {
        if (glyph < numHMetrics) out.writeShort(advances[glyph])
        out.writeShort(bearings[glyph])
    }
    return bytes.toByteArray()
}

/** Fichier sfnt : répertoire trié par étiquette, tables alignées sur 4 octets, sommes de contrôle. */
private fun assembleSfnt(flavor: Int, tables: Map<UInt, ByteArray>): ByteArray {
    val numTables = tables.size
    var entrySelector = 0
    while (1 shl (entrySelector + 1) <= numTables) entrySelector++
    val searchRange = (1 shl entrySelector) * 16
    val directorySize = 12 + numTables * 16
    val output = ByteBuffer.allocate(directorySize + tables.values.sumOf { (it.size + 3) and 3.inv() })
    output.putInt(flavor)
    output.putShort(numTables.toShort())
    output.putShort(searchRange.toShort())
    output.putShort(entrySelector.toShort())
    output.putShort((numTables * 16 - searchRange).toShort())
    tables[HEAD.toUInt()]?.let { ByteBuffer.wrap(it).putInt(HEAD_CHECKSUM_ADJUSTMENT, 0) }
    var offset = directorySize
    var headOffset = -1
    tables.forEach { (tag, bytes) ->
        if (tag == HEAD.toUInt()) headOffset = offset
        output.putInt(tag.toInt())
        output.putInt(checksum(bytes, 0, bytes.size))
        output.putInt(offset)
        output.putInt(bytes.size)
        offset += (bytes.size + 3) and 3.inv()
    }
    tables.values.forEach { bytes ->
        output.put(bytes)
        repeat(((bytes.size + 3) and 3.inv()) - bytes.size) { output.put(0) }
    }
    val font = output.array()
    if (headOffset >= 0) {
        ByteBuffer.wrap(font).putInt(headOffset + HEAD_CHECKSUM_ADJUSTMENT, (0xB1B0AFBAL - checksum(font, 0, font.size).toUInt().toLong()).toInt())
    }
    return font
}

private fun checksum(bytes: ByteArray, from: Int, to: Int): Int {
    var sum = 0
    var i = from
    while (i < to) {
        var word = 0
        for (k in 0 until 4) word = (word shl 8) or (if (i + k < to) bytes[i + k].toInt() and 0xFF else 0)
        sum += word
        i += 4
    }
    return sum
}

/** Lecture bornée d'un flux d'octets big-endian. */
private class FontStream(private val data: ByteArray, var position: Int, private val end: Int) {
    fun u8(): Int {
        require(position < end) { "flux épuisé" }
        return data[position++].toInt() and 0xFF
    }

    fun u16(): Int = (u8() shl 8) or u8()

    fun i16(): Int = u16().toShort().toInt()

    fun u32(): Int = (u16() shl 16) or u16()

    fun skip(count: Int) {
        require(position + count <= end) { "flux épuisé" }
        position += count
    }

    fun bytes(count: Int): ByteArray {
        require(count >= 0 && position + count <= end) { "flux épuisé" }
        return data.copyOfRange(position, position + count).also { position += count }
    }

    /** Entier « 255UInt16 » de WOFF 2. */
    fun u255(): Int = when (val code = u8()) {
        253 -> u16()
        254 -> u8() + 506
        255 -> u8() + 253
        else -> code
    }

    /** Entier « UIntBase128 » de WOFF 2 : au plus cinq octets, sans zéro de tête. */
    fun base128(): Int {
        var value = 0L
        repeat(5) { index ->
            val byte = u8()
            require(!(index == 0 && byte == 0x80))
            value = (value shl 7) or (byte and 0x7F).toLong()
            require(value <= 0xFFFFFFFFL)
            if (byte and 0x80 == 0) {
                require(value <= Int.MAX_VALUE)
                return value.toInt()
            }
        }
        error("UIntBase128 trop long")
    }
}

private fun tag(name: String): Int = name.fold(0) { acc, c -> (acc shl 8) or c.code }

/** Étiquettes que le répertoire d'un WOFF 2 désigne par leur rang (WOFF 2.0, §4.2). */
private val KNOWN_TAGS = listOf(
    "cmap", "head", "hhea", "hmtx", "maxp", "name", "OS/2", "post", "cvt ", "fpgm", "glyf", "loca", "prep", "CFF ",
    "VORG", "EBDT", "EBLC", "gasp", "hdmx", "kern", "LTSH", "PCLT", "VDMX", "vhea", "vmtx", "BASE", "GDEF", "GPOS",
    "GSUB", "EBSC", "JSTF", "MATH", "CBDT", "CBLC", "COLR", "CPAL", "SVG ", "sbix", "acnt", "avar", "bdat", "bloc",
    "bsln", "cvar", "fdsc", "feat", "fmtx", "fvar", "gvar", "hsty", "just", "lcar", "mort", "morx", "opbd", "prop",
    "trak", "Zapf", "Silf", "Glat", "Gloc", "Feat", "Sill",
).map(::tag)

private val GLYF = tag("glyf")
private val LOCA = tag("loca")
private val HMTX = tag("hmtx")
private val HHEA = tag("hhea")
private val HEAD = tag("head")
private val WOFF2_SIGNATURE = tag("wOF2")
private val TTC_FLAVOR = tag("ttcf")

private const val WOFF2_HEADER_SIZE = 48
private const val GLYF_HEADER_SIZE = 36
private const val HEAD_CHECKSUM_ADJUSTMENT = 8
private const val HEAD_INDEX_TO_LOC_FORMAT = 50
private const val HHEA_NUMBER_OF_HMETRICS = 34
private const val MAX_FONT_BYTES = 32L * 1024 * 1024

private const val ON_CURVE_POINT = 0x01
private const val X_SHORT_VECTOR = 0x02
private const val Y_SHORT_VECTOR = 0x04
private const val X_IS_SAME_OR_POSITIVE = 0x10
private const val Y_IS_SAME_OR_POSITIVE = 0x20
private const val OVERLAP_SIMPLE = 0x40

private const val ARG_1_AND_2_ARE_WORDS = 0x0001
private const val WE_HAVE_A_SCALE = 0x0008
private const val MORE_COMPONENTS = 0x0020
private const val WE_HAVE_AN_X_AND_Y_SCALE = 0x0040
private const val WE_HAVE_A_TWO_BY_TWO = 0x0080
private const val WE_HAVE_INSTRUCTIONS = 0x0100
