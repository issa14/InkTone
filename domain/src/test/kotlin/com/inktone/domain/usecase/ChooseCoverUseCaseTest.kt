package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakeFileStorageService
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.ChosenCoverStore
import com.inktone.domain.service.CoverExtractionResult
import com.inktone.domain.service.StoredCover
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChooseCoverUseCaseTest {

    private val repository = FakePublicationRepository()
    private val parser = FakePublicationParser()
    private val files = FakeFileStorageService()
    private var stored: StoredCover? = null
    private val store = ChosenCoverStore { _, _ -> stored }
    private val useCase = ChooseCoverUseCase(repository, store, parser, files)

    private fun owned(name: String) = "${FakeFileStorageService.APP_PREFIX}$name"

    private suspend fun book() = repository.getById("a")!!

    private suspend fun insert(coverUri: String?, chosen: Boolean = false) = repository.insert(
        Publication(
            id = "a", title = "Livre", format = PublicationFormat.EPUB, fileUri = "content://a",
            fileHash = "hash", fileSize = 1L, chapterCount = 1, importDate = 0L,
            coverUri = coverUri, coverAspectRatio = 0.7f, hasChosenCover = chosen,
        ),
    )

    @Test
    fun choisir_une_image_la_pose_et_supprime_la_couverture_extraite() = runTest {
        insert(owned("extraite.jpg"))
        stored = StoredCover(owned("choisie.jpg"), 0.5f)

        assertTrue(useCase.choose("a", "content://galerie/1"))

        assertEquals(owned("choisie.jpg"), book().coverUri)
        assertEquals(0.5f, book().coverAspectRatio)
        assertTrue(book().hasChosenCover)
        assertEquals(listOf(owned("extraite.jpg")), files.deletedUris)
    }

    @Test
    fun une_couverture_partagee_avec_un_autre_livre_n_est_pas_supprimee() = runTest {
        insert(owned("commune.jpg"))
        repository.insert(book().copy(id = "b", fileHash = "hash-b"))
        stored = StoredCover(owned("choisie.jpg"), 0.5f)

        useCase.choose("a", "content://galerie/4")

        assertEquals(emptyList<String>(), files.deletedUris)
    }

    @Test
    fun remplacer_une_image_choisie_supprime_l_ancienne() = runTest {
        insert(owned("ancienne.jpg"), chosen = true)
        stored = StoredCover(owned("nouvelle.jpg"), 0.6f)

        useCase.choose("a", "content://galerie/2")

        assertEquals(listOf(owned("ancienne.jpg")), files.deletedUris)
    }

    @Test
    fun une_image_illisible_ne_change_rien() = runTest {
        insert(owned("extraite.jpg"))
        stored = null

        assertFalse(useCase.choose("a", "content://galerie/3"))

        assertEquals(owned("extraite.jpg"), book().coverUri)
        assertFalse(book().hasChosenCover)
    }

    @Test
    fun revenir_a_la_couverture_du_livre() = runTest {
        insert(owned("choisie.jpg"), chosen = true)
        parser.setExtractCoverHandler { CoverExtractionResult.Success(owned("extraite.jpg"), 0.66f) }

        assertTrue(useCase.restore("a"))

        assertEquals(owned("extraite.jpg"), book().coverUri)
        assertFalse(book().hasChosenCover)
        assertEquals(listOf(owned("choisie.jpg")), files.deletedUris)
    }

    @Test
    fun un_livre_illisible_garde_la_couverture_choisie() = runTest {
        insert(owned("choisie.jpg"), chosen = true)
        parser.setExtractCoverHandler { CoverExtractionResult.Failure }

        assertFalse(useCase.restore("a"))

        assertTrue(book().hasChosenCover)
        assertEquals(emptyList<String>(), files.deletedUris)
    }
}
