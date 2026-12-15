package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TagUseCasesTest {

    private val repository = FakePublicationRepository()

    private fun book(id: String, vararg tags: String) = Publication(
        id = id, title = "Livre $id", format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1L, chapterCount = 1, importDate = 0L, tags = tags.toList(),
    )

    private suspend fun tagsOf(id: String) = repository.getById(id)!!.tags

    @Test
    fun poser_une_etiquette_sur_une_selection_ne_date_que_les_livres_qui_changent() = runTest {
        repository.insert(book("a", "Club"))
        repository.insert(book("b"))

        TagPublicationsUseCase(repository)(listOf("a", "b", "inconnu"), "club", tagged = true)

        assertEquals(listOf("Club"), tagsOf("a"))
        assertNull(repository.getById("a")!!.tagsUpdatedAt)
        assertEquals(listOf("club"), tagsOf("b"))
        assertNotNull(repository.getById("b")!!.tagsUpdatedAt)
    }

    @Test
    fun retirer_une_etiquette_d_une_selection() = runTest {
        repository.insert(book("a", "Club", "Prêté"))
        repository.insert(book("b", "club"))

        TagPublicationsUseCase(repository)(listOf("a", "b"), "CLUB", tagged = false)

        assertEquals(listOf("Prêté"), tagsOf("a"))
        assertEquals(emptyList<String>(), tagsOf("b"))
    }

    @Test
    fun renommer_une_etiquette_touche_tous_ses_livres_et_fusionne() = runTest {
        repository.insert(book("a", "SF"))
        repository.insert(book("b", "Science-fiction", "sf"))
        repository.insert(book("c", "Prêté"))

        RenameTagUseCase(repository)("sf", "Science-fiction")

        assertEquals(listOf("Science-fiction"), tagsOf("a"))
        assertEquals(listOf("Science-fiction"), tagsOf("b"))
        assertEquals(listOf("Prêté"), tagsOf("c"))
        assertNull(repository.getById("c")!!.tagsUpdatedAt)
        assertEquals(listOf("a", "b"), repository.observeFiltered(FilterMode.TAG, "SCIENCE-FICTION").first().map { it.id })
    }

    @Test
    fun supprimer_une_etiquette_garde_les_livres() = runTest {
        repository.insert(book("a", "Club", "Prêté"))
        repository.insert(book("b", "Club"))

        DeleteTagUseCase(repository)("club")

        assertEquals(listOf("Prêté"), tagsOf("a"))
        assertEquals(emptyList<String>(), tagsOf("b"))
        assertEquals(2, repository.observeAll().first().size)
    }
}
