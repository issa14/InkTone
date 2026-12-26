package com.inktone.data.sync

import com.inktone.core.testing.fake.FakeAnnotationRepository
import com.inktone.core.testing.fake.FakeBookmarkRepository
import com.inktone.core.testing.fake.FakeConflictQueueRepository
import com.inktone.core.testing.fake.FakeDeviceIdentityRepository
import com.inktone.core.testing.fake.FakePronunciationRuleRepository
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeReadingSessionRepository
import com.inktone.core.testing.fake.FakeReadingStateRepository
import com.inktone.core.testing.fake.FakeSyncAccountRepository
import com.inktone.core.testing.fake.FakeSyncOperationTracker
import com.inktone.core.testing.fake.FakeSyncProvider
import com.inktone.core.testing.fake.FakeThemeRepository
import com.inktone.data.backup.BackupManager
import com.inktone.data.backup.backupJson
import kotlinx.coroutines.flow.first
import com.inktone.data.repository.RemoteDeviceFleetRepository
import com.inktone.data.repository.RemoteSyncActivityLogRepository
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.DeviceIdentity
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.SyncAccount
import com.inktone.domain.model.SyncActivityEventType
import com.inktone.domain.model.SyncProviderId
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.repository.BookmarkRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.SyncOperation
import com.inktone.domain.service.SyncOperationResult
import com.inktone.domain.valueobject.Locator
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.InputStream

private class NoopFileStorageService : FileStorageService {
    override suspend fun openInputStream(uri: String): InputStream? = null
    override suspend fun computeSha256(uri: String): String? = null
    override suspend fun getFileSize(uri: String): Long? = null
    override suspend fun getFileName(uri: String): String? = null
    override suspend fun persistReadPermission(uri: String) = Unit
    override suspend fun writeToUri(uri: String, sourceFile: File): Boolean = true
    override suspend fun copyToLibrary(uri: String, fileName: String, fileHash: String): String? = uri
    override fun isAppOwned(uri: String): Boolean = false
    override suspend fun deleteOwnedFile(uri: String) = Unit
}

private fun backupManager(
    bookmarkRepository: BookmarkRepository = FakeBookmarkRepository(),
    annotationRepository: AnnotationRepository = FakeAnnotationRepository(),
    readingStateRepository: ReadingStateRepository = FakeReadingStateRepository(),
    readingSessionRepository: ReadingSessionRepository = FakeReadingSessionRepository(),
    publicationRepository: PublicationRepository = FakePublicationRepository(),
    syncTombstoneRepository: com.inktone.domain.repository.SyncTombstoneRepository = com.inktone.core.testing.fake.FakeSyncTombstoneRepository(),
    freeNoteRepository: com.inktone.domain.repository.FreeNoteRepository = com.inktone.core.testing.fake.FakeFreeNoteRepository(),
    vocabularyRepository: com.inktone.domain.repository.VocabularyRepository = com.inktone.core.testing.fake.FakeVocabularyRepository(),
) = BackupManager(
    NoopFileStorageService(), bookmarkRepository, FakePronunciationRuleRepository(),
    readingStateRepository, readingSessionRepository, publicationRepository,
    FakeThemeRepository(), annotationRepository, syncTombstoneRepository, freeNoteRepository, vocabularyRepository,
)

private fun publication(id: String, title: String = "Livre $id") = Publication(
    id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://x",
    fileHash = "hash", fileSize = 10, chapterCount = 20, importDate = 0L,
)

/** Lot 11, tâche 11.9/11.11 — un instantané par appareil, garde contre un second déclenchement concurrent, fusion silencieuse des données additives, détection de conflit de position. */
class SyncNowManagerTest {

    private class Fixture(
        val syncProvider: FakeSyncProvider = FakeSyncProvider(),
        val bookmarkRepository: FakeBookmarkRepository = FakeBookmarkRepository(),
        val annotationRepository: FakeAnnotationRepository = FakeAnnotationRepository(),
        val readingStateRepository: FakeReadingStateRepository = FakeReadingStateRepository(),
        val readingSessionRepository: FakeReadingSessionRepository = FakeReadingSessionRepository(),
        val publicationRepository: FakePublicationRepository = FakePublicationRepository(),
        val conflictQueueRepository: FakeConflictQueueRepository = FakeConflictQueueRepository(),
        val syncOperationTracker: FakeSyncOperationTracker = FakeSyncOperationTracker(),
        val syncAccountRepository: FakeSyncAccountRepository = FakeSyncAccountRepository(),
        val tombstoneRepository: com.inktone.core.testing.fake.FakeSyncTombstoneRepository = com.inktone.core.testing.fake.FakeSyncTombstoneRepository(),
        val freeNoteRepository: com.inktone.core.testing.fake.FakeFreeNoteRepository = com.inktone.core.testing.fake.FakeFreeNoteRepository(),
        val vocabularyRepository: com.inktone.core.testing.fake.FakeVocabularyRepository = com.inktone.core.testing.fake.FakeVocabularyRepository(),
        deviceIdentity: DeviceIdentity = DeviceIdentity("device-a", "Téléphone A"),
    ) {
        val fleetRepository = RemoteDeviceFleetRepository(syncProvider)
        val activityLogRepository = RemoteSyncActivityLogRepository(syncProvider)
        val manager = SyncNowManager(
            syncProvider = syncProvider,
            backupManager = backupManager(bookmarkRepository, annotationRepository, readingStateRepository, readingSessionRepository, publicationRepository, tombstoneRepository, freeNoteRepository, vocabularyRepository),
            syncOperationTracker = syncOperationTracker,
            syncAccountRepository = syncAccountRepository,
            syncFleetRepository = fleetRepository,
            syncActivityLogRepository = activityLogRepository,
            deviceIdentityRepository = FakeDeviceIdentityRepository(deviceIdentity),
            bookmarkRepository = bookmarkRepository,
            annotationRepository = annotationRepository,
            pronunciationRuleRepository = FakePronunciationRuleRepository(),
            themeRepository = FakeThemeRepository(),
            readingSessionRepository = readingSessionRepository,
            readingStateRepository = readingStateRepository,
            publicationRepository = publicationRepository,
            conflictQueueRepository = conflictQueueRepository,
            syncTombstoneRepository = tombstoneRepository,
            freeNoteRepository = freeNoteRepository,
            vocabularyRepository = vocabularyRepository,
        )
    }

