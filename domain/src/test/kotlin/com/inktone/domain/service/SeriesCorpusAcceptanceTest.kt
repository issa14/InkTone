package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesGroup
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.model.SeriesStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/**
 * Test d'acceptation sur le corpus réel du téléphone (EPUB du dossier `My library`, extensions
 * `.epub` et `.EPUB`, métadonnées OPF lues hors appareil). Il fige la cible du lot « Séries
 * fiables » : les vraies séries sont présentes et complètes, les catégories déguisées en séries
 * ont disparu.
 *
 * Le corpus liste des livres personnels : il reste local (`series/corpus.tsv`, ignoré par git)
 * et le test se désactive quand il est absent, comme sur un clone neuf.
 */
class SeriesCorpusAcceptanceTest {

    @Before
    fun requireLocalCorpus() {
        assumeTrue("corpus local absent", javaClass.getResource("/series/corpus.tsv") != null)
    }

    private fun loadCorpus(): List<Publication> =
        checkNotNull(javaClass.getResourceAsStream("/series/corpus.tsv")) { "corpus.tsv absent" }
            .bufferedReader()
            .useLines { lines ->
                lines.drop(1)
                    .filter { it.isNotBlank() }
                    // Un livre sans titre n'existe pas dans la bibliothèque : l'import retombe
                    // sur le nom de fichier. Le corpus garde les lignes exploitables.
                    .filter { it.substringBefore('\t').isNotBlank() }
                    .mapIndexed { index, line -> line.toPublication(index) }
                    .toList()
            }

    private fun String.toPublication(index: Int): Publication {
        val columns = split('\t')
        fun column(position: Int): String = columns.getOrNull(position).orEmpty()
        return Publication(
            id = "book-$index",
            title = column(0),
            authors = column(1).split('|').map { it.trim() }.filter { it.isNotEmpty() },
            subjects = column(2).split('|').map { it.trim() }.filter { it.isNotEmpty() },
            seriesName = column(3).takeIf { it.isNotBlank() },
            seriesIndex = column(4).replace(',', '.').toFloatOrNull(),
            format = PublicationFormat.EPUB,
            fileUri = "content://corpus/$index",
            fileHash = "hash-$index",
            fileSize = 1,
            chapterCount = 1,
            importDate = 0,
        )
    }

    private fun derive(books: List<Publication>): List<Publication> {
        val resolved = SeriesResolver.resolve(books)
        return books.map { book ->
            val assignment = resolved[book.id] ?: return@map book
            book.copy(
                seriesNormalizedKey = assignment.key,
                seriesDisplayName = assignment.displayName,
                seriesStatus = assignment.status,
                seriesSource = assignment.source,
                seriesDerivedIndex = assignment.index,
            )
        }
    }

    private fun visibleGroups(books: List<Publication>): List<SeriesGroup> =
        SeriesGrouping.group(derive(books)).filter { it.status != SeriesStatus.IGNORED }

    private fun List<SeriesGroup>.group(key: String): SeriesGroup =
        singleOrNull { it.key == key } ?: error("série « $key » absente, vu ${map { it.key }}")

    private fun List<SeriesGroup>.groupContaining(fragment: String): SeriesGroup =
        singleOrNull { it.key.contains(fragment) } ?: error("aucune série contenant « $fragment », vu ${map { it.key }}")

