package com.inktone.feature.library

import androidx.lifecycle.SavedStateHandle
import com.inktone.core.testing.fake.FakeFreeNoteRepository
import com.inktone.core.testing.fake.FakeLibraryItemRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.LibraryItem
import com.inktone.domain.model.LibraryItemType
import com.inktone.domain.usecase.DeleteFreeNoteUseCase
import com.inktone.domain.usecase.GetFreeNoteUseCase
import com.inktone.domain.usecase.SaveFreeNoteUseCase
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FreeNoteEditorViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildViewModel(
        noteId: String? = null,
        freeNoteRepository: FakeFreeNoteRepository = FakeFreeNoteRepository(),
        publicationRepository: FakePublicationRepository = FakePublicationRepository(),
        libraryItemRepository: FakeLibraryItemRepository = FakeLibraryItemRepository(),
    ): FreeNoteEditorViewModel {
        val handle = if (noteId != null) SavedStateHandle(mapOf("noteId" to noteId)) else SavedStateHandle()
        return FreeNoteEditorViewModel(
            savedStateHandle = handle,
            getFreeNote = GetFreeNoteUseCase(freeNoteRepository),
            saveFreeNote = SaveFreeNoteUseCase(freeNoteRepository),
            deleteFreeNote = DeleteFreeNoteUseCase(freeNoteRepository),
            publicationRepository = publicationRepository,
            libraryItemRepository = libraryItemRepository,
        )
    }

    @Test
    fun sauvegarde_nouvelle_note_et_emet_retour() = runTest {
        val repo = FakeFreeNoteRepository()
        val vm = buildViewModel(freeNoteRepository = repo)
        advanceUntilIdle()

        vm.onIntent(FreeNoteEditorIntent.SetTitle("Idée de lecture"))
        vm.onIntent(FreeNoteEditorIntent.SetContent("Un passage marquant"))
        vm.onIntent(FreeNoteEditorIntent.SelectColor(AnnotationColor.BLUE))
        vm.onIntent(FreeNoteEditorIntent.TogglePin)
        vm.onIntent(FreeNoteEditorIntent.SaveNowAndExit)
        advanceUntilIdle()

        val effect = vm.effects.first()
        assertEquals(FreeNoteEditorEffect.NavigateBack, effect)
        assertEquals(1, repo.state.value.size)
        val saved = repo.state.value.first()
        assertEquals("Idée de lecture", saved.title)
        assertEquals("Un passage marquant", saved.content)
        assertEquals(AnnotationColor.BLUE, saved.color)
        assertTrue(saved.isPinned)
    }

    @Test
    fun note_vide_n_est_pas_enregistree() = runTest {
        val repo = FakeFreeNoteRepository()
        val vm = buildViewModel(freeNoteRepository = repo)
        advanceUntilIdle()

        vm.onIntent(FreeNoteEditorIntent.SaveNowAndExit)
        advanceUntilIdle()

        assertEquals(FreeNoteEditorEffect.NavigateBack, vm.effects.first())
        assertTrue(repo.state.value.isEmpty())
    }

    @Test
    fun charge_et_supprime_note_existante() = runTest {
        val repo = FakeFreeNoteRepository()
        repo.state.value = listOf(
            FreeNote(
                id = "fn-42",
                title = "Carnet",
                content = "Texte existant",
                createdAt = 100L,
                updatedAt = 200L,
            ),
        )
        val vm = buildViewModel(noteId = "fn-42", freeNoteRepository = repo)
        advanceUntilIdle()

        assertFalse(vm.state.value.isNewNote)
        assertEquals("Carnet", vm.state.value.title)

        vm.onIntent(FreeNoteEditorIntent.RequestDelete)
        assertTrue(vm.state.value.showDeleteDialog)
        vm.onIntent(FreeNoteEditorIntent.ConfirmDelete)
        advanceUntilIdle()

        assertEquals(FreeNoteEditorEffect.NavigateBack, vm.effects.first())
        assertNull(repo.getById("fn-42"))
    }

    @Test
    fun inserer_surlignage_ajoute_la_citation_et_lie_le_livre() = runTest {
        val itemRepo = FakeLibraryItemRepository()
        val highlight = LibraryItem(
            id = "hl-1",
            type = LibraryItemType.HIGHLIGHT,
            publicationId = "pub-9",
            publicationTitle = "L'Odyssée",
            startLocator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 10),
            endLocator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 30),
            color = AnnotationColor.YELLOW,
            excerpt = "Heureux qui comme Ulysse",
            note = null,
            isPinned = false,
            createdAt = 100L,
        )
        itemRepo.state.value = listOf(highlight)
        val vm = buildViewModel(libraryItemRepository = itemRepo)
        advanceUntilIdle()

        vm.onIntent(FreeNoteEditorIntent.OpenQuotePicker)
        advanceUntilIdle()
        assertTrue(vm.state.value.isQuotePickerOpen)
        assertEquals(1, vm.state.value.availableHighlights.size)

        vm.onIntent(FreeNoteEditorIntent.InsertHighlight(highlight))
        assertFalse(vm.state.value.isQuotePickerOpen)
        assertTrue(vm.state.value.content.contains("Heureux qui comme Ulysse"))
        assertEquals("pub-9", vm.state.value.publicationId)
    }
}