    @Test
    fun synchronizeNow_reussit_televerse_l_instantane_propre_a_l_appareil_et_journalise_un_succes() = runTest {
        val fixture = Fixture()

        val result = fixture.manager.synchronizeNow()

        assertTrue(result is SyncOperationResult.Success)
        assertTrue(fixture.syncProvider.download("snapshot-device-a.json") != null)
        assertEquals(1, fixture.fleetRepository.listDevices().size)
        assertEquals("device-a", fixture.fleetRepository.listDevices().first().deviceId)
        assertEquals(SyncActivityEventType.SUCCESS, fixture.activityLogRepository.listEvents().first().type)
    }

    @Test
    fun le_carnet_de_vocabulaire_passe_d_un_appareil_a_l_autre_puis_ses_revisions_et_ses_suppressions() = runTest {
        val provider = FakeSyncProvider()
        val phone = Fixture(syncProvider = provider)
        val tablet = Fixture(syncProvider = provider, deviceIdentity = DeviceIdentity("device-b", "Tablette B"))
        suspend fun Fixture.words() = vocabularyRepository.observe().first().associate { it.headword to it.review.streak }
        listOf("phare", "houle").forEach {
            phone.vocabularyRepository.remember(com.inktone.domain.model.VocabularyWord(it, "sens", "Une phrase.", "Livre", null, null, lookedUpAt = 100L))
        }

        phone.manager.synchronizeNow()
        tablet.manager.synchronizeNow()
        assertEquals(mapOf("phare" to 0, "houle" to 0), tablet.words())

        // Révisé et supprimé sur la tablette : le téléphone suit, et rien ne revient ensuite.
        tablet.vocabularyRepository.setReview("phare", com.inktone.domain.model.VocabularyReview(1, nextAt = 900L))
        tablet.vocabularyRepository.delete("houle")
        tablet.tombstoneRepository.record(com.inktone.domain.model.SyncTombstone("word:houle", com.inktone.domain.model.TombstoneKind.VOCABULARY_WORD, deletedAt = 500L))
        repeat(2) {
            tablet.manager.synchronizeNow()
            phone.manager.synchronizeNow()
        }
        assertEquals(mapOf("phare" to 1), phone.words())
        assertEquals(mapOf("phare" to 1), tablet.words())
    }

    @Test
    fun synchronizeNow_refuse_un_second_declenchement_pendant_un_transfert_en_cours() = runTest {
        val tracker = FakeSyncOperationTracker()
        tracker.begin(SyncOperation.SYNCING)
        val fixture = Fixture(syncOperationTracker = tracker)

        val result = fixture.manager.synchronizeNow()

        assertTrue(result is SyncOperationResult.Failed)
        assertTrue(fixture.syncProvider.list().isEmpty()) // rien n'a ete televerse
    }

    @Test
    fun synchronizeNow_en_echec_journalise_un_echec_reseau_et_marque_le_compte_en_echec() = runTest {
        val fixture = Fixture(syncProvider = FakeSyncProvider(failNextUpload = true))

        val result = fixture.manager.synchronizeNow()

        assertTrue(result is SyncOperationResult.Failed)
        val event = fixture.activityLogRepository.listEvents().first()
        assertEquals(SyncActivityEventType.NETWORK_FAILURE, event.type)
        assertEquals((result as SyncOperationResult.Failed).reason, event.failureReason)
    }

    @Test
    fun synchronizeNow_libere_la_garde_meme_en_cas_d_echec() = runTest {
        val tracker = FakeSyncOperationTracker()
        val fixture = Fixture(syncProvider = FakeSyncProvider(failNextUpload = true), syncOperationTracker = tracker)

        fixture.manager.synchronizeNow()

        assertEquals(SyncOperation.NONE, tracker.observe().value)
    }

    @Test
    fun synchronizeNow_fusionne_silencieusement_les_annotations_d_un_autre_appareil() = runTest {
        val syncProvider = FakeSyncProvider()
        val publicationRepository = FakePublicationRepository().apply { insert(publication("pub-1")) }

        // Un autre appareil a deja televerse son instantane, avant que celui-ci ne synchronise.
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = emptyList(), readingSessions = emptyList(),
            annotations = listOf(
                com.inktone.data.backup.AnnotationBackup(
                    id = "remote-annotation", publicationId = "pub-1",
                    startLocator = com.inktone.data.backup.LocatorBackup("ch1.xhtml", 0, null, 0),
                    endLocator = com.inktone.data.backup.LocatorBackup("ch1.xhtml", 0, null, 10),
                    color = "YELLOW", createdAt = 0L, updatedAt = 0L,
                ),
            ),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())

        val fixture = Fixture(syncProvider = syncProvider, publicationRepository = publicationRepository)

        fixture.manager.synchronizeNow()