    @Test
    fun `les vraies series du corpus sont presentes et completes`() {
        val groups = visibleGroups(loadCorpus())

        val potter = groups.group("harry potter")
        // Huit livres : le T01 existe en double sur le téléphone, un seul tome.
        assertEquals(8, potter.bookCount)
        assertEquals(7, potter.volumeCount)
        assertEquals(SeriesStatus.VALID, potter.status)

        val frost = groups.groupContaining("laura frost")
        assertEquals(6, frost.bookCount)
        assertEquals(setOf(5f, 6f, 7f, 8f, 9f, 10f), derive(loadCorpus()).filter {
            SeriesGrouping.keyOf(it) == frost.key
        }.mapNotNull { it.seriesEffectiveIndex }.toSet())

        val may = groups.group("may moore")
        assertEquals(5, may.bookCount)
        assertTrue(
            "le titre « Ne Jamais Pardonner (… May Moore …) » doit rejoindre May Moore",
            derive(loadCorpus()).any { SeriesGrouping.keyOf(it) == may.key && it.title.startsWith("Ne Jamais Pardonner") },
        )

        val maya = groups.group("une enquete de maya gray")
        assertEquals(8, maya.bookCount)
        assertEquals((1..8).map { it.toFloat() }.toSet(), derive(loadCorpus()).filter {
            SeriesGrouping.keyOf(it) == maya.key
        }.mapNotNull { it.seriesEffectiveIndex }.toSet())

        val troneSoeurs = groups.group("un trone pour des soeurs")
        assertEquals(6, troneSoeurs.bookCount)
        assertEquals(6, troneSoeurs.volumeCount)

        val roue = groups.group("la roue du temps")
        assertEquals(6, roue.bookCount)
        assertEquals(setOf(7f, 8f, 11f, 12f, 14f, 21f), derive(loadCorpus()).filter {
            SeriesGrouping.keyOf(it) == roue.key
        }.mapNotNull { it.seriesEffectiveIndex }.toSet())

        val monteCristo = groups.group("le comte de monte cristo")
        assertEquals(setOf(1f, 2f, 3f, 4f), derive(loadCorpus()).filter {
            SeriesGrouping.keyOf(it) == monteCristo.key
        }.mapNotNull { it.seriesEffectiveIndex }.toSet())

        val boston = groups.group("boston belles")
        assertEquals(setOf(1f, 3f, 4f), derive(loadCorpus()).filter {
            SeriesGrouping.keyOf(it) == boston.key
        }.mapNotNull { it.seriesEffectiveIndex }.toSet())

        val reacher = groups.group("jack reacher")
        assertEquals(13, reacher.bookCount)
        assertTrue(
            "tomes Jack Reacher attendus, vu ${derive(loadCorpus()).filter { SeriesGrouping.keyOf(it) == reacher.key }.map { it.seriesEffectiveIndex }}",
            derive(loadCorpus()).filter { SeriesGrouping.keyOf(it) == reacher.key }
                .mapNotNull { it.seriesEffectiveIndex }.toSet().containsAll(setOf(2f, 3f, 5f, 10f, 20f)),
        )

        val hole = groups.group("harry hole")
        assertEquals(9, hole.bookCount)
        assertEquals((1..9).map { it.toFloat() }.toSet(), derive(loadCorpus()).filter {
            SeriesGrouping.keyOf(it) == hole.key
        }.mapNotNull { it.seriesEffectiveIndex }.toSet())

        val troneFer = groups.group("le trone de fer")
        assertEquals(6, troneFer.bookCount)
        assertTrue(
            "l'intégrale du Trône de Fer doit rejoindre sa série",
            derive(loadCorpus()).any { SeriesGrouping.keyOf(it) == troneFer.key && it.title.contains("Intégrale") },
        )

        val seigneur = groups.group("le seigneur des anneaux")
        assertEquals(4, seigneur.bookCount)
        assertTrue(
            "l'intégrale du Seigneur des Anneaux doit rejoindre sa série",
            derive(loadCorpus()).any { SeriesGrouping.keyOf(it) == seigneur.key && it.title.contains("Intégrale") },
        )
    }

