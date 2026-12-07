package com.inktone.feature.library

import androidx.compose.ui.unit.dp
import com.inktone.domain.model.Genre
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenresUiStateTest {

    private fun publication(
        id: String, vararg subjects: String, coverUri: String? = "/c/$id", lastOpened: Long? = null, importDate: Long = 0L,
    ) = Publication(
        id = id, title = "Titre $id", format = PublicationFormat.EPUB, fileUri = "content://fake/$id", fileHash = "hash-$id",
        fileSize = 1L, chapterCount = 1, importDate = importDate, subjects = subjects.toList(), coverUri = coverUri, lastOpened = lastOpened,
    )

    @Test
    fun les_genres_vont_du_plus_fourni_au_moins_fourni_puis_par_ordre_alphabetique() {
        val state = genresUiState(
            listOf(publication("1", "Thriller"), publication("2", "Policier"), publication("3", "Policier"), publication("4", "Aventures")),
        )

        val displayed = state.genres.sortedForDisplay(TestGenreNames, Locale.FRENCH)
        assertEquals(listOf(Genre.POLICIER to 2, Genre.AVENTURES to 1, Genre.THRILLER to 1), displayed.map { it.genre to it.count })
    }

    @Test
    fun romans_et_sans_genre_sont_comptes_a_part() {
        val state = genresUiState(listOf(publication("1", "Roman"), publication("2"), publication("3", "Non lu"), publication("4", "SF")))

        assertEquals(listOf(Genre.SCIENCE_FICTION), state.genres.map { it.genre })
        assertEquals(1, state.novelCount)
        assertEquals(2, state.noGenreCount)
    }

    @Test
    fun trois_couvertures_illustrees_d_abord_puis_les_dernieres_ouvertes_puis_importees() {
        val state = genresUiState(
            listOf(
                publication("sans-image", "SF", coverUri = null, lastOpened = 99L),
                publication("ancien", "SF", importDate = 1L),
                publication("recent", "SF", importDate = 2L),
                publication("ouvert", "SF", lastOpened = 5L),
            ),
        )

        assertEquals(listOf("ouvert", "recent", "ancien"), state.genres.single().covers.map { it.id })
    }

    @Test
    fun bibliotheque_vide() = assertTrue(genresUiState(emptyList()).isEmpty)

    @Test
    fun une_colonne_seulement_en_grande_police() {
        assertEquals(2, genreColumnsFor(360.dp, 1.15f))
        assertEquals(2, genreColumnsFor(320.dp, 1f))
        assertEquals(1, genreColumnsFor(360.dp, 1.5f))
        assertEquals(4, genreColumnsFor(800.dp, 1f))
    }

    @Test
    fun une_valeur_inconnue_se_nomme_sans_genre() {
        assertEquals(R.string.genre_policier, genreLabelRes("POLICIER"))
        assertEquals(R.string.genre_none, genreLabelRes(NO_GENRE_VALUE))
    }
}
