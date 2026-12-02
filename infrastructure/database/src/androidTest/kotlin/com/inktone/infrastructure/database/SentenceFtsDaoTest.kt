package com.inktone.infrastructure.database

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.infrastructure.database.entity.SentenceFtsEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Effacement d'un livre de l'index par ses plages de docid : ses lignes seules, aucune laissée. */
@RunWith(AndroidJUnit4::class)
class SentenceFtsDaoTest {
    private lateinit var db: InkToneDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), InkToneDatabase::class.java).build()
    }

    @After
    fun tearDown() { db.close() }

    private fun count(sql: String): Int = db.openHelper.writableDatabase.query(sql).use { it.moveToFirst(); it.getInt(0) }

    private fun rows(publicationId: String, chapterIndex: Int, n: Int) = (0 until n).map {
        SentenceFtsEntity(publicationId, chapterIndex, "ch$chapterIndex.xhtml", it, "Phrase $it de $publicationId, une baleine passe.")
    }

    @Test
    fun effacer_un_livre_ne_touche_que_ses_lignes() = runTest {
        val dao = db.sentenceFtsDao()
        // Chapitres de deux livres entrelacés, comme deux indexations concurrentes.
        dao.insertAll(rows("pub-a", 0, 10))
        dao.insertAll(rows("pub-b", 0, 7))
        dao.insertAll(rows("pub-a", 1, 5))
        dao.insertAll(rows("pub-b", 0, 3) + rows("pub-a", 2, 4))

        dao.deleteForPublication("pub-a")

        assertEquals(0, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-a'"))
        assertEquals(10, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-b'"))
        assertEquals(10, count("SELECT count(*) FROM sentence_index WHERE text MATCH 'baleine'"))
        assertEquals(0, count("SELECT count(*) FROM sentence_index_range WHERE publicationId = 'pub-a'"))
    }

    @Test
    fun reindexer_apres_effacement_ne_double_aucune_ligne() = runTest {
        val dao = db.sentenceFtsDao()
        dao.insertAll(rows("pub-a", 0, 10))
        dao.insertAll(rows("pub-b", 0, 4))

        dao.deleteForPublication("pub-a")
        dao.insertAll(rows("pub-a", 0, 10))
        dao.deleteForPublication("pub-a")
        dao.insertAll(rows("pub-a", 0, 10))

        assertEquals(10, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-a'"))
        assertEquals(4, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-b'"))
    }
}
