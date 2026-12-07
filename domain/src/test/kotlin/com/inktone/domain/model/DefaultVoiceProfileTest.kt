package com.inktone.domain.model

import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.domain.repository.profileFor
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DefaultVoiceProfileTest {

    /**
     * Audit UX D73 : sans profil enregistré, le Lecteur parlait avec la voix
     * système pendant que les Réglages affichaient le moteur des préférences.
     */
    @Test
    fun le_profil_par_defaut_suit_le_moteur_des_preferences() {
        val profile = VoiceProfile.defaultFor(UserPreferences(defaultTtsEngine = TtsEngineId.EDGE_TTS))

        assertEquals(TtsEngineId.EDGE_TTS, profile.engine)
        assertEquals(availableVoicesFor(TtsEngineId.EDGE_TTS).first(), profile.voice)
    }

    @Test
    fun sans_voix_anglaise_pour_ce_moteur_le_profil_anglais_par_defaut_est_la_voix_systeme() {
        val profile = VoiceProfile.defaultFor(UserPreferences(defaultTtsEngine = TtsEngineId.PIPER), ContentLanguage.ENGLISH)

        assertEquals(TtsEngineId.ANDROID_NATIVE, profile.engine)
        assertEquals("en-US", profile.language)
        assertFalse(profile.readsOtherLanguageThan("en-GB"))
    }

    @Test
    fun avec_edge_le_profil_anglais_par_defaut_est_une_voix_edge_anglaise() {
        val profile = VoiceProfile.defaultFor(UserPreferences(defaultTtsEngine = TtsEngineId.EDGE_TTS), ContentLanguage.ENGLISH)

        assertEquals(TtsEngineId.EDGE_TTS, profile.engine)
        assertEquals("en-US-AvaNeural", profile.voice)
    }

    @Test
    fun le_profil_anglais_par_defaut_ne_remplace_pas_le_profil_francais() {
        val preferences = UserPreferences()

        assertNotEquals(
            VoiceProfile.defaultFor(preferences, ContentLanguage.FRENCH).id,
            VoiceProfile.defaultFor(preferences, ContentLanguage.ENGLISH).id,
        )
    }

    @Test
    fun chaque_langue_lit_avec_son_profil_enregistre() = runTest {
        val repository = FakeVoiceProfileRepository()
        val french = VoiceProfile(id = "vp-fr", engine = TtsEngineId.EDGE_TTS, voice = "fr-FR-DeniseNeural", language = "fr-FR")
        val english = VoiceProfile(id = "vp-en", engine = TtsEngineId.ANDROID_NATIVE, voice = "en-default", language = "en-US", speed = 1.3f)
        repository.save(french)
        repository.save(english)
        val preferences = UserPreferences()
            .withVoiceProfileId(ContentLanguage.FRENCH, french.id)
            .withVoiceProfileId(ContentLanguage.ENGLISH, english.id)

        assertEquals(french, repository.profileFor(preferences, ContentLanguage.FRENCH))
        assertEquals(english, repository.profileFor(preferences, ContentLanguage.ENGLISH))
        assertEquals("vp-fr", preferences.activeVoiceProfileId)
    }
}
