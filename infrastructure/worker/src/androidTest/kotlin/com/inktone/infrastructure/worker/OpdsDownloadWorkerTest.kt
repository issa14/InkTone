package com.inktone.infrastructure.worker

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.inktone.core.testing.fake.FakeChapterParser
import com.inktone.core.testing.fake.FakeFileStorageService
import com.inktone.core.testing.fake.FakeOpdsDownloadObserver
import com.inktone.core.testing.fake.FakeOpdsHttpClient
import com.inktone.core.testing.fake.FakePublicationParser
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.core.testing.fake.FakeSearchService
import com.inktone.core.testing.fake.FakeSeriesRecomputeScheduler
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.OpdsDownloadFailure
import com.inktone.domain.service.OpdsDownloadObserver
import com.inktone.domain.service.OpdsDownloadResult
import com.inktone.domain.service.OpdsFailureReason
import com.inktone.domain.service.OpdsHttpClient
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationMetadata
import com.inktone.domain.service.WebDownloadContext
import com.inktone.domain.usecase.ImportPublicationUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Lot 13, tâche 13.3.5 — succès et échec réseau du téléchargement OPDS (le pipeline d'import réel, pas mocké). */
@RunWith(AndroidJUnit4::class)
class OpdsDownloadWorkerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun workerFactory(
        httpClient: OpdsHttpClient,
        importPublication: ImportPublicationUseCase,
        observer: OpdsDownloadObserver,
        seriesRecomputeScheduler: FakeSeriesRecomputeScheduler,
    ) = object : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker = OpdsDownloadWorker(
            appContext, workerParameters, httpClient, importPublication, seriesRecomputeScheduler, observer,
        )
    }

    private fun importUseCase(
        publications: FakePublicationRepository = FakePublicationRepository(),
        fileStorage: FileStorageService = FakeFileStorageService(),
        parser: FakePublicationParser = FakePublicationParser(),
    ) = ImportPublicationUseCase(
        publicationParser = parser,
        publicationRepository = publications,
        fileStorageService = fileStorage,
        searchService = FakeSearchService(),
        chapterParser = FakeChapterParser(),
        currentParserVersion = 1,
    )

    private fun buildWorker(
        httpClient: OpdsHttpClient,
        importPublication: ImportPublicationUseCase,
        observer: OpdsDownloadObserver,
        extraInput: Array<Pair<String, Any?>> = emptyArray(),
        seriesRecomputeScheduler: FakeSeriesRecomputeScheduler = FakeSeriesRecomputeScheduler(),
    ) = TestListenableWorkerBuilder<OpdsDownloadWorker>(context)
        .setWorkerFactory(workerFactory(httpClient, importPublication, observer, seriesRecomputeScheduler))
        .setInputData(
            workDataOf(
                OpdsDownloadWorker.KEY_ACQUISITION_HREF to "https://ex.com/book.epub",
                OpdsDownloadWorker.KEY_CATALOG_ID to "cat-1",
                OpdsDownloadWorker.KEY_BOOK_TITLE to "Le Livre",
                *extraInput,
            ),
        )
        .build()

    @Test
    fun telechargement_et_import_reussis_publient_le_livre_importe() = runTest {
        val observer = FakeOpdsDownloadObserver()
        val seriesScheduler = FakeSeriesRecomputeScheduler()
        val worker = buildWorker(
            httpClient = FakeOpdsHttpClient(
                onFetch = { _, _ -> com.inktone.domain.service.OpdsFetchResult.Success("<feed/>", "https://ex.com/book.epub") },
            ).apply {
                // download renvoie des octets
                onDownload = { _, _ -> OpdsDownloadResult.Success(byteArrayOf(1, 2, 3)) }
            },
            importPublication = importUseCase(),
            observer = observer,
            seriesRecomputeScheduler = seriesScheduler,
        )

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        // Le livre arrivé peut compléter une série : une passe globale est demandée.
        assertEquals(1, seriesScheduler.requests)
        assertEquals(1, observer.published.size)
        assertTrue(observer.published.first().success)
        assertEquals("Le Livre", observer.published.first().bookTitle)
        // Le livre vit ailleurs que dans le fichier reçu, comme un document converti : rien ne reste.
        assertFalse(File(context.getExternalFilesDir(null), "opds_downloads/${worker.id}").exists())
        // publicationId non nul : le pipeline d'import réel a inséré une publication.
        assertTrue(observer.published.first().publicationId != null)
    }

    @Test
    fun une_bd_garde_son_format_et_le_titre_du_catalogue() = runTest {
        val publications = FakePublicationRepository()
        // Comme le vrai stockage : un fichier de l'application n'est pas recopié.
        val keptInPlace = object : FileStorageService by FakeFileStorageService() {
            override suspend fun copyToLibrary(uri: String, fileName: String, fileHash: String): String = uri
            override suspend fun getFileName(uri: String): String? = android.net.Uri.parse(uri).lastPathSegment
        }
        val onePageParser = FakePublicationParser(
            ParseResult.Success(
                documentModel = DocumentModel(
                    chapters = listOf(Chapter(0, "page-1.png", null, ChapterContent.Rich(emptyList()))),
                    tableOfContents = emptyList(), resources = emptyList(),
                ),
                isDrmProtected = false,
                metadata = PublicationMetadata(title = null),
            ),
        )
        val http = FakeOpdsHttpClient().apply {
            announcedFileName = "12.cbz"
            onDownload = { _, _ -> OpdsDownloadResult.Success("PK".toByteArray()) }
        }

        buildWorker(
            http, importUseCase(publications, keptInPlace, onePageParser), FakeOpdsDownloadObserver(),
            extraInput = arrayOf(OpdsDownloadWorker.KEY_ACQUISITION_HREF to "https://ex.com/get/12", OpdsDownloadWorker.KEY_BOOK_TITLE to "Tome 1 : l'île / le port"),
        ).doWork()

        val book = publications.observeAll().first().single()
        assertEquals(PublicationFormat.CBZ, book.format)
        assertEquals("Tome 1 l'île le port", book.title)
        val fileUri = book.fileUri
        assertEquals("Tome 1 l'île le port.cbz", android.net.Uri.parse(fileUri).lastPathSegment)
        assertEquals("PK", context.contentResolver.openInputStream(android.net.Uri.parse(fileUri))!!.use { it.readBytes() }.decodeToString())
    }

    @Test
    fun un_echec_reseau_publie_un_evenement_d_echec_et_ne_importe_rien() = runTest {
        val observer = FakeOpdsDownloadObserver()
        val seriesScheduler = FakeSeriesRecomputeScheduler()
        val worker = buildWorker(
            httpClient = FakeOpdsHttpClient().apply {
                onDownload = { _, _ -> OpdsDownloadResult.Failure(OpdsFailureReason.NETWORK, "Hors ligne") }
            },
            importPublication = importUseCase(),
            observer = observer,
            seriesRecomputeScheduler = seriesScheduler,
        )

        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals(0, seriesScheduler.requests)
        assertEquals(1, observer.published.size)
        assertEquals(false, observer.published.first().success)
        assertNull(observer.published.first().publicationId)
    }
    @Test
    fun un_telechargement_de_page_web_transmet_page_et_user_agent_au_client() = runTest {
        val http = FakeOpdsHttpClient().apply {
            onDownload = { _, _ -> OpdsDownloadResult.Failure(OpdsFailureReason.NETWORK, "Hors ligne") }
        }
        val worker = buildWorker(
            httpClient = http,
            importPublication = importUseCase(),
            observer = FakeOpdsDownloadObserver(),
            extraInput = arrayOf(
                OpdsDownloadWorker.KEY_FROM_WEB_PAGE to true,
                OpdsDownloadWorker.KEY_PAGE_URL to "https://ex.com/livres.htm",
                OpdsDownloadWorker.KEY_USER_AGENT to "Mozilla/5.0 WebView",
            ),
        )

        worker.doWork()

        assertEquals(WebDownloadContext("https://ex.com/livres.htm", "Mozilla/5.0 WebView"), http.lastWebContext)
    }

    @Test
    fun un_telechargement_opds_n_a_pas_de_contexte_web() = runTest {
        val http = FakeOpdsHttpClient().apply {
            onDownload = { _, _ -> OpdsDownloadResult.Failure(OpdsFailureReason.NETWORK, "Hors ligne") }
        }

        buildWorker(http, importUseCase(), FakeOpdsDownloadObserver()).doWork()

        assertNull(http.lastWebContext)
    }

    @Test
    fun une_page_web_recue_a_la_place_du_livre_est_nommee_dans_l_echec() = runTest {
        val observer = FakeOpdsDownloadObserver()
        val worker = buildWorker(
            httpClient = FakeOpdsHttpClient().apply {
                onDownload = { _, _ -> OpdsDownloadResult.Failure(OpdsFailureReason.RECEIVED_WEB_PAGE, "Page web") }
            },
            importPublication = importUseCase(),
            observer = observer,
        )

        worker.doWork()

        assertEquals(OpdsDownloadFailure.WEB_PAGE_RECEIVED, observer.published.single().failure)
    }
}
