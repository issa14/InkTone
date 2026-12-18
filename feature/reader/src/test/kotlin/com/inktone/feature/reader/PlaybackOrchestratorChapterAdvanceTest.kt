package com.inktone.feature.reader

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeTtsSegmentCache
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationMetadata
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.usecase.GetReadingStateUseCase
import com.inktone.domain.usecase.UpdateReadingStateUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Garde-fou du palier P2-b : l'auto-avance de chapitre appartient à
 * l'ordonnanceur, **pas** à l'écran Lecteur.
 *
 * Ces cas ne peuvent pas se prouver depuis le ViewModel : tout leur intérêt
 * est justement de fonctionner quand celui-ci n'existe plus. Ils vérifient
 * donc directement que l'ordonnanceur, muni d'un programme de narration,
 * obtient lui-même les phrases du chapitre suivant et enchaîne — sans aucun
 * collaborateur de présentation.
 */
class PlaybackOrchestratorChapterAdvanceTest {

    /** Parseur pilotable : associe un href aux phrases à retourner. */
    private class ProgrammedChapterParser(
        private val chapters: Map<String, List<Sentence>>,
        private val imagePages: Set<String> = emptySet(),
    ) : ChapterParser {
        // Écrite depuis les threads de l'ordonnanceur, lue par le test.
        val parsedHrefs: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())

        /** Complété à la première analyse : signal non conflaté, contrairement à `state`. */
        val firstParse = CompletableDeferred<Unit>()

        override fun registerPublication(publicationId: String, fileUri: String, language: ContentLanguage) = Unit

        override suspend fun parseChapter(
            publicationId: String,
            chapterHref: String,
            fragment: String?,
        ): Chapter {
            parsedHrefs += chapterHref
            firstParse.complete(Unit)
            return Chapter(
                // Index volontairement FAUX (toujours 0), comme le parseur réel
                // sur les livres à couverture prépendue : l'ordonnanceur doit
                // se fier à la position dans le programme, jamais à ce champ.
                index = 0,
                href = chapterHref,
                title = null,
                content = ChapterContent.Rich(
                    blocks = if (chapterHref in imagePages) listOf(BookBlock.ImageBlock(href = "cover.jpg")) else emptyList(),
                ),
                sentences = chapters[chapterHref].orEmpty(),
            )
        }

        override fun preload(publicationId: String, chapterHref: String, scope: CoroutineScope): Job =
            Job().apply { complete() }

