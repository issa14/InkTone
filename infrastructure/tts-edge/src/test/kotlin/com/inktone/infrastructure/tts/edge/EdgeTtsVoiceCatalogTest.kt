package com.inktone.infrastructure.tts.edge

import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.availableVoicesFor
import com.inktone.domain.model.voiceLabel
import com.inktone.domain.valueobject.ContentLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Les deux listes de voix Edge (catalogue du sélecteur dans le domaine,
 * validation dans le client) sont maintenues à la main : ce test empêche
 * qu'une voix proposée à l'utilisateur soit remplacée sans bruit par la voix
 * par défaut à la synthèse, ou qu'elle s'affiche sous son nom technique.
 */
class EdgeTtsVoiceCatalogTest {

    @Test
    fun le_selecteur_et_le_client_proposent_les_memes_voix() {
        assertEquals(
            (
                availableVoicesFor(TtsEngineId.EDGE_TTS, ContentLanguage.FRENCH) +
                    availableVoicesFor(TtsEngineId.EDGE_TTS, ContentLanguage.ENGLISH)
                ).toSet(),
            EdgeTtsClient.VOICES.toSet(),
        )
    }

    @Test
    fun une_voix_anglaise_inconnue_retombe_sur_une_voix_anglaise() {
        assertEquals("en-US-AvaNeural", EdgeTtsClient.resolveVoice("en-US-JennyNeural"))
    }

    @Test
    fun le_ssml_declare_la_langue_de_la_voix() {
        assertTrue(EdgeTtsClient.buildSsml("x", "en-GB-SoniaNeural", 1.0f).contains("xml:lang=\"en-GB\""))
        assertTrue(EdgeTtsClient.buildSsml("x", "fr-CH-ArianeNeural", 1.0f).contains("xml:lang=\"fr-CH\""))
    }

    @Test
    fun la_voix_par_defaut_fait_partie_des_voix() {
        assertTrue(EdgeTtsClient.DEFAULT_VOICE in EdgeTtsClient.VOICES)
    }

    @Test
    fun chaque_voix_a_un_libelle_lisible() {
        EdgeTtsClient.VOICES.forEach { voice ->
            assertNotEquals("libellé manquant pour $voice", voice, voiceLabel(voice))
        }
    }

    @Test
    fun les_voix_ajoutees_sont_presentes() {
        listOf("fr-FR-DeniseNeural", "fr-FR-RemyMultilingualNeural", "fr-CH-ArianeNeural", "fr-BE-CharlineNeural")
            .forEach { assertTrue("$it absente", it in EdgeTtsClient.VOICES) }
    }

    @Test
    fun les_voix_multilingues_sont_proposees_en_francais_et_en_anglais() {
        val multilingual = listOf(
            "en-US-AvaMultilingualNeural",
            "en-US-AndrewMultilingualNeural",
            "en-US-EmmaMultilingualNeural",
            "en-AU-WilliamMultilingualNeural",
        )
        listOf(ContentLanguage.FRENCH, ContentLanguage.ENGLISH).forEach { language ->
            val voices = availableVoicesFor(TtsEngineId.EDGE_TTS, language)
            multilingual.forEach { assertTrue("$it absente en $language", it in voices) }
            assertEquals(voices.distinct(), voices)
        }
        multilingual.forEach { assertEquals(it, EdgeTtsClient.resolveVoice(it)) }
    }

    @Test
    fun les_voix_retirees_sont_redirigees_vers_la_voix_entendue() {
        listOf("fr-FR-VivienneNeural", "fr-FR-VivienneMultilingualNeural", "fr-FR-EloiseNeural", "fr-FR-YvetteNeural")
            .forEach { assertEquals(it, "fr-FR-DeniseNeural", EdgeTtsClient.resolveVoice(it)) }
        listOf("fr-FR-HenriNeural", "fr-FR-YvesNeural")
            .forEach { assertEquals(it, "fr-FR-RemyMultilingualNeural", EdgeTtsClient.resolveVoice(it)) }
    }

    @Test
    fun une_voix_inconnue_retombe_sur_la_voix_par_defaut() {
        assertEquals(EdgeTtsClient.DEFAULT_VOICE, EdgeTtsClient.resolveVoice("n-importe-quoi"))
        assertEquals("fr-CH-ArianeNeural", EdgeTtsClient.resolveVoice("fr-CH-ArianeNeural"))
    }
}
