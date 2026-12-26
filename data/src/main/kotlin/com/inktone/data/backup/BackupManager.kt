package com.inktone.data.backup

import com.inktone.data.sync.LibraryItemMerger
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.repository.BookmarkRepository
import com.inktone.domain.repository.FreeNoteRepository
import com.inktone.domain.repository.PronunciationRuleRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.repository.SyncTombstoneRepository
import com.inktone.domain.repository.ThemeRepository
import com.inktone.domain.repository.VocabularyRepository
import com.inktone.domain.service.FileStorageService
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject

sealed interface ImportBackupResult {
    data class Success(val restored: Int, val skippedOrphans: Int) : ImportBackupResult
    data class Failed(val reason: Reason) : ImportBackupResult {
        /** L'écran qui affiche l'échec en choisit le texte, dans la langue de l'interface. */
        enum class Reason { UNREADABLE, PASSWORD_REQUIRED, WRONG_PASSWORD, INVALID }
    }
}

/** `internal` (tâche 11.8) : réutilisée par `com.inktone.data.sync.SyncNowManager` pour sérialiser le même [BackupPayload] vers l'instantané distant — une seule définition de charge utile. */
internal val backupJson = Json { ignoreUnknownKeys = true }

/**
 * Export/import des metadonnees utilisateur (Tache 8.5, recupere
 * de l'audit UX legacy) — jamais les livres eux-memes.
 *
 * `appVersion` est passe par l'appelant (module `app`, seul endroit qui
 * connait `BuildConfig.VERSION_NAME` d'une application, pas d'une
 * bibliotheque) plutot que lu directement ici.
 *
 * Lot 11, tâche 11.1 — le fichier `.rfbackup` est chiffré E2EE
 * (AES/GCM, clé dérivée du mot de passe par [BackupCrypto], jamais le
 * mot de passe lui-même persisté). **Compatibilité ascendante** : un
 * fichier exporté avant ce lot est un JSON en clair sans annotations —
 * [importFrom] le détecte (absence du marqueur binaire de
 * [BackupCrypto]) et l'importe directement, mot de passe ignoré. Même
 * [BackupPayload]/[backupJson] pour le fichier local et la future
 * synchronisation distante (tâche 11.2) — une seule définition de
 * charge utile.
 */
