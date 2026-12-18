package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Genre
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.genres
import com.inktone.domain.model.isInGenre
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChooseGenresUseCaseTest {

    private val repository = FakePublicationRepository()
    private val useCase = ChooseGenresUseCase(repository)

    private fun book(id: String, vararg subjects: String) = Publication(
        id = id, title = "Livre $id", format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1L, chapterCount = 1, importDate = 0L, subjects = subjects.toList(),
    )

    private suspend fun get(id: String) = repository.getById(id)!!

    @Test
    fun cocher_un_genre_part_des_genres_deduits_et_les_remplace() = runTest {
        repository.insert(book("a", "Policier"))

        useCase.setGenre(listOf("a"), Genre.THRILLER, chosen = true)

        assertEquals(setOf(Genre.POLICIER, Genre.THRILLER), get("a").chosenGenres)
        assertNotNull(get("a").genresUpdatedAt)
    }

    @Test
    fun decocher_un_genre_deduit_le_retire_meme_si_le_sujet_le_designe() = runTest {
        repository.insert(book("a", "Policier"))

        useCase.setGenre(listOf("a"), Genre.POLICIER, chosen = false)

        assertEquals(emptySet<Genre>(), get("a").genres)
        assertTrue(get("a").isInGenre(null))
    }

    @Test
    fun seuls_les_livres_qui_changent_sont_ecrits() = runTest {
        repository.insert(book("a", "Fantasy"))
        repository.insert(book("b"))

        useCase.setGenre(listOf("a", "b", "inconnu"), Genre.FANTASY, chosen = true)

        assertNull(get("a").chosenGenres)
        assertNull(get("a").genresUpdatedAt)
        assertEquals(setOf(Genre.FANTASY), get("b").chosenGenres)
    }

    @Test
    fun revenir_aux_genres_deduits() = runTest {
        repository.insert(book("a", "Policier").copy(chosenGenres = setOf(Genre.ROMANCE), genresUpdatedAt = 5L))
        repository.insert(book("b", "Fantasy"))

        useCase.restoreDeduced(listOf("a", "b"))

        assertNull(get("a").chosenGenres)
        assertEquals(setOf(Genre.POLICIER), get("a").genres)
        assertTrue(get("a").genresUpdatedAt!! > 5L)
        assertNull(get("b").genresUpdatedAt)
    }

    @Test
    fun cocher_un_genre_sur_un_tome_garde_ceux_repris_de_la_serie() = runTest {
        repository.insert(book("a", "Fantasy").copy(seriesNormalizedKey = "serie"))
        repository.insert(book("b").copy(seriesNormalizedKey = "serie"))

        useCase.setGenre(listOf("b"), Genre.JEUNESSE, chosen = true)

        assertEquals(setOf(Genre.FANTASY, Genre.JEUNESSE), get("b").chosenGenres)
    }
}
