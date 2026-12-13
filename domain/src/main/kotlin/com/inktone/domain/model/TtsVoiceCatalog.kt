package com.inktone.domain.model

import com.inktone.domain.valueobject.ContentLanguage

/**
 * Catalogue des voix disponibles par moteur (Lot 14, Lot 20). Source de
 * vérité du DOMAINE pour le sélecteur de voix ; l'infrastructure valide à
 * la synthèse (ex. `EdgeTtsClient` retombe sur sa voix par défaut si une
 * valeur invalide est transmise ; `SherpaOnnxTtsEngine` résout le sid
 * depuis la voix). À ne pas confondre avec `VoiceProfile` : un profil =
 * un moteur + une voix + vitesse/intonation, alors que ce catalogue ne
 * décrit que la liste des voix d'un moteur.
 *
 * Sherpa-ONNX : une voix Piper par langue, un seul locuteur chacune —
 * `siwis` en français (ADR-031), `kristin` en anglais (ADR-030).
 */
fun availableVoicesFor(
    engine: TtsEngineId,
    language: ContentLanguage = ContentLanguage.FRENCH,
): List<String> = if (language == ContentLanguage.FRENCH) frenchVoicesFor(engine) else when (engine) {
    // La voix système lit toute langue installée sur l'appareil (withBookLanguage).
    TtsEngineId.ANDROID_NATIVE -> listOf("${language.code}-default")
    TtsEngineId.EDGE_TTS -> if (language == ContentLanguage.ENGLISH) EDGE_ENGLISH_VOICES else emptyList()
    // Voix Piper kristin, un seul locuteur (ADR-030).
    TtsEngineId.SHERPA_ONNX -> if (language == ContentLanguage.ENGLISH) listOf("kristin") else emptyList()
    else -> emptyList()
}

// Lisent aussi le français, frontières de mots comprises (écoute et mesure du 2026-12-13) ;
// distinctes de leur homonyme monolingue à l'écoute.
private val EDGE_MULTILINGUAL_VOICES = listOf(
    "en-US-AvaMultilingualNeural",
    "en-US-AndrewMultilingualNeural",
    "en-US-EmmaMultilingualNeural",
    "en-AU-WilliamMultilingualNeural",
)

// Toutes distinctes à l'écoute du point d'accès, contrairement aux voix France (mesure du 2026-12-07).
private val EDGE_ENGLISH_VOICES = listOf(
    "en-US-AvaNeural",
    "en-US-AndrewNeural",
    "en-GB-SoniaNeural",
    "en-GB-RyanNeural",
) + EDGE_MULTILINGUAL_VOICES

private fun frenchVoicesFor(engine: TtsEngineId): List<String> = when (engine) {
    TtsEngineId.SHERPA_ONNX -> listOf("siwis")
    TtsEngineId.ANDROID_NATIVE -> listOf("fr-fr-default")
    // Le point d'accès Edge ne rend plus, pour la France, que Denise et Rémy (décembre 2026) :
    // Vivienne et Henri y sont lus par ces deux voix, alors que le navigateur Edge les distingue.
    TtsEngineId.EDGE_TTS -> listOf(
        "fr-FR-DeniseNeural",
        "fr-FR-RemyMultilingualNeural",
        "fr-CH-ArianeNeural",
        "fr-BE-CharlineNeural",
    ) + EDGE_MULTILINGUAL_VOICES
    TtsEngineId.PIPER -> emptyList()
}

/** Vrai pour la voix par défaut du téléphone : son nom se traduit, l'écran le choisit. */
fun isSystemVoice(voice: String): Boolean = voice == "fr-fr-default" || voice == "en-default"

/** Libellé lisible d'une voix technique (jamais le nom brut — K12). */
fun voiceLabel(voice: String): String = when (voice) {
    "fr-FR-DeniseNeural" -> "Denise (FR)"
    "fr-FR-RemyMultilingualNeural" -> "Rémy (FR)"
    "fr-CH-ArianeNeural" -> "Ariane (CH)"
    "fr-BE-CharlineNeural" -> "Charline (BE)"
    "en-US-AvaNeural" -> "Ava (US)"
    "en-US-AndrewNeural" -> "Andrew (US)"
    "en-GB-SoniaNeural" -> "Sonia (GB)"
    "en-GB-RyanNeural" -> "Ryan (GB)"
    "en-US-AvaMultilingualNeural" -> "Ava Multilingual (US)"
    "en-US-AndrewMultilingualNeural" -> "Andrew Multilingual (US)"
    "en-US-EmmaMultilingualNeural" -> "Emma Multilingual (US)"
    "en-AU-WilliamMultilingualNeural" -> "William Multilingual (AU)"
    "siwis" -> "Siwis (FR)"
    "kristin" -> "Kristin (US)"
    "fr-fr-default", "en-default" -> "Voix système"
    else -> voice
}

/** Voix proposée par défaut pour [engine] en [language] : la première de son catalogue. */
fun defaultVoiceFor(engine: TtsEngineId, language: ContentLanguage = ContentLanguage.FRENCH): String =
    availableVoicesFor(engine, language).firstOrNull() ?: "default"