class BackupManager @Inject constructor(
    private val fileStorageService: FileStorageService,
    private val bookmarkRepository: BookmarkRepository,
    private val pronunciationRuleRepository: PronunciationRuleRepository,
    private val readingStateRepository: ReadingStateRepository,
    private val readingSessionRepository: ReadingSessionRepository,
    private val publicationRepository: PublicationRepository,
    private val themeRepository: ThemeRepository,
    private val annotationRepository: AnnotationRepository,
    private val syncTombstoneRepository: SyncTombstoneRepository,
    private val freeNoteRepository: FreeNoteRepository,
    private val vocabularyRepository: VocabularyRepository,
) {
    /**
     * @param password mot de passe E2EE — un mot de passe perdu rend la
     * sauvegarde irrécupérable, il n'existe aucun mécanisme de
     * recouvrement (à dire explicitement côté UI, pas seulement ici).
     * @return `true` si l'écriture a réussi — le résultat doit remonter à l'appelant, pas être avalé.
     */
    suspend fun exportTo(destinationUri: String, appVersion: String, password: String): Boolean {
        val payload = buildPayload(appVersion)
        val json = backupJson.encodeToString(payload)
        val envelope = BackupCrypto.encrypt(json.encodeToByteArray(), password)
        val tempFile = File.createTempFile("inktone-backup", ".rfbackup")
        return try {
            tempFile.writeBytes(envelope)
            fileStorageService.writeToUri(destinationUri, tempFile)
        } finally {
            tempFile.delete()
        }
    }

    /**
     * Lot 11, tâche 11.8 — même charge utile que l'export local
     * ([exportTo]), réutilisée telle quelle pour l'instantané de
     * synchronisation distante ([com.inktone.data.sync.SyncNowManager]) :
     * « une seule définition de charge utile, pas deux qui divergeront »
     * (tâche 11.2). `appVersion` fixé à `"sync"` plutôt que
     * `BuildConfig.VERSION_NAME` — cet appelant peut être un `Worker` en
     * arrière-plan sans accès à la version de build, et ce champ ne sert
     * qu'à l'audit, jamais à une décision de compatibilité.
     */
    internal suspend fun buildPayloadForSync(): BackupPayload = buildPayload(appVersion = "sync")

    private suspend fun buildPayload(appVersion: String) = BackupPayload(
        appVersion = appVersion,
        createdAt = System.currentTimeMillis(),
        bookmarks = bookmarkRepository.observeAll().first().map { it.toBackup() },
        pronunciationRules = pronunciationRuleRepository.observeAll().first().map { it.toBackup() },
        readingStates = readingStateRepository.getAll().map { it.toBackup() },
        readingSessions = readingSessionRepository.getAll().map { it.toBackup() },
        customThemes = themeRepository.observeAll().first().filterNot { it.isBuiltIn }.map { it.toBackup() },
        annotations = annotationRepository.getAll().map { it.toBackup() },
        publications = publicationRepository.observeAll().first().map {
            PublicationKeyBackup(
                it.id, it.fileHash, title = it.title, authors = it.authors, metadataUpdatedAt = it.metadataUpdatedAt,
                tags = it.tags, tagsUpdatedAt = it.tagsUpdatedAt,
                chosenGenres = it.chosenGenres?.map { genre -> genre.name }, genresUpdatedAt = it.genresUpdatedAt,
            )
        },
        deletions = syncTombstoneRepository.getAll().map { it.toBackup() },
        freeNotes = freeNoteRepository.getAll().map { it.toBackup() },
        vocabulary = vocabularyRepository.observe().first().map { it.toBackup() },
    )

    /** @param password ignoré si le fichier est un export antérieur en clair (compatibilité ascendante). */
    suspend fun importFrom(sourceUri: String, password: String?): ImportBackupResult {
        val bytes = fileStorageService.openInputStream(sourceUri)?.use { it.readBytes() }
            ?: return ImportBackupResult.Failed(ImportBackupResult.Failed.Reason.UNREADABLE)

        val jsonBytes = if (BackupCrypto.isEncryptedEnvelope(bytes)) {
            if (password.isNullOrBlank()) {
                return ImportBackupResult.Failed(ImportBackupResult.Failed.Reason.PASSWORD_REQUIRED)
            }
            try {
                BackupCrypto.decrypt(bytes, password)
            } catch (e: BackupCrypto.WrongPasswordException) {
                return ImportBackupResult.Failed(ImportBackupResult.Failed.Reason.WRONG_PASSWORD)
            }
        } else {
            bytes
        }

        val payload = runCatching { backupJson.decodeFromString<BackupPayload>(jsonBytes.decodeToString()) }
            .getOrElse { return ImportBackupResult.Failed(ImportBackupResult.Failed.Reason.INVALID) }

        var restored = 0
        var skippedOrphans = 0
        val matcher = PublicationMatcher(payload, publicationRepository)

        // CORRECTIF par rapport au legacy : le legacy inserait sans
        // verifier que la Publication referencee existe encore - une
        // contrainte FK aurait fait planter tout l'import sur un seul
        // signet orphelin. Ici : verification explicite, comptage
        // separe, jamais un crash sur une donnee partiellement obsolete.
        // Le livre est retrouve par l'empreinte de son fichier, son
        // identifiant changeant d'une installation a l'autre (D58).
        //
        // Même principe pour les identifiants déjà présents : signets,
        // annotations et sessions sont insérés avec la stratégie ABORT de
        // Room, qui lève une exception sur un identifiant existant.
        // Restaurer une sauvegarde sur l'installation qui l'a produite
        // faisait donc planter l'application. Ce qui existe déjà est
        // conservé, jamais réinséré — même règle que la fusion de
        // synchronisation (SyncNowManager).
        val existingSessionIds = readingSessionRepository.getAll().mapTo(HashSet()) { it.id }

        // Signets, annotations et notes libres : même règle que la synchronisation (audit UX D61) —
        // les suppressions de la sauvegarde s'appliquent, un élément déjà connu prend la version la plus récente.
        val merger = LibraryItemMerger(bookmarkRepository, annotationRepository, freeNoteRepository, vocabularyRepository, syncTombstoneRepository)
        val merged = merger.merge(merger.load(), payload, matcher)
        restored += merged.changed
        restored += applyRemoteTags(payload, matcher, publicationRepository)
        restored += applyRemoteGenres(payload, matcher, publicationRepository)
        skippedOrphans += merged.skippedOrphans
        payload.pronunciationRules.forEach { backup ->
            pronunciationRuleRepository.save(backup.toDomain())
            restored++
        }
        payload.customThemes.forEach { backup ->
            themeRepository.saveCustom(backup.toDomain())
            restored++
        }
        payload.readingStates.forEach { backup ->
            val publicationId = matcher.localIdOf(backup.publicationId)
            if (publicationId != null) {
                // La lecture la plus récente fait foi : restaurer une vieille sauvegarde ne ramène pas en arrière.
                val incoming = backup.toDomain().copy(publicationId = publicationId)
                val local = readingStateRepository.get(publicationId)
                if (local == null || incoming.lastReadAt > local.lastReadAt) {
                    readingStateRepository.save(incoming)
                    restored++
                }
            } else {
                skippedOrphans++
            }
        }
        payload.readingSessions.forEach { backup ->
            if (backup.id in existingSessionIds) return@forEach
            val publicationId = matcher.localIdOf(backup.publicationId)
            if (publicationId != null) {
                readingSessionRepository.insert(backup.toDomain().copy(publicationId = publicationId))
                restored++
            } else {
                skippedOrphans++
            }
        }

        return ImportBackupResult.Success(restored = restored, skippedOrphans = skippedOrphans)
    }
}
