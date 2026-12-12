package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SeriesGroupingTest {

    private fun book(
        id: String,
        title: String = "Tome $id",
        series: String? = null,
        index: Float? = null,
        displayName: String? = null,
        key: String? = null,
        status: SeriesStatus? = null,
        manual: Boolean = false,
        authors: List<String> = emptyList(),
    ) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0,
        authors = authors,
        seriesName = series, seriesIndex = index,
        seriesDisplayName = displayName ?: series?.let { com.inktone.domain.service.SeriesNormalizer.canonicalize(it, index)?.displayName },
        seriesNormalizedKey = key ?: series?.let { com.inktone.domain.service.SeriesNormalizer.canonicalize(it, index)?.normalizedKey },
        seriesStatus = status ?: series?.let { com.inktone.domain.service.SeriesNormalizer.canonicalize(it, index)?.status },
        seriesSource = series?.let { com.inktone.domain.model.SeriesSource.METADATA },
        seriesDerivedIndex = index,
        seriesManualOverride = manual,
    )

    @Test
    fun `les variantes de casse et d'accent forment un seul groupe`() {
        val groups = SeriesGrouping.group(
            listOf(
                book("1", series = "Les Gardiens des Ames", index = 1f),
                book("2", series = "Les gardiens des âmes", index = 2f),
            ),
        )

        assertEquals(1, groups.size)
        assertEquals(2, groups.single().bookCount)
        assertEquals(2, groups.single().volumeCount)
    }

    @Test
    fun `le nom affiche est le plus frequent, a egalite le plus long, puis l'ordre binaire`() {
        val groups = SeriesGrouping.group(
            listOf(
                book("1", series = "Les Gardiens des Ames", index = 1f),
                book("2", series = "Les gardiens des âmes", index = 2f),
                book("3", series = "Les Gardiens des Âmes", index = 3f),
            ),
        )

        // « Les Gardiens des Âmes » l'emporte : même fréquence que « Ames », mais plus long.
        assertEquals("Les Gardiens des Âmes", groups.single().displayName)
    }

    @Test
    fun `le resultat ne depend pas de l'ordre de la collection`() {
        val books = listOf(
            book("1", series = "Zeta 01", index = 1f),
            book("2", series = "Alpha 01", index = 1f),
            book("3", series = "Zeta 02", index = 2f),
        )

        val forward = SeriesGrouping.group(books)
        val backward = SeriesGrouping.group(books.reversed())

        assertEquals(forward, backward)
    }

    @Test
    fun `l'auteur principal est l'auteur le plus frequent sur tous les auteurs`() {
        // « Frank Herbert » signe deux tomes sur trois ; un co-auteur n'en signe qu'un seul.
        val groups = SeriesGrouping.group(
            listOf(
                book("1", series = "Dune", index = 1f, authors = listOf("Frank Herbert", "Brian Herbert")),
                book("2", series = "Dune", index = 2f, authors = listOf("Frank Herbert")),
                book("3", series = "Dune", index = 3f, authors = listOf("Kevin J. Anderson")),
            ),
        )

        assertEquals("Frank Herbert", groups.single().mainAuthor)
    }

    @Test
    fun `a egalite de frequence, l'auteur principal suit l'ordre binaire`() {
        val groups = SeriesGrouping.group(
            listOf(
                book("1", series = "Recueil", index = 1f, authors = listOf("Zoé")),
                book("2", series = "Recueil", index = 2f, authors = listOf("Alice")),
            ),
        )

        assertEquals("Alice", groups.single().mainAuthor)
    }

    @Test
    fun `l'auteur principal est null quand aucun livre ne porte d'auteur`() {
        val groups = SeriesGrouping.group(
            listOf(
                book("1", series = "Anonymes", index = 1f),
                book("2", series = "Anonymes", index = 2f),
            ),
        )

        assertEquals(null, groups.single().mainAuthor)
    }

    @Test
    fun `l'auteur principal ne depend pas de l'ordre de la collection`() {
        val books = listOf(
            book("1", series = "Zeta", index = 1f, authors = listOf("Anne")),
            book("2", series = "Zeta", index = 2f, authors = listOf("Benoît")),
            book("3", series = "Zeta", index = 3f, authors = listOf("Anne")),
        )

        assertEquals(SeriesGrouping.group(books), SeriesGrouping.group(books.reversed()))
    }

    @Test
    fun `le compteur de tomes distingue un doublon d'un vrai tome`() {
        // Même tome importé deux fois (édition révisée) : 2 livres, 1 seul tome.
        val groups = SeriesGrouping.group(
            listOf(
                book("1", series = "Les Immortels", index = 1f),
                book("2", series = "Les Immortels", index = 1f),
            ),
        )

        assertEquals(2, groups.single().bookCount)
        assertEquals(1, groups.single().volumeCount)
    }

    @Test
    fun `un nom de personne avec plusieurs tomes distincts redevient une serie valide`() {
        val groups = SeriesGrouping.group(
            listOf(
                book("1", series = "Mila Vasquez", index = 1f, status = SeriesStatus.SUSPICIOUS),
                book("2", series = "Mila Vasquez", index = 2f, status = SeriesStatus.SUSPICIOUS),
            ),
        )

        assertEquals(SeriesStatus.VALID, groups.single().status)
    }

    @Test
    fun `un nom de personne en doublon reste suspect`() {
        val groups = SeriesGrouping.group(
            listOf(
                book("1", title = "May Moore", series = "Mila Vasquez", index = null, status = SeriesStatus.SUSPICIOUS),
                book("2", title = "May Moore", series = "Mila Vasquez", index = null, status = SeriesStatus.SUSPICIOUS),
            ),
        )

        // Deux livres mais un seul titre distinct : pas une série, la prudence l'emporte.
        assertEquals(1, groups.single().volumeCount)
        assertEquals(SeriesStatus.SUSPICIOUS, groups.single().status)
    }

    @Test
    fun `une surcharge manuelle prime sur le statut et sur le nom`() {
        val groups = SeriesGrouping.group(
            listOf(
                book("1", series = "Litterature", displayName = "Ma Saga", key = "ma saga", status = SeriesStatus.VALID, manual = true),
                book("2", series = "Litterature", displayName = "Litterature", key = "ma saga", status = SeriesStatus.VALID),
            ),
        )

        assertEquals(SeriesStatus.VALID, groups.single().status)
        assertEquals("Ma Saga", groups.single().displayName)
    }

    @Test
    fun `une categorie generique reste ignoree`() {
        val groups = SeriesGrouping.group(
            listOf(book("1", series = "Littérature classique", status = SeriesStatus.IGNORED)),
        )

        assertEquals(SeriesStatus.IGNORED, groups.single().status)
    }

    @Test
    fun `un livre sans forme derivee ne forme aucun groupe`() {
        // Plus de repli sur le nom brut : une métadonnée écartée par le calcul ne doit pas
        // réapparaître par une autre porte.
        assertEquals(emptyList<SeriesGroup>(), SeriesGrouping.group(listOf(book("1", series = "Les Immortels 02").copy(seriesNormalizedKey = null, seriesDisplayName = null))))
    }

    @Test
    fun `un livre sans serie ne forme aucun groupe`() {
        assertEquals(emptyList<SeriesGroup>(), SeriesGrouping.group(listOf(book("1"))))
    }
}
