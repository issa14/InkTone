package com.inktone.feature.library.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/**
 * Portée de coroutines à la durée du processus, pour les écritures qu'une sortie d'écran ne doit
 * pas annuler : `viewModelScope` est déjà fermé quand `onCleared()` s'exécute (même patron que
 * `feature/reader/.../di/ApplicationScope`).
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LibraryApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object LibraryApplicationScopeModule {
    @Provides
    @Singleton
    @LibraryApplicationScope
    fun provideLibraryApplicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
