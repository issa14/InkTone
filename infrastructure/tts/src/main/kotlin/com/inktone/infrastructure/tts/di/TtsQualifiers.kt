package com.inktone.infrastructure.tts.di

import javax.inject.Qualifier

/** Adaptateur Palier 2 (Sherpa-ONNX, Tache 5.1) - qualifie pour permettre a FallbackTtsEngine (Tache 5.8) de distinguer les deux moteurs TtsEngine du graphe Hilt. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Palier2

/** Adaptateur Palier 1 (Android natif, Tache 3.1) - voir Palier2. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Palier1

/**
 * Qualifie l'adaptateur `TtsEngine` Edge TTS (cloud), `null` quand le module
 * `infrastructure/tts-edge` n'est pas embarqué (variante `play`, ADR-035).
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class EdgeEngine

/**
 * Qualifie la chaîne offline `FallbackTtsEngine` — pour que
 * `SelectiveTtsEngine` route vers elle quand `VoiceProfile.engine` n'est
 * pas `EDGE_TTS`, ou en repli après une erreur réseau Edge.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class OfflineTtsEngine
