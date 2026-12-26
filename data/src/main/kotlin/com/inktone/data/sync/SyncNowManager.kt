package com.inktone.data.sync

import com.inktone.data.backup.BackupManager
import com.inktone.data.backup.BackupPayload
import com.inktone.data.backup.PublicationMatcher
import com.inktone.data.backup.applyRemoteGenres
import com.inktone.data.backup.applyRemoteTags
import com.inktone.data.backup.backupJson
import com.inktone.data.backup.toDomain
import com.inktone.domain.model.DeviceFleetEntry
import com.inktone.domain.model.PositionConflict
import com.inktone.domain.model.ReadingPositionSnapshot
import com.inktone.domain.model.SyncActivityEvent
import com.inktone.domain.model.SyncActivityEventType
import com.inktone.domain.model.SyncTombstone
import com.inktone.domain.model.TombstoneKind
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.repository.BookmarkRepository
import com.inktone.domain.repository.ConflictQueueRepository
import com.inktone.domain.repository.DeviceIdentityRepository
import com.inktone.domain.repository.FreeNoteRepository
import com.inktone.domain.repository.PronunciationRuleRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.repository.SyncAccountRepository
import com.inktone.domain.repository.SyncActivityLogRepository
import com.inktone.domain.repository.SyncFleetRepository
import com.inktone.domain.repository.SyncTombstoneRepository
import com.inktone.domain.repository.ThemeRepository
import com.inktone.domain.repository.VocabularyRepository
import com.inktone.domain.service.SyncFailureReason
import com.inktone.domain.service.SyncNowService
import com.inktone.domain.service.SyncOperation
import com.inktone.domain.service.SyncOperationResult
import com.inktone.domain.service.SyncOperationTracker
import com.inktone.domain.service.SyncProvider
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import java.util.UUID
import javax.inject.Inject

private const val SNAPSHOT_PREFIX = "snapshot-"
private const val SNAPSHOT_SUFFIX = ".json"

/** Durée de conservation d'une tombe : au-delà, tous les appareils ont eu le temps de la recevoir (180 jours). */
private const val TOMBSTONE_RETENTION_MS = 180L * 24 * 60 * 60 * 1000

/**
 * Implémente [SyncNowService] (tâche 11.8, étendue tâche 11.10) —
 * téléverse un instantané propre à l'appareil courant, puis télécharge
 * et fusionne les instantanés des **autres** appareils :
 * - signets/annotations/notes libres/règles de prononciation/thèmes personnalisés :
 *   fusion silencieuse par union d'identifiants (tâche 11.10, matrice de
 *   résolution) — jamais de conflit posé à l'utilisateur pour ces
 *   catégories.
 * - position de lecture : divergence détectée, mise en file
 *   ([ConflictQueueRepository]) plutôt que tranchée ici — la synchro
 *   (manuelle ou en arrière-plan) ne peut jamais arbitrer elle-même.
 *
 * **Suppressions et modifications (audit UX D61)** : chaque suppression de signet,
 * d'annotation ou de note libre laisse une tombe horodatée, transportée par l'instantané. À la fusion :
 * - une tombe supprime l'élément local, sauf s'il a été modifié après la suppression ;
 * - un élément distant n'est pas recréé si une tombe locale est plus récente que sa dernière
 *   modification (il serait revenu de l'instantané d'un autre appareil) ;
 * - un élément déjà connu prend la version la plus récente (`updatedAt`), la plus récente gagne.
 * Les tombes reçues sont gardées pour être relayées, et purgées après [TOMBSTONE_RETENTION_MS].
 */
