package com.inktone.infrastructure.tts

import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.availableVoicesFor
import com.inktone.domain.valueobject.ContentLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class SherpaVoiceTest {

    @Test
    fun chaque_voix_du_selecteur_a_son_modele_et_son_locuteur() {
        assertEquals(SherpaVoice.FRENCH_SIWIS, SherpaVoice.of("siwis"))
        assertEquals(0, SherpaVoice.FRENCH_SIWIS.sidOf("siwis"))
        assertEquals(SherpaVoice.ENGLISH_KRISTIN, SherpaVoice.of("kristin"))
        ContentLanguage.SUPPORTED.forEach { language ->
            availableVoicesFor(TtsEngineId.SHERPA_ONNX, language).forEach { voice ->
                assertEquals(voice, language, SherpaVoice.of(voice).language)
            }
        }
    }

    @Test
    fun une_voix_inconnue_est_lue_par_le_modele_francais() {
        assertEquals(SherpaVoice.FRENCH_SIWIS, SherpaVoice.of("default"))
        assertEquals(0, SherpaVoice.FRENCH_SIWIS.sidOf("inconnue"))
    }

    // Un profil resté sur une voix d'upmc est lu par siwis, jamais refusé (ADR-031).
    @Test
    fun les_anciennes_voix_upmc_sont_lues_par_siwis() {
        assertEquals(SherpaVoice.FRENCH_SIWIS, SherpaVoice.of("pierre"))
        assertEquals(0, SherpaVoice.FRENCH_SIWIS.sidOf("pierre"))
    }

    @Test
    fun siwis_remplace_le_dossier_d_upmc_sans_le_reutiliser() {
        assertEquals(listOf("vits-piper-fr_FR-upmc-medium"), SherpaVoice.FRENCH_SIWIS.replacedDirNames)
        SherpaVoice.entries.forEach { voice ->
            SherpaVoice.entries.forEach { other -> assertEquals(false, voice.dirName in other.replacedDirNames) }
        }
    }

    @Test
    fun chaque_archive_est_nommee_d_apres_son_dossier() {
        SherpaVoice.entries.forEach { assertEquals(true, it.archiveUrl.endsWith("/${it.archiveFileName}")) }
    }

    @Test
    fun chaque_langue_prise_en_charge_a_sa_voix_dans_son_propre_dossier() {
        val voices = ContentLanguage.SUPPORTED.map { SherpaVoice.forLanguage(it)!! }
        assertEquals(voices.size, voices.map { it.dirName }.distinct().size)
    }
}
