package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Graphies relevées dans une bibliothèque réelle de 539 livres. */
class GenreTest {

    private fun genres(vararg subjects: String) = genresOf(subjects.toList()).toList()

    @Test
    fun casse_accents_et_ponctuation_ne_separent_pas_un_genre() {
        listOf("Science-Fiction", "Science Fiction", "Science-fiction", "science fiction", "SCIENCE-FICTION", "SF")
            .forEach { assertEquals(it, listOf(Genre.SCIENCE_FICTION), genres(it)) }
        listOf("Thriller", "thriller", "Thriller.", "Thrillers").forEach { assertEquals(it, listOf(Genre.THRILLER), genres(it)) }
        assertEquals(listOf(Genre.THEATRE), genres("Théâtre"))
    }

    @Test
    fun les_variantes_d_un_rayon_donnent_un_seul_genre() {
        listOf("Policier - Crime - Mystère", "Policier - Mystère - Crime", "Policiers & Mystères", "Enquête")
            .forEach { assertEquals(it, listOf(Genre.POLICIER), genres(it)) }
        listOf("Romans/Aventures", "Romans - Aventures", "Action & Adventure")
            .forEach { assertEquals(it, listOf(Genre.AVENTURES), genres(it)) }
    }

    @Test
    fun un_rayon_commun_donne_les_deux_genres() {
        assertEquals(listOf(Genre.SCIENCE_FICTION, Genre.FANTASTIQUE), genres("Fantastique & SF"))
        assertEquals(listOf(Genre.POLICIER, Genre.THRILLER), genres("POLICIER - THRILLER"))
    }

    @Test
    fun romans_n_est_qu_un_repli() {
        assertEquals(listOf(Genre.ROMANS), genres("Roman"))
        assertEquals(listOf(Genre.ROMANS), genres("Littérature américaine", "Fiction"))
        assertEquals(listOf(Genre.POLICIER), genres("Romans", "Policier"))
        assertEquals(listOf(Genre.NOUVELLES), genres("Romans et nouvelles"))
    }

    @Test
    fun les_vedettes_anglaises_servent_au_repli_ou_au_theatre() {
        assertEquals(listOf(Genre.ROMANS), genres("Orphans -- Fiction"))
        assertEquals(listOf(Genre.THEATRE), genres("Great Britain -- History -- Roman period, 55 B.C.-449 A.D. -- Drama"))
    }

    @Test
    fun les_dechets_ne_donnent_aucun_genre() {
        listOf(
            "2019-05-10T13:36:52.240810-03:00 JF", "266 pages 29-08-2022 B09WZB839X", "lu", "Non lu",
            "à cet effet", "Lang:fr", "New", "Tibet", "", "…)",
        ).forEach { assertTrue(it, genres(it).isEmpty()) }
        assertTrue(genres().isEmpty())
    }

    @Test
    fun un_livre_sans_genre_ne_repond_qu_a_la_valeur_absente() {
        val unknown = publication("Non lu")
        val fantasy = publication("Heroic Fantasy")

        assertTrue(unknown.isInGenre(null))
        assertFalse(unknown.isInGenre(Genre.FANTASY.name))
        assertTrue(fantasy.isInGenre(Genre.FANTASY.name))
        assertFalse(fantasy.isInGenre(null))
    }

    private fun publication(vararg subjects: String) = Publication(
        id = "1", title = "Titre", format = PublicationFormat.EPUB, fileUri = "content://fake/1", fileHash = "hash",
        fileSize = 1L, chapterCount = 1, importDate = 0L, subjects = subjects.toList(),
    )

    @Test
    fun les_genres_choisis_priment_sur_les_sujets() {
        val book = Publication(
            id = "a", title = "Livre", format = PublicationFormat.EPUB, fileUri = "content://a",
            fileHash = "hash", fileSize = 1L, chapterCount = 1, importDate = 0L, subjects = listOf("Policier"),
        )
        assertEquals(setOf(Genre.POLICIER), book.genres)
        assertEquals(listOf(Genre.FANTASY, Genre.ROMANCE), book.copy(chosenGenres = setOf(Genre.ROMANCE, Genre.FANTASY)).genres.toList())
        assertTrue(book.copy(chosenGenres = emptySet()).isInGenre(null))
    }

    private fun tome(id: String, series: String?, vararg subjects: String) = Publication(
        id = id, title = "Tome $id", format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1L, chapterCount = 1, importDate = 0L,
        subjects = subjects.toList(), seriesNormalizedKey = series,
    )

    @Test
    fun un_tome_sans_genre_reprend_ceux_de_sa_serie() {
        val library = listOf(
            tome("1", "trone de fer", "Fantasy"),
            tome("2", "trone de fer"),
            tome("3", "trone de fer", "Roman"),
            tome("4", null),
            tome("5", "autre serie"),
        ).withSeriesGenres().associateBy { it.id }

        assertEquals(setOf(Genre.FANTASY), library.getValue("2").genres)
        assertTrue(library.getValue("2").hasSeriesGenresOnly)
        // Un tome qui a ses propres genres les garde ; « Romans » tombe devant un genre précis.
        assertEquals(setOf(Genre.ROMANS), library.getValue("3").genres)
        assertEquals(emptySet<Genre>(), library.getValue("4").genres)
        assertEquals(emptySet<Genre>(), library.getValue("5").genres)
    }

    @Test
    fun un_choix_vide_ne_reprend_rien_de_la_serie() {
        val library = listOf(
            tome("1", "serie", "Policier"),
            tome("2", "serie").copy(chosenGenres = emptySet()),
        ).withSeriesGenres().associateBy { it.id }

        assertEquals(emptySet<Genre>(), library.getValue("2").genres)
        assertTrue(library.getValue("2").isInGenre(null))
    }
}
