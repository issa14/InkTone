package com.inktone.domain.service

import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.Sentence
import com.inktone.domain.model.TtsEngineId
import com.inktone.domain.model.VoiceProfile
import kotlinx.coroutines.flow.Flow

/**
 * Contrat commun à tout moteur TTS (Blueprint §8.3, ADR-004). Chaque
 * adaptateur (Sherpa-ONNX, Piper, Edge TTS) implémente cette interface
 * dans infrastructure/tts et déclare ses capacités RÉELLES via
 * [capabilities] — jamais de plus petit dénominateur commun (§2.6).
 */
interface TtsEngine {
    val id: TtsEngineId
    val capabilities: TtsCapabilities

    /**
     * Version de la sortie de synthèse — entre dans la clé du cache TTS
     * (Lot 22, Palier B). Tout changement du pipeline de synthèse qui
     * modifie l'audio produit (prosodie, phonémisation, modèle) DOIT
     * incrémenter cette valeur : un cache périmé servirait un surlignage
     * faux (ADR-021). Défaut `2` : les moteurs dont la sortie est stable
     * n'ont rien à surcharger. Passée de 1 à 2 pour purger les segments de
     * repli que l'ancien cache rangeait sous la voix demandée (audit UX D76).
     * Dépend de [voiceProfile] : une façade route vers le moteur qui synthétisera.
     */
    fun synthesisVersion(voiceProfile: VoiceProfile): Int = 2

    suspend fun synthesize(sentence: Sentence, voiceProfile: VoiceProfile): AudioSegment

    /** Événements de progression pendant la lecture d'un segment (§8.9). */
    fun observePlaybackEvents(): Flow<PlaybackEvent>

    /**
     * Lot 20 — préchauffage optionnel (chargement des modèles) hors du
     * premier appel à [synthesize]. No-op par défaut : seuls les moteurs
     * qui chargent des modèles lourds à la première synthèse (ex.
     * Sherpa-ONNX) le surchargent. À déclencher avant le premier usage
     * (ouverture du Reader, fin de téléchargement) pour ne pas payer
     * l'init froide au premier tap (budget §11.2).
     */
    fun warmUp(language: ContentLanguage = ContentLanguage.FRENCH) {}

    /**
     * Frontière de narration (lancement, saut, début de chapitre) : un moteur
     * qui s'est replié peut y retenter son moteur demandé. Entre deux
     * frontières, la voix ne change pas d'une phrase à l'autre. No-op par défaut.
     */
    fun onNarrationBoundary() {}
}

/**
 * Levée par un moteur en ligne qui n'a pas pu joindre son service (réseau), nouvelles
 * tentatives épuisées : l'appelant peut se replier sur la chaîne hors ligne (ADR-024).
 * Toute autre erreur est permanente et se propage telle quelle.
 */
class TtsEngineUnreachableException(cause: Throwable) : Exception(cause)

/**
 * Segment audio synthétisé. `wordTimestamps` est vide si
 * [TtsCapabilities.wordTimestamps] est faux pour ce moteur — jamais
 * simulé par interpolation de caractères (§8.9, ADR-013).
 *
 * Classe ordinaire (pas `data class`) : `audioData` est un ByteArray, et
 * l'égalité par défaut d'une data class sur un ByteArray compare des
 * références, pas du contenu — piège classique. `equals`/`hashCode` sont
 * donc écrits à la main avec `contentEquals`/`contentHashCode`.
 *
 * `sampleRate` est nécessaire pour toute lecture réelle du PCM brut —
 * ajout Tâche 3.8, absent depuis la Phase 1 car aucun code ne jouait
 * encore l'audio à ce moment-là. Hypothèse posée ici, à documenter si un
 * moteur futur la viole : PCM16 signé, mono. Si un moteur produit un
 * format différent (stéréo, flottant), cette classe devra être étendue
 * explicitement — jamais une supposition silencieuse côté lecteur.
 */
class AudioSegment(
    val audioData: ByteArray,
    val durationMs: Long,
    val wordTimestamps: List<WordTimestamp>,
    val sampleRate: Int,
    /**
     * Moteur qui a réellement synthétisé ce segment quand ce n'est pas celui du
     * profil demandé (repli Edge vers l'offline, Sherpa-ONNX vers la voix
     * système) ; `null` quand le moteur demandé a parlé. Un segment de repli ne
     * doit jamais être rangé dans le cache sous l'identité de la voix demandée
     * (audit UX D76). Hors de l'égalité : ce n'est pas du contenu audio.
     */
    val substitutedBy: TtsEngineId? = null,
) {
    /** Ce segment, marqué comme produit par [engine] à la place du moteur demandé. */
    fun substitutedBy(engine: TtsEngineId): AudioSegment =
        AudioSegment(audioData, durationMs, wordTimestamps, sampleRate, substitutedBy = engine)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is AudioSegment) return false
        return audioData.contentEquals(other.audioData) &&
            durationMs == other.durationMs &&
            wordTimestamps == other.wordTimestamps &&
            sampleRate == other.sampleRate
    }

    override fun hashCode(): Int {
        var result = audioData.contentHashCode()
        result = 31 * result + durationMs.hashCode()
        result = 31 * result + wordTimestamps.hashCode()
        result = 31 * result + sampleRate
        return result
    }
}

data class WordTimestamp(
    val word: String,
    val startMs: Long,
    val endMs: Long,
    val charOffset: Int,
)

sealed interface PlaybackEvent {
    data class SentenceStarted(val sentenceIndex: Int) : PlaybackEvent
    data class WordReached(val wordTimestamp: WordTimestamp) : PlaybackEvent
    data class SentenceCompleted(val sentenceIndex: Int) : PlaybackEvent
    data class Error(val message: String) : PlaybackEvent
}
