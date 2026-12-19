package com.inktone.infrastructure.tts.edge.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

/**
 * Qualifie l'`OkHttpClient` dédié à Edge TTS (WebSocket Bing) — distinct de
 * celui de `SyncNetworkModule` (Lot 11) pour des timeouts propres à la
 * synthèse, et pour éviter un conflit de binding Hilt sur `OkHttpClient`
 * non qualifié (même raison que `@OpdsClient`, Lot 13).
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class EdgeTts

/**
 * Fournit l'`OkHttpClient` dédié à Edge TTS (Lot 14). Séparé de
 * `SyncNetworkModule` (Lot 11) et `OpdsNetworkModule` (Lot 13) : timeouts
 * propres à la synthèse (connexion 5 s, lecture 15 s, sous le délai par tentative d'`EdgeTtsClient` — une synthèse
 * phrase par phrase est courte), et qualifié par `@EdgeTts` pour éviter
 * un conflit de binding Hilt sur `OkHttpClient` non qualifié.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class EdgeNetworkModule {
    companion object {
        @Provides
        @Singleton
        @EdgeTts
        fun provideEdgeTtsOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
