package com.inktone.infrastructure.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.infrastructure.database.entity.PublicationEntity
import com.inktone.infrastructure.database.entity.ReadingSessionEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReadingSessionDaoTest {

    private lateinit var db: InkToneDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), InkToneDatabase::class.java,
        ).build()
    }

    @After
    fun tearDown() { db.close() }

    private suspend fun insertPublication(id: String) {
        db.publicationDao().insert(
            PublicationEntity(
                id = id, title = "Titre", subtitle = null, authors = emptyList(),
                publisher = null, language = null, description = null, coverUri = null,
                format = "EPUB", fileUri = "content://x/$id", fileHash = "h-$id", fileSize = 1L,
                chapterCount = 1, seriesName = null, seriesIndex = null, isFavorite = false,
                subjects = emptyList(), isDrmProtected = false, importDate = 0L, lastOpened = null,
            )
        )
    }

    @Test
    fun insert_puis_getAllForPublication_retrouve_la_session() = runTest {
        insertPublication("pub-1")
        db.readingSessionDao().insert(
            ReadingSessionEntity("s1", "pub-1", 0L, 100L, "AUDIO", 5, 100L),
        )
        assertEquals(1, db.readingSessionDao().getAllForPublication("pub-1").size)
    }

    @Test
    fun getAllForPublication_ignore_les_sessions_d_une_autre_publication() = runTest {
        insertPublication("pub-1")
        insertPublication("pub-2")
        db.readingSessionDao().insert(ReadingSessionEntity("s1", "pub-1", 0L, 100L, "AUDIO", 5, 100L))
        db.readingSessionDao().insert(ReadingSessionEntity("s2", "pub-2", 0L, 100L, "VISUAL", 3, 50L))
        assertEquals(1, db.readingSessionDao().getAllForPublication("pub-1").size)
    }

    @Test
    fun getAll_retourne_toutes_les_sessions() = runTest {
        insertPublication("pub-1")
        db.readingSessionDao().insert(ReadingSessionEntity("s1", "pub-1", 0L, 100L, "AUDIO", 5, 100L))
        db.readingSessionDao().insert(ReadingSessionEntity("s2", "pub-1", 100L, 200L, "VISUAL", 2, 100L))
        assertEquals(2, db.readingSessionDao().getAll().size)
    }

    // Lot Statistiques Palier 1 — tests des nouvelles requêtes SQL-first

    @Test
    fun getTotalStats_agrege_visuel_tts_et_publications_distinctes() = runTest {
        insertPublication("pub-1")
        insertPublication("pub-2")
        db.readingSessionDao().insert(
            ReadingSessionEntity("s1", "pub-1", 0L, 100L, "VISUAL", 0, 0, visualDurationMs = 500, ttsDurationMs = 0),
        )
        db.readingSessionDao().insert(
            ReadingSessionEntity("s2", "pub-1", 0L, 100L, "AUDIO", 0, 0, visualDurationMs = 0, ttsDurationMs = 300),
        )
        db.readingSessionDao().insert(
            ReadingSessionEntity("s3", "pub-2", 0L, 100L, "VISUAL", 0, 0, visualDurationMs = 200, ttsDurationMs = 100),
        )

        val stats = db.readingSessionDao().getTotalStats()
        assertEquals(700L, stats.totalVisualMs)
        assertEquals(400L, stats.totalTtsMs)
        assertEquals(2, stats.booksInteracted)
    }

    @Test
    fun getRecentSessionsWithWords_ne_garde_que_les_fragments_avec_des_mots_lus_a_l_ecran() = runTest {
        insertPublication("pub-1")
        val dao = db.readingSessionDao()
        dao.insert(ReadingSessionEntity("pur", "pub-1", 3L, 4L, "VISUAL", 0, 0, wordsRead = 600, visualDurationMs = 120_000, ttsDurationMs = 0, visualWordsRead = 600))
        dao.insert(ReadingSessionEntity("mixte", "pub-1", 2L, 4L, "VISUAL", 0, 0, wordsRead = 900, visualDurationMs = 120_000, ttsDurationMs = 60_000, visualWordsRead = 300))
        dao.insert(ReadingSessionEntity("narre", "pub-1", 1L, 4L, "AUDIO", 0, 0, wordsRead = 600, visualDurationMs = 0, ttsDurationMs = 120_000, visualWordsRead = 0))

        assertEquals(listOf("pur", "mixte"), dao.getRecentSessionsWithWords(30).map { it.id })
    }

    @Test
    fun getDistinctReadingDays_retourne_les_jours_tries_decroissants() = runTest {
        insertPublication("pub-1")
        // Deux sessions sur le même jour, une sur un jour différent
        val day1 = 1690000000000L // un lundi
        val day2 = day1 + 86400000L  // le lendemain
        db.readingSessionDao().insert(
            ReadingSessionEntity("s1", "pub-1", day1, day1 + 60000, "AUDIO", 0, 0),
        )
        db.readingSessionDao().insert(
            ReadingSessionEntity("s2", "pub-1", day1 + 3600000, day1 + 7200000, "VISUAL", 0, 0),
        )
        db.readingSessionDao().insert(
            ReadingSessionEntity("s3", "pub-1", day2, day2 + 60000, "AUDIO", 0, 0),
        )

        val days = db.readingSessionDao().getDistinctReadingDays()
        assertEquals(2, days.size)
        // Tri décroissant
        assertTrue(days[0] > days[1])
    }

    @Test
    fun getLastReadPublicationId_retourne_la_publication_la_plus_recente() = runTest {
        insertPublication("pub-a")
        insertPublication("pub-b")
        db.readingSessionDao().insert(
            ReadingSessionEntity("s1", "pub-a", 0L, 100L, "AUDIO", 0, 0),
        )
        db.readingSessionDao().insert(
            ReadingSessionEntity("s2", "pub-b", 0L, 200L, "VISUAL", 0, 0),
        )

        assertEquals("pub-b", db.readingSessionDao().getLastReadPublicationId())
    }

    @Test
    fun getByPublicationId_retourne_les_sessions_d_un_livre_triees_par_date() = runTest {
        insertPublication("pub-1")
        insertPublication("pub-2")
        db.readingSessionDao().insert(
            ReadingSessionEntity("s1", "pub-1", 0L, 100L, "AUDIO", 0, 0),
        )
        db.readingSessionDao().insert(
            ReadingSessionEntity("s2", "pub-1", 200L, 300L, "VISUAL", 0, 0),
        )
        db.readingSessionDao().insert(
            ReadingSessionEntity("s3", "pub-2", 0L, 100L, "AUDIO", 0, 0),
        )

        val sessions = db.readingSessionDao().getByPublicationId("pub-1")
        assertEquals(2, sessions.size)
        // Tri décroissant par startedAt
        assertEquals("s2", sessions.first().id)
    }

    @Test
    fun getDailyStatsSince_agrege_par_jour() = runTest {
        insertPublication("pub-1")
        // Deux sessions sur le même jour UTC pour éviter la coupure
        // localtime (le fuseau du device peut décaler la date).
        val day = 1700000000000L

        val s1 = ReadingSessionEntity("s1", "pub-1", day, day + 500, "VISUAL", 0, 0,
            visualDurationMs = 100, ttsDurationMs = 0)
        val s2 = ReadingSessionEntity("s2", "pub-1", day + 3_600_000, day + 4_000, "AUDIO", 0, 0,
            visualDurationMs = 0, ttsDurationMs = 200)
        db.readingSessionDao().insert(s1)
        db.readingSessionDao().insert(s2)

        // Vérifier que l'insertion a bien persisté les nouvelles colonnes
        val all = db.readingSessionDao().getAll()
        assertEquals(2, all.size)
        assertEquals(100L, all.first { it.id == "s1" }.visualDurationMs)
        assertEquals(200L, all.first { it.id == "s2" }.ttsDurationMs)

        // Agrégation : somme des durées (visuel + TTS) sur toutes les
        // lignes retournées, quel que soit le regroupement localtime.
        val stats = db.readingSessionDao().getDailyStatsSince(day)
        val totalVisual = stats.sumOf { it.visualMs }
        val totalTts = stats.sumOf { it.ttsMs }
        assertEquals(100L, totalVisual)
        assertEquals(200L, totalTts)
    }

    @Test
    fun getDailyStatsBetween_exclut_la_borne_de_fin() = runTest {
        insertPublication("pub-1")
        val from = 1_700_000_000_000L
        val until = from + 86_400_000L
        db.readingSessionDao().insert(ReadingSessionEntity("in", "pub-1", from, from + 1, "VISUAL", 0, 0, visualDurationMs = 100))
        db.readingSessionDao().insert(ReadingSessionEntity("out", "pub-1", until, until + 1, "VISUAL", 0, 0, visualDurationMs = 900))

        val stats = db.readingSessionDao().getDailyStatsBetween(from, until)
        assertEquals(100L, stats.sumOf { it.visualMs })
    }

    @Test
    fun getReadingTimeByPublicationBetween_groupe_applique_le_seuil_et_ignore_les_livres_retires() = runTest {
        insertPublication("pub-1")
        insertPublication("pub-2")
        val from = 1_700_000_000_000L
        val until = from + 86_400_000L
        val dao = db.readingSessionDao()
        // pub-1 : deux séances, lecture et écoute, qui s'additionnent.
        dao.insert(ReadingSessionEntity("a", "pub-1", from, from + 1, "VISUAL", 0, 0, visualDurationMs = 600_000))
        dao.insert(ReadingSessionEntity("b", "pub-1", from + 10, from + 11, "AUDIO", 0, 0, ttsDurationMs = 600_000))
        // pub-2 : sous le seuil.
        dao.insert(ReadingSessionEntity("c", "pub-2", from, from + 1, "VISUAL", 0, 0, visualDurationMs = 60_000))
        // Livre retiré de la bibliothèque : son historique reste, il n'est pas listé.
        dao.insert(ReadingSessionEntity("d", "pub-retire", from, from + 1, "VISUAL", 0, 0, visualDurationMs = 3_600_000))

        val times = dao.getReadingTimeByPublicationBetween(from, until, minDurationMs = 900_000)
        assertEquals(listOf("pub-1"), times.map { it.publicationId })
        assertEquals(1_200_000L, times.single().durationMs)
    }

    @Test
    fun getSessionsWithWordsBetween_garde_les_seules_seances_lues_a_l_ecran_de_la_periode() = runTest {
        insertPublication("pub-1")
        val from = 1_700_000_000_000L
        val until = from + 86_400_000L
        val dao = db.readingSessionDao()
        dao.insert(ReadingSessionEntity("lue", "pub-1", from, from + 1, "VISUAL", 0, 0, wordsRead = 50, visualDurationMs = 60_000, visualWordsRead = 50))
        dao.insert(ReadingSessionEntity("ecoutee", "pub-1", from, from + 1, "AUDIO", 0, 0, wordsRead = 50, ttsDurationMs = 60_000))
        dao.insert(ReadingSessionEntity("avant", "pub-1", from - 1, from, "VISUAL", 0, 0, wordsRead = 50, visualDurationMs = 60_000, visualWordsRead = 50))

        assertEquals(listOf("lue"), dao.getSessionsWithWordsBetween(from, until).map { it.id })
    }

    @Test
    fun getReadingTimeByDayAndPublicationBetween_groupe_par_jour_et_par_livre_avec_seuil() = runTest {
        insertPublication("pub-1")
        insertPublication("pub-2")
        val from = 1_700_000_000_000L
        val until = from + 3 * 86_400_000L
        val dao = db.readingSessionDao()
        // Deux séances de pub-1 le même jour s'additionnent ; pub-2 reste sous le seuil.
        dao.insert(ReadingSessionEntity("a", "pub-1", from, from + 1, "VISUAL", 0, 0, visualDurationMs = 200_000))
        dao.insert(ReadingSessionEntity("b", "pub-1", from + 60_000, from + 60_001, "AUDIO", 0, 0, ttsDurationMs = 200_000))
        dao.insert(ReadingSessionEntity("c", "pub-2", from, from + 1, "VISUAL", 0, 0, visualDurationMs = 60_000))
        dao.insert(ReadingSessionEntity("d", "pub-retire", from, from + 1, "VISUAL", 0, 0, visualDurationMs = 900_000))

        val rows = dao.getReadingTimeByDayAndPublicationBetween(from, until, minDurationMs = 300_000)

        assertEquals(listOf("pub-1"), rows.map { it.publicationId })
        assertEquals(400_000L, rows.single().durationMs)
    }
}
