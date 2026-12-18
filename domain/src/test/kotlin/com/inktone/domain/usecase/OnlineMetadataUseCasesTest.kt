package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakeFileStorageService
import com.inktone.core.testing.fake.FakePreferencesRepository
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.model.MetadataQuery
import com.inktone.domain.model.OnlineMetadata
import com.inktone.domain.model.OnlineMetadataLookup
import com.inktone.domain.model.OnlineMetadataSelection
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.ChosenCoverStore
import com.inktone.domain.service.OnlineMetadataSource
import com.inktone.domain.service.RemoteImageDownloader
import com.inktone.domain.service.StoredCover
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OnlineMetadataUseCasesTest {

    private val repository = FakePublicationRepository()
    private val preferences = FakePreferencesRepository()
    private val queries = mutableListOf<MetadataQuery>()
    private val found = OnlineMetadata("L'Étranger", listOf("Albert Camus"), "Résumé", listOf("Fiction"), "https://covers/1.jpg")
    private val source = OnlineMetadataSource { query -> queries += query; OnlineMetadataLookup.Found(found) }
    private val find = FindOnlineMetadataUseCase(repository, preferences, source)

    private val downloader = object : RemoteImageDownloader {
        var image: String? = "file://cache/cover.jpg"
        val discarded = mutableListOf<String>()
        override suspend fun download(url: String) = image
        override suspend fun discard(localUri: String) { discarded += localUri }
    }
    private val chooseCover = ChooseCoverUseCase(
        repository,
        ChosenCoverStore { _, _ -> StoredCover("${FakeFileStorageService.APP_PREFIX}choisie.jpg", 0.66f) },
        FakePublicationParser(),
        FakeFileStorageService(),
    )
    private val apply = ApplyOnlineMetadataUseCase(repository, downloader, chooseCover)

    private suspend fun book() = repository.getById("a")!!

    @Before
    fun setUp() = runTest {
        repository.insert(
            Publication(
                id = "a", title = "L'Étranger", authors = listOf("Albert Camus", "Préfacier"), language = "fr",
                description = "Ancien", subjects = listOf("Roman"),
                format = PublicationFormat.EPUB, fileUri = "content://a", fileHash = "hash", fileSize = 1L,
                chapterCount = 1, importDate = 0L,
            ),
        )
    }

    @Test
    fun reglage_coupe_rien_ne_part() = runTest {
        assertEquals(OnlineMetadataLookup.Disabled, find("a"))
        assertTrue(queries.isEmpty())
    }

    @Test
    fun seuls_titre_premier_auteur_et_langue_partent() = runTest {
        preferences.update { it.copy(onlineMetadataEnabled = true) }

        assertEquals(OnlineMetadataLookup.Found(found), find("a"))

        assertEquals(listOf(MetadataQuery("L'Étranger", "Albert Camus", "fr")), queries)
    }

    @Test
    fun appliquer_ne_change_que_les_champs_gardes() = runTest {
        assertTrue(apply("a", OnlineMetadataSelection(description = "Résumé trouvé")))

        assertEquals("Résumé trouvé", book().description)
        assertEquals(listOf("Roman"), book().subjects)
        assertFalse(book().hasChosenCover)
    }

    @Test
    fun la_couverture_trouvee_devient_une_couverture_choisie() = runTest {
        assertTrue(apply("a", OnlineMetadataSelection(subjects = listOf("Fiction"), coverUrl = "https://covers/1.jpg")))

        assertEquals(listOf("Fiction"), book().subjects)
        assertTrue(book().hasChosenCover)
        assertEquals(listOf("file://cache/cover.jpg"), downloader.discarded)
    }

    @Test
    fun un_telechargement_echoue_garde_les_autres_champs() = runTest {
        downloader.image = null

        assertFalse(apply("a", OnlineMetadataSelection(description = "Résumé trouvé", coverUrl = "https://covers/1.jpg")))

        assertEquals("Résumé trouvé", book().description)
        assertFalse(book().hasChosenCover)
        assertNull(book().coverUri)
    }
}
