package com.inktone.data.backup

import com.inktone.core.testing.fake.FakeAnnotationRepository
import com.inktone.core.testing.fake.FakeBookmarkRepository
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeThemeRepository
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream

/** Stocke des octets bruts — un export chiffré n'est pas un texte UTF-8 valide. */
private class InMemoryFileStorageService : FileStorageService {
    private val files = mutableMapOf<String, ByteArray>()

    override suspend fun openInputStream(uri: String): InputStream? = files[uri]?.inputStream()
    override suspend fun computeSha256(uri: String): String? = null
    override suspend fun getFileSize(uri: String): Long? = files[uri]?.size?.toLong()
    override suspend fun getFileName(uri: String): String? = uri.substringAfterLast('/')
    override suspend fun persistReadPermission(uri: String) = Unit
    override suspend fun writeToUri(uri: String, sourceFile: File): Boolean {
        files[uri] = sourceFile.readBytes()
        return true
    }

    fun rawBytes(uri: String): ByteArray? = files[uri]
    override suspend fun copyToLibrary(uri: String, fileName: String, fileHash: String): String? = uri
    override fun isAppOwned(uri: String): Boolean = false
    override suspend fun deleteOwnedFile(uri: String) = Unit
}

private fun backupManager(
    fileStorageService: FileStorageService,
    bookmarkRepository: com.inktone.domain.repository.BookmarkRepository = FakeBookmarkRepository(),
    pronunciationRuleRepository: com.inktone.domain.repository.PronunciationRuleRepository = FakePronunciationRuleRepository(),
    readingStateRepository: com.inktone.domain.repository.ReadingStateRepository = FakeReadingStateRepository(),
    readingSessionRepository: com.inktone.domain.repository.ReadingSessionRepository = FakeReadingSessionRepository(),
    publicationRepository: com.inktone.domain.repository.PublicationRepository = FakePublicationRepository(),
    themeRepository: com.inktone.domain.repository.ThemeRepository = FakeThemeRepository(),
    annotationRepository: com.inktone.domain.repository.AnnotationRepository = FakeAnnotationRepository(),
    syncTombstoneRepository: com.inktone.domain.repository.SyncTombstoneRepository = com.inktone.core.testing.fake.FakeSyncTombstoneRepository(),
    freeNoteRepository: com.inktone.domain.repository.FreeNoteRepository = com.inktone.core.testing.fake.FakeFreeNoteRepository(),
    vocabularyRepository: com.inktone.domain.repository.VocabularyRepository = com.inktone.core.testing.fake.FakeVocabularyRepository(),
) = BackupManager(
    fileStorageService, bookmarkRepository, pronunciationRuleRepository,
    readingStateRepository, readingSessionRepository, publicationRepository,
    themeRepository, annotationRepository, syncTombstoneRepository, freeNoteRepository, vocabularyRepository,
)

/**
 * Tache 8.5, complete au lot 11 (tache 11.3) — verifie le correctif par
 * rapport au legacy (skippedOrphans) et le chiffrement E2EE : aller-retour
 * chiffre avec annotations, mauvais mot de passe, compatibilite
 * ascendante avec un export en clair pre-lot-11, mot de passe absent du
 * fichier.
 */
class BackupManagerTest {

