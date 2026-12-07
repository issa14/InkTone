package com.inktone.feature.library.di

import android.content.Context
import com.inktone.feature.library.GenreNames
import com.inktone.feature.library.labelRes
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
object GenreNamesModule {
    // Ressources de l'application : elles suivent la langue choisie pour l'app (Android 13).
    @Provides
    fun provideGenreNames(@ApplicationContext context: Context): GenreNames =
        GenreNames { context.getString(it.labelRes) }
}
