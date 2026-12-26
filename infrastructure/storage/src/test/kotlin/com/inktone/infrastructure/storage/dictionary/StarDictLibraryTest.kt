package com.inktone.infrastructure.storage.dictionary

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StarDictLibraryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var root: File
    private lateinit var library: StarDictLibrary

    @Before
    fun setUp() {
        root = File(folder.root, "dictionaries")
        library = StarDictLibrary(root, freeSpace = { Long.MAX_VALUE })
    }

    private val french = listOf(
        "arbre" to "Végétal ligneux.",
        "Mars" to "Planète.",
        "mars" to "Troisième mois.",
        "manger" to "Avaler un aliment.",
        "œuvre" to "Travail.",
        "élan" to "Mouvement.",
    )

    @Test
    fun `une archive zip s installe et un mot s y trouve`() {
        val added = library.import(listOf(source("dico.zip", zip(files(french)))))

        assertEquals(listOf("Dico"), added.map { it.name })
        assertEquals(french.size, added.single().wordCount)
        assertEquals("Végétal ligneux.", library.lookup(listOf("arbre")).single().definition)
        assertEquals("Mouvement.", library.lookup(listOf("élan")).single().definition)
        assertTrue(library.lookup(listOf("zèbre")).isEmpty())
    }

    @Test
    fun `une archive tar bz2 et des fichiers choisis un a un s installent aussi`() {
        assertEquals(1, library.import(listOf(source("dico.tar.bz2", tar(files(french), ::BZip2CompressorOutputStream)))).size)
        assertEquals(1, library.import(files(french).map { (name, bytes) -> source(name, bytes) }).size)
        assertEquals(2, library.lookup(listOf("arbre")).size)
    }

    @Test
    fun `la casse exacte repond en premier`() {
        library.import(listOf(source("d.zip", zip(files(french)))))
        assertEquals(listOf("mars", "Mars"), library.lookup(listOf("mars")).map { it.headword })
        assertEquals(listOf("Mars", "mars"), library.lookup(listOf("Mars")).map { it.headword })
    }

    @Test
    fun `la premiere forme connue l emporte`() {
        library.import(listOf(source("d.zip", zip(files(french)))))
        assertEquals(listOf("arbre"), library.lookup(listOf("arbres", "arbre", "manger")).map { it.headword })
    }

    @Test
    fun `une forme conjuguee mene a son article par les synonymes`() {
        library.import(listOf(source("d.zip", zip(files(french, synonyms = listOf("mangeait" to 3, "mangea" to 3))))))
        assertEquals("manger", library.lookup(listOf("mangeait")).single().headword)
    }

    @Test
    fun `un index mal trie reste cherchable et ses synonymes justes`() {
        val shuffled = listOf("zèle", "arbre", "manger", "Bois", "élan", "chat").map { it to "Article de $it" }
        library.import(listOf(source("d.zip", zip(files(shuffled, synonyms = listOf("mangeait" to 2, "chats" to 5), sort = false)))))
        shuffled.forEach { (word, _) -> assertEquals(word, library.lookup(listOf(word)).single().headword) }
        assertEquals("manger", library.lookup(listOf("mangeait")).single().headword)
        assertEquals("chat", library.lookup(listOf("chats")).single().headword)
    }

    @Test
    fun `un dictzip se lit sans etre decompresse, meme a cheval sur deux blocs`() {
        val long = (1..400).map { "mot%04d".format(it) to "Définition numéro $it, ${"x".repeat(it % 37)}." }
        val files = files(long).toMutableMap()
        files["d.dict.dz"] = dictzip(files.remove("d.dict")!!, chunk = 100)
        val id = library.import(listOf(source("d.zip", zip(files)))).single().id

        assertTrue(File(root, "$id/articles.dict.dz").isFile)
        long.forEach { (word, definition) -> assertEquals(definition, library.lookup(listOf(word)).single().definition) }
    }

    @Test
    fun `un gzip ordinaire est decompresse`() {
        val files = files(french).toMutableMap()
        files["d.dict.dz"] = gzip(files.remove("d.dict")!!)
        files["d.idx.gz"] = gzip(files.remove("d.idx")!!)
        library.import(listOf(source("d.zip", zip(files))))
        assertEquals("Travail.", library.lookup(listOf("œuvre")).single().definition)
    }

    @Test
    fun `une archive sans dictionnaire ou abimee ne laisse rien`() {
        val truncated = files(french).toMutableMap().also { it["d.idx"] = it.getValue("d.idx").copyOf(20) }
        val withoutText = files(french) - "d.dict"
        listOf(zip(mapOf("lisez-moi.txt" to ByteArray(3))), zip(truncated), zip(withoutText), ByteArray(0)).forEach { bytes ->
            assertTrue(runCatching { library.import(listOf(source("d.zip", bytes))) }.isFailure)
            assertTrue(library.installed().isEmpty())
            assertEquals(emptyList<String>(), root.list().orEmpty().toList())
        }
    }

    @Test
    fun `une archive ne remplit pas le telephone`() {
        val full = StarDictLibrary(root, freeSpace = { 0L })
        assertTrue(runCatching { full.import(listOf(source("d.zip", zip(files(french))))) }.isFailure)
        assertEquals(emptyList<String>(), root.list().orEmpty().toList())
    }

    @Test
    fun `un nom d archive ne sort jamais du dossier`() {
        library.import(listOf(source("d.zip", zip(files(french).mapKeys { "../../${it.key}" }))))
        assertEquals(listOf("dictionaries"), folder.root.list()!!.toList())
    }

    @Test
    fun `un dictionnaire supprime ne repond plus, et un redemarrage retrouve les autres`() {
        val first = library.import(listOf(source("a.zip", zip(files(french))))).single()
        library.import(listOf(source("b.zip", zip(files(listOf("arbre" to "Autre article."))))))
        library.delete(first.id)

        assertEquals("Autre article.", library.lookup(listOf("arbre")).single().definition)
        assertEquals(1, StarDictLibrary(root).installed().size)
        assertFalse(File(root, first.id).exists())
    }

    @Test
    fun `les champs d un article se lisent selon leurs types`() {
        val typed = "tarbʁ\u0000m1. Végétal\u0000".toByteArray()
        assertEquals(listOf('t' to "arbʁ", 'm' to "1. Végétal"), parseFields(typed, null))
        assertEquals(listOf('t' to "arbʁ", 'h' to "<b>x</b>"), parseFields("arbʁ\u0000<b>x</b>".toByteArray(), "th"))
        val withPicture = byteArrayOf(0, 0, 0, 2, 9, 9) + "texte".toByteArray()
        assertEquals(listOf('m' to "texte"), parseFields(withPicture, "Pm"))
    }

    @Test
    fun `un article html garde ses liens et perd ses styles`() {
        library.import(listOf(source("d.zip", zip(files(listOf("a" to "<style>b{}</style><b>A</b> <a href=\"bword://b\">b</a>"), types = "h")))))
        val entry = library.lookup(listOf("a")).single()
        assertTrue(entry.isHtml)
        assertEquals("<b>A</b> <a href=\"bword://b\">b</a>", entry.definition)
    }

    @Test
    fun `un article xdxf devient du html`() {
        library.import(listOf(source("d.zip", zip(files(listOf("a" to "<k>a</k>\nVoir <kref>b</kref>"), types = "x")))))
        assertEquals("Voir <a href=\"bword://b\">b</a>", library.lookup(listOf("a")).single().definition)
    }

    private fun named(bookName: String, words: List<Pair<String, String>>, synonyms: List<Pair<String, Int>> = emptyList()) = files(words, synonyms)
        .mapValues { (name, bytes) -> if (name.endsWith(".ifo")) String(bytes).replace(Regex("bookname=.*"), "bookname=$bookName").toByteArray() else bytes }

    @Test
    fun `les definitions precedent les traductions, et une autre langue se tait`() {
        library.import(listOf(source("a.zip", zip(named("FreeDict (fr-en)", listOf("pain" to "bread"))))))
        library.import(listOf(source("b.zip", zip(named("FreeDict (en-fr)", listOf("pain" to "douleur"))))))
        library.import(listOf(source("c.zip", zip(named("reader.dict FR", listOf("pain" to "Aliment."))))))

        val french = library.lookup(listOf("pain"), "fr")
        assertEquals(listOf("Aliment." to false, "bread" to true), french.map { it.definition to it.isTranslation })
        assertEquals(listOf("douleur"), library.lookup(listOf("pain"), "en").map { it.definition })
        assertEquals(3, library.lookup(listOf("pain")).size)
    }

    @Test
    fun `le nom commun precede le nom propre, et l article fourni une simple variante`() {
        val words = listOf("Cheval" to "Signe du zodiaque chinois.", "cheval" to "Mammifère.", "oeil" to "Variante.", "œil" to "Organe de la vue.")
        library.import(listOf(source("d.zip", zip(files(words, synonyms = listOf("chevaux" to 0, "chevaux" to 1, "yeux" to 2, "yeux" to 3), sort = false)))))

        assertEquals(listOf("cheval", "Cheval"), library.lookup(listOf("Chevaux")).map { it.headword })
        assertEquals(listOf("œil", "oeil"), library.lookup(listOf("yeux")).map { it.headword })
    }

    @Test
    fun `une flexion mene d abord a sa forme de base, sauf si elle a son propre sens`() {
        val words = listOf(
            "build" to "To construct something.", "building" to "A closed structure with walls and a roof.",
            "go" to "To move from one place to another, and many other senses besides.", "went" to "A path.",
            "marier" to "Unir deux personnes, et bien d'autres sens encore.", "Marie" to "Prénom.",
        )
        library.import(listOf(source("d.zip", zip(files(words, synonyms = listOf("Marie" to 4, "building" to 0, "went" to 2), sort = false)))))

        assertEquals(listOf("go", "went"), library.lookup(listOf("went")).map { it.headword })
        assertEquals(listOf("building", "build"), library.lookup(listOf("building")).map { it.headword })
        assertEquals("une majuscule garde le nom propre devant", listOf("Marie", "marier"), library.lookup(listOf("Marie")).map { it.headword })
    }

    private fun source(name: String, bytes: ByteArray) = DictionarySource(name) { bytes.inputStream() }

    /** Fichiers StarDict bruts ; un synonyme cite le rang de son mot dans [words]. */
    private fun files(
        words: List<Pair<String, String>>,
        synonyms: List<Pair<String, Int>> = emptyList(),
        types: String = "m",
        sort: Boolean = true,
    ): Map<String, ByteArray> {
        val byteOrder = Comparator<String> { a, b ->
            val x = a.toByteArray().map { it.toInt() and 0xff }.map { if (it in 65..90) it + 32 else it }
            val y = b.toByteArray().map { it.toInt() and 0xff }.map { if (it in 65..90) it + 32 else it }
            x.zip(y).firstOrNull { it.first != it.second }?.let { it.first - it.second } ?: (x.size - y.size)
        }
        val ordered = if (sort) words.sortedWith { a, b -> byteOrder.compare(a.first, b.first) } else words
        val dict = ByteArrayOutputStream()
        val idx = ByteArrayOutputStream()
        ordered.forEach { (word, definition) ->
            val bytes = definition.toByteArray()
            idx.write(word.toByteArray() + 0)
            DataOutputStream(idx).run { writeInt(dict.size()); writeInt(bytes.size) }
            dict.write(bytes)
        }
        val result = linkedMapOf("d.idx" to idx.toByteArray(), "d.dict" to dict.toByteArray())
        if (synonyms.isNotEmpty()) {
            val syn = ByteArrayOutputStream()
            synonyms.sortedWith { a, b -> byteOrder.compare(a.first, b.first) }.forEach { (word, rank) ->
                syn.write(word.toByteArray() + 0)
                DataOutputStream(syn).writeInt(ordered.indexOf(words[rank]))
            }
            result["d.syn"] = syn.toByteArray()
        }
        result["d.ifo"] = """
            StarDict's dict ifo file
            version=2.4.2
            bookname=Dico
            wordcount=${words.size}
            synwordcount=${synonyms.size}
            idxfilesize=${idx.size()}
            sametypesequence=$types
        """.trimIndent().toByteArray()
        return result
    }

    @Test
    fun `une archive tar xz s installe, sauf si elle reclame trop de memoire`() {
        val archive = tar(files(french)) { XZOutputStream(it, LZMA2Options()) }
        assertEquals(1, library.import(listOf(source("dico.tar.xz", archive))).size)

        // En-tête du premier bloc : l'octet 16 dit la taille du tampon (37 = 1,5 Go), suivi de sa somme de contrôle.
        val headerSize = (archive[12] + 1) * 4
        val greedy = archive.clone().also { it[16] = 37 }
        val crc = CRC32().apply { update(greedy, 12, headerSize - 4) }.value
        repeat(4) { greedy[12 + headerSize - 4 + it] = (crc shr (8 * it)).toByte() }
        assertThrows(IOException::class.java) { library.import(listOf(source("dico.tar.xz", greedy))) }
        assertEquals(1, library.installed().size)
    }

    @Test
    fun `les couleurs imposees par un article disparaissent, son texte reste`() {
        val words = listOf("arbre" to "<div><font class=\"grammar\" color=\"green\">nom</font> <font color=gray>aʁbʁ</font></div>")

        library.import(listOf(source("dico.zip", zip(files(words, types = "h")))))

        assertEquals("<div><font class=\"grammar\">nom</font> <font>aʁbʁ</font></div>", library.lookup(listOf("arbre")).single().definition)
    }

    private fun tar(files: Map<String, ByteArray>, compress: (OutputStream) -> OutputStream): ByteArray = ByteArrayOutputStream().also { bytes ->
        TarArchiveOutputStream(compress(bytes)).use { out ->
            files.forEach { (name, content) ->
                out.putArchiveEntry(TarArchiveEntry("dossier/$name").apply { size = content.size.toLong() })
                out.write(content)
                out.closeArchiveEntry()
            }
        }
    }.toByteArray()

    private fun zip(files: Map<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        }
    }.toByteArray()

    private fun gzip(bytes: ByteArray) = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    private fun dictzip(bytes: ByteArray, chunk: Int): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        val chunks = bytes.toList().chunked(chunk).map { part ->
            deflater.setInput(part.toByteArray())
            val buffer = ByteArray(chunk * 2 + 64)
            // Vidage complet : chaque bloc se décompresse seul.
            buffer.copyOf(deflater.deflate(buffer, 0, buffer.size, Deflater.FULL_FLUSH))
        }
        fun le(value: Int) = byteArrayOf(value.toByte(), (value shr 8).toByte())
        val table = le(1) + le(chunk) + le(chunks.size) + chunks.fold(ByteArray(0)) { all, part -> all + le(part.size) }
        val extra = "RA".toByteArray() + le(table.size) + table
        val header = byteArrayOf(0x1f, 0x8b.toByte(), 8, 12, 0, 0, 0, 0, 0, 3) + le(extra.size) + extra + "d.dict".toByteArray() + 0
        val crc = CRC32().apply { update(bytes) }.value.toInt()
        return header + chunks.fold(ByteArray(0)) { all, part -> all + part } + byteArrayOf(3, 0) +
            le(crc) + le(crc ushr 16) + le(bytes.size) + le(bytes.size ushr 16)
    }
}
