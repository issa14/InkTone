package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakeVoiceModelDownloadScheduler
import com.inktone.core.testing.fake.FakeVoiceModelDownloadService
import com.inktone.core.testing.fake.FakeVoiceProfileRepository
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NaturalVoiceOfferUseCaseTest {

    private val preferences = FakePreferencesRepository()
    private val scheduler = FakeVoiceModelDownloadScheduler()

    private fun useCase(installed: Boolean = false, alignmentInstalled: Boolean = false) = NaturalVoiceOfferUseCase(
        preferences,
        FakeVoiceProfileRepository(),
        FakeVoiceModelDownloadService(installed = installed, alignmentInstalled = alignmentInstalled),
        scheduler,
    )

    @Test
    fun propose_la_voix_naturelle_absente_avec_son_poids() = runTest {
        val offer = useCase().offerFor(ContentLanguage.FRENCH)

        assertEquals(NaturalVoiceOffer(ContentLanguage.FRENCH, replacesVoice = false, downloadMegabytes = 169), offer)
        assertEquals(67, useCase(alignmentInstalled = true).offerFor(ContentLanguage.FRENCH)?.downloadMegabytes)
    }

    @Test
    fun ne_propose_rien_si_la_voix_est_installee() = runTest {
        assertNull(useCase(installed = true).offerFor(ContentLanguage.FRENCH))
    }

    @Test
    fun ne_propose_rien_si_la_voix_du_telephone_est_choisie() = runTest {
        preferences.update { it.copy(defaultTtsEngine = TtsEngineId.ANDROID_NATIVE) }

        assertNull(useCase().offerFor(ContentLanguage.FRENCH))
    }

    @Test
    fun une_reponse_clot_la_proposition_de_sa_langue_seulement() = runTest {
        val useCase = useCase()
        val french = useCase.offerFor(ContentLanguage.FRENCH)!!

        useCase.answer(french, install = false)

        assertNull(useCase.offerFor(ContentLanguage.FRENCH))
        assertEquals(ContentLanguage.ENGLISH, useCase.offerFor(ContentLanguage.ENGLISH)?.language)
        assertEquals(0, scheduler.startCount)
    }

    @Test
    fun installer_lance_le_telechargement_en_attente_du_wifi() = runTest {
        val useCase = useCase()

        useCase.answer(useCase.offerFor(ContentLanguage.ENGLISH)!!, install = true)

        assertEquals(1, scheduler.startCount)
        assertEquals(ContentLanguage.ENGLISH, scheduler.lastLanguage)
        assertEquals(false, scheduler.lastAllowMetered)
    }
}