        assertTrue(fixture.annotationRepository.getAll().any { it.id == "remote-annotation" })
    }

    @Test
    fun synchronizeNow_n_ecrase_pas_une_annotation_locale_deja_presente_avec_le_meme_id() = runTest {
        val syncProvider = FakeSyncProvider()
        val publicationRepository = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val annotationRepository = FakeAnnotationRepository().apply {
            insert(
                Annotation(
                    id = "shared-id", publicationId = "pub-1",
                    startLocator = Locator("ch1.xhtml", 0, null, 0), endLocator = Locator("ch1.xhtml", 0, null, 10),
                    color = AnnotationColor.GREEN, content = "locale", createdAt = 0L, updatedAt = 0L,
                ),
            )
        }
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = emptyList(), readingSessions = emptyList(),
            annotations = listOf(
                com.inktone.data.backup.AnnotationBackup(
                    id = "shared-id", publicationId = "pub-1",
                    startLocator = com.inktone.data.backup.LocatorBackup("ch1.xhtml", 0, null, 0),
                    endLocator = com.inktone.data.backup.LocatorBackup("ch1.xhtml", 0, null, 10),
                    color = "YELLOW", content = "distante", createdAt = 0L, updatedAt = 0L,
                ),
            ),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())

        val fixture = Fixture(syncProvider = syncProvider, publicationRepository = publicationRepository, annotationRepository = annotationRepository)

        fixture.manager.synchronizeNow()

        assertEquals(1, fixture.annotationRepository.getAll().size)
        assertEquals("locale", fixture.annotationRepository.getAll().first().content)
    }

    // ---- Audit UX D61 : suppressions et modifications propagées ----

    private fun payloadOf(
        bookmarks: List<com.inktone.data.backup.BookmarkBackup> = emptyList(),
        annotations: List<com.inktone.data.backup.AnnotationBackup> = emptyList(),
        deletions: List<com.inktone.data.backup.TombstoneBackup> = emptyList(),
        freeNotes: List<com.inktone.data.backup.FreeNoteBackup> = emptyList(),
        publications: List<com.inktone.data.backup.PublicationKeyBackup> = emptyList(),
    ) = com.inktone.data.backup.BackupPayload(
        appVersion = "sync", createdAt = 0L, bookmarks = bookmarks, pronunciationRules = emptyList(),
        readingStates = emptyList(), readingSessions = emptyList(), annotations = annotations, deletions = deletions,
        freeNotes = freeNotes, publications = publications,
    )

    private fun freeNoteBackup(id: String, content: String, publicationId: String? = null, updatedAt: Long = 100L) =
        com.inktone.data.backup.FreeNoteBackup(
            id = id, content = content, publicationId = publicationId, createdAt = 100L, updatedAt = updatedAt,
        )

    private companion object {
        const val OWN_SNAPSHOT = "snapshot-device-a.json"
        const val REMOTE_SNAPSHOT = "snapshot-device-b.json"
    }

    private suspend fun upload(provider: FakeSyncProvider, payload: com.inktone.data.backup.BackupPayload) =
        provider.upload("snapshot-device-b.json", backupJson.encodeToString(payload).encodeToByteArray())

    private fun bookmarkBackup(id: String, note: String? = null, createdAt: Long = 100L, updatedAt: Long = 0L) =
        com.inktone.data.backup.BookmarkBackup(
            id = id, publicationId = "pub-1", locator = com.inktone.data.backup.LocatorBackup("ch1.xhtml", 0, null, 5),
            note = note, createdAt = createdAt, updatedAt = updatedAt,
        )

    private fun localBookmark(id: String, note: String? = null, createdAt: Long = 100L, updatedAt: Long = createdAt) =
        com.inktone.domain.model.Bookmark(id, "pub-1", Locator("ch1.xhtml", 0, null, 5), note = note, createdAt = createdAt, updatedAt = updatedAt)

    private fun annotationBackup(id: String, content: String?, color: String, updatedAt: Long) =
        com.inktone.data.backup.AnnotationBackup(
            id = id, publicationId = "pub-1",
            startLocator = com.inktone.data.backup.LocatorBackup("ch1.xhtml", 0, null, 0),
            endLocator = com.inktone.data.backup.LocatorBackup("ch1.xhtml", 0, null, 10),
            color = color, content = content, createdAt = 0L, updatedAt = updatedAt,
        )

    @Test
    fun une_seconde_synchronisation_sans_changement_ne_transfere_rien() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        upload(provider, payloadOf(bookmarks = listOf(bookmarkBackup("bm-1", createdAt = 100L, updatedAt = 100L))))
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        // La première fusion ajoute le signet distant : l'instantané local change une fois, normalement.
        fixture.manager.synchronizeNow()
        fixture.manager.synchronizeNow()
        val uploads = provider.uploadedNames.count { it == OWN_SNAPSHOT }
        val downloads = provider.downloadedNames.count { it == REMOTE_SNAPSHOT }
        fixture.manager.synchronizeNow()

        assertEquals("instantané local identique : pas de nouvel envoi", uploads, provider.uploadedNames.count { it == OWN_SNAPSHOT })
        assertEquals("instantané distant inchangé : pas de nouveau téléchargement", downloads, provider.downloadedNames.count { it == REMOTE_SNAPSHOT })
        assertEquals(listOf("bm-1"), fixture.bookmarkRepository.observeAll().first().map { it.id })
    }

    @Test
    fun un_changement_local_ou_distant_relance_le_transfert() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        upload(provider, payloadOf())
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)
        fixture.manager.synchronizeNow()
        val uploads = provider.uploadedNames.count { it == OWN_SNAPSHOT }
        val downloads = provider.downloadedNames.count { it == REMOTE_SNAPSHOT }

        // Un signet local : l'instantané change, il est renvoyé.
        fixture.bookmarkRepository.insert(localBookmark("bm-2", createdAt = 200L))
        fixture.manager.synchronizeNow()
        assertEquals(uploads + 1, provider.uploadedNames.count { it == OWN_SNAPSHOT })

        // L'autre appareil publie une nouvelle version : elle est retéléchargée et fusionnée.
        upload(provider, payloadOf(bookmarks = listOf(bookmarkBackup("bm-3", createdAt = 300L, updatedAt = 300L))))
        fixture.manager.synchronizeNow()
        assertTrue(provider.downloadedNames.count { it == REMOTE_SNAPSHOT } > downloads)
        assertTrue(fixture.bookmarkRepository.observeAll().first().any { it.id == "bm-3" })
    }

    @Test
    fun une_suppression_distante_supprime_le_signet_local_et_garde_sa_tombe() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val bookmarks = FakeBookmarkRepository().apply { insert(localBookmark("bm-1", createdAt = 100L)) }
        upload(provider, payloadOf(deletions = listOf(com.inktone.data.backup.TombstoneBackup("bm-1", "BOOKMARK", deletedAt = System.currentTimeMillis() - 1000L))))
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications, bookmarkRepository = bookmarks)

        fixture.manager.synchronizeNow()

        assertTrue(fixture.bookmarkRepository.observeAll().first().isEmpty())
        assertEquals(listOf("bm-1"), fixture.tombstoneRepository.getAll().map { it.id })
    }

    @Test
    fun un_signet_supprime_localement_ne_revient_pas_depuis_un_autre_appareil() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val tombstones = com.inktone.core.testing.fake.FakeSyncTombstoneRepository().apply {
            record(com.inktone.domain.model.SyncTombstone("bm-1", com.inktone.domain.model.TombstoneKind.BOOKMARK, deletedAt = 900L))
        }
        upload(provider, payloadOf(bookmarks = listOf(bookmarkBackup("bm-1", createdAt = 100L, updatedAt = 100L))))
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications, tombstoneRepository = tombstones)

        fixture.manager.synchronizeNow()

        assertTrue("l'instantané d'un autre appareil ne ressuscite pas un signet supprimé", fixture.bookmarkRepository.observeAll().first().isEmpty())
    }

    @Test
    fun un_signet_modifie_apres_sa_suppression_est_recree_et_sa_tombe_retiree() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val tombstones = com.inktone.core.testing.fake.FakeSyncTombstoneRepository().apply {
            record(com.inktone.domain.model.SyncTombstone("bm-1", com.inktone.domain.model.TombstoneKind.BOOKMARK, deletedAt = 500L))
        }
        upload(provider, payloadOf(bookmarks = listOf(bookmarkBackup("bm-1", note = "revu", createdAt = 100L, updatedAt = 800L))))
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications, tombstoneRepository = tombstones)

        fixture.manager.synchronizeNow()

        assertEquals(listOf("bm-1"), fixture.bookmarkRepository.observeAll().first().map { it.id })
        assertTrue(fixture.tombstoneRepository.getAll().none { it.id == "bm-1" })
    }

    @Test
    fun une_suppression_ne_touche_pas_un_signet_modifie_apres_elle() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val bookmarks = FakeBookmarkRepository().apply { insert(localBookmark("bm-1", note = "récent", createdAt = 100L, updatedAt = 900L)) }
        upload(provider, payloadOf(deletions = listOf(com.inktone.data.backup.TombstoneBackup("bm-1", "BOOKMARK", deletedAt = 500L))))
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications, bookmarkRepository = bookmarks)

        fixture.manager.synchronizeNow()

        assertEquals("récent", fixture.bookmarkRepository.observeAll().first().single().note)
    }

    @Test
    fun la_version_la_plus_recente_d_un_signet_l_emporte() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val bookmarks = FakeBookmarkRepository().apply {
            insert(localBookmark("ancien", note = "ancienne", createdAt = 100L, updatedAt = 200L))
            insert(localBookmark("recent", note = "locale récente", createdAt = 100L, updatedAt = 900L))
        }
        upload(
            provider,
            payloadOf(
                bookmarks = listOf(
                    bookmarkBackup("ancien", note = "distante récente", updatedAt = 700L),
                    bookmarkBackup("recent", note = "distante ancienne", updatedAt = 300L),
                ),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications, bookmarkRepository = bookmarks)

        fixture.manager.synchronizeNow()

        val byId = fixture.bookmarkRepository.observeAll().first().associateBy { it.id }
        assertEquals("distante récente", byId.getValue("ancien").note)
        assertEquals("locale récente", byId.getValue("recent").note)
    }

    @Test
    fun une_annotation_modifiee_ailleurs_est_mise_a_jour_localement() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val annotations = FakeAnnotationRepository().apply {
            insert(
                Annotation(
                    id = "an-1", publicationId = "pub-1",
                    startLocator = Locator("ch1.xhtml", 0, null, 0), endLocator = Locator("ch1.xhtml", 0, null, 10),
                    color = AnnotationColor.GREEN, content = "avant", createdAt = 0L, updatedAt = 100L,
                ),
            )
        }
        upload(provider, payloadOf(annotations = listOf(annotationBackup("an-1", content = "après", color = "YELLOW", updatedAt = 400L))))
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications, annotationRepository = annotations)

        fixture.manager.synchronizeNow()

        val merged = fixture.annotationRepository.getAll().single()
        assertEquals("après", merged.content)
        assertEquals(400L, merged.updatedAt)
    }

    @Test
    fun une_annotation_supprimee_ailleurs_disparait_ici_et_l_instantane_televerse_porte_la_tombe() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val annotations = FakeAnnotationRepository().apply {
            insert(
                Annotation(
                    id = "an-1", publicationId = "pub-1",
                    startLocator = Locator("ch1.xhtml", 0, null, 0), endLocator = Locator("ch1.xhtml", 0, null, 10),
                    color = AnnotationColor.GREEN, createdAt = 0L, updatedAt = 100L,
                ),
            )
        }
        upload(provider, payloadOf(deletions = listOf(com.inktone.data.backup.TombstoneBackup("an-1", "ANNOTATION", deletedAt = System.currentTimeMillis() - 1000L))))
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications, annotationRepository = annotations)

        fixture.manager.synchronizeNow()
        // Une seconde synchro téléverse un instantané qui relaie la tombe aux autres appareils.
        fixture.manager.synchronizeNow()

        assertTrue(fixture.annotationRepository.getAll().isEmpty())
        val own = backupJson.decodeFromString(
            com.inktone.data.backup.BackupPayload.serializer(),
            fixture.syncProvider.download("snapshot-device-a.json")!!.decodeToString(),
        )
        assertEquals(listOf("an-1"), own.deletions.map { it.id })
    }

    @Test
    fun une_note_libre_d_un_autre_appareil_est_ajoutee_et_la_plus_recente_l_emporte() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("pub-1")) }
        upload(
            provider,
            payloadOf(
                freeNotes = listOf(
                    freeNoteBackup("fn-1", "distante", updatedAt = 300L),
                    freeNoteBackup("fn-2", "liée", publicationId = "pub-1"),
                    freeNoteBackup("fn-3", "livre absent", publicationId = "pub-inconnu"),
                ),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)
        fixture.freeNoteRepository.upsert(
            com.inktone.domain.model.FreeNote(id = "fn-1", content = "locale", createdAt = 100L, updatedAt = 200L),
        )

        fixture.manager.synchronizeNow()

        val notes = fixture.freeNoteRepository.getAll().associateBy { it.id }
        assertEquals("distante", notes.getValue("fn-1").content)
        assertEquals("pub-1", notes.getValue("fn-2").publicationId)
        assertEquals("une note d'un livre absent est gardée, détachée", null, notes.getValue("fn-3").publicationId)
    }

    @Test
    fun une_citation_de_note_est_remappee_vers_le_livre_local() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("book-local")) }
        val citation = com.inktone.data.backup.FreeNoteCitationBackup(
            id = "citation-1",
            annotationId = "annotation-1",
            publicationId = "book-distant",
            publicationTitle = "Livre",
            excerpt = "Passage cité",
            locator = com.inktone.data.backup.LocatorBackup(
                resourceHref = "chapter.xhtml",
                chapterIndex = 3,
                charOffset = 72,
                textBefore = "contexte avant",
                textAfter = "contexte après",
            ),
        )
        upload(
            provider,
            payloadOf(
                freeNotes = listOf(
                    com.inktone.data.backup.FreeNoteBackup(
                        id = "fn-4",
                        content = "> « Passage cité »",
                        createdAt = 100L,
                        updatedAt = 300L,
                        citations = listOf(citation),
                    ),
                ),
                publications = listOf(com.inktone.data.backup.PublicationKeyBackup("book-distant", "hash")),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        fixture.manager.synchronizeNow()

        val savedCitation = fixture.freeNoteRepository.getById("fn-4")!!.citations.single()
        assertEquals("book-local", savedCitation.publicationId)
        assertEquals(72, savedCitation.locator.charOffset)
        assertEquals("contexte avant", savedCitation.locator.text?.before)
        assertEquals("contexte après", savedCitation.locator.text?.after)
    }

    @Test
    fun des_metadonnees_distantes_plus_recentes_ecrasent_le_titre_local() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("book-local", title = "Ancien titre")) }
        upload(
            provider,
            payloadOf(
                publications = listOf(
                    com.inktone.data.backup.PublicationKeyBackup(
                        id = "book-distant",
                        fileHash = "hash",
                        title = "Nouveau titre",
                        authors = listOf("Auteur corrigé"),
                        metadataUpdatedAt = 500L,
                    ),
                ),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        fixture.manager.synchronizeNow()

        val saved = publications.getById("book-local")!!
        assertEquals("Nouveau titre", saved.title)
        assertEquals(listOf("Auteur corrigé"), saved.authors)
        assertEquals(500L, saved.metadataUpdatedAt)
    }

    @Test
    fun des_metadonnees_locales_plus_recentes_sont_conservees() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply {
            insert(publication("book-local", title = "Titre local").copy(metadataUpdatedAt = 1000L))
        }
        upload(
            provider,
            payloadOf(
                publications = listOf(
                    com.inktone.data.backup.PublicationKeyBackup("book-distant", "hash", title = "Titre distant", authors = emptyList(), metadataUpdatedAt = 500L),
                ),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        fixture.manager.synchronizeNow()

        val saved = publications.getById("book-local")!!
        assertEquals("Titre local", saved.title)
        assertEquals(1000L, saved.metadataUpdatedAt)
    }

    @Test
    fun une_cle_distante_sans_metadonnees_ne_change_rien() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply { insert(publication("book-local", title = "Titre local")) }
        upload(
            provider,
            payloadOf(publications = listOf(com.inktone.data.backup.PublicationKeyBackup("book-distant", "hash"))),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        fixture.manager.synchronizeNow()

        val saved = publications.getById("book-local")!!
        assertEquals("Titre local", saved.title)
        assertEquals(null, saved.metadataUpdatedAt)
    }

    @Test
    fun des_etiquettes_distantes_plus_recentes_remplacent_les_locales_sans_toucher_au_titre() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply {
            insert(publication("book-local", title = "Titre local").copy(tags = listOf("Prêté"), tagsUpdatedAt = 100L, metadataUpdatedAt = 1000L))
        }
        upload(
            provider,
            payloadOf(
                publications = listOf(
                    com.inktone.data.backup.PublicationKeyBackup(
                        "book-distant", "hash", title = "Titre distant", metadataUpdatedAt = 500L,
                        tags = listOf("Club", "club"), tagsUpdatedAt = 600L,
                    ),
                ),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        fixture.manager.synchronizeNow()

        val saved = publications.getById("book-local")!!
        assertEquals(listOf("Club"), saved.tags)
        assertEquals(600L, saved.tagsUpdatedAt)
        assertEquals("Titre local", saved.title)
    }

    @Test
    fun des_etiquettes_locales_plus_recentes_sont_conservees_meme_retirees() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply {
            insert(publication("book-local").copy(tags = emptyList(), tagsUpdatedAt = 900L))
        }
        upload(
            provider,
            payloadOf(
                publications = listOf(
                    com.inktone.data.backup.PublicationKeyBackup("book-distant", "hash", tags = listOf("Club"), tagsUpdatedAt = 600L),
                ),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        fixture.manager.synchronizeNow()

        val saved = publications.getById("book-local")!!
        assertEquals(emptyList<String>(), saved.tags)
        assertEquals(900L, saved.tagsUpdatedAt)
    }

    @Test
    fun des_genres_choisis_ailleurs_plus_recemment_remplacent_les_locaux() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply {
            insert(publication("book-local").copy(chosenGenres = setOf(com.inktone.domain.model.Genre.POLICIER), genresUpdatedAt = 100L))
        }
        upload(
            provider,
            payloadOf(
                publications = listOf(
                    com.inktone.data.backup.PublicationKeyBackup(
                        "book-distant", "hash", chosenGenres = listOf("FANTASY", "GENRE_FUTUR"), genresUpdatedAt = 600L,
                    ),
                ),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        fixture.manager.synchronizeNow()

        val saved = publications.getById("book-local")!!
        assertEquals(setOf(com.inktone.domain.model.Genre.FANTASY), saved.chosenGenres)
        assertEquals(600L, saved.genresUpdatedAt)
    }

    @Test
    fun un_retour_aux_genres_deduits_ailleurs_efface_le_choix_local_plus_ancien() = runTest {
        val provider = FakeSyncProvider()
        val publications = FakePublicationRepository().apply {
            insert(publication("book-local").copy(chosenGenres = emptySet(), genresUpdatedAt = 100L))
        }
        upload(
            provider,
            payloadOf(
                publications = listOf(
                    com.inktone.data.backup.PublicationKeyBackup("book-distant", "hash", chosenGenres = null, genresUpdatedAt = 600L),
                ),
            ),
        )
        val fixture = Fixture(syncProvider = provider, publicationRepository = publications)

        fixture.manager.synchronizeNow()

        assertEquals(null, publications.getById("book-local")!!.chosenGenres)
    }

    @Test
    fun une_note_libre_supprimee_ailleurs_disparait_ici() = runTest {
        val provider = FakeSyncProvider()
        upload(provider, payloadOf(deletions = listOf(com.inktone.data.backup.TombstoneBackup("fn-1", "FREE_NOTE", deletedAt = System.currentTimeMillis() - 1000L))))
        val fixture = Fixture(syncProvider = provider)
        fixture.freeNoteRepository.upsert(
            com.inktone.domain.model.FreeNote(id = "fn-1", content = "à supprimer", createdAt = 100L, updatedAt = 100L),
        )

        fixture.manager.synchronizeNow()

        assertTrue(fixture.freeNoteRepository.getAll().isEmpty())
        assertEquals(listOf("fn-1"), fixture.tombstoneRepository.getAll().map { it.id })
    }

    @Test
    fun les_tombes_de_plus_de_cent_quatre_vingts_jours_sont_purgees() = runTest {
        val tombstones = com.inktone.core.testing.fake.FakeSyncTombstoneRepository().apply {
            val day = 24L * 60 * 60 * 1000
            record(com.inktone.domain.model.SyncTombstone("vieux", com.inktone.domain.model.TombstoneKind.BOOKMARK, System.currentTimeMillis() - 200 * day))
            record(com.inktone.domain.model.SyncTombstone("recent", com.inktone.domain.model.TombstoneKind.BOOKMARK, System.currentTimeMillis() - 10 * day))
        }
        val provider = FakeSyncProvider()
        upload(provider, payloadOf())
        val fixture = Fixture(syncProvider = provider, tombstoneRepository = tombstones)

        fixture.manager.synchronizeNow()

        assertEquals(listOf("recent"), fixture.tombstoneRepository.getAll().map { it.id })
    }

    @Test
    fun un_instantane_ancien_sans_suppressions_se_decode() {
        val legacy = """{"appVersion":"sync","createdAt":0,"bookmarks":[{"id":"b","publicationId":"p","locator":{"resourceHref":"c","chapterIndex":0,"charOffset":1},"createdAt":5}],"pronunciationRules":[],"readingStates":[],"readingSessions":[]}"""
        val payload = backupJson.decodeFromString(com.inktone.data.backup.BackupPayload.serializer(), legacy)
        assertTrue(payload.deletions.isEmpty())
        assertEquals(5L, with(payload.bookmarks.single()) { if (updatedAt == 0L) createdAt else updatedAt })
    }

    @Test
    fun synchronizeNow_adopte_la_position_distante_quand_il_n_y_a_pas_de_position_locale() = runTest {
        val syncProvider = FakeSyncProvider()
        val publicationRepository = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = listOf(
                com.inktone.data.backup.ReadingStateBackup(
                    publicationId = "pub-1", locator = com.inktone.data.backup.LocatorBackup("ch5.xhtml", 5, null, 0), lastReadAt = 100L,
                ),
            ),
            readingSessions = emptyList(), annotations = emptyList(),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())

        val fixture = Fixture(syncProvider = syncProvider, publicationRepository = publicationRepository)

        fixture.manager.synchronizeNow()

        assertEquals(5, fixture.readingStateRepository.get("pub-1")?.locator?.chapterIndex)
        assertTrue(fixture.conflictQueueRepository.listPending().isEmpty())
    }

    @Test
    fun synchronizeNow_met_en_file_un_conflit_quand_les_positions_divergent() = runTest {
        val syncProvider = FakeSyncProvider()
        val publicationRepository = FakePublicationRepository().apply { insert(publication("pub-1", title = "Le Grand Livre")) }
        val readingStateRepository = FakeReadingStateRepository().apply {
            save(ReadingState("pub-1", Locator("ch1.xhtml", 1, null, 0), lastReadAt = 50L))
        }
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = listOf(
                com.inktone.data.backup.ReadingStateBackup(
                    publicationId = "pub-1", locator = com.inktone.data.backup.LocatorBackup("ch8.xhtml", 8, null, 0), lastReadAt = 200L,
                ),
            ),
            readingSessions = emptyList(), annotations = emptyList(),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())

        val fixture = Fixture(syncProvider = syncProvider, publicationRepository = publicationRepository, readingStateRepository = readingStateRepository)

        fixture.manager.synchronizeNow()

        // La position locale n'est jamais ecrasee automatiquement par la synchro.
        assertEquals(1, fixture.readingStateRepository.get("pub-1")?.locator?.chapterIndex)
        val conflicts = fixture.conflictQueueRepository.listPending()
        assertEquals(1, conflicts.size)
        assertEquals("Le Grand Livre", conflicts.first().bookTitle)
        assertEquals(1, conflicts.first().local.chapterIndex)
        assertEquals(8, conflicts.first().remote.chapterIndex)
    }

    @Test
    fun synchronizeNow_ne_met_pas_en_file_un_second_conflit_pour_la_meme_publication() = runTest {
        val syncProvider = FakeSyncProvider()
        val publicationRepository = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val readingStateRepository = FakeReadingStateRepository().apply {
            save(ReadingState("pub-1", Locator("ch1.xhtml", 1, null, 0), lastReadAt = 50L))
        }
        val conflictQueueRepository = FakeConflictQueueRepository()
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = listOf(
                com.inktone.data.backup.ReadingStateBackup(
                    publicationId = "pub-1", locator = com.inktone.data.backup.LocatorBackup("ch8.xhtml", 8, null, 0), lastReadAt = 200L,
                ),
            ),
            readingSessions = emptyList(), annotations = emptyList(),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())
        val fixture = Fixture(
            syncProvider = syncProvider, publicationRepository = publicationRepository,
            readingStateRepository = readingStateRepository, conflictQueueRepository = conflictQueueRepository,
        )

        fixture.manager.synchronizeNow()
        fixture.manager.synchronizeNow()

        assertEquals(1, fixture.conflictQueueRepository.listPending().size)
    }

    @Test
    fun synchronizeNow_fusionne_les_sessions_de_lecture_distantes_par_identifiant() = runTest {
        val syncProvider = FakeSyncProvider()
        val publicationRepository = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val readingSessionRepository = FakeReadingSessionRepository()
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = emptyList(), annotations = emptyList(),
            readingSessions = listOf(
                com.inktone.data.backup.ReadingSessionBackup(
                    id = "session-1", publicationId = "pub-1", startedAt = 0L, endedAt = 100L,
                    mode = "VISUAL", sentencesRead = 5, wordsRead = 50, visualDurationMs = 10_000, ttsDurationMs = 0,
                ),
            ),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())

        val fixture = Fixture(
            syncProvider = syncProvider, publicationRepository = publicationRepository,
            readingSessionRepository = readingSessionRepository,
        )

        fixture.manager.synchronizeNow()

        assertEquals(1, readingSessionRepository.getAll().size)
        assertEquals(50, readingSessionRepository.getAll().first().wordsRead)
        assertEquals(10_000, readingSessionRepository.getAll().first().visualDurationMs)
    }

    @Test
    fun synchronizeNow_ignore_et_journalise_les_sessions_dont_le_livre_est_absent() = runTest {
        val syncProvider = FakeSyncProvider()
        val readingSessionRepository = FakeReadingSessionRepository()
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = emptyList(), annotations = emptyList(),
            readingSessions = listOf(
                com.inktone.data.backup.ReadingSessionBackup(
                    id = "orphan", publicationId = "pub-absent", startedAt = 0L, endedAt = 100L, mode = "VISUAL",
                ),
            ),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())

        val fixture = Fixture(syncProvider = syncProvider, readingSessionRepository = readingSessionRepository)

        fixture.manager.synchronizeNow()

        // Jamais insérée (violerait la clé étrangère), mais journalisée.
        assertTrue(readingSessionRepository.getAll().isEmpty())
        assertTrue(fixture.activityLogRepository.listEvents().any { it.type == SyncActivityEventType.SESSIONS_SKIPPED && it.count == 1 })
    }

    @Test
    fun synchronizeNow_adopte_la_position_distante_quand_seul_le_distant_a_bouge() = runTest {
        val syncProvider = FakeSyncProvider()
        val publicationRepository = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val readingStateRepository = FakeReadingStateRepository().apply {
            save(ReadingState("pub-1", Locator("ch1.xhtml", 1, null, 0), lastReadAt = 50L))
        }
        val syncAccountRepository = FakeSyncAccountRepository().apply {
            save(SyncAccount(SyncProviderId.GOOGLE_DRIVE, "compte", linkedAt = 0L, lastSyncAt = 100L))
        }
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = listOf(
                com.inktone.data.backup.ReadingStateBackup(
                    publicationId = "pub-1", locator = com.inktone.data.backup.LocatorBackup("ch8.xhtml", 8, null, 0), lastReadAt = 200L,
                ),
            ),
            readingSessions = emptyList(), annotations = emptyList(),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())
        val fixture = Fixture(
            syncProvider = syncProvider, publicationRepository = publicationRepository,
            readingStateRepository = readingStateRepository, syncAccountRepository = syncAccountRepository,
        )

        fixture.manager.synchronizeNow()

        // Seul le distant a bougé depuis la dernière synchro : adopté, pas de conflit.
        assertEquals(8, readingStateRepository.get("pub-1")?.locator?.chapterIndex)
        assertTrue(fixture.conflictQueueRepository.listPending().isEmpty())
    }

    @Test
    fun synchronizeNow_garde_la_position_locale_quand_seul_le_local_a_bouge() = runTest {
        val syncProvider = FakeSyncProvider()
        val publicationRepository = FakePublicationRepository().apply { insert(publication("pub-1")) }
        val readingStateRepository = FakeReadingStateRepository().apply {
            save(ReadingState("pub-1", Locator("ch4.xhtml", 4, null, 0), lastReadAt = 150L))
        }
        val syncAccountRepository = FakeSyncAccountRepository().apply {
            save(SyncAccount(SyncProviderId.GOOGLE_DRIVE, "compte", linkedAt = 0L, lastSyncAt = 100L))
        }
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L, bookmarks = emptyList(), pronunciationRules = emptyList(),
            readingStates = listOf(
                com.inktone.data.backup.ReadingStateBackup(
                    publicationId = "pub-1", locator = com.inktone.data.backup.LocatorBackup("ch1.xhtml", 1, null, 0), lastReadAt = 50L,
                ),
            ),
            readingSessions = emptyList(), annotations = emptyList(),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())
        val fixture = Fixture(
            syncProvider = syncProvider, publicationRepository = publicationRepository,
            readingStateRepository = readingStateRepository, syncAccountRepository = syncAccountRepository,
        )

        fixture.manager.synchronizeNow()

        // Seul le local a bougé : il fait foi, pas d'écrasement, pas de conflit.
        assertEquals(4, readingStateRepository.get("pub-1")?.locator?.chapterIndex)
        assertTrue(fixture.conflictQueueRepository.listPending().isEmpty())
    }

    /**
     * Audit UX D57 : deux appareils ne reconnaissaient jamais le même livre,
     * chacun lui ayant tiré son propre identifiant à l'import. Tout ce qui
     * venait de l'autre appareil était écarté comme « livre absent ».
     */
    @Test
    fun synchronizeNow_retrouve_le_livre_de_l_autre_appareil_par_l_empreinte_de_son_fichier() = runTest {
        val syncProvider = FakeSyncProvider()
        val local = Publication(
            id = "id-local", title = "Le Livre", format = PublicationFormat.EPUB, fileUri = "content://local",
            fileHash = "empreinte", fileSize = 10, chapterCount = 20, importDate = 0L,
        )
        val publicationRepository = FakePublicationRepository().apply { insert(local) }
        val readingStateRepository = FakeReadingStateRepository().apply {
            save(ReadingState("id-local", Locator("ch1.xhtml", 1, null, 0), lastReadAt = 50L))
        }
        val remotePayload = com.inktone.data.backup.BackupPayload(
            appVersion = "sync", createdAt = 0L,
            bookmarks = listOf(
                com.inktone.data.backup.BookmarkBackup(
                    id = "signet-b", publicationId = "id-distant",
                    locator = com.inktone.data.backup.LocatorBackup("ch3.xhtml", 3, null, 0), createdAt = 0L,
                ),
            ),
            pronunciationRules = emptyList(),
            readingStates = listOf(
                com.inktone.data.backup.ReadingStateBackup(
                    publicationId = "id-distant", locator = com.inktone.data.backup.LocatorBackup("ch8.xhtml", 8, null, 0), lastReadAt = 200L,
                ),
            ),
            readingSessions = emptyList(), annotations = emptyList(),
            publications = listOf(com.inktone.data.backup.PublicationKeyBackup(id = "id-distant", fileHash = "empreinte")),
        )
        syncProvider.upload("snapshot-device-b.json", backupJson.encodeToString(remotePayload).encodeToByteArray())

        val fixture = Fixture(
            syncProvider = syncProvider, publicationRepository = publicationRepository,
            readingStateRepository = readingStateRepository,
        )

        fixture.manager.synchronizeNow()

        assertEquals(listOf("id-local"), fixture.bookmarkRepository.observeAll().first().map { it.publicationId })
        val conflict = fixture.conflictQueueRepository.listPending().single()
        assertEquals("id-local", conflict.publicationId)
        assertEquals(8, conflict.remote.chapterIndex)
    }

    /** Nouveau téléphone synchronisé avant la réimportation des livres : leurs données attendaient sur l'instantané de l'ancien. */
    @Test
    fun un_livre_importe_apres_la_fusion_recupere_les_donnees_de_l_instantane_inchange() = runTest {
        val syncProvider = FakeSyncProvider()
        val remotePayload = payloadOf(
            bookmarks = listOf(
                com.inktone.data.backup.BookmarkBackup(
                    id = "signet-b", publicationId = "id-distant",
                    locator = com.inktone.data.backup.LocatorBackup("ch3.xhtml", 3, null, 0), createdAt = 0L,
                ),
            ),
            publications = listOf(com.inktone.data.backup.PublicationKeyBackup(id = "id-distant", fileHash = "empreinte")),
        ).copy(
            readingStates = listOf(
                com.inktone.data.backup.ReadingStateBackup(
                    publicationId = "id-distant", locator = com.inktone.data.backup.LocatorBackup("ch8.xhtml", 8, null, 0), lastReadAt = 200L,
                ),
            ),
        )
        upload(syncProvider, remotePayload)
        val fixture = Fixture(syncProvider = syncProvider)
        fixture.manager.synchronizeNow()
        assertTrue(fixture.bookmarkRepository.observeAll().first().isEmpty())

        fixture.publicationRepository.insert(
            Publication(
                id = "id-local", title = "Le Livre", format = PublicationFormat.EPUB, fileUri = "content://local",
                fileHash = "empreinte", fileSize = 10, chapterCount = 20, importDate = 0L,
            ),
        )
        fixture.manager.synchronizeNow()

        assertEquals(listOf("id-local"), fixture.bookmarkRepository.observeAll().first().map { it.publicationId })
        assertEquals(8, fixture.readingStateRepository.get("id-local")?.locator?.chapterIndex)

        // Rattaché : l'instantané inchangé n'est plus retéléchargé.
        val downloads = syncProvider.downloadedNames.count { it == REMOTE_SNAPSHOT }
        fixture.manager.synchronizeNow()
        assertEquals(downloads, syncProvider.downloadedNames.count { it == REMOTE_SNAPSHOT })
    }

    @Test
    fun l_instantane_televerse_porte_l_empreinte_de_chaque_livre() = runTest {
        val publicationRepository = FakePublicationRepository().apply {
            insert(
                Publication(
                    id = "id-local", title = "Le Livre", format = PublicationFormat.EPUB, fileUri = "content://local",
                    fileHash = "empreinte", fileSize = 10, chapterCount = 20, importDate = 0L,
                ),
            )
        }
        val fixture = Fixture(publicationRepository = publicationRepository)

        fixture.manager.synchronizeNow()

        val uploaded = fixture.syncProvider.download("snapshot-device-a.json")!!.decodeToString()
        val payload = backupJson.decodeFromString(com.inktone.data.backup.BackupPayload.serializer(), uploaded)
        assertEquals(
            listOf(
                com.inktone.data.backup.PublicationKeyBackup(
                    id = "id-local",
                    fileHash = "empreinte",
                    title = "Le Livre",
                    authors = emptyList(),
                    metadataUpdatedAt = null,
                ),
            ),
            payload.publications,
        )
    }
}
