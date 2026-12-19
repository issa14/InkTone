package com.inktone.core.testing.fake

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.service.VoiceDownloadProgress
import com.inktone.domain.service.VoiceModelDownloadService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class FakeVoiceModelDownloadService(
    private val progressSequence: List<VoiceDownloadProgress> = listOf(VoiceDownloadProgress.Complete),
    // Lot 20 — reflète l'installation réelle (isVoiceInstalled) ;
    // vrai par défaut pour ne pas casser les tests existants qui ne
    // testent pas l'état initial.
    private val installed: Boolean = true,
    private val replacedVoice: Boolean = false,
    private val alignmentInstalled: Boolean = installed,
) : VoiceModelDownloadService {
    override fun downloadVoiceModel(language: ContentLanguage): Flow<VoiceDownloadProgress> =
        flowOf(*progressSequence.toTypedArray())
    override fun installVoiceModel(language: ContentLanguage): Flow<VoiceDownloadProgress> =
        flowOf(VoiceDownloadProgress.Installing, VoiceDownloadProgress.Complete)
    override fun isVoiceInstalled(language: ContentLanguage): Boolean = installed
    override fun hasReplacedVoice(language: ContentLanguage): Boolean = replacedVoice
    override fun isAlignmentInstalled(): Boolean = alignmentInstalled
}
