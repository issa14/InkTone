package com.inktone.infrastructure.storage.di

import com.inktone.domain.repository.DictionaryRepository
import com.inktone.domain.repository.ImportedFontRepository
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.FolderScanner
import com.inktone.infrastructure.storage.ImportedFontStorageRepository
import com.inktone.infrastructure.storage.SafFileStorageService
import com.inktone.infrastructure.storage.SafFolderScanner
import com.inktone.infrastructure.storage.StarDictDictionaryRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class StorageModule {
    @Binds
    @Singleton
    abstract fun bindFileStorageService(impl: SafFileStorageService): FileStorageService

    @Binds
    @Singleton
    abstract fun bindImportedFontRepository(impl: ImportedFontStorageRepository): ImportedFontRepository

    @Binds
    @Singleton
    abstract fun bindFolderScanner(impl: SafFolderScanner): FolderScanner

    @Binds
    @Singleton
    abstract fun bindDictionaryRepository(impl: StarDictDictionaryRepository): DictionaryRepository
}
