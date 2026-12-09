package com.inktone.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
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
import kotlinx.coroutines.CoroutineScope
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
        handle: SavedStateHandle = if (noteId != null) SavedStateHandle(mapOf("noteId" to noteId)) else SavedStateHandle(),
    ): FreeNoteEditorViewModel {
        return FreeNoteEditorViewModel(
            savedStateHandle = handle,
            getFreeNote = GetFreeNoteUseCase(freeNoteRepository),
            saveFreeNote = SaveFreeNoteUseCase(freeNoteRepository),
            deleteFreeNote = DeleteFreeNoteUseCase(freeNoteRepository),
            publicationRepository = publicationRepository,
            libraryItemRepository = libraryItemRepository,
            applicationScope = CoroutineScope(testDispatcher),
        )
    }

    /** Détruit le ViewModel comme le fait la navigation : `onCleared()` après fermeture de `viewModelScope`. */
    private fun FreeNoteEditorViewModel.clear() {
        val store = ViewModelStore()
        store.put("editeur", this)
        store.clear()
    }

    private fun existingNote(repo: FakeFreeNoteRepository) {
        repo.state.value = listOf(
            FreeNote(id = "fn-42", title = "Carnet", content = "Texte existant", createdAt = 100L, updatedAt = 200L),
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

    @Test
    fun une_note_videe_est_supprimee_a_la_sortie() = runTest {
        val repo = FakeFreeNoteRepository().also(::existingNote)
        val vm = buildViewModel(noteId = "fn-42", freeNoteRepository = repo)
        advanceUntilIdle()

        vm.onIntent(FreeNoteEditorIntent.SetTitle(""))
        vm.onIntent(FreeNoteEditorIntent.SetContent("  "))
        advanceUntilIdle()
        assertEquals("pendant la frappe, la dernière version est gardée", "Texte existant", repo.getById("fn-42")?.content)

        vm.onIntent(FreeNoteEditorIntent.SaveNowAndExit)
        advanceUntilIdle()

        assertNull(repo.getById("fn-42"))
    }

    @Test
    fun quitter_sans_le_bouton_retour_enregistre_la_derniere_frappe() = runTest {
        val repo = FakeFreeNoteRepository().also(::existingNote)
        val vm = buildViewModel(noteId = "fn-42", freeNoteRepository = repo)
        advanceUntilIdle()

        vm.onIntent(FreeNoteEditorIntent.SetContent("Texte modifié"))
        // Avant la fin du délai d'enregistrement automatique.
        vm.clear()
        advanceUntilIdle()

        assertEquals("Texte modifié", repo.getById("fn-42")?.content)
    }

    @Test
    fun une_nouvelle_note_garde_son_identifiant_apres_recreation() = runTest {
        val handle = SavedStateHandle()
        val vm = buildViewModel(handle = handle)
        advanceUntilIdle()

        assertEquals(vm.state.value.noteId, handle.get<String>("noteId"))
    }
}