        override fun invalidate(publicationId: String) = Unit
    }

    private fun sentence(index: Int, text: String, offset: Int) = Sentence(
        index = index,
        text = text,
        startOffset = offset,
        endOffset = offset + text.length,
    )

    private val profile = VoiceProfile(
        id = "vp-test",
        engine = TtsEngineId.ANDROID_NATIVE,
        voice = "fr-fr",
        language = "fr-FR",
    )

    /** Moteur minimal : un segment court par phrase, sans timestamps. */
    private class ShortTtsEngine : com.inktone.domain.service.TtsEngine {
        override val id = TtsEngineId.ANDROID_NATIVE
        override val capabilities = com.inktone.domain.service.TtsCapabilities(
            offline = true,
            wordTimestamps = false,
            sentenceTimestamps = false,
            languages = listOf("fr-FR"),
            streamingSynthesis = false,
            speedControl = false,
            pitchControl = false,
            modelSizeMb = 0,
            license = "test",
        )

        override suspend fun synthesize(
            sentence: Sentence,
            voiceProfile: VoiceProfile,
        ): com.inktone.domain.service.AudioSegment = com.inktone.domain.service.AudioSegment(
            audioData = ByteArray(4),
            durationMs = 20,
            wordTimestamps = emptyList(),
            sampleRate = 22_050,
        )

        override fun observePlaybackEvents(): kotlinx.coroutines.flow.Flow<com.inktone.domain.service.PlaybackEvent> =
            kotlinx.coroutines.flow.emptyFlow()
    }

    /**
     * S'abonne à `chapterCompleted` AVANT que la narration ne démarre.
     * Ce flux ne rejoue rien : une fin de chapitre émise avant l'abonnement
     * est perdue, et le test attendait alors jusqu'à son délai — la première
     * phrase ne dure que 20 ms.
     */
    private fun CoroutineScope.awaitChapterCompleted(orchestrator: PlaybackOrchestrator): Deferred<Unit> =
        async(start = CoroutineStart.UNDISPATCHED) { orchestrator.chapterCompleted.first() }

    /**
     * Attend la fin de narration qui suit l'analyse d'un chapitre vide.
     *
     * Jamais `state.first { Idle && parsedHrefs.isNotEmpty() }` : l'état passe
     * par Idle (fin du chapitre courant), Buffering (analyse du suivant), puis
     * Idle (chapitre vide). Un collecteur de StateFlow ne reçoit jamais deux
     * valeurs égales de suite : s'il voit le premier Idle (rien d'analysé
     * encore) et rate le Buffering, le second Idle ne lui parvient pas et le
     * test attend jusqu'à son délai. Après l'analyse, l'état ne peut plus être
     * le premier Idle : soit Buffering, soit déjà l'Idle final.
     */
    private suspend fun awaitNarrationEndAfterParse(orchestrator: PlaybackOrchestrator, parser: ProgrammedChapterParser) {
        parser.firstParse.await()
        orchestrator.state.first { it is PlaybackOrchestrator.PlaybackStatus.Idle }
    }

    private fun emptyChapter(href: String) = Chapter(
        index = 0, href = href, title = null, content = ChapterContent.Rich(blocks = emptyList()),
    )

    private fun orchestrator(
        parser: ChapterParser,
        publicationRepository: FakePublicationRepository = FakePublicationRepository(),
        publicationParser: FakePublicationParser = FakePublicationParser(),
    ) = PlaybackOrchestrator(
        ttsEngine = ShortTtsEngine(),
        audioPlayer = FakeAudioPlayer(),
        updateReadingState = UpdateReadingStateUseCase(FakeReadingStateRepository()),
            getReadingState = GetReadingStateUseCase(FakeReadingStateRepository()),
        chapterParser = parser,
            publicationRepository = publicationRepository,
            publicationParser = publicationParser,
            preferencesRepository = FakePreferencesRepository(),
            voiceProfileRepository = FakeVoiceProfileRepository(),
            ttsSegmentCache = FakeTtsSegmentCache(),
            pronunciationRuleRepository = FakePronunciationRuleRepository(),
    )

    /**
     * Bug réel corrigé (progression qui recule puis bondit à chaque fin de
     * chapitre) : chapitre et phrase étaient publiés sur deux flux distincts.
     * La position atomique ne doit JAMAIS reculer pendant une narration
     * continue — en particulier, jamais « ancien chapitre, phrase 0 ».
     */
    @Test
    fun laPositionNarreeNeReculeJamaisAuPassageDeChapitre() = runBlocking {
        val parser = ProgrammedChapterParser(
            mapOf("ch1.xhtml" to listOf(sentence(0, "Chapitre deux.", 0))),
        )
        val orchestrator = orchestrator(parser)
        orchestrator.setNarrationProgram("pub1", listOf("ch0.xhtml", "ch1.xhtml"))
        val observed = java.util.Collections.synchronizedList(mutableListOf<NarrationPosition>())
        val recorder = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
            orchestrator.narrationPosition.collect { observed += it }
        }

        orchestrator.play(
            sentences = listOf(sentence(0, "Premier.", 0), sentence(1, "Second.", 9)),
            voiceProfile = profile,
            startFrom = 1,
            publicationId = "pub1",
            chapterIndex = 0,
            resourceHref = "ch0.xhtml",
        )
        withTimeout(5_000) { orchestrator.narrationPosition.first { it.chapterIndex == 1 } }
        recorder.cancel()

        val ordered = observed.drop(1) // valeur initiale du StateFlow, avant toute lecture
        ordered.zipWithNext().forEach { (before, after) ->
            val recule = after.chapterIndex < before.chapterIndex ||
                (after.chapterIndex == before.chapterIndex && after.sentenceIndex < before.sentenceIndex)
            assertEquals("recul observé : $before -> $after (séquence $ordered)", false, recule)
        }
        assertEquals(NarrationPosition(chapterIndex = 1, sentenceIndex = 0), orchestrator.narrationPosition.value)
    }

    @Test
    fun enchaineLeChapitreSuivantSansAucunCollaborateurDeLecran() = runBlocking {
        val parser = ProgrammedChapterParser(
            mapOf("ch1.xhtml" to listOf(sentence(0, "Chapitre deux.", 0))),
        )
        val orchestrator = orchestrator(parser)
        orchestrator.setNarrationProgram("pub1", listOf("ch0.xhtml", "ch1.xhtml"))

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin du premier.", 0)),
            voiceProfile = profile,
            startFrom = 0,
            publicationId = "pub1",
            chapterIndex = 0,
            resourceHref = "ch0.xhtml",
        )

        withTimeout(5_000) { orchestrator.currentChapterIndex.first { it == 1 } }

        assertEquals(listOf("ch1.xhtml"), parser.parsedHrefs)
        assertEquals(1, orchestrator.currentChapterIndex.value)
    }

    /** Minuteur « fin du chapitre » : la narration s'arrête au lieu d'enchaîner, le minuteur se retire. */
    @Test
    fun leMinuteurFinDuChapitreArreteSansEnchainer() = runBlocking {
        val parser = ProgrammedChapterParser(
            mapOf("ch1.xhtml" to listOf(sentence(0, "Chapitre deux.", 0))),
        )
        val orchestrator = orchestrator(parser)
        orchestrator.setNarrationProgram("pub1", listOf("ch0.xhtml", "ch1.xhtml"))
        orchestrator.setSleepTimerAtChapterEnd()
        assertEquals(true, orchestrator.sleepTimer.value?.endOfChapter)
        val completed = awaitChapterCompleted(orchestrator)

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin du premier.", 0)),
            voiceProfile = profile,
            startFrom = 0,
            publicationId = "pub1",
            chapterIndex = 0,
            resourceHref = "ch0.xhtml",
        )

        withTimeout(5_000) { completed.await() }
        // Seule la branche qui renonce à enchaîner retire le minuteur.
        withTimeout(5_000) { orchestrator.sleepTimer.first { it == null } }
        assertEquals(PlaybackOrchestrator.PlaybackStatus.Idle, orchestrator.state.value)
        assertEquals(emptyList<String>(), parser.parsedHrefs.toList())
        assertEquals(0, orchestrator.currentChapterIndex.value)
    }

    @Test
    fun sansProgrammeLaNarrationSarreteEnFinDeChapitre() = runBlocking {
        val parser = ProgrammedChapterParser(
            mapOf("ch1.xhtml" to listOf(sentence(0, "Jamais lu.", 0))),
        )
        val orchestrator = orchestrator(parser)
        // Aucun setNarrationProgram : comportement d'avant le palier.

        val chapterCompleted = awaitChapterCompleted(orchestrator)

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin du premier.", 0)),
            voiceProfile = profile,
            startFrom = 0,
            publicationId = "pub1",
            chapterIndex = 0,
            resourceHref = "ch0.xhtml",
        )

        withTimeout(5_000) { chapterCompleted.await() }

        assertEquals(emptyList<String>(), parser.parsedHrefs)
        assertEquals(0, orchestrator.currentChapterIndex.value)
    }

    @Test
    fun dernierChapitreDuLivreNeParseRien() = runBlocking {
        val parser = ProgrammedChapterParser(emptyMap())
        val orchestrator = orchestrator(parser)
        orchestrator.setNarrationProgram("pub1", listOf("ch0.xhtml"))

        val chapterCompleted = awaitChapterCompleted(orchestrator)

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin du livre.", 0)),
            voiceProfile = profile,
            startFrom = 0,
            publicationId = "pub1",
            chapterIndex = 0,
            resourceHref = "ch0.xhtml",
        )

        withTimeout(5_000) { chapterCompleted.await() }

        assertEquals(emptyList<String>(), parser.parsedHrefs)
        assertEquals(0, orchestrator.currentChapterIndex.value)
    }

    @Test
    fun chapitreSuivantSansPhraseTermineLaNarrationProprement() = runBlocking {
        // Chapitre 1 présent au programme mais vide (page de séparation, image
        // seule) : la narration s'arrête au lieu de sauter au chapitre 2, qui
        // ferait perdre du texte à l'auditeur sans qu'il le sache.
        val parser = ProgrammedChapterParser(
            mapOf("ch2.xhtml" to listOf(sentence(0, "Chapitre trois.", 0))),
        )
        val orchestrator = orchestrator(parser)
        orchestrator.setNarrationProgram("pub1", listOf("ch0.xhtml", "ch1.xhtml", "ch2.xhtml"))

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin du premier.", 0)),
            voiceProfile = profile,
            startFrom = 0,
            publicationId = "pub1",
            chapterIndex = 0,
            resourceHref = "ch0.xhtml",
        )

        withTimeout(5_000) { awaitNarrationEndAfterParse(orchestrator, parser) }

        assertEquals(listOf("ch1.xhtml"), parser.parsedHrefs)
        assertEquals(0, orchestrator.currentChapterIndex.value)
    }

    /**
     * ADR-017 volet 2 — sur un PDF, une page sans texte (planche scannee,
     * illustration pleine page) est normale : la narration doit la traverser
     * au lieu de s'arreter. Sur un EPUB, un chapitre vide signale un echec de
     * parsing, et sauter par-dessus ferait perdre du texte a l'auditeur sans
     * qu'il le sache — d'ou le drapeau, et les deux cas ci-dessous.
     */
    @Test
    fun pdf_traverse_les_pages_sans_texte_jusqu_a_la_prochaine_page_narrable() = runBlocking {
        val parser = ProgrammedChapterParser(
            mapOf(
                "page-1" to emptyList(),
                "page-2" to listOf(sentence(0, "Troisieme page.", 0)),
            ),
        )
        val orchestrator = orchestrator(parser)
        orchestrator.setNarrationProgram(
            "pub-pdf",
            listOf("page-0", "page-1", "page-2"),
            skipEmptyChapters = true,
        )

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin de la premiere page.", 0)),
            voiceProfile = profile,
            startFrom = 0,
            publicationId = "pub-pdf",
            chapterIndex = 0,
            resourceHref = "page-0",
        )

        withTimeout(5_000) { orchestrator.currentChapterIndex.first { it == 2 } }

        assertEquals(listOf("page-1", "page-2"), parser.parsedHrefs)
        assertEquals(2, orchestrator.currentChapterIndex.value)
    }

    @Test
    fun epub_s_arrete_sur_un_chapitre_vide_au_lieu_de_le_sauter() = runBlocking {
        val parser = ProgrammedChapterParser(
            mapOf(
                "ch1.xhtml" to emptyList(),
                "ch2.xhtml" to listOf(sentence(0, "Jamais atteint.", 0)),
            ),
        )
        val orchestrator = orchestrator(parser)
        // Pas de skipEmptyChapters : comportement EPUB inchange.
        orchestrator.setNarrationProgram("pub1", listOf("ch0.xhtml", "ch1.xhtml", "ch2.xhtml"))

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin du premier.", 0)),
            voiceProfile = profile,
            startFrom = 0,
            publicationId = "pub1",
            chapterIndex = 0,
            resourceHref = "ch0.xhtml",
        )

        withTimeout(5_000) { awaitNarrationEndAfterParse(orchestrator, parser) }

        assertEquals("ch2 ne doit jamais etre parse", listOf("ch1.xhtml"), parser.parsedHrefs)
        assertEquals(0, orchestrator.currentChapterIndex.value)
    }

    @Test
    fun ecouter_traverse_la_couverture_jusqu_au_premier_texte() = runBlocking {
        val hrefs = listOf("cover.xhtml", "titre.xhtml", "ch1.xhtml")
        val parser = ProgrammedChapterParser(
            mapOf("ch1.xhtml" to listOf(sentence(0, "Il etait une fois.", 0))),
            imagePages = setOf("cover.xhtml", "titre.xhtml"),
        )
        val repository = FakePublicationRepository()
        repository.insert(
            Publication(
                id = "pub1", title = "Test", format = PublicationFormat.EPUB, fileUri = "content://x",
                fileHash = "hash", fileSize = 10, chapterCount = 3, importDate = 0L,
            ),
        )
        val publicationParser = FakePublicationParser(
            ParseResult.Success(
                documentModel = DocumentModel(
                    chapters = hrefs.map(::emptyChapter), tableOfContents = emptyList(), resources = emptyList(),
                ),
                isDrmProtected = false,
                metadata = PublicationMetadata(title = "Test"),
            ),
        )
        val orchestrator = orchestrator(parser, repository, publicationParser)

        orchestrator.startNarration("pub1")

        withTimeout(5_000) { orchestrator.currentChapterIndex.first { it == 2 } }
        assertEquals(hrefs, parser.parsedHrefs)
        assertNotNull("le livre écouté devient le livre en cours", repository.getById("pub1")?.lastOpened)
    }

    @Test
    fun une_illustration_en_cours_de_livre_n_arrete_pas_la_narration_d_un_epub() = runBlocking {
        val parser = ProgrammedChapterParser(
            mapOf("ch2.xhtml" to listOf(sentence(0, "Apres la planche.", 0))),
            imagePages = setOf("planche.xhtml"),
        )
        val orchestrator = orchestrator(parser)
        orchestrator.setNarrationProgram("pub1", listOf("ch1.xhtml", "planche.xhtml", "ch2.xhtml"))

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin du premier.", 0)), voiceProfile = profile, startFrom = 0,
            publicationId = "pub1", chapterIndex = 0, resourceHref = "ch1.xhtml",
        )

        withTimeout(5_000) { orchestrator.currentChapterIndex.first { it == 2 } }
        assertEquals(listOf("planche.xhtml", "ch2.xhtml"), parser.parsedHrefs)
    }

    @Test
    fun une_image_en_derniere_page_termine_la_narration() = runBlocking {
        val parser = ProgrammedChapterParser(emptyMap(), imagePages = setOf("dos.xhtml"))
        val orchestrator = orchestrator(parser)
        orchestrator.setNarrationProgram("pub1", listOf("ch1.xhtml", "dos.xhtml"))

        orchestrator.play(
            sentences = listOf(sentence(0, "Fin du livre.", 0)), voiceProfile = profile, startFrom = 0,
            publicationId = "pub1", chapterIndex = 0, resourceHref = "ch1.xhtml",
        )

        withTimeout(5_000) { awaitNarrationEndAfterParse(orchestrator, parser) }
    }

    @Test
    fun un_chapitre_vide_sans_image_n_est_pas_saute_au_demarrage_d_un_epub() = runBlocking {
        val parser = ProgrammedChapterParser(mapOf("ch1.xhtml" to listOf(sentence(0, "Jamais atteint.", 0))))
        val chapters = listOf("ch0.xhtml", "ch1.xhtml").map(::emptyChapter)

        assertNull(orchestrator(parser).firstNarratableChapter("pub1", chapters, from = 0, skipAnyEmpty = false))
        assertEquals(listOf("ch0.xhtml"), parser.parsedHrefs)
    }

    @Test
    fun un_pdf_traverse_toute_page_sans_texte_au_demarrage() = runBlocking {
        val sentences = listOf(sentence(0, "Deuxieme page.", 0))
        val parser = ProgrammedChapterParser(mapOf("page-1" to sentences))
        val chapters = listOf("page-0", "page-1").map(::emptyChapter)

        assertEquals(1 to sentences, orchestrator(parser).firstNarratableChapter("pub1", chapters, from = 0, skipAnyEmpty = true))
    }
}
