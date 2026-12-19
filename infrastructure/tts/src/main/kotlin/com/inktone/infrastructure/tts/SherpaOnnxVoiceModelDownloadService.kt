package com.inktone.infrastructure.tts

import android.content.Context
import com.inktone.domain.service.VoiceDownloadProgress
import com.inktone.domain.service.VoiceModelDownloadService
import com.inktone.domain.valueobject.ContentLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implementation reelle de [VoiceModelDownloadService] (Tache 8.7) —
 * Lot 20 : installe **la voix et le modèle CTC** en une seule opération,
 * puis rend la chaîne réellement utilisable.
 *
 * Avant le Lot 20, cette classe téléchargeait l'archive `.tar.bz2` de la
 * voix sans jamais l'extraire (`SherpaOnnxModelPaths.isReady` toujours
 * faux) et n'affichait pas moins « Voix neuronale installée » —
 * AUDIT_CONSOLIDATION_V1.md B2. Désormais :
 *
 * 1. **Voix** de la langue demandée ([SherpaVoice] : siwis et kristin,
 *    ~67 Mo chacune) — téléchargée, SHA-256 vérifié, **extraite** dans son
 *    propre répertoire (`SherpaOnnxModelPaths.filesFor`). Les voix qu'elle
 *    remplace sont ensuite supprimées du disque (ADR-031 : upmc).
 * 2. **Modèle CTC** d'alignement forcé (`nemo-fast-conformer-ctc-...-20k`
 *    int8, ~102 Mo — même modèle que le prototype, doc l.703) —
 *    téléchargé, vérifié, extrait vers `CtcModelPaths.dir` (surlignage
 *    mot à mot réel).
 *
 * Deux temps : le téléchargement des archives (réseau), puis leur
 * installation (décompression, sans réseau), lancés par deux travaux
 * distincts pour qu'une coupure du Wi-Fi n'interrompe pas la seconde.
 * Progression **globale** du téléchargement (somme des octets des deux
 * archives) ; chaque modèle déjà prêt est sauté. L'état « installée »
 * n'est vrai que si les deux `isReady` le sont — jamais avant.
 *
 * URL/hash lus depuis l'API GitHub Releases (digest), jamais calculés à
 * la main sur un fichier téléchargé sans vérification indépendante.
 */
