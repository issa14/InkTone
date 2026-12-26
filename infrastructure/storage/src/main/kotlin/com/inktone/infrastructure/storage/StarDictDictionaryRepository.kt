package com.inktone.infrastructure.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.repository.DictionaryRepository
import com.inktone.infrastructure.storage.dictionary.DictionarySource
import com.inktone.infrastructure.storage.dictionary.StarDictLibrary
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton

/** Dictionnaires StarDict choisis par SAF, installés dans `filesDir/dictionaries`. */
@Singleton
class StarDictDictionaryRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : DictionaryRepository {

    private val library = StarDictLibrary(File(context.filesDir, "dictionaries"))
    private val mutex = Mutex()

    /** `null` tant que le dossier n'a pas été lu : rien au démarrage de l'app, seulement au premier abonné. */
    private val installed = MutableStateFlow<List<InstalledDictionary>?>(null)

    override fun observe(): Flow<List<InstalledDictionary>> = installed
        .onStart { if (installed.value == null) onLibrary { installed.value = installed() } }
        .filterNotNull()

    override suspend fun import(uris: List<String>): Result<List<InstalledDictionary>> = try {
        Result.success(onLibrary { import(uris.map(::sourceOf)).also { installed.value = installed() } })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

    override suspend fun delete(id: String) = onLibrary {
        delete(id)
        installed.value = installed()
    }

    override suspend fun lookup(forms: List<String>, language: String?): List<DictionaryEntry> = onLibrary { lookup(forms, language) }

    private suspend fun <T> onLibrary(action: StarDictLibrary.() -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { library.action() } }

    private fun sourceOf(uri: String): DictionarySource {
        val parsed = Uri.parse(uri)
        val name = context.contentResolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
            ?: parsed.lastPathSegment.orEmpty()
        return DictionarySource(name) { context.contentResolver.openInputStream(parsed) ?: throw FileNotFoundException(uri) }
    }
}
