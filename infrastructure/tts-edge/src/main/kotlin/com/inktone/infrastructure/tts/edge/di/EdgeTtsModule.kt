package com.inktone.infrastructure.tts.edge.di

import com.inktone.domain.service.EdgeServiceStatusSource
import com.inktone.domain.service.TtsEngine
import com.inktone.infrastructure.tts.edge.EdgeServiceStatusStore
import com.inktone.infrastructure.tts.edge.EdgeTtsEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/**
 * Branche Edge TTS sur la façade de `infrastructure/tts` sans que celle-ci en dépende :
 * le moteur rejoint l'ensemble des moteurs optionnels. Sans ce module (variante `play`,
 * ADR-035), la façade ne connaît que la chaîne hors ligne.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class EdgeTtsModule {
    @Binds
    @IntoSet
    abstract fun bindEdgeTtsEngine(impl: EdgeTtsEngine): TtsEngine

    @Binds
    @IntoSet
    abstract fun bindEdgeServiceStatusSource(impl: EdgeServiceStatusStore): EdgeServiceStatusSource
}
