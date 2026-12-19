package com.inktone.infrastructure.tts

import com.inktone.domain.valueobject.ContentLanguage
import android.util.Log
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.EdgeServiceStatusSource
import com.inktone.domain.service.PlaybackEvent
import com.inktone.domain.service.TtsCapabilities
import com.inktone.domain.service.TtsEngine
import com.inktone.domain.service.TtsEngineUnreachableException
import com.inktone.infrastructure.tts.di.EdgeEngine
import com.inktone.infrastructure.tts.di.OfflineTtsEngine
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Façade de routage TTS (Lot 14, ADR-024) — additive, SANS refonte du tronc
 * offline. Route selon `VoiceProfile.engine` :
 *
 * - `EDGE_TTS` → adaptateur Edge (cloud). Les accrocs passagers sont absorbés
 *   par ses nouvelles tentatives. S'il reste injoignable
 *   ([TtsEngineUnreachableException]), la phrase et toutes les suivantes passent à la chaîne offline
 *   jusqu'à la prochaine [onNarrationBoundary] : la voix ne change jamais
 *   d'une phrase à l'autre, seulement à une frontière (lancement, saut,
 *   chapitre suivant).
 * - tout autre moteur (`SHERPA_ONNX`, `ANDROID_NATIVE`) → chaîne offline
 *   (`FallbackTtsEngine`, inchangée).
 *
 * Edge coupée à distance ([EdgeServiceStatusSource], ADR-024), ou absente de la
 * variante (`play`, ADR-035) : chaîne offline directe, sans tenter le réseau.
 *
 * Edge n'est **jamais** sélectionné implicitement (ADR-024, règle 1) ; le
 * repli ne va **jamais** de l'offline vers le cloud. Une erreur permanente
 * (non réseau) est remontée, jamais avalée en repli silencieux (décision 5).
 *
 * `id`/`capabilities` reflètent le moteur réellement actif lors du dernier
 * `synthesize()` (jamais figés — même discipline que `FallbackTtsEngine`).
 */
@Singleton
class SelectiveTtsEngine @Inject constructor(
    @EdgeEngine private val edgeEngine: TtsEngine?,
    @OfflineTtsEngine private val offlineEngine: TtsEngine,
    private val edgeStatus: EdgeServiceStatusSource,
) : TtsEngine {

    @Volatile
    private var edgeFailed = false

    @Volatile
    private var edgeActive = false

    override val id: TtsEngineId
        get() = if (edgeActive) TtsEngineId.EDGE_TTS else offlineEngine.id

    override val capabilities: TtsCapabilities
        get() = edgeEngine?.takeIf { edgeActive }?.capabilities ?: offlineEngine.capabilities

    override fun synthesisVersion(voiceProfile: VoiceProfile): Int =
        if (voiceProfile.engine == TtsEngineId.EDGE_TTS && edgeEngine != null) {
            edgeEngine.synthesisVersion(voiceProfile)
        } else {
            offlineEngine.synthesisVersion(voiceProfile)
        }

    override suspend fun synthesize(sentence: Sentence, voiceProfile: VoiceProfile): AudioSegment {
        val edge = edgeEngine?.takeIf {
            voiceProfile.engine == TtsEngineId.EDGE_TTS && !edgeFailed && edgeStatus.current().enabled
        }
        if (edge == null) {
            val segment = offlineEngine.synthesize(sentence, voiceProfile)
            edgeActive = false
            // Edge demandée, offline utilisée : segment de repli (audit UX D76).
            return if (voiceProfile.engine == TtsEngineId.EDGE_TTS) segment.asFallback(offlineEngine.id) else segment
        }
        return try {
            val segment = edge.synthesize(sentence, voiceProfile)
            edgeActive = true
            segment
        } catch (e: TtsEngineUnreachableException) {
            Log.w(TAG, "Edge TTS indisponible (réseau) — voix hors ligne jusqu'à la prochaine frontière de narration")
            edgeFailed = true
            val segment = offlineEngine.synthesize(sentence, voiceProfile)
            edgeActive = false
            segment.asFallback(offlineEngine.id)
        }
    }

    override fun observePlaybackEvents(): Flow<PlaybackEvent> =
        edgeEngine?.takeIf { edgeActive }?.observePlaybackEvents() ?: offlineEngine.observePlaybackEvents()

    /** Lot 20 — préchauffe la chaîne offline (Sherpa-ONNX charge ses modèles). */
    override fun warmUp(language: ContentLanguage) {
        offlineEngine.warmUp(language)
    }

    /** Redonne sa chance à Edge : seul point où la voix peut revenir au cloud. */
    override fun onNarrationBoundary() {
        edgeFailed = false
        offlineEngine.onNarrationBoundary()
    }

    /** Garde le marquage d'un repli déjà posé par la chaîne offline, sinon marque [engine]. */
    private fun AudioSegment.asFallback(engine: TtsEngineId): AudioSegment =
        if (substitutedBy != null) this else substitutedBy(engine)

    private companion object {
        const val TAG = "SelectiveTtsEngine"
    }
}
