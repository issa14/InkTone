package com.inktone.feature.settings

import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.service.VoiceDownloadProgress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit UX 2 : les Réglages disent la voix qui lit, pas la préférence. */
class NaturalVoiceMissingTest {

    @Test
    fun voix_naturelle_choisie_sans_installation_est_signalee() {
        assertTrue(isNaturalVoiceMissing(TtsEngineId.SHERPA_ONNX, null))
        assertTrue(isNaturalVoiceMissing(TtsEngineId.SHERPA_ONNX, VoiceDownloadProgress.WaitingForUnmeteredNetwork))
        assertTrue(isNaturalVoiceMissing(TtsEngineId.SHERPA_ONNX, VoiceDownloadProgress.InProgress(10, 100)))
    }

    @Test
    fun voix_naturelle_installee_ou_autre_moteur_ne_sont_pas_signales() {
        assertFalse(isNaturalVoiceMissing(TtsEngineId.SHERPA_ONNX, VoiceDownloadProgress.Complete))
        assertFalse(isNaturalVoiceMissing(TtsEngineId.ANDROID_NATIVE, null))
        assertFalse(isNaturalVoiceMissing(TtsEngineId.EDGE_TTS, null))
    }
}
