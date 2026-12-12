package com.inktone.feature.library

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Tache 9bis.4 — recherche titre/auteur et tri sont derives client-cote
 * de `publications` (deja filtre par `PublicationRepository`), pas une
 * nouvelle requete Room (voir KDoc `LibraryUiState`).
 */
class LibraryUiStateTest {

    private fun publication(id: String, title: String, author: String, importDate: Long, lastOpened: Long? = null) = Publication(
        id = id, title = title, authors = listOf(author), format = PublicationFormat.EPUB,
        fileUri = "content://fake/$id", fileHash = "hash-$id", fileSize = 100L,
        chapterCount = 1, importDate = importDate, lastOpened = lastOpened,
    )

    @Test
    fun recherche_filtre_par_titre_ou_auteur_insensible_a_la_casse() {
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "Les Misérables", "Victor Hugo", importDate = 0L),
                publication("2", "Germinal", "Émile Zola", importDate = 0L),
            ),
            searchQuery = "hugo",
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("1"), state.displayedPublications.map { it.id })
    }

    @Test
    fun tri_par_date_de_lecture_recente_ignore_les_jamais_ouverts() {
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "A", "X", importDate = 0L, lastOpened = 100L),
                publication("2", "B", "X", importDate = 0L, lastOpened = null),
                publication("3", "C", "X", importDate = 0L, lastOpened = 200L),
            ),
            sortOrder = LibrarySortOrder.RECENTLY_OPENED,
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("3", "1", "2"), state.displayedPublications.map { it.id })
    }

    @Test
    fun tri_par_auteur_ignore_la_casse_et_place_les_auteurs_absents_en_fin() {
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "A", "zola", importDate = 0L),
                publication("2", "B", "Hugo", importDate = 0L),
                publication("3", "C", "", importDate = 0L).copy(authors = emptyList()),
            ),
            sortOrder = LibrarySortOrder.AUTHOR,
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("2", "1", "3"), state.displayedPublications.map { it.id })
    }

    @Test
    fun filtre_par_format_vide_n_exclut_rien() {
        val epub = publication("1", "A", "X", importDate = 0L)
        val txt = publication("2", "B", "X", importDate = 0L).copy(format = PublicationFormat.TXT)
        val state = LibraryUiState(publications = listOf(epub, txt)).withDerivedFields(TestGenreNames)

        assertEquals(listOf("1", "2"), state.displayedPublications.map { it.id })
    }

    @Test
    fun filtre_par_format_epub_seul_masque_les_txt() {
        val epub = publication("1", "A", "X", importDate = 0L)
        val txt = publication("2", "B", "X", importDate = 0L).copy(format = PublicationFormat.TXT)
        val state = LibraryUiState(
            publications = listOf(epub, txt),
            selectedFormats = setOf(PublicationFormat.EPUB),
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("1"), state.displayedPublications.map { it.id })
    }

    @Test
    fun un_livre_epingle_remonte_en_tete_quel_que_soit_le_tri() {
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "A", "X", importDate = 300L),
                publication("2", "B", "X", importDate = 200L).copy(isPinned = true),
                publication("3", "C", "X", importDate = 100L),
            ),
            sortOrder = LibrarySortOrder.RECENTLY_ADDED,
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("2", "1", "3"), state.displayedPublications.map { it.id })
    }

    @Test
    fun tri_par_titre_range_les_lettres_accentuees_a_leur_place_alphabetique() {
        // Ordre binaire d'avant : « À rebours » et « Émaux et camées »
        // passaient après « Zadig », toute lettre accentuée venant après z.
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "Zadig", "X", importDate = 0L),
                publication("2", "Émaux et camées", "X", importDate = 0L),
                publication("3", "À rebours", "X", importDate = 0L),
                publication("4", "Bel-Ami", "X", importDate = 0L),
            ),
            sortOrder = LibrarySortOrder.TITLE,
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("3", "4", "2", "1"), state.displayedPublications.map { it.id })
    }

    @Test
    fun tri_par_auteur_range_les_lettres_accentuees_a_leur_place_alphabetique() {
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "A", "Zola", importDate = 0L),
                publication("2", "B", "Éluard", importDate = 0L),
                publication("3", "C", "Balzac", importDate = 0L),
            ),
            sortOrder = LibrarySortOrder.AUTHOR,
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("3", "2", "1"), state.displayedPublications.map { it.id })
    }

    @Test
    fun recherche_insensible_aux_accents() {
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "L'Élève", "X", importDate = 0L),
                publication("2", "Germinal", "Émile Zola", importDate = 0L),
                publication("3", "Autre", "Y", importDate = 0L),
            ),
            searchQuery = "ele",
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("1"), state.displayedPublications.map { it.id })
        val byAuthor = state.copy(searchQuery = "emile").withDerivedFields(TestGenreNames)
        assertEquals(listOf("2"), byAuthor.displayedPublications.map { it.id })
    }

    @Test
    fun les_series_du_menu_regroupent_les_variantes_et_suivent_l_ordre_alphabetique() {
        val books = listOf(
            publication("1", "A", "X", importDate = 0L).copy(
                seriesName = "Zodiaque 01", seriesIndex = 1f, seriesNormalizedKey = "zodiaque",
                seriesDisplayName = "Zodiaque", seriesStatus = com.inktone.domain.model.SeriesStatus.VALID,
            ),
            publication("2", "B", "X", importDate = 0L).copy(
                seriesName = "zodiaque 02", seriesIndex = 2f, seriesNormalizedKey = "zodiaque",
                seriesDisplayName = "zodiaque", seriesStatus = com.inktone.domain.model.SeriesStatus.VALID,
            ),
            publication("3", "C", "X", importDate = 0L).copy(
                seriesName = "Étoiles", seriesNormalizedKey = "etoiles", seriesDisplayName = "Étoiles",
                seriesStatus = com.inktone.domain.model.SeriesStatus.VALID,
            ),
        )

        val state = LibraryUiState().withSeries(books)

        assertEquals(listOf("Étoiles", "Zodiaque"), state.seriesGroups.map { it.displayName })
        assertEquals(listOf(1, 2), state.seriesGroups.map { it.bookCount })
        assertEquals("zodiaque", state.seriesGroups.last().key)
    }

    @Test
    fun tri_par_tome_range_dans_l_ordre_et_relegue_les_sans_numero() {
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "Tome 2", "X", importDate = 0L).copy(seriesDerivedIndex = 2f),
                publication("2", "Tome 1", "X", importDate = 0L).copy(seriesDerivedIndex = 1f, isPinned = true),
                publication("3", "Intégrale", "X", importDate = 0L),
                publication("4", "Tome 3", "X", importDate = 0L).copy(seriesDerivedIndex = 3f),
            ),
            sortOrder = LibrarySortOrder.VOLUME,
        ).withDerivedFields(TestGenreNames)

        // L'épinglage ne casse pas l'ordre des tomes ; un livre sans numéro finit par titre.
        assertEquals(listOf("2", "1", "4", "3"), state.displayedPublications.map { it.id })
    }

    /** Décision de l'auteur (audit UX) : au-delà du titre et de l'auteur, sans le texte des livres. */
    @Test
    fun recherche_porte_sur_serie_tags_editeur_et_description() {
        val publications = listOf(
            publication("1", "A", "X", importDate = 0L).copy(seriesName = "Fondation"),
            publication("2", "B", "X", importDate = 0L).copy(subjects = listOf("Uchronie")),
            publication("3", "C", "X", importDate = 0L).copy(publisher = "Gallimard"),
            publication("4", "D", "X", importDate = 0L).copy(description = "<p>Une <i>baleine</i> blanche.</p>"),
        )
        fun found(query: String) = LibraryUiState(publications = publications, searchQuery = query)
            .withDerivedFields(TestGenreNames).displayedPublications.map { it.id }

        assertEquals(listOf("1"), found("fondation"))
        assertEquals(listOf("2"), found("uchronie"))
        assertEquals(listOf("3"), found("gallimard"))
        assertEquals(listOf("4"), found("baleine"))
        assertEquals("les balises HTML ne sont pas cherchées", emptyList<String>(), found("<i>"))
    }

    @Test
    fun un_mot_cherche_doit_commencer_un_mot_du_livre() {
        val publications = listOf(
            publication("1", "Logical Chess", "Irving Chernev", importDate = 0L),
            publication("2", "Shutter Island", "Dennis Lehane", importDate = 0L).copy(subjects = listOf("Psychological Fiction")),
        )
        fun found(query: String) = LibraryUiState(publications = publications, searchQuery = query)
            .withDerivedFields(TestGenreNames).displayedPublications.map { it.id }

        assertEquals(listOf("1"), found("logical"))
        assertEquals("le début d'un mot suffit", listOf("1"), found("logi"))
        assertEquals(listOf("2"), found("psycho"))
    }

    @Test
    fun chaque_mot_cherche_peut_venir_d_un_champ_different() {
        val publications = listOf(
            publication("1", "Germinal", "Émile Zola", importDate = 0L),
            publication("2", "Nana", "Émile Zola", importDate = 0L),
            publication("3", "L'Art de la guerre", "Sun Tzu", importDate = 0L),
            publication("4", "Le Petit Prince", "Antoine de Saint-Exupéry", importDate = 0L),
        )
        fun found(query: String) = LibraryUiState(publications = publications, searchQuery = query)
            .withDerivedFields(TestGenreNames).displayedPublications.map { it.id }

        assertEquals(listOf("1"), found("zola germ"))
        assertEquals(listOf("1", "2"), found("emil zo"))
        assertEquals("l'apostrophe sépare les mots", listOf("3"), found("art"))
        assertEquals(listOf("3"), found("l'art"))
        assertEquals("le trait d'union sépare les mots", listOf("4"), found("exupery"))
        assertEquals(emptyList<String>(), found("zola prince"))
    }

    @Test
    fun en_recherche_titre_et_auteur_passent_avant_la_description() {
        val state = LibraryUiState(
            publications = listOf(
                publication("1", "Autre livre", "X", importDate = 2L).copy(description = "Un voyage en mer."),
                publication("2", "Le Voyage", "Y", importDate = 1L),
            ),
            searchQuery = "voyage",
            sortOrder = LibrarySortOrder.RECENTLY_ADDED,
        ).withDerivedFields(TestGenreNames)

        assertEquals(listOf("2", "1"), state.displayedPublications.map { it.id })
    }
}
