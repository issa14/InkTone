package com.inktone.core.testing.fake

import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.service.TtsCapabilities
import com.inktone.domain.service.TtsCapabilityCatalog

/**
 * Catalogue de test : seuls les moteurs de [pitchEngines] déclarent l'intonation, et seuls
 * ceux de [installedEngines] ont des capacités (Piper n'est pas embarqué, Edge pas dans `play`).
 */
class FakeTtsCapabilityCatalog(
    private val pitchEngines: Set<TtsEngineId> = setOf(TtsEngineId.ANDROID_NATIVE, TtsEngineId.EDGE_TTS),
    private val installedEngines: Set<TtsEngineId> = TtsEngineId.entries.toSet() - TtsEngineId.PIPER,
) : TtsCapabilityCatalog {

    override fun capabilitiesOf(engine: TtsEngineId): TtsCapabilities? = if (engine !in installedEngines) null else TtsCapabilities(
        offline = engine != TtsEngineId.EDGE_TTS, wordTimestamps = true, sentenceTimestamps = true,
        languages = listOf("fr"), streamingSynthesis = false, speedControl = true,
        pitchControl = engine in pitchEngines, modelSizeMb = 0, license = "test",
    )
}