class SyncNowManager @Inject constructor(
    private val syncProvider: SyncProvider,
    private val backupManager: BackupManager,
    private val syncOperationTracker: SyncOperationTracker,
    private val syncAccountRepository: SyncAccountRepository,
    private val syncFleetRepository: SyncFleetRepository,
    private val syncActivityLogRepository: SyncActivityLogRepository,
    private val deviceIdentityRepository: DeviceIdentityRepository,
    private val bookmarkRepository: BookmarkRepository,
    private val annotationRepository: AnnotationRepository,
    private val pronunciationRuleRepository: PronunciationRuleRepository,
    private val themeRepository: ThemeRepository,
    private val readingSessionRepository: ReadingSessionRepository,
    private val readingStateRepository: ReadingStateRepository,
    private val publicationRepository: PublicationRepository,
    private val conflictQueueRepository: ConflictQueueRepository,
    private val syncTombstoneRepository: SyncTombstoneRepository,
    private val freeNoteRepository: FreeNoteRepository,
    private val vocabularyRepository: VocabularyRepository,
) : SyncNowService {

    override suspend fun synchronizeNow(): SyncOperationResult {
        if (syncOperationTracker.observe().value == SyncOperation.SYNCING) {
            // Tâche 11.9, point 6 — un second déclenchement pendant un
            // transfert en cours est refusé ici, source unique de vérité
            // (l'UI désactive aussi le bouton, mais ne doit pas être la
            // seule garde : le déclenchement automatique en arrière-plan
            // n'a pas de bouton à désactiver).
            return SyncOperationResult.Failed(SyncFailureReason.UNKNOWN, "Une synchronisation est déjà en cours")
        }

        syncOperationTracker.begin(SyncOperation.SYNCING)
        try {
            val device = deviceIdentityRepository.getOrCreate()
            val payload = backupManager.buildPayloadForSync()
            val ownFileName = "$SNAPSHOT_PREFIX${device.id}$SNAPSHOT_SUFFIX"
            val remoteFiles = syncProvider.list()
            // Un instantané identique au dernier téléversé, dont le fichier est toujours là, n'est pas
            // renvoyé : la date de création ne compte pas (audit UX D62).
            val hash = sha256Hex(backupJson.encodeToString(payload.copy(createdAt = 0L)))
            val unchanged = hash == lastUploadedHash && remoteFiles.any { it.name == ownFileName }
            val result = if (unchanged) {
                SyncOperationResult.Success
            } else {
                syncProvider.upload(ownFileName, backupJson.encodeToString(payload).encodeToByteArray()).also {
                    if (it is SyncOperationResult.Success) lastUploadedHash = hash
                }
            }
            val now = System.currentTimeMillis()

            when (result) {
                is SyncOperationResult.Success -> {
                    mergeRemoteSnapshots(remoteFiles, currentDeviceId = device.id, currentDeviceLabel = device.displayName)
                    syncFleetRepository.touchCurrentDevice(
                        DeviceFleetEntry(deviceId = device.id, displayName = device.displayName, lastActiveAt = now),
                    )
                    syncActivityLogRepository.appendEvent(
                        SyncActivityEvent(UUID.randomUUID().toString(), SyncActivityEventType.SUCCESS, now),
                    )
                    syncAccountRepository.markSyncSucceeded(now)
                }
                is SyncOperationResult.Failed -> {
                    syncActivityLogRepository.appendEvent(
                        SyncActivityEvent(UUID.randomUUID().toString(), SyncActivityEventType.NETWORK_FAILURE, now, failureReason = result.reason),
                    )
                    syncAccountRepository.markSyncFailed(result.reason)
                }
            }
            return result
        } finally {
            syncOperationTracker.end()
        }
    }

    /** Empreinte du dernier instantané téléversé, ou null avant le premier envoi de ce processus. */
    @Volatile private var lastUploadedHash: String? = null

    /**
     * Version (date, taille) de chaque instantané distant déjà fusionné, et empreintes de ses livres
     * encore absents d'ici : inchangé, il n'est ni retéléchargé ni refusionné, sauf si l'un de ces
     * livres a été importé depuis (ses données y attendent leur livre).
     */
    private val mergedRemoteVersions = java.util.concurrent.ConcurrentHashMap<String, MergedSnapshot>()

    private data class MergedSnapshot(val version: Pair<Long, Long>, val missingFileHashes: Set<String>)

    private fun sha256Hex(text: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).joinToString("") { "%02x".format(it) }

    private suspend fun mergeRemoteSnapshots(listed: List<com.inktone.domain.service.SyncRemoteFile>, currentDeviceId: String, currentDeviceLabel: String) {
        val ownFileName = "$SNAPSHOT_PREFIX$currentDeviceId$SNAPSHOT_SUFFIX"
        val remoteFiles = listed.filter {
            it.name.startsWith(SNAPSHOT_PREFIX) && it.name.endsWith(SNAPSHOT_SUFFIX) && it.name != ownFileName
        }
        if (remoteFiles.isEmpty()) return

        val fleetLabels = syncFleetRepository.listDevices().associate { it.deviceId to it.displayName }
        val merger = LibraryItemMerger(bookmarkRepository, annotationRepository, freeNoteRepository, vocabularyRepository, syncTombstoneRepository)
        val mergeState = merger.load()
        // Lot 22, tâche 13 — union des sessions par clé primaire (id stable),
        // idempotente par construction : on ne réinsère jamais un id déjà
        // local, d'où aucune agrégation à écrire.
        val localSessionIds = readingSessionRepository.getAll().map { it.id }.toMutableSet()
        val pendingConflictPublicationIds = conflictQueueRepository.listPending().map { it.publicationId }.toMutableSet()
        var skippedOrphanSessions = 0
        // Lot 22, tâche 14 — dernière synchro réussie, repère de l'arbitrage
        // automatique : on ne tranche seul que si UN SEUL appareil a bougé
        // depuis ce moment (décision 5).
        val lastSyncAt = syncAccountRepository.get()?.lastSyncAt ?: 0L
        // Lu une seule fois, et seulement si un instantané inchangé attend un livre absent.
        var localFileHashes: Set<String>? = null
        suspend fun anyNowInLibrary(hashes: Set<String>): Boolean {
            if (hashes.isEmpty()) return false
            val local = localFileHashes ?: publicationRepository.observeAll().first().mapTo(HashSet()) { it.fileHash }.also { localFileHashes = it }
            return hashes.any { it in local }
        }

        for (file in remoteFiles) {
            val version = file.modifiedAt to file.sizeBytes
            val merged = mergedRemoteVersions[file.name]
            if (merged != null && merged.version == version && !anyNowInLibrary(merged.missingFileHashes)) continue
            val bytes = syncProvider.download(file.name) ?: continue
            val payload = runCatching { backupJson.decodeFromString(BackupPayload.serializer(), bytes.decodeToString()) }.getOrNull() ?: continue
            val remoteDeviceId = file.name.removePrefix(SNAPSHOT_PREFIX).removeSuffix(SNAPSHOT_SUFFIX)
            val remoteDeviceLabel = fleetLabels[remoteDeviceId] ?: remoteDeviceId
            // Les livres de l'autre appareil n'ont pas nos identifiants : ils
            // sont retrouvés par l'empreinte de leur fichier (audit UX D57).
            val matcher = PublicationMatcher(payload, publicationRepository)

            // Métadonnées éditables (titre, auteurs, étiquettes, genres) : dernier écrit gagne sur la date d'édition,
            // sans feuille de conflit — la position de lecture, elle, reste arbitrée.
            applyRemoteMetadata(payload, matcher)
            applyRemoteTags(payload, matcher, publicationRepository)
            applyRemoteGenres(payload, matcher, publicationRepository)

            // Signets, annotations et notes libres : jamais de question posée. Un élément supprimé ne revient pas ;
            // un élément déjà connu prend la version la plus récente (audit UX D61).
            merger.merge(mergeState, payload, matcher)
            // Réglages/thèmes : dernier écrit gagne (REPLACE au niveau DAO).
            payload.pronunciationRules.forEach { pronunciationRuleRepository.save(it.toDomain()) }
            payload.customThemes.forEach { themeRepository.saveCustom(it.toDomain()) }

            // Lot 22, tâche 13 — sessions de lecture : union par identifiant.
            // Une session dont la publication est absente en local est IGNORÉE
            // et journalisée (décision 6), jamais insérée — insérer violerait
            // la clé étrangère CASCADE vers publications. Ne jamais conflater
            // ReadingSession (historique, N par livre) et ReadingState
            // (position, 1 par livre).
            payload.readingSessions.forEach { backup ->
                if (backup.id in localSessionIds) return@forEach
                val publicationId = matcher.localIdOf(backup.publicationId)
                if (publicationId == null) {
                    skippedOrphanSessions++
                    return@forEach
                }
                readingSessionRepository.insert(backup.toDomain().copy(publicationId = publicationId))
                localSessionIds += backup.id
            }

            // Position de lecture — jamais fusionnée à l'aveugle. Décision 5 :
            // arbitrage automatique seulement si un seul appareil a bougé
            // depuis la dernière synchro réussie ; sinon, choix explicite via
            // SyncConflictBottomSheet (file PendingConflictEntity).
            payload.readingStates.forEach { remoteBackup ->
                val publicationId = matcher.localIdOf(remoteBackup.publicationId) ?: return@forEach
                if (publicationId in pendingConflictPublicationIds) return@forEach
                val publication = publicationRepository.getById(publicationId) ?: return@forEach
                val remoteState = remoteBackup.toDomain().copy(publicationId = publicationId)
                val localState = readingStateRepository.get(publicationId)

                if (localState == null) {
                    readingStateRepository.save(remoteState)
                } else if (localState.locator != remoteState.locator) {
                    val localMoved = localState.lastReadAt > lastSyncAt
                    val remoteMoved = remoteState.lastReadAt > lastSyncAt
                    when {
                        // Seul le local a bougé : il fait foi, rien à changer.
                        localMoved && !remoteMoved -> Unit
                        // Seul le distant a bougé : on l'adopte sans demander.
                        !localMoved && remoteMoved -> readingStateRepository.save(remoteState)
                        // Les deux ont bougé (ou ni l'un ni l'autre) : conflit réel.
                        else -> {
                            conflictQueueRepository.enqueue(
                                PositionConflict(
                                    publicationId = publicationId,
                                    bookTitle = publication.title,
                                    local = ReadingPositionSnapshot(
                                        locator = localState.locator, deviceLabel = currentDeviceLabel, at = localState.lastReadAt,
                                        chapterIndex = localState.locator.chapterIndex, chapterCount = publication.chapterCount,
                                    ),
                                    remote = ReadingPositionSnapshot(
                                        locator = remoteState.locator, deviceLabel = remoteDeviceLabel, at = remoteState.lastReadAt,
                                        chapterIndex = remoteState.locator.chapterIndex, chapterCount = publication.chapterCount,
                                    ),
                                ),
                            )
                            pendingConflictPublicationIds += publicationId
                        }
                    }
                }
            }
            // Fusionné en entier : tant que ce fichier ne change pas et qu'aucun de ses livres absents
            // n'est importé, il n'est plus retéléchargé (audit UX D62).
            val missingFileHashes = payload.publications.filter { matcher.localIdOf(it.id) == null }.mapTo(HashSet()) { it.fileHash }
            mergedRemoteVersions[file.name] = MergedSnapshot(version, missingFileHashes)
        }

        // Les tombes assez anciennes ont eu le temps de se propager à tous les appareils.
        syncTombstoneRepository.purgeBefore(System.currentTimeMillis() - TOMBSTONE_RETENTION_MS)

        // Journalise les sessions orphelines ignorées — jamais silencieux
        // (décision 6), mais en un seul événement pour ne pas saturer le
        // journal d'une synchro à l'autre.
        if (skippedOrphanSessions > 0) {
            syncActivityLogRepository.appendEvent(
                SyncActivityEvent(
                    UUID.randomUUID().toString(),
                    SyncActivityEventType.SESSIONS_SKIPPED,
                    System.currentTimeMillis(),
                    count = skippedOrphanSessions,
                ),
            )
        }
    }

    /**
     * Applique le titre et les auteurs venus de l'autre appareil quand leur édition y est plus
     * récente qu'ici. La date distante est conservée telle quelle : c'est elle qui départagera
     * l'appareil d'en face au prochain échange, sans rebond.
     */
    private suspend fun applyRemoteMetadata(payload: BackupPayload, matcher: PublicationMatcher) {
        payload.publications.forEach { remote ->
            val remoteUpdatedAt = remote.metadataUpdatedAt ?: return@forEach
            val remoteTitle = remote.title?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            val localId = matcher.localIdOf(remote.id) ?: return@forEach
            val local = publicationRepository.getById(localId) ?: return@forEach
            val localUpdatedAt = local.metadataUpdatedAt
            if (localUpdatedAt == null || remoteUpdatedAt > localUpdatedAt) {
                publicationRepository.setMetadata(localId, remoteTitle, remote.authors, remoteUpdatedAt)
            }
        }
    }
}
