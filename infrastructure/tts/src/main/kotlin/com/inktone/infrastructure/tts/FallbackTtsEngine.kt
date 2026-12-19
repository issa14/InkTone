package com.inktone.infrastructure.tts

import com.inktone.domain.valueobject.ContentLanguage
import android.util.Log
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.AudioSegment
import com.inktone.domain.service.PlaybackEvent
import com.inktone.domain.service.TtsCapabilities
import com.inktone.domain.service.TtsEngine
import com.inktone.infrastructure.tts.di.Palier1
import com.inktone.infrastructure.tts.di.Palier2
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repli automatique Palier 2 -> Palier 1 (Tâche 5.8, ADR-021) : si
 * `SherpaOnnxTtsEngine` échoue (modèle vocal absent/corrompu, échec JNI
 * natif), bascule vers `AndroidNativeTtsEngine` plutôt que de crasher ou
 * d'interrompre la lecture (Blueprint §8.12, jamais d'interruption
 * brutale). Une fois un échec observé, reste sur le Palier 1 pour les
 * phrases suivantes, jusqu'au prochain [warmUp] ou à la prochaine frontière de
 * narration ([onNarrationBoundary]) — cohérent avec la « détection au runtime »
 * déjà actée par ADR-021 : inutile de retenter le Palier 2 phrase par phrase si
 * le device/modèle ne le supporte pas. La frontière suffit à reprendre une voix
 * installée pendant que le lecteur restait ouvert.
 *
 * `capabilities`/`id` reflètent TOUJOURS le moteur réellement actif,
 * jamais figés à la construction — §8.9 ("un moteur ne fait jamais
 * semblant") s'applique aussi à ce wrapper : après un repli,
 * `wordTimestamps` redevient vrai (le Palier 1 les fournit réellement),
 * pas figé sur la valeur du Palier 2.
 *
 * Un profil dont le moteur est la voix système (`ANDROID_NATIVE`) va
 * directement au Palier 1, sans passer par le Palier 2 (audit UX D41) :
 * avant, le choix « Voix système » n'était pas respecté dès que la voix
 * neuronale était installée.
 */
@Singleton
class FallbackTtsEngine @Inject constructor(
    @Palier2 private val primary: TtsEngine,
    @Palier1 private val fallback: TtsEngine,
) : TtsEngine {

    @Volatile
    private var fallenBack = false

    // Dernière synthèse faite par le Palier 1 parce que le profil le
    // demandait (voix système choisie), et non par repli.
    @Volatile
    private var nativeRequested = false

    private val fallbackActive: Boolean
        get() = fallenBack || nativeRequested

    override val id: TtsEngineId
        get() = if (fallbackActive) fallback.id else primary.id

    override val capabilities: TtsCapabilities
        get() = if (fallbackActive) fallback.capabilities else primary.capabilities

    // Un segment de repli n'est jamais caché : la version est celle du moteur demandé.
    override fun synthesisVersion(voiceProfile: VoiceProfile): Int =
        if (voiceProfile.engine == TtsEngineId.ANDROID_NATIVE) {
            fallback.synthesisVersion(voiceProfile)
        } else {
            primary.synthesisVersion(voiceProfile)
        }

    override suspend fun synthesize(sentence: Sentence, voiceProfile: VoiceProfile): AudioSegment {
        if (voiceProfile.engine == TtsEngineId.ANDROID_NATIVE) {
            val segment = fallback.synthesize(sentence, voiceProfile)
            nativeRequested = true
            return segment
        }
        nativeRequested = false
        if (fallenBack) return fallback.synthesize(sentence, voiceProfile).substitutedBy(fallback.id)
        return try {
            primary.synthesize(sentence, voiceProfile)
        } catch (e: CancellationException) {
            // Audit v1.0.0 / Lot 20 (vérification device) : un timeout de
            // l'ordonnanceur (withTimeout sur la synthèse) annule la
            // coroutine — ce n'est PAS un échec du moteur. Avant ce fix,
            // l'exception de timeout était avalée ici et le moteur restait
            // définitivement sur le repli natif après UN seul dépassement
            // (init froid lent). Re-lancer : l'annulation reste une
            // annulation.
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Palier 2 (Sherpa-ONNX) a echoue, repli vers le Palier 1 (Android natif): ${e.message}", e)
            fallenBack = true
            fallback.synthesize(sentence, voiceProfile).substitutedBy(fallback.id)
        }
    }

    override fun observePlaybackEvents(): Flow<PlaybackEvent> =
        if (fallbackActive) fallback.observePlaybackEvents() else primary.observePlaybackEvents()

    /**
     * Lot 20 — préchauffe le Palier 2 (Sherpa charge ses modèles), no-op sinon.
     *
     * Rouvre aussi la porte du Palier 2. Appelé à chaque ouverture d'un livre
     * et à chaque narration lancée hors du Lecteur : le repli reste valable
     * pour toute la lecture en cours (jamais retenté phrase par phrase), mais
     * ne dure plus toute la vie du processus. Sans cela, un repli provoqué par
     * le modèle encore absent survivait à son téléchargement : la voix
     * système continuait de lire alors que les Réglages annonçaient
     * Sherpa-ONNX, jusqu'au redémarrage de l'application.
     */
    override fun warmUp(language: ContentLanguage) {
        fallenBack = false
        primary.warmUp(language)
        fallback.warmUp(language)
    }

    override fun onNarrationBoundary() {
        fallenBack = false
        primary.onNarrationBoundary()
        fallback.onNarrationBoundary()
    }

    private companion object {
        const val TAG = "FallbackTtsEngine"
    }
}
