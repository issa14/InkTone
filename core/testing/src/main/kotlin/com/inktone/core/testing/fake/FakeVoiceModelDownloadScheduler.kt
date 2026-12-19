package com.inktone.core.testing.fake

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.service.VoiceDownloadProgress
import com.inktone.domain.service.VoiceModelDownloadScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Planificateur de test : la progression est pilotée par le test, les commandes comptées. */
class FakeVoiceModelDownloadScheduler : VoiceModelDownloadScheduler {
    val progressFlow = MutableStateFlow<VoiceDownloadProgress?>(null)
    override fun progress(language: ContentLanguage): StateFlow<VoiceDownloadProgress?> = progressFlow

    var startCount = 0
        private set
    var cancelCount = 0
        private set
    var pauseCount = 0
        private set

    var lastLanguage: ContentLanguage? = null
        private set

    var lastAllowMetered: Boolean? = null
        private set

    override fun start(language: ContentLanguage, allowMetered: Boolean) {
        lastLanguage = language
        lastAllowMetered = allowMetered
        startCount++
    }

    override fun cancel(language: ContentLanguage) {
        cancelCount++
    }

    override fun pause(language: ContentLanguage) {
        pauseCount++
    }
}