@Singleton
class SherpaOnnxVoiceModelDownloadService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val modelPaths: SherpaOnnxModelPaths,
    private val ctcModelPaths: CtcModelPaths,
    private val voiceModelDownloader: VoiceModelDownloader,
    // Lot 20 — préchauffage après installation : le premier usage TTS ne
    // paie pas le chargement froid des deux modèles ONNX (budget §11.2).
    private val ttsEngine: SherpaOnnxTtsEngine,
) : VoiceModelDownloadService {

    override fun downloadVoiceModel(language: ContentLanguage): Flow<VoiceDownloadProgress> = flow {
        val archives = missingArchives(language) ?: run {
            emit(VoiceDownloadProgress.Failed("Aucune voix neuronale pour cette langue."))
            return@flow
        }
        val total = archives.sumOf { it.size }
        var done = 0L
        for (archive in archives) {
            var failure: VoiceDownloadProgress.Failed? = null
            voiceModelDownloader.downloadVoiceModel(archive.url, archive.sha256, archive.fileName, archive.subDir)
                .collect { progress ->
                    when (progress) {
                        is DownloadProgress.InProgress ->
                            emit(VoiceDownloadProgress.InProgress(done + progress.bytesDownloaded, total))
                        is DownloadProgress.Complete -> Unit
                        is DownloadProgress.Failed -> failure = VoiceDownloadProgress.Failed(progress.message)
                        is DownloadProgress.VerificationFailed ->
                            failure = VoiceDownloadProgress.Failed("Empreinte invalide (attendu ${progress.expectedHash})")
                    }
                }
            failure?.let {
                emit(it)
                return@flow
            }
            done += archive.size
            emit(VoiceDownloadProgress.InProgress(done, total))
        }
        emit(VoiceDownloadProgress.Complete)
    }

    override fun installVoiceModel(language: ContentLanguage): Flow<VoiceDownloadProgress> = flow {
        val voice = SherpaVoice.forLanguage(language)
        val archives = missingArchives(language)
        if (voice == null || archives == null) {
            emit(VoiceDownloadProgress.Failed("Aucune voix neuronale pour cette langue."))
            return@flow
        }
        if (archives.isNotEmpty()) {
            emit(VoiceDownloadProgress.Installing)
            // Une installation annulée finit d'écrire son buffer avant de s'arrêter : la
            // suivante attend qu'elle ait rendu son dossier temporaire, jamais deux à la fois.
            val failure = installMutex.withLock {
                withContext(Dispatchers.IO) {
                    archives.firstNotNullOfOrNull { archive -> install(archive) }
                }
            }
            failure?.let {
                emit(it)
                return@flow
            }
            // Préchauffage : le premier usage TTS ne paie pas le chargement froid des modèles (budget §11.2).
            withContext(Dispatchers.IO) { ttsEngine.warmUp(language) }
        }
        deleteReplacedVoices(voice)
        emit(VoiceDownloadProgress.Complete)
    }

    override fun pausedDownload(language: ContentLanguage): VoiceDownloadProgress.Paused? {
        val archives = missingArchives(language).orEmpty()
        val received = archives.sumOf { voiceModelDownloader.downloadedBytes(it.fileName, it.subDir) }
        return if (received > 0L) VoiceDownloadProgress.Paused(received, archives.sumOf { it.size }) else null
    }

    override fun discardDownload(language: ContentLanguage) {
        missingArchives(language).orEmpty().forEach { voiceModelDownloader.discard(it.fileName, it.subDir) }
    }

    /** Archives à télécharger puis installer pour [language] ; `null` si aucune voix ne la lit. */
    private fun missingArchives(language: ContentLanguage): List<ModelArchive>? {
        val voice = SherpaVoice.forLanguage(language) ?: return null
        val voiceFiles = modelPaths.filesFor(voice)
        return listOfNotNull(
            ModelArchive(voice.archiveUrl, voice.archiveSha256, voice.archiveFileName, "voices", voice.archiveSize, voiceFiles.dir)
                .takeUnless { voiceFiles.isReady },
            ModelArchive(CTC_ARCHIVE_URL, CTC_ARCHIVE_SHA256, CTC_ARCHIVE_FILE_NAME, "models", CTC_ARCHIVE_SIZE, ctcModelPaths.dir)
                .takeUnless { ctcModelPaths.isReady },
        )
    }

    /** Extrait [archive] puis la supprime ; l'échec, jamais silencieux, est rendu à l'appelant. */
    private fun CoroutineScope.install(archive: ModelArchive): VoiceDownloadProgress.Failed? {
        val file = voiceModelDownloader.archiveFile(archive.fileName, archive.subDir)
        if (!file.exists()) return VoiceDownloadProgress.Failed("Archive du modèle absente : relancez le téléchargement.")
        return try {
            TarBz2Extractor.extractAtomically(file, archive.targetDir, stripRoot = true, checkCancelled = { ensureActive() })
            // Posé en dernier : sans lui, l'installation n'est pas tenue pour complète (audit UX D71).
            InstallMarker.write(archive.targetDir, archive.sha256)
            file.delete()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            VoiceDownloadProgress.Failed("Extraction du modèle impossible : ${e.message}")
        }
    }

    // Seulement une fois la nouvelle voix prête : avant, l'ancienne reste le seul repère
    // de la proposition de remplacement.
    private suspend fun deleteReplacedVoices(voice: SherpaVoice) = withContext(Dispatchers.IO) {
        modelPaths.replacedDirsOf(voice).forEach { it.deleteRecursively() }
    }

    override fun hasReplacedVoice(language: ContentLanguage): Boolean {
        val voice = SherpaVoice.forLanguage(language) ?: return false
        return !modelPaths.filesFor(voice).isReady && modelPaths.replacedDirsOf(voice).any { it.exists() }
    }

    override fun isAlignmentInstalled(): Boolean = ctcModelPaths.isReady

    override fun isVoiceInstalled(language: ContentLanguage): Boolean {
        val voice = SherpaVoice.forLanguage(language) ?: return false
        return modelPaths.filesFor(voice).isReady && ctcModelPaths.isReady
    }

    private class ModelArchive(
        val url: String,
        val sha256: String,
        val fileName: String,
        val subDir: String,
        val size: Long,
        val targetDir: File,
    )

    private val installMutex = Mutex()

    private companion object {
        const val CTC_ARCHIVE_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-fast-conformer-ctc-be-de-en-es-fr-hr-it-pl-ru-uk-20k-int8.tar.bz2"
        const val CTC_ARCHIVE_SHA256 = CtcModelPaths.ARCHIVE_SHA256
        const val CTC_ARCHIVE_FILE_NAME = "sherpa-onnx-nemo-fast-conformer-ctc-be-de-en-es-fr-hr-it-pl-ru-uk-20k-int8.tar.bz2"
        const val CTC_ARCHIVE_SIZE = 102_261_698L
    }
}
