package com.inktone.feature.reader

import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.valueobject.ContentLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceDownloadProposalTest {

    private val frenchAlreadyProposed = UserPreferences(hasPromptedVoiceDownload = true)

    @Test
    fun un_livre_anglais_lu_par_la_voix_naturelle_propose_la_voix_anglaise_une_fois() {
        assertEquals(
            ContentLanguage.ENGLISH,
            voiceDownloadToPropose(frenchAlreadyProposed, ContentLanguage.ENGLISH, TtsEngineId.SHERPA_ONNX),
        )
        assertNull(
            voiceDownloadToPropose(
                frenchAlreadyProposed.copy(hasPromptedEnglishVoiceDownload = true),
                ContentLanguage.ENGLISH,
                TtsEngineId.SHERPA_ONNX,
            ),
        )
    }

    @Test
    fun un_livre_anglais_lu_par_choix_avec_une_autre_voix_ne_propose_rien() {
        assertNull(voiceDownloadToPropose(UserPreferences(), ContentLanguage.ENGLISH, TtsEngineId.ANDROID_NATIVE))
    }

    @Test
    fun un_livre_francais_garde_sa_proposition_d_origine() {
        assertEquals(ContentLanguage.FRENCH, voiceDownloadToPropose(UserPreferences(), ContentLanguage.FRENCH, TtsEngineId.SHERPA_ONNX))
        assertNull(voiceDownloadToPropose(frenchAlreadyProposed, ContentLanguage.FRENCH, TtsEngineId.SHERPA_ONNX))
    }
}
