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
interface VoiceModelDownloadService {
    /** Télécharge et installe la voix neuronale de [language] et le modèle d'alignement. */
    fun downloadVoiceModel(language: ContentLanguage = ContentLanguage.FRENCH): Flow<VoiceDownloadProgress>

    /**
     * Lot 20 — vrai si la voix neuronale de [language] est **réellement installée et
     * exploitable** (modèles TTS + alignement CTC présents et prêts).
     * Source de vérité pour l'UI au retour sur l'écran : l'état de
     * téléchargement est en mémoire (perdu à la navigation), l'installation
     * sur disque, non.
     */
    fun isVoiceInstalled(language: ContentLanguage = ContentLanguage.FRENCH): Boolean
}

sealed interface VoiceDownloadProgress {
    data class InProgress(val bytesDownloaded: Long, val totalBytes: Long) : VoiceDownloadProgress
    data object Complete : VoiceDownloadProgress
    data class Failed(val message: String) : VoiceDownloadProgress
}