    @Test
    fun export_puis_import_restaure_les_donnees_valides_et_compte_les_orphelins() = runTest {
        val fileStorageService = InMemoryFileStorageService()
        val publicationRepository = FakePublicationRepository()

        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Existe", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1, importDate = 0L,
            ),
        )

        val backupManager = backupManager(fileStorageService, publicationRepository = publicationRepository)

        // Sauvegarde manuelle contenant un signet valide et un signet
        // orphelin (Publication "pub-disparue" absente du repository),
        // ecrite et chiffree comme le ferait exportTo.
        val payload = BackupPayload(
            appVersion = "1.0", createdAt = 0L,
            bookmarks = listOf(
                BookmarkBackup(
                    id = "b1", publicationId = "pub-1",
                    locator = LocatorBackup("ch1.xhtml", 0, null, 0), createdAt = 0L,
                ),
                BookmarkBackup(
                    id = "b2", publicationId = "pub-disparue",
                    locator = LocatorBackup("ch1.xhtml", 0, null, 0), createdAt = 0L,
                ),
            ),
            pronunciationRules = emptyList(),
            readingStates = emptyList(),
            readingSessions = emptyList(),
        )
        val json = kotlinx.serialization.json.Json.encodeToString(BackupPayload.serializer(), payload)
        val envelope = BackupCrypto.encrypt(json.encodeToByteArray(), "mot-de-passe")
        val backupFile = File.createTempFile("test-backup", ".rfbackup")
        backupFile.writeBytes(envelope)
        fileStorageService.writeToUri("backup://export", backupFile)
        backupFile.delete()

        val result = backupManager.importFrom("backup://export", "mot-de-passe")

        assertTrue(result is ImportBackupResult.Success)
        result as ImportBackupResult.Success
        assertEquals(1, result.restored)
        assertEquals(1, result.skippedOrphans)
    }

    @Test
    fun exportTo_puis_importFrom_restitue_les_donnees_aller_retour_complet_annotations_comprises() = runTest {
        // Contrat Lot 6 (B1/B2) puis Lot 11 (11.1/11.3) : pas seulement
        // l'appel, un vrai aller-retour via exportTo()/importFrom()
        // chiffres, annotations comprises (defaut hérité du lot 6, corrigé
        // au lot 11).
        val fileStorageService = InMemoryFileStorageService()
        val bookmarkRepository = FakeBookmarkRepository()
        val annotationRepository = FakeAnnotationRepository()
        val publicationRepository = FakePublicationRepository()

        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Existe", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1, importDate = 0L,
            ),
        )
        bookmarkRepository.insert(
            com.inktone.domain.model.Bookmark(
                id = "b1", publicationId = "pub-1",
                locator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 0),
                createdAt = 0L,
            ),
        )
        annotationRepository.insert(
            Annotation(
                id = "a1", publicationId = "pub-1",
                startLocator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 0),
                endLocator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 10),
                color = AnnotationColor.YELLOW, content = "une note", excerpt = "un extrait",
                createdAt = 0L, updatedAt = 0L,
            ),
        )

        val exportManager = backupManager(
            fileStorageService, bookmarkRepository = bookmarkRepository,
            publicationRepository = publicationRepository, annotationRepository = annotationRepository,
        )

        val exported = exportManager.exportTo("backup://roundtrip", appVersion = "1.2.3", password = "secret-1234")
        assertTrue(exported)

        // Importe dans des repositories fraîchement vides — prouve que les
        // données proviennent bien du fichier exporté, pas d'un état partagé.
        val importManager = backupManager(fileStorageService, publicationRepository = publicationRepository)
        val result = importManager.importFrom("backup://roundtrip", "secret-1234")

        assertTrue(result is ImportBackupResult.Success)
        result as ImportBackupResult.Success
        assertEquals(2, result.restored) // 1 signet + 1 annotation
        assertEquals(0, result.skippedOrphans)
    }

    @Test
    fun restaurer_sur_l_installation_d_origine_ne_reinsere_rien_de_ce_qui_existe_deja() = runTest {
        // Seul cas où les identifiants de livre concordent : la sauvegarde
        // revient sur l'installation qui l'a produite. Room refuse un
        // identifiant déjà présent (stratégie ABORT, exception non
        // rattrapée : plantage de l'application). Les faux dépôts, eux,
        // ajoutent sans contrôle — un doublon dans la liste trahit donc
        // la même tentative de réinsertion.
        val fileStorageService = InMemoryFileStorageService()
        val bookmarkRepository = FakeBookmarkRepository()
        val annotationRepository = FakeAnnotationRepository()
        val readingSessionRepository = FakeReadingSessionRepository()
        val publicationRepository = FakePublicationRepository()

        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Existe", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1, importDate = 0L,
            ),
        )
        bookmarkRepository.insert(
            com.inktone.domain.model.Bookmark(
                id = "b1", publicationId = "pub-1",
                locator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 0),
                createdAt = 0L,
            ),
        )
        annotationRepository.insert(
            Annotation(
                id = "a1", publicationId = "pub-1",
                startLocator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 0),
                endLocator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 10),
                color = AnnotationColor.YELLOW, content = "une note", excerpt = "un extrait",
                createdAt = 0L, updatedAt = 0L,
            ),
        )
        readingSessionRepository.insert(
            com.inktone.domain.model.ReadingSession(
                id = "s1", publicationId = "pub-1", startedAt = 0L, endedAt = 60_000L,
                mode = com.inktone.domain.model.ReadingMode.VISUAL, visualDurationMs = 60_000L,
            ),
        )

        val manager = backupManager(
            fileStorageService,
            bookmarkRepository = bookmarkRepository,
            readingSessionRepository = readingSessionRepository,
            publicationRepository = publicationRepository,
            annotationRepository = annotationRepository,
        )
        assertTrue(manager.exportTo("backup://same-device", appVersion = "1.0", password = "secret-1234"))

        // Une note créée APRÈS la sauvegarde doit survivre à la restauration.
        bookmarkRepository.insert(
            com.inktone.domain.model.Bookmark(
                id = "b2", publicationId = "pub-1",
                locator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 5),
                createdAt = 1L,
            ),
        )

        val result = manager.importFrom("backup://same-device", "secret-1234")

        assertTrue(result is ImportBackupResult.Success)
        result as ImportBackupResult.Success
        assertEquals(0, result.restored)
        assertEquals(0, result.skippedOrphans)
        assertEquals(listOf("b1", "b2"), bookmarkRepository.observeAll().first().map { it.id })
        assertEquals(listOf("a1"), annotationRepository.getAll().map { it.id })
        assertEquals(listOf("s1"), readingSessionRepository.getAll().map { it.id })
    }

    private fun pub1(repository: FakePublicationRepository) = kotlinx.coroutines.runBlocking {
        repository.insert(
            Publication(
                id = "pub-1", title = "Existe", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1, importDate = 0L,
            ),
        )
    }

    private fun bookmark(id: String, note: String?, updatedAt: Long) = com.inktone.domain.model.Bookmark(
        id = id, publicationId = "pub-1",
        locator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 0, charOffset = 0),
        note = note, createdAt = 0L, updatedAt = updatedAt,
    )

    @Test
    fun restaurer_une_sauvegarde_plus_recente_met_a_jour_la_note_et_une_plus_ancienne_n_ecrase_rien() = runTest {
        val storage = InMemoryFileStorageService()
        val bookmarks = FakeBookmarkRepository()
        val publications = FakePublicationRepository().also(::pub1)
        val manager = backupManager(storage, bookmarkRepository = bookmarks, publicationRepository = publications)
        bookmarks.insert(bookmark("b1", note = "version sauvegardée", updatedAt = 100L))
        assertTrue(manager.exportTo("backup://notes", appVersion = "1.0", password = "secret-1234"))

        // Plus ancienne que la sauvegarde : la sauvegarde l'emporte.
        bookmarks.update(bookmark("b1", note = "ancienne version locale", updatedAt = 50L))
        manager.importFrom("backup://notes", "secret-1234")
        assertEquals("version sauvegardée", bookmarks.observeAll().first().single().note)

        // Plus récente que la sauvegarde : elle est conservée.
        bookmarks.update(bookmark("b1", note = "retouchée depuis", updatedAt = 200L))
        manager.importFrom("backup://notes", "secret-1234")
        assertEquals("retouchée depuis", bookmarks.observeAll().first().single().note)
    }

    @Test
    fun les_etiquettes_reviennent_sur_une_installation_neuve() = runTest {
        val storage = InMemoryFileStorageService()
        val origine = FakePublicationRepository().also(::pub1)
        origine.setTags(mapOf("pub-1" to listOf("Club", "Prêté")), updatedAt = 100L)
        backupManager(storage, publicationRepository = origine)
            .exportTo("backup://etiquettes", appVersion = "1.0", password = "secret-1234")

        // Même fichier, autre identifiant : le livre est retrouvé par son empreinte.
        val neuve = FakePublicationRepository()
        neuve.insert(origine.getById("pub-1")!!.copy(id = "pub-neuf", tags = emptyList(), tagsUpdatedAt = null))
        backupManager(storage, publicationRepository = neuve).importFrom("backup://etiquettes", "secret-1234")

        val restaure = neuve.getById("pub-neuf")!!
        assertEquals(listOf("Club", "Prêté"), restaure.tags)
        assertEquals(100L, restaure.tagsUpdatedAt)
    }

    @Test
    fun les_notes_libres_font_l_aller_retour_avec_ou_sans_livre() = runTest {
        val storage = InMemoryFileStorageService()
        val origine = com.inktone.core.testing.fake.FakeFreeNoteRepository()
        val publications = FakePublicationRepository().also(::pub1)
        origine.upsert(freeNote("fn-libre", publicationId = null))
        origine.upsert(freeNote("fn-livre", publicationId = "pub-1"))
        backupManager(storage, publicationRepository = publications, freeNoteRepository = origine)
            .exportTo("backup://notes-libres", appVersion = "1.0", password = "secret-1234")

        val restauree = com.inktone.core.testing.fake.FakeFreeNoteRepository()
        backupManager(storage, publicationRepository = publications, freeNoteRepository = restauree)
            .importFrom("backup://notes-libres", "secret-1234")

        val parId = restauree.getAll().associateBy { it.id }
        assertEquals(setOf("fn-libre", "fn-livre"), parId.keys)
        assertEquals(null, parId.getValue("fn-libre").publicationId)
        assertEquals("pub-1", parId.getValue("fn-livre").publicationId)
        assertEquals("Contenu fn-livre", parId.getValue("fn-livre").content)
    }

    @Test
    fun une_note_libre_d_un_livre_absent_est_restauree_detachee() = runTest {
        val storage = InMemoryFileStorageService()
        val origine = com.inktone.core.testing.fake.FakeFreeNoteRepository()
        origine.upsert(freeNote("fn-1", publicationId = "pub-1"))
        backupManager(storage, publicationRepository = FakePublicationRepository().also(::pub1), freeNoteRepository = origine)
            .exportTo("backup://livre-absent", appVersion = "1.0", password = "secret-1234")

        val restauree = com.inktone.core.testing.fake.FakeFreeNoteRepository()
        backupManager(storage, freeNoteRepository = restauree).importFrom("backup://livre-absent", "secret-1234")

        assertEquals(null, restauree.getAll().single().publicationId)
    }

    @Test
    fun une_note_libre_supprimee_apres_la_sauvegarde_ne_revient_pas() = runTest {
        val storage = InMemoryFileStorageService()
        val notes = com.inktone.core.testing.fake.FakeFreeNoteRepository()
        val tombstones = com.inktone.core.testing.fake.FakeSyncTombstoneRepository()
        val manager = backupManager(storage, freeNoteRepository = notes, syncTombstoneRepository = tombstones)
        notes.upsert(freeNote("fn-1", publicationId = null))
        manager.exportTo("backup://suppression-note", appVersion = "1.0", password = "secret-1234")

        notes.delete("fn-1")
        tombstones.record(com.inktone.domain.model.SyncTombstone("fn-1", com.inktone.domain.model.TombstoneKind.FREE_NOTE, deletedAt = 500L))
        manager.importFrom("backup://suppression-note", "secret-1234")

        assertTrue(notes.getAll().isEmpty())
    }

    private fun word(headword: String, lookedUpAt: Long, review: com.inktone.domain.model.VocabularyReview = com.inktone.domain.model.VocabularyReview()) =
        com.inktone.domain.model.VocabularyWord(headword, "sens", "Une phrase.", "Le livre", "livre-absent", Locator("ch1.xhtml", 0, charOffset = 4), lookedUpAt, review)

    @Test
    fun le_carnet_de_vocabulaire_revient_avec_ses_revisions_et_sans_ses_mots_supprimes() = runTest {
        val storage = InMemoryFileStorageService()
        val source = com.inktone.core.testing.fake.FakeVocabularyRepository()
        val learned = com.inktone.domain.model.VocabularyReview(streak = 3, nextAt = 900L)
        listOf(word("phare", 100L, learned), word("houle", 100L), word("vigie", 100L), word("amarre", 100L)).forEach { source.remember(it) }
        assertTrue(backupManager(storage, vocabularyRepository = source).exportTo("backup://carnet", appVersion = "1.0", password = "secret-1234"))

        val local = com.inktone.core.testing.fake.FakeVocabularyRepository()
        val relearned = com.inktone.domain.model.VocabularyReview(streak = 1, nextAt = 400L)
        local.remember(word("phare", 100L))
        local.remember(word("houle", 500L, relearned))
        val tombstones = com.inktone.core.testing.fake.FakeSyncTombstoneRepository()
        tombstones.record(com.inktone.domain.model.SyncTombstone("word:vigie", com.inktone.domain.model.TombstoneKind.VOCABULARY_WORD, deletedAt = 300L))
        val manager = backupManager(storage, vocabularyRepository = local, syncTombstoneRepository = tombstones)
        manager.importFrom("backup://carnet", "secret-1234")

        val words = local.observe().first().associateBy { it.headword }
        assertEquals(setOf("phare", "houle", "amarre"), words.keys)
        assertEquals("la révision la plus avancée", learned, words.getValue("phare").review)
        assertEquals("la recherche la plus récente", relearned, words.getValue("houle").review)
        assertEquals("livre absent : le mot reste, sans lien", null, words.getValue("amarre").publicationId)
    }

    private fun freeNote(id: String, publicationId: String?) = com.inktone.domain.model.FreeNote(
        id = id, title = "Titre $id", content = "Contenu $id", publicationId = publicationId,
        createdAt = 100L, updatedAt = 100L,
    )

    @Test
    fun une_suppression_posterieure_a_la_sauvegarde_n_est_pas_defaite_par_la_restauration() = runTest {
        val storage = InMemoryFileStorageService()
        val bookmarks = FakeBookmarkRepository()
        val tombstones = com.inktone.core.testing.fake.FakeSyncTombstoneRepository()
        val publications = FakePublicationRepository().also(::pub1)
        val manager = backupManager(
            storage, bookmarkRepository = bookmarks, publicationRepository = publications, syncTombstoneRepository = tombstones,
        )
        bookmarks.insert(bookmark("b1", note = null, updatedAt = 100L))
        assertTrue(manager.exportTo("backup://suppression", appVersion = "1.0", password = "secret-1234"))

        bookmarks.delete("b1")
        tombstones.record(com.inktone.domain.model.SyncTombstone("b1", com.inktone.domain.model.TombstoneKind.BOOKMARK, deletedAt = 500L))
        manager.importFrom("backup://suppression", "secret-1234")

        assertTrue("le signet supprimé ne revient pas", bookmarks.observeAll().first().isEmpty())
    }

    @Test
    fun une_position_plus_ancienne_que_la_locale_n_est_pas_restauree() = runTest {
        val storage = InMemoryFileStorageService()
        val states = FakeReadingStateRepository()
        val publications = FakePublicationRepository().also(::pub1)
        val manager = backupManager(storage, readingStateRepository = states, publicationRepository = publications)
        states.save(com.inktone.domain.model.ReadingState("pub-1", Locator("ch1.xhtml", 0, charOffset = 10), lastReadAt = 100L))
        assertTrue(manager.exportTo("backup://position", appVersion = "1.0", password = "secret-1234"))

        states.save(com.inktone.domain.model.ReadingState("pub-1", Locator("ch1.xhtml", 0, charOffset = 90), lastReadAt = 300L))
        manager.importFrom("backup://position", "secret-1234")

        assertEquals(90, states.get("pub-1")!!.locator.charOffset)
    }

    @Test
    fun import_avec_un_mauvais_mot_de_passe_echoue_sans_rien_ecraser() = runTest {
        val fileStorageService = InMemoryFileStorageService()
        val publicationRepository = FakePublicationRepository()
        val exportManager = backupManager(fileStorageService, publicationRepository = publicationRepository)
        exportManager.exportTo("backup://wrongpw", appVersion = "1.0", password = "bon-mot-de-passe")

        val bookmarkRepository = FakeBookmarkRepository()
        val importManager = backupManager(
            fileStorageService, bookmarkRepository = bookmarkRepository, publicationRepository = publicationRepository,
        )
        val result = importManager.importFrom("backup://wrongpw", "mauvais-mot-de-passe")

        assertTrue(result is ImportBackupResult.Failed)
        assertTrue(bookmarkRepository.observeAll().first().isEmpty())
    }

    @Test
    fun import_sans_mot_de_passe_d_un_fichier_chiffre_echoue_proprement() = runTest {
        val fileStorageService = InMemoryFileStorageService()
        val exportManager = backupManager(fileStorageService)
        exportManager.exportTo("backup://needspw", appVersion = "1.0", password = "un-mot-de-passe")

        val result = backupManager(fileStorageService).importFrom("backup://needspw", password = null)

        assertTrue(result is ImportBackupResult.Failed)
    }

    @Test
    fun import_d_un_export_anterieur_en_clair_sans_annotations_est_accepte() = runTest {
        // Compatibilite ascendante (tache 11.1) : un fichier exporte avant
        // ce lot est un JSON en clair, sans le marqueur binaire de
        // BackupCrypto, et sans champ "annotations" — decodé grâce à sa
        // valeur par défaut.
        val fileStorageService = InMemoryFileStorageService()
        val publicationRepository = FakePublicationRepository()
        publicationRepository.insert(
            Publication(
                id = "pub-1", title = "Existe", format = PublicationFormat.EPUB,
                fileUri = "content://x", fileHash = "hash", fileSize = 10, chapterCount = 1, importDate = 0L,
            ),
        )
        val legacyPayload = BackupPayload(
            appVersion = "0.9", createdAt = 0L,
            bookmarks = listOf(
                BookmarkBackup(
                    id = "b1", publicationId = "pub-1",
                    locator = LocatorBackup("ch1.xhtml", 0, null, 0), createdAt = 0L,
                ),
            ),
            pronunciationRules = emptyList(), readingStates = emptyList(), readingSessions = emptyList(),
        )
        // Serialise sans le champ "annotations" — simule un vrai fichier legacy.
        val legacyJson = """{"appVersion":"0.9","createdAt":0,"bookmarks":[{"id":"b1","publicationId":"pub-1",""" +
            """"locator":{"resourceHref":"ch1.xhtml","chapterIndex":0,"charOffset":0},"createdAt":0}],""" +
            """"pronunciationRules":[],"readingStates":[],"readingSessions":[]}"""
        val legacyFile = File.createTempFile("legacy-backup", ".json")
        legacyFile.writeText(legacyJson)
        fileStorageService.writeToUri("backup://legacy", legacyFile)
        legacyFile.delete()

        val result = backupManager(fileStorageService, publicationRepository = publicationRepository)
            .importFrom("backup://legacy", password = null)

        assertTrue(result is ImportBackupResult.Success)
        result as ImportBackupResult.Success
        assertEquals(1, result.restored)
        assertEquals(0, legacyPayload.annotations.size)
    }

    @Test
    fun import_d_un_fichier_corrompu_echoue_proprement() = runTest {
        val fileStorageService = InMemoryFileStorageService()
        val backupFile = File.createTempFile("corrupted", ".json")
        backupFile.writeText("{ pas du json valide")
        fileStorageService.writeToUri("backup://corrupted", backupFile)
        backupFile.delete()

        val result = backupManager(fileStorageService).importFrom("backup://corrupted", password = null)

        assertTrue(result is ImportBackupResult.Failed)
    }

    @Test
    fun le_mot_de_passe_n_apparait_jamais_en_clair_dans_le_fichier_exporte() = runTest {
        val fileStorageService = InMemoryFileStorageService()
        val password = "mot-de-passe-secret-a-ne-pas-retrouver"
        backupManager(fileStorageService).exportTo("backup://secret", appVersion = "1.0", password = password)

        val bytes = fileStorageService.rawBytes("backup://secret")!!
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains(password))
    }

    /**
     * Audit UX D58 : une sauvegarde ne se restaurait pas sur un nouveau
     * téléphone ni après réinstallation. Le livre réimporté y a un autre
     * identifiant ; seule l'empreinte de son fichier est la même.
     */
    @Test
    fun une_sauvegarde_se_restaure_sur_une_autre_installation_par_l_empreinte_du_livre() = runTest {
        val storage = InMemoryFileStorageService()
        val bookmarks = FakeBookmarkRepository()
        val states = FakeReadingStateRepository()
        val sessions = FakeReadingSessionRepository()
        val annotations = FakeAnnotationRepository()

        // Installation d'origine : le livre s'appelle « ancien-id ».
        val origine = FakePublicationRepository()
        origine.insert(publication(id = "ancien-id", hash = "empreinte"))
        val origineBookmarks = FakeBookmarkRepository()
        origineBookmarks.insert(
            com.inktone.domain.model.Bookmark(
                id = "b1", publicationId = "ancien-id",
                locator = Locator(resourceHref = "ch1.xhtml", chapterIndex = 1, charOffset = 10), createdAt = 0L,
            ),
        )
        val origineStates = FakeReadingStateRepository()
        origineStates.save(
            com.inktone.domain.model.ReadingState(
                publicationId = "ancien-id",
                locator = Locator(resourceHref = "ch2.xhtml", chapterIndex = 2, charOffset = 40), lastReadAt = 5L,
            ),
        )
        backupManager(storage, bookmarkRepository = origineBookmarks, readingStateRepository = origineStates, publicationRepository = origine)
            .exportTo("backup://export", appVersion = "1.0", password = "mdp")

        // Nouvelle installation : même fichier réimporté, autre identifiant.
        val nouvelle = FakePublicationRepository()
        nouvelle.insert(publication(id = "nouvel-id", hash = "empreinte"))
        val result = backupManager(
            storage, bookmarkRepository = bookmarks, readingStateRepository = states,
            readingSessionRepository = sessions, publicationRepository = nouvelle, annotationRepository = annotations,
        ).importFrom("backup://export", "mdp")

        assertEquals(0, (result as ImportBackupResult.Success).skippedOrphans)
        assertEquals(listOf("nouvel-id"), bookmarks.observeAll().first().map { it.publicationId })
        assertEquals(2, states.get("nouvel-id")?.locator?.chapterIndex)
    }

    private fun publication(id: String, hash: String) = Publication(
        id = id, title = "Livre", format = PublicationFormat.EPUB,
        fileUri = "content://$id", fileHash = hash, fileSize = 10, chapterCount = 3, importDate = 0L,
    )
}
