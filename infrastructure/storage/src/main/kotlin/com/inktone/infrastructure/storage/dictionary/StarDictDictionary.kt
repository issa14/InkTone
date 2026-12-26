package com.inktone.infrastructure.storage.dictionary

import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.InstalledDictionary
import java.io.Closeable
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream

/** En-tête `.ifo` d'un dictionnaire StarDict. */
internal class StarDictInfo(val name: String, val wordCount: Int, val synonymCount: Int, val offsetBits: Int, val fieldTypes: String?) {
    companion object {
        private const val MAGIC = "StarDict's dict ifo file"

        fun parse(text: String, fallbackName: String): StarDictInfo {
            val lines = text.removePrefix("\uFEFF").lines()
            require(lines.first().trim() == MAGIC) { "en-tête StarDict absent" }
            val values = lines.drop(1).filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
            val offsetBits = values["idxoffsetbits"]?.toIntOrNull() ?: 32
            require(offsetBits == 32 || offsetBits == 64) { "idxoffsetbits inconnu : $offsetBits" }
            return StarDictInfo(
                name = values["bookname"]?.takeIf { it.isNotBlank() } ?: fallbackName,
                wordCount = values["wordcount"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                synonymCount = values["synwordcount"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                offsetBits = offsetBits,
                fieldTypes = values["sametypesequence"]?.takeIf { it.isNotEmpty() },
            )
        }
    }
}

/** Dictionnaire installé, ouvert sur son dossier. N'est pas sûr entre plusieurs fils. */
internal class StarDictDictionary private constructor(
    private val directory: File,
    private val info: StarDictInfo,
    private val index: SortedWordFile,
    private val synonyms: SortedWordFile?,
    private val synonymTargets: ByteBuffer?,
    private val data: DictionaryData,
) : Closeable {

    val installed: InstalledDictionary get() = InstalledDictionary(directory.name, info.name, info.wordCount)

    /** Articles de la première des [forms] connue, comme mot-vedette ou comme synonyme. */
    fun lookup(forms: List<String>): List<DictionaryEntry> {
        for (form in forms) {
            val inflected = synonymPositions(form).toSet()
            val candidates = (index.find(form) + inflected).distinct().take(MAX_CANDIDATES)
                .mapNotNull { position -> entryAt(position)?.let { Candidate(it, isBaseOf = position in inflected) } }
            if (candidates.isNotEmpty()) return candidates.sortedWith(byRelevance(form, candidates)).take(MAX_ENTRIES).map { it.entry }
        }
        return emptyList()
    }

    /**
     * La casse exacte d'abord : « Mars » n'est pas « mars », mais les deux peuvent servir. Puis le nom commun
     * avant le nom propre, et l'article le plus fourni avant une simple variante (« œil » avant « oeil »).
     * Un mot-vedette bien plus fourni que la forme cherchée la précède : « went » est « go » avant d'être
     * un vieux nom, mais « building » reste un bâtiment avant « build ».
     */
    private fun byRelevance(form: String, candidates: List<Candidate>): Comparator<Candidate> {
        val exactLength = candidates.filter { it.entry.headword == form }.maxOfOrNull { it.entry.definition.length } ?: 0
        val isCommonWord = form.first().isLowerCase()
        return compareBy(
            { (entry, isBase) ->
                when {
                    entry.headword == form -> 1
                    entry.headword.first().isUpperCase() -> 3
                    isBase && isCommonWord && entry.definition.length >= exactLength * PROMINENT_BASE -> 0
                    else -> 2
                }
            },
            { -it.entry.definition.length },
        )
    }

    /** Article trouvé pour une forme ; [isBaseOf] si cette forme en est une flexion. */
    private data class Candidate(val entry: DictionaryEntry, val isBaseOf: Boolean)

    private fun synonymPositions(form: String): List<Int> {
        val file = synonyms ?: return emptyList()
        val targets = synonymTargets ?: return emptyList()
        return file.find(form).mapNotNull { position ->
            val rank = file.intAt(file.payloadAt(position))
            if (rank in 0 until targets.capacity() / Int.SIZE_BYTES) targets.getInt(rank * Int.SIZE_BYTES) else null
        }
    }

    private fun entryAt(position: Int): DictionaryEntry? {
        val payload = index.payloadAt(position)
        val wide = info.offsetBits == 64
        val offset = if (wide) index.longAt(payload) else index.intAt(payload).toLong() and 0xffffffffL
        val size = index.intAt(payload + if (wide) Long.SIZE_BYTES else Int.SIZE_BYTES)
        if (size !in 0..MAX_ENTRY_BYTES) return null
        val fields = parseFields(data.read(offset, size), info.fieldTypes)
        val isHtml = fields.any { it.first in HTML_TYPES }
        val definition = fields.mapNotNull { (type, text) -> renderField(type, text, isHtml) }
            .joinToString(if (isHtml) "<br>" else "\n")
            .trim()
        if (definition.isEmpty()) return null
        val headword = index.wordAt(position).ifEmpty { return null }
        return DictionaryEntry(headword, info.name, definition, isHtml, isTranslation = installed.languages?.isTranslation == true)
    }

    override fun close() = data.close()

    companion object {
        private const val INFO = "dictionary.ifo"
        private const val INDEX = "words.idx"
        private const val INDEX_TABLE = "words.table"
        private const val INDEX_ORDER = "words.order"
        private const val SYNONYMS = "synonyms.syn"
        private const val SYNONYMS_TABLE = "synonyms.table"
        private const val DATA = "articles.dict"
        private const val DATA_ZIPPED = "articles.dict.dz"
        private const val MAX_ENTRIES = 8
        private const val MAX_CANDIDATES = 24

        /** Réglé sur une centaine de formes françaises et anglaises courantes des dictionnaires proposés. */
        private const val PROMINENT_BASE = 4
        private const val MAX_ENTRY_BYTES = 4 shl 20

        fun open(directory: File): StarDictDictionary {
            val info = StarDictInfo.parse(File(directory, INFO).readText(), directory.name)
            val synonyms = File(directory, SYNONYMS).takeIf { it.isFile }
            val zipped = File(directory, DATA_ZIPPED)
            return StarDictDictionary(
                directory = directory,
                info = info,
                index = SortedWordFile(File(directory, INDEX), File(directory, INDEX_TABLE)),
                synonyms = synonyms?.let { SortedWordFile(it, File(directory, SYNONYMS_TABLE)) },
                synonymTargets = synonyms?.let { File(directory, INDEX_ORDER).mapReadOnly() },
                data = if (zipped.isFile) requireNotNull(DictZipFile.open(zipped)) else PlainDictionaryData(File(directory, DATA)),
            )
        }

        /**
         * Installe dans [target] le dictionnaire dont les fichiers bruts sont dans [files], par extension
         * (`ifo`, `idx`, `idx.gz`, `dict`, `dict.dz`, `syn`, `syn.dz`), puis en lit un article : un dictionnaire
         * illisible est refusé ici, pas au milieu d'un livre.
         */
        fun install(files: Map<String, File>, fallbackName: String, target: File) {
            val ifo = requireNotNull(files["ifo"]) { "fichier .ifo absent" }
            val info = StarDictInfo.parse(ifo.readText(), fallbackName)
            target.mkdirs()
            ifo.copyTo(File(target, INFO))

            val index = File(target, INDEX)
            unpack(files["idx"], files["idx.gz"] ?: files["idx.dz"], index, "fichier .idx absent")
            val payload = info.offsetBits / Byte.SIZE_BITS + Int.SIZE_BYTES
            val positions = SortedWordFile.buildTable(index, payload, info.wordCount, File(target, INDEX_TABLE))
            require(positions.isNotEmpty()) { "dictionnaire vide" }

            val hasSynonyms = files["syn"] != null || files["syn.dz"] != null || files["syn.gz"] != null
            if (hasSynonyms) {
                val synonyms = File(target, SYNONYMS)
                unpack(files["syn"], files["syn.dz"] ?: files["syn.gz"], synonyms, "")
                SortedWordFile.buildTable(synonyms, Int.SIZE_BYTES, info.synonymCount, File(target, SYNONYMS_TABLE))
                DataOutputStream(File(target, INDEX_ORDER).outputStream().buffered(1 shl 16)).use { out -> positions.forEach(out::writeInt) }
            }

            val zipped = files["dict.dz"] ?: files["dict.gz"]
            val seekable = zipped != null && DictZipFile.open(zipped)?.use { true } == true
            if (files["dict"] == null && seekable) {
                zipped!!.move(File(target, DATA_ZIPPED))
            } else {
                unpack(files["dict"], zipped, File(target, DATA), "fichier .dict absent")
            }

            open(target).use { dictionary ->
                requireNotNull(positions.take(PROBED_ENTRIES).firstNotNullOfOrNull(dictionary::entryAt)) { "aucun article lisible" }
            }
        }

        private const val PROBED_ENTRIES = 50

        private fun unpack(plain: File?, zipped: File?, target: File, missing: String) {
            when {
                plain != null -> plain.move(target)
                zipped != null -> GZIPInputStream(zipped.inputStream().buffered()).use { input -> target.outputStream().use(input::copyTo) }
                else -> throw IllegalArgumentException(missing)
            }
        }

        private fun File.move(target: File) {
            if (!renameTo(target)) copyTo(target, overwrite = true)
        }
    }
}

private val HTML_TYPES = setOf('h', 'g', 'x')

/** Champs textuels d'un article : `sametypesequence` donne leurs types, sinon chacun est précédé du sien. */
internal fun parseFields(data: ByteArray, sameTypes: String?): List<Pair<Char, String>> {
    val fields = mutableListOf<Pair<Char, String>>()
    var cursor = 0
    var rank = 0
    while (cursor < data.size && (sameTypes == null || rank < sameTypes.length)) {
        val type = if (sameTypes != null) sameTypes[rank] else data[cursor++].toInt().toChar()
        val isLast = sameTypes != null && rank == sameTypes.lastIndex
        rank++
        val end: Int
        val next: Int
        if (isLast) {
            end = data.size
            next = data.size
        } else if (type.isUpperCase()) {
            if (cursor + Int.SIZE_BYTES > data.size) break
            val size = ByteBuffer.wrap(data).getInt(cursor)
            cursor += Int.SIZE_BYTES
            if (size < 0 || size > data.size - cursor) break
            end = cursor + size
            next = end
        } else {
            end = (cursor until data.size).firstOrNull { data[it] == 0.toByte() } ?: data.size
            next = end + 1
        }
        // Majuscule : image ou son, sans rendu ici.
        if (!type.isUpperCase()) fields += type to String(data, cursor, end - cursor, Charsets.UTF_8).trimEnd('\u0000')
        cursor = next
    }
    return fields
}

/** Un champ prêt à afficher, en HTML si l'article en porte ; `null` pour un type sans texte à lire. */
private fun renderField(type: Char, text: String, asHtml: Boolean): String? {
    if (text.isBlank()) return null
    return when (type) {
        // Couleurs pensées pour une page blanche : illisibles sur un thème sombre ou sépia.
        'h', 'g' -> text.replace(UNREADABLE_ELEMENTS, "").replace(FONT_COLOR, "$1")
        'x' -> text.replace(XDXF_HEADWORD, "")
            .replace(XDXF_LINK) { """<a href="bword://${it.groupValues[1]}">${it.groupValues[1]}</a>""" }
            .trim()
            .replace("\n", "<br>")
        'r' -> null
        't' -> "/$text/".let { if (asHtml) it.escaped() else it }
        else -> if (asHtml) text.escaped().replace("\n", "<br>") else text
    }
}

private fun String.escaped() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

private val UNREADABLE_ELEMENTS =
    Regex("<(style|script|head)\\b[^>]*>.*?</\\1\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val FONT_COLOR = Regex("""(<font\b[^>]*?)\s+color\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)""", RegexOption.IGNORE_CASE)
private val XDXF_HEADWORD = Regex("<k>.*?</k>", RegexOption.DOT_MATCHES_ALL)
private val XDXF_LINK = Regex("<kref[^>]*>(.*?)</kref>", RegexOption.DOT_MATCHES_ALL)
