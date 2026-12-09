package com.inktone.feature.library

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.inktone.core.testing.fake.FakeFreeNoteRepository
import com.inktone.core.testing.fake.FakeAnnotationRepository
import com.inktone.core.testing.fake.FakePlaybackSession
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakeTtsEngine
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.core.testing.fake.RecordingAudioPlayer
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.usecase.DeleteFreeNoteUseCase
import com.inktone.domain.usecase.GetFreeNoteUseCase
import com.inktone.domain.usecase.ReadTextAloudUseCase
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
        annotationRepository: FakeAnnotationRepository = FakeAnnotationRepository(),
        handle: SavedStateHandle = if (noteId != null) SavedStateHandle(mapOf("noteId" to noteId)) else SavedStateHandle(),
    ): FreeNoteEditorViewModel {
        return FreeNoteEditorViewModel(
            savedStateHandle = handle,
            getFreeNote = GetFreeNoteUseCase(freeNoteRepository),
            saveFreeNote = SaveFreeNoteUseCase(freeNoteRepository),
            deleteFreeNote = DeleteFreeNoteUseCase(freeNoteRepository),
            publicationRepository = publicationRepository,
            annotationRepository = annotationRepository,
            readTextAloud = ReadTextAloudUseCase(
                FakeTtsEngine(), RecordingAudioPlayer(), FakePlaybackSession(), FakeVoiceProfileRepository(),
                FakePreferencesRepository(), testDispatcher,
            ),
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
        assertEquals("la date affichée suit l'enregistrement", saved.updatedAt, vm.state.value.updatedAt)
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

    private fun annotation(id: String, publicationId: String, excerpt: String?, createdAt: Long) = Annotation(
        id = id, publicationId = publicationId,
        startLocator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 10),
        endLocator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 30),
        color = AnnotationColor.YELLOW, excerpt = excerpt, createdAt = createdAt, updatedAt = createdAt,
    )

    private fun publication(id: String, title: String) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 10, chapterCount = 1, importDate = 0L,
    )

    @Test
    fun inserer_un_surlignage_ferme_le_choix_et_lie_le_livre() = runTest {
        val annotations = FakeAnnotationRepository().apply {
            insert(annotation("hl-1", "pub-9", "Heureux qui comme Ulysse", createdAt = 100L))
        }
        val publications = FakePublicationRepository().apply { insert(publication("pub-9", "L'Odyssée")) }
        val vm = buildViewModel(annotationRepository = annotations, publicationRepository = publications)
        advanceUntilIdle()

        vm.onIntent(FreeNoteEditorIntent.OpenQuotePicker)
        advanceUntilIdle()
        assertTrue(vm.state.value.isQuotePickerOpen)
        val quote = vm.state.value.visibleQuotes.single()
        assertEquals("L'Odyssée", quote.publicationTitle)

        vm.onIntent(FreeNoteEditorIntent.HighlightInserted(quote))
        assertFalse(vm.state.value.isQuotePickerOpen)
        assertEquals("pub-9", vm.state.value.publicationId)
    }

    @Test
    fun les_passages_du_livre_de_la_note_passent_en_premier_et_la_recherche_ignore_les_accents() = runTest {
        val annotations = FakeAnnotationRepository().apply {
            insert(annotation("autre-recent", "pub-2", "Un été brûlant", createdAt = 300L))
            insert(annotation("lie-ancien", "pub-1", "Le début", createdAt = 100L))
            insert(annotation("sans-extrait", "pub-1", null, createdAt = 200L))
        }
        val publications = FakePublicationRepository().apply {
            insert(publication("pub-1", "Livre lié"))
            insert(publication("pub-2", "Autre livre"))
        }
        val vm = buildViewModel(annotationRepository = annotations, publicationRepository = publications)
        advanceUntilIdle()
        vm.onIntent(FreeNoteEditorIntent.SelectBook(publications.getById("pub-1")))

        vm.onIntent(FreeNoteEditorIntent.OpenQuotePicker)
        advanceUntilIdle()
        assertEquals(listOf("lie-ancien", "autre-recent"), vm.state.value.visibleQuotes.map { it.id })

        vm.onIntent(FreeNoteEditorIntent.SetQuoteQuery("ETE BRULANT"))
        assertEquals(listOf("autre-recent"), vm.state.value.visibleQuotes.map { it.id })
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

    @Test
    fun la_lecture_a_voix_haute_omet_les_marques_markdown() {
        assertEquals(
            listOf("Courses.", "Pain", "Lait", "Une idée", "Cité"),
            speakableParagraphs("Courses", "# Pain\n- [ ] Lait\n\n- Une idée\n> Cité"),
        )
    }

    @Test
    fun ecouter_passe_en_lecture_puis_revient_a_l_arret_a_la_fin() = runTest {
        val repo = FakeFreeNoteRepository().also(::existingNote)
        val vm = buildViewModel(noteId = "fn-42", freeNoteRepository = repo)
        advanceUntilIdle()

        vm.onIntent(FreeNoteEditorIntent.ToggleReadAloud("fr-FR"))
        assertTrue(vm.state.value.isReadingAloud)
        advanceUntilIdle()

        assertFalse(vm.state.value.isReadingAloud)
    }

    @Test
    fun la_recherche_de_livre_porte_sur_le_titre_et_l_auteur_sans_accents() = runTest {
        val publications = FakePublicationRepository().apply {
            insert(publication("pub-1", "Les Misérables").copy(authors = listOf("Victor Hugo")))
            insert(publication("pub-2", "Madame Bovary").copy(authors = listOf("Gustave Flaubert")))
        }
        val vm = buildViewModel(publicationRepository = publications)
        advanceUntilIdle()
        vm.onIntent(FreeNoteEditorIntent.OpenBookPicker)

        vm.onIntent(FreeNoteEditorIntent.SetBookQuery("miserables"))
        assertEquals(listOf("pub-1"), vm.state.value.visibleBooks.map { it.id })
        vm.onIntent(FreeNoteEditorIntent.SetBookQuery("FLAUBERT"))
        assertEquals(listOf("pub-2"), vm.state.value.visibleBooks.map { it.id })

        vm.onIntent(FreeNoteEditorIntent.SelectBook(publications.getById("pub-2")))
        assertEquals("", vm.state.value.bookQuery)
    }
}
