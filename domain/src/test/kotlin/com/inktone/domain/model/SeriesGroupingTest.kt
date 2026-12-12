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
    ) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0,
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
