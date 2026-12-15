package com.inktone.infrastructure.worker

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.data.repository.RoomPublicationRepository
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.Publication
import com.inktone.domain.model.Sentence
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationParser
import com.inktone.domain.service.SearchService
import com.inktone.domain.usecase.ImportPublicationUseCase
import com.inktone.domain.usecase.ImportResult
import com.inktone.infrastructure.database.InkToneDatabase
import com.inktone.infrastructure.database.SearchIndexRebuilder
import com.inktone.infrastructure.database.search.RoomSearchService
import com.inktone.infrastructure.parser.CoverStorage
import com.inktone.infrastructure.parser.EpubChapterParser
import com.inktone.infrastructure.parser.JsoupChapterParser
import com.inktone.infrastructure.parser.ReadiumPublicationParser
import com.inktone.infrastructure.parser.ReadiumPublicationRegistry
import com.inktone.infrastructure.storage.SafFileStorageService
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Répartition du temps d'import par étape, sur de vrais EPUB poussés sur
 * l'appareil. Diagnostic manuel, pas un garde-fou : sans livre fourni, le
 * test est ignoré.
 *
 * Les dépendances réelles d'[ImportPublicationUseCase] sont enveloppées de
 * chronomètres, l'orchestration mesurée est donc celle de production. Les
 * livres sont importés un par un pour que chaque étape soit mesurée sans
 * concurrence.
 *
 * Livres à déposer dans
 * `/sdcard/Android/data/com.inktone.infrastructure.worker.test/files/import-profiling/`,
 * résultat dans `import-profiling-result.tsv` du dossier parent et dans
 * logcat (étiquette `ImportProfiling`).
 */
