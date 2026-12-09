package com.inktone.domain.usecase

import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.VoiceProfileRepository
import com.inktone.domain.repository.profileFor
import com.inktone.domain.service.VoiceModelDownloadScheduler
import com.inktone.domain.service.VoiceModelDownloadService
import com.inktone.domain.valueobject.ContentLanguage

/** Proposition de la voix naturelle de [language], faite une fois, avant la première narration. */
data class NaturalVoiceOffer(
    val language: ContentLanguage,
    /** Une voix que celle-ci remplace est encore sur le disque (ADR-031). */
    val replacesVoice: Boolean,
    val downloadMegabytes: Int,
) {
    init {
        require(downloadMegabytes > 0) { "Taille de téléchargement inconnue" }
    }
}

/** Poids annoncé du téléchargement : la voix seule (67 Mo) si l'alignement est déjà là, sinon avec lui. */
fun voiceDownloadMegabytes(alignmentInstalled: Boolean): Int = if (alignmentInstalled) 67 else 169

/**
 * Audit UX 2 : au premier « Écouter », la lectrice choisit entre la voix du téléphone, tout de
 * suite, et la voix naturelle à installer, plutôt que de découvrir la voix de repli sans
 * explication. Partagé par l'accueil et le Lecteur, les deux points de départ d'une narration.
 */
class NaturalVoiceOfferUseCase(
    private val preferencesRepository: PreferencesRepository,
    private val voiceProfileRepository: VoiceProfileRepository,
    private val voiceModels: VoiceModelDownloadService,
    private val downloadScheduler: VoiceModelDownloadScheduler,
) {
    /**
     * Proposition à faire avant de narrer un livre en [bookLanguage], ou `null` : déjà proposée,
     * voix installée, ou autre moteur choisi pour cette langue (un choix délibéré n'est pas relancé).
     */
    suspend fun offerFor(bookLanguage: ContentLanguage): NaturalVoiceOffer? {
        val preferences = preferencesRepository.get()
        val alreadyOffered = if (bookLanguage == ContentLanguage.ENGLISH) {
            preferences.hasPromptedEnglishVoiceDownload
        } else {
            preferences.hasPromptedVoiceDownload
        }
        if (alreadyOffered) return null
        if (voiceProfileRepository.profileFor(preferences, bookLanguage).engine != TtsEngineId.SHERPA_ONNX) return null
        if (voiceModels.isVoiceInstalled(bookLanguage)) return null
        return NaturalVoiceOffer(
            language = bookLanguage,
            replacesVoice = voiceModels.hasReplacedVoice(bookLanguage),
            downloadMegabytes = voiceDownloadMegabytes(voiceModels.isAlignmentInstalled()),
        )
    }

    /** Réponse de la lectrice : la proposition n'est plus faite ; [install] lance le téléchargement (Wi-Fi). */
    suspend fun answer(offer: NaturalVoiceOffer, install: Boolean) {
        preferencesRepository.update {
            if (offer.language == ContentLanguage.ENGLISH) {
                it.copy(hasPromptedEnglishVoiceDownload = true)
            } else {
                it.copy(hasPromptedVoiceDownload = true)
            }
        }
        if (install) downloadScheduler.start(offer.language)
    }
}
