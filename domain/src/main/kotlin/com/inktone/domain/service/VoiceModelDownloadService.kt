package com.inktone.domain.service

import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.flow.Flow

/**
 * Abstraction domaine du telechargement de voix (Tache 8.7, ADR-018) —
 * `VoiceModelDownloader` (Tache 5.6, infrastructure/tts) est deja fait et
 * teste mais n'a jamais ete cable a une UI. `feature/onboarding` n'a pas
 * le droit de dependre de `infrastructure/tts` directement (Blueprint
 * §12.4, matrice de dependances) — cette interface est le point de
 * passage.
 */
interface VoiceModelDownloadService : ReplacedVoiceSource {
    /**
     * Télécharge, sans les installer, les archives vérifiées de la voix neuronale de
     * [language] et du modèle d'alignement qui manquent. Émet `Complete` une fois les
     * archives sur le disque.
     */
    fun downloadVoiceModel(language: ContentLanguage = ContentLanguage.FRENCH): Flow<VoiceDownloadProgress>

    /**
     * Installe les archives téléchargées par [downloadVoiceModel], sans réseau : une coupure
     * du Wi-Fi n'interrompt plus une décompression de plusieurs minutes. Annulable ; une
     * installation annulée ne laisse rien de partiel. Émet `Installing` puis `Complete`.
     */
    fun installVoiceModel(language: ContentLanguage = ContentLanguage.FRENCH): Flow<VoiceDownloadProgress>

    /** Téléchargement de [language] arrêté avec des octets déjà reçus, que la reprise garde ; `null` sinon. */
    fun pausedDownload(language: ContentLanguage = ContentLanguage.FRENCH): VoiceDownloadProgress.Paused?

    /** Efface les octets reçus pour [language] : après une annulation, tout repart de zéro. */
    fun discardDownload(language: ContentLanguage = ContentLanguage.FRENCH)

    /**
     * Lot 20 — vrai si la voix neuronale de [language] est **réellement installée et
     * exploitable** (modèles TTS + alignement CTC présents et prêts).
     * Source de vérité pour l'UI au retour sur l'écran : l'état de
     * téléchargement est en mémoire (perdu à la navigation), l'installation
     * sur disque, non.
     */
    fun isVoiceInstalled(language: ContentLanguage = ContentLanguage.FRENCH): Boolean

    /** Vrai si le modèle d'alignement, commun à toutes les voix, est prêt : il n'est plus à télécharger. */
    fun isAlignmentInstalled(): Boolean
}

/**
 * ADR-031 — vrai si une voix que la voix actuelle de [language] remplace est encore
 * sur le disque, alors que la voix actuelle n'est pas installée : la proposition de
 * téléchargement annonce alors un changement de voix, pas une nouveauté.
 */
fun interface ReplacedVoiceSource {
    fun hasReplacedVoice(language: ContentLanguage): Boolean
}

sealed interface VoiceDownloadProgress {
    /** Téléchargement accepté, en attente d'un réseau non facturé (Wi-Fi) ; état de l'ordonnanceur seulement. */
    data object WaitingForUnmeteredNetwork : VoiceDownloadProgress
    data class InProgress(val bytesDownloaded: Long, val totalBytes: Long) : VoiceDownloadProgress
    /** Arrêté par la lectrice ; la reprise repart de [bytesDownloaded]. */
    data class Paused(val bytesDownloaded: Long, val totalBytes: Long) : VoiceDownloadProgress
    /** Archives téléchargées, décompression en cours : plusieurs minutes, sans progression mesurable. */
    data object Installing : VoiceDownloadProgress
    data object Complete : VoiceDownloadProgress
    data class Failed(val message: String) : VoiceDownloadProgress
}
