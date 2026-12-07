package com.inktone.infrastructure.tts

import android.content.Context
import com.inktone.domain.service.VoiceDownloadProgress
import com.inktone.domain.service.VoiceModelDownloadService
import com.inktone.domain.valueobject.ContentLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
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
 * Progression **globale** (somme des octets des deux archives) ; chaque
 * modèle déjà prêt est sauté (reprise après interruption). L'état
 * « installée » n'est vrai que si les deux `isReady` le sont — jamais
 * avant.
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
        val voice = SherpaVoice.forLanguage(language)
        if (voice == null) {
            emit(VoiceDownloadProgress.Failed("Aucune voix neuronale pour cette langue."))
            return@flow
        }
        val voiceFiles = modelPaths.filesFor(voice)
        val voiceRemaining = if (voiceFiles.isReady) 0L else voice.archiveSize
        val ctcRemaining = if (ctcModelPaths.isReady) 0L else CTC_ARCHIVE_SIZE
        val total = voiceRemaining + ctcRemaining
        if (total == 0L) {
            deleteReplacedVoices(voice)
            emit(VoiceDownloadProgress.Complete)
            return@flow
        }
        var done = 0L

        if (voiceRemaining > 0L) {
            val ok = downloadAndExtract(
                url = voice.archiveUrl,
                sha256 = voice.archiveSha256,
                fileName = voice.archiveFileName,
                subDir = "voices",
                archiveSize = voice.archiveSize,
                targetDir = voiceFiles.dir,
                total = total,
                done = done,
            ) { newDone -> done = newDone }
            if (!ok) return@flow
        }

        if (ctcRemaining > 0L) {
            val ok = downloadAndExtract(
                url = CTC_ARCHIVE_URL,
                sha256 = CTC_ARCHIVE_SHA256,
                fileName = CTC_ARCHIVE_FILE_NAME,
                subDir = "models",
                archiveSize = CTC_ARCHIVE_SIZE,
                targetDir = ctcModelPaths.dir,
                total = total,
                done = done,
            ) { newDone -> done = newDone }
            if (!ok) return@flow
        }

        // Lot 20 — préchauffage : charge les deux modèles ONNX (TTS +
        // aligneur) hors du premier usage, pour tenir le budget §11.2.
        withContext(Dispatchers.IO) { ttsEngine.warmUp(language) }

        deleteReplacedVoices(voice)
        emit(VoiceDownloadProgress.Complete)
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

    /**
     * Télécharge, vérifie puis extrait une archive dans [targetDir].
     * Émet la progression (octets globaux) au fil du téléchargement.
     * @return faux (et une erreur `Failed` émise) en cas d'échec —
     *   jamais d'échec silencieux ni d'archive partielle conservée.
     */
    private suspend fun FlowCollector<VoiceDownloadProgress>.downloadAndExtract(
        url: String,
        sha256: String,
        fileName: String,
        subDir: String,
        archiveSize: Long,
        targetDir: File,
        total: Long,
        done: Long,
        onDoneUpdate: (Long) -> Unit,
    ): Boolean {
        var step = false
        voiceModelDownloader.downloadVoiceModel(url, sha256, fileName, subDir).collect { progress ->
            when (progress) {
                is DownloadProgress.InProgress ->
                    emit(VoiceDownloadProgress.InProgress(done + progress.bytesDownloaded, total))
                is DownloadProgress.Complete -> {
                    // L'archive vérifiée est déjà sur disque (chemin fourni
                    // par le téléchargeur) — extraction + suppression.
                    val extracted = try {
                        withContext(Dispatchers.IO) {
                            TarBz2Extractor.extractAtomically(progress.modelFile, targetDir, stripRoot = true)
                            // Posé en dernier : sans lui, l'installation n'est pas tenue pour complète (audit UX D71).
                            InstallMarker.write(targetDir, sha256)
                            progress.modelFile.delete()
                            true
                        }
                    } catch (e: Exception) {
                        emit(VoiceDownloadProgress.Failed("Extraction du modèle impossible : ${e.message}"))
                        false
                    }
                    if (!extracted) {
                        step = true
                        return@collect
                    }
                    val newDone = done + archiveSize
                    onDoneUpdate(newDone)
                    emit(VoiceDownloadProgress.InProgress(newDone, total))
                }
                is DownloadProgress.Failed -> {
                    emit(VoiceDownloadProgress.Failed(progress.message))
                    step = true
                }
                is DownloadProgress.VerificationFailed -> {
                    emit(VoiceDownloadProgress.Failed("Empreinte invalide (attendu ${progress.expectedHash})"))
                    step = true
                }
            }
        }
        return !step
    }

    private companion object {
        const val CTC_ARCHIVE_URL =
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-nemo-fast-conformer-ctc-be-de-en-es-fr-hr-it-pl-ru-uk-20k-int8.tar.bz2"
        const val CTC_ARCHIVE_SHA256 = CtcModelPaths.ARCHIVE_SHA256
        const val CTC_ARCHIVE_FILE_NAME = "sherpa-onnx-nemo-fast-conformer-ctc-be-de-en-es-fr-hr-it-pl-ru-uk-20k-int8.tar.bz2"
        const val CTC_ARCHIVE_SIZE = 102_261_698L
    }
}