@RunWith(AndroidJUnit4::class)
class ImportProfilingTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: InkToneDatabase

    @Before
    fun setUp() {
        context.deleteDatabase(DB_NAME)
        db = Room.databaseBuilder(context, InkToneDatabase::class.java, DB_NAME)
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING) // K1, comme DatabaseModule
            .build()
        File(context.filesDir, "library").deleteRecursively()
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(DB_NAME)
        File(context.filesDir, "library").deleteRecursively()
    }

    @Test
    fun repartitDuTempsDImportParEtape() = runBlocking {
        val inputDir = File(context.getExternalFilesDir(null), INPUT_DIR).apply { mkdirs() }
        val books = inputDir.listFiles { f -> f.isFile && f.extension.equals("epub", ignoreCase = true) }
            ?.sortedBy { it.name }
            .orEmpty()
        org.junit.Assume.assumeTrue("Aucun EPUB dans ${inputDir.absolutePath}", books.isNotEmpty())

        val repository = RoomPublicationRepository(db.publicationDao(), db.readingStateDao(), db.publicationTagsDao())
        val readiumParser = ReadiumPublicationParser(context, CoverStorage(context))
        val timings = Timings()
        val importPublication = ImportPublicationUseCase(
            publicationParser = TimedPublicationParser(readiumParser, timings),
            publicationRepository = TimedRepository(repository, timings),
            fileStorageService = TimedFileStorage(SafFileStorageService(context), timings),
            searchService = TimedSearchService(RoomSearchService(db.sentenceFtsDao(), SearchIndexRebuilder(db)), timings),
            chapterParser = TimedChapterParser(
                EpubChapterParser(ReadiumPublicationRegistry(context), JsoupChapterParser(), FakePreAnalysisStore(), repository),
                timings,
            ),
            currentParserVersion = 1,
        )

        // Instancie les composants Readium paresseux hors mesure du premier livre.
        importPublication(Uri.fromFile(books.first()).toString())
        db.clearAllTables()
        File(context.filesDir, "library").deleteRecursively()

        val rows = mutableListOf<String>()
        rows += HEADER.joinToString("\t")
        val output = File(context.getExternalFilesDir(null), RESULT_FILE).apply { writeText(rows.first() + "\n") }
        books.forEach { book ->
            timings.reset()
            val start = System.nanoTime()
            val result = importPublication(Uri.fromFile(book).toString())
            timings.total = System.nanoTime() - start

            // Hors import : ouverture Readium sans couverture, pour isoler le
            // coût de la couverture à l'intérieur de parse().
            val publication = (result as? ImportResult.Success)?.publication
            val openOnly = publication?.let { measure { readiumParser.openForReading(it) }.first } ?: 0L

            val row = timings.row(book, result, openOnly)
            rows += row.joinToString("\t")
            // Écrit au fil de l'eau : un processus tué en cours de route garde ses lignes.
            output.appendText(rows.last() + "\n")
            Log.i(TAG, row.joinToString(" | "))
            println("[$TAG] ${row.joinToString(" | ")}")
        }

        Log.i(TAG, "Résultat écrit dans ${output.absolutePath}")
        assertTrue(rows.size > 1)
    }

    /** Durées cumulées d'un livre, en nanosecondes. */
    private class Timings {
        var hash = 0L; var copy = 0L; var sniff = 0L; var parse = 0L; var insert = 0L
        var chapters = 0L; var chapterCount = 0; var sentenceCount = 0; var charCount = 0L
        var index = 0L; var finalize = 0L; var total = 0L

        fun reset() {
            hash = 0; copy = 0; sniff = 0; parse = 0; insert = 0
            chapters = 0; chapterCount = 0; sentenceCount = 0; charCount = 0
            index = 0; finalize = 0; total = 0
        }

        fun row(book: File, result: ImportResult, openOnlyNs: Long): List<String> {
            val measured = hash + copy + sniff + parse + insert + chapters + index + finalize
            return listOf(
                book.name,
                result::class.simpleName.orEmpty(),
                "%.2f".format(book.length() / 1_048_576.0),
                ms(total), ms(hash), ms(copy), ms(parse), ms(openOnlyNs),
                ms((parse - openOnlyNs).coerceAtLeast(0)),
                ms(insert), ms(chapters), ms(index), ms(finalize), ms(total - measured),
                chapterCount.toString(), sentenceCount.toString(), charCount.toString(),
            )
        }

        private fun ms(ns: Long) = (ns / 1_000_000).toString()
    }

    private class TimedFileStorage(
        private val delegate: FileStorageService,
        private val t: Timings,
    ) : FileStorageService by delegate {
        override suspend fun computeSha256(uri: String) = timed({ t.hash += it }) { delegate.computeSha256(uri) }
        override suspend fun copyToLibrary(uri: String, fileName: String, fileHash: String) =
            timed({ t.copy += it }) { delegate.copyToLibrary(uri, fileName, fileHash) }
        override suspend fun openInputStream(uri: String) = timed({ t.sniff += it }) { delegate.openInputStream(uri) }
    }

    private class TimedPublicationParser(
        private val delegate: PublicationParser,
        private val t: Timings,
    ) : PublicationParser by delegate {
        override suspend fun parse(fileUri: String): ParseResult = timed({ t.parse += it }) { delegate.parse(fileUri) }
    }

    private class TimedRepository(
        private val delegate: PublicationRepository,
        private val t: Timings,
    ) : PublicationRepository by delegate {
        override suspend fun insert(publication: Publication) = timed({ t.insert += it }) { delegate.insert(publication) }
        override suspend fun setChapterLengths(id: String, chapterLengths: ChapterLengths) =
            timed({ t.finalize += it }) { delegate.setChapterLengths(id, chapterLengths) }
        override suspend fun setSearchIndexVersion(id: String, version: Int) =
            timed({ t.finalize += it }) { delegate.setSearchIndexVersion(id, version) }
        override suspend fun setLocatorAnchorVersion(id: String, version: Int) =
            timed({ t.finalize += it }) { delegate.setLocatorAnchorVersion(id, version) }
    }

    private class TimedChapterParser(
        private val delegate: ChapterParser,
        private val t: Timings,
    ) : ChapterParser by delegate {
        override suspend fun parseChapter(publicationId: String, chapterHref: String, fragment: String?): Chapter =
            timed({ t.chapters += it }) { delegate.parseChapter(publicationId, chapterHref, fragment) }.also { chapter ->
                t.chapterCount++
                t.sentenceCount += chapter.sentences.size
                t.charCount += chapter.sentences.sumOf { it.text.length.toLong() }
            }
    }

    private class TimedSearchService(
        private val delegate: SearchService,
        private val t: Timings,
    ) : SearchService by delegate {
        override suspend fun indexPublication(publicationId: String, documentModel: DocumentModel) =
            timed({ t.index += it }) { delegate.indexPublication(publicationId, documentModel) }

        override suspend fun indexSentences(
            publicationId: String,
            chapterIndex: Int,
            resourceHref: String,
            sentences: List<Sentence>,
        ) = timed({ t.index += it }) { delegate.indexSentences(publicationId, chapterIndex, resourceHref, sentences) }
    }

    private companion object {
        const val TAG = "ImportProfiling"
        const val DB_NAME = "inktone-import-profiling.db"
        const val INPUT_DIR = "import-profiling"
        const val RESULT_FILE = "import-profiling-result.tsv"
        val HEADER = listOf(
            "livre", "resultat", "taille_mo",
            "total_ms", "empreinte_ms", "copie_ms", "parse_ms", "ouverture_seule_ms", "couverture_estimee_ms",
            "insertion_ms", "chapitres_ms", "index_fts_ms", "finalisation_ms", "autre_ms",
            "chapitres", "phrases", "caracteres",
        )
    }
}

private inline fun <T> timed(record: (Long) -> Unit, block: () -> T): T {
    val start = System.nanoTime()
    try {
        return block()
    } finally {
        record(System.nanoTime() - start)
    }
}

private inline fun <T> measure(block: () -> T): Pair<Long, T> {
    val start = System.nanoTime()
    val value = block()
    return (System.nanoTime() - start) to value
}