    @Test
    fun `les oeuvres en plusieurs volumes sont des series`() {
        val books = loadCorpus()
        val derived = derive(books)
        val groups = visibleGroups(books)

        fun volumes(key: String): Set<Float> = derived
            .filter { SeriesGrouping.keyOf(it) == key }
            .mapNotNull { it.seriesEffectiveIndex }
            .toSet()

        val paix = groups.group("la guerre et la paix")
        assertEquals(3, paix.bookCount)
        assertEquals(setOf(1f, 2f, 3f), volumes(paix.key))

        val idiot = groups.group("l idiot")
        assertEquals(setOf(1f, 2f), volumes(idiot.key))

        assertEquals(setOf(1f, 2f), volumes(groups.group("middlemarch").key))
        assertEquals(setOf(1f, 2f), volumes(groups.group("david copperfield").key))
        assertEquals(setOf(1f, 2f), volumes(groups.group("jean diable").key))

        val campus = groups.group("les dieux du campus")
        assertEquals(4, campus.bookCount)
        assertEquals(setOf(1f, 2f, 3f, 4f), volumes(campus.key))

        val thes = groups.group("les thes meurtriers d oxford")
        assertEquals(4, thes.bookCount)
        assertEquals(setOf(1f, 2f, 3f, 4f), volumes(thes.key))
    }

    @Test
    fun `un tome isole au marqueur explicite est une serie valide`() {
        val groups = visibleGroups(loadCorpus())
        val dossier = groups.group("les dossiers maudits")
        assertEquals(1, dossier.bookCount)
        assertEquals(SeriesStatus.VALID, dossier.status)
    }

    @Test
    fun `seul un nombre nu isole reste a confirmer`() {
        val suspicious = visibleGroups(loadCorpus()).filter { it.status == SeriesStatus.SUSPICIOUS }
        assertEquals(listOf("zombie story"), suspicious.map { it.key })
    }

    @Test
    fun `une serie declaree en prenom-nom est valide`() {
        val groups = visibleGroups(loadCorpus())
        assertEquals(SeriesStatus.VALID, groups.group("black wings").status)
        assertEquals(SeriesStatus.VALID, groups.group("nina guerrera").status)
    }

    @Test
    fun `un compte de livres ou une plage de tomes n'est pas un tome`() {
        val derived = derive(loadCorpus())
        derived.filter { it.title.startsWith("A Game of Thrones 5-Book Bundle") }.forEach {
            assertNotEquals(5f, it.seriesEffectiveIndex)
            assertNotEquals("a game of thrones", it.seriesNormalizedKey)
        }
        val verhoeven = derived.single { it.title.startsWith("Lemaitre Camille Verhoeven 001-003") }
        assertEquals(null, verhoeven.seriesEffectiveIndex)
    }

    @Test
    fun `les fichiers en extension majuscule completent leur serie`() {
        val groups = visibleGroups(loadCorpus())
        assertEquals(2, groups.groupContaining("daisy fortune").bookCount)
        assertEquals(5, groups.group("may moore").volumeCount)
    }

    @Test
    fun `les categories et prefixes deguises en series ont disparu`() {
        val groups = visibleGroups(loadCorpus())
        val forbidden = listOf(
            "fantastique sf", "philosophie", "xixe siecle", "documents essais", "policier mystere",
            "litterature americaine", "nouvelles contes", "action adventure", "general", "non lu",
            "bit lit", "epub commercial", "thriller", "a lire", "integrale", "juste avant le",
            "oeuvres completes", "dans la ville en", "sur la", "dans la", "je suis", "cent ans",
            "trilogie de", "au bonheur des",
        )
        forbidden.forEach { key ->
            assertFalse("« $key » ne doit pas être une série visible", groups.any { it.key == key })
        }
    }

    @Test
    fun `un roman qui evoque une serie ne la rejoint pas`() {
        val books = loadCorpus()
        val derived = derive(books)
        val prequel = derived.single { it.title.startsWith("90 ans avant le Trône de Fer") }
        assertEquals(null, prequel.seriesNormalizedKey)
        assertNotEquals("le trone de fer", prequel.seriesNormalizedKey)
    }

    @Test
    fun `le resultat ne depend pas de l'ordre du corpus`() {
        val books = loadCorpus()
        val forward = SeriesResolver.resolve(books)
        val backward = SeriesResolver.resolve(books.reversed())
        val shuffled = SeriesResolver.resolve(books.shuffled(kotlin.random.Random(42)))

        assertEquals(forward, backward)
        assertEquals(forward, shuffled)
    }
}
