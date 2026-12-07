package com.inktone.infrastructure.tts

import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.availableVoicesFor
import com.inktone.domain.valueobject.ContentLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class SherpaVoiceTest {

    @Test
    fun chaque_voix_du_selecteur_a_son_modele_et_son_locuteur() {
        assertEquals(0, SherpaVoice.of("jessica").sidOf("jessica"))
        assertEquals(1, SherpaVoice.of("pierre").sidOf("pierre"))
        assertEquals(SherpaVoice.ENGLISH_KRISTIN, SherpaVoice.of("kristin"))
        ContentLanguage.SUPPORTED.forEach { language ->
            availableVoicesFor(TtsEngineId.SHERPA_ONNX, language).forEach { voice ->
                assertEquals(voice, language, SherpaVoice.of(voice).language)
            }
        }
    }

    @Test
    fun une_voix_inconnue_est_lue_par_le_modele_francais() {
        assertEquals(SherpaVoice.FRENCH_UPMC, SherpaVoice.of("default"))
        assertEquals(0, SherpaVoice.FRENCH_UPMC.sidOf("inconnue"))
    }

    @Test
    fun chaque_langue_prise_en_charge_a_sa_voix_dans_son_propre_dossier() {
        val voices = ContentLanguage.SUPPORTED.map { SherpaVoice.forLanguage(it)!! }
        assertEquals(voices.size, voices.map { it.dirName }.distinct().size)
    }
}
