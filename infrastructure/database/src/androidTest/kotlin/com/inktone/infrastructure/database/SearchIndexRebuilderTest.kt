package com.inktone.infrastructure.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reconstruction de l'index de recherche après MIGRATION_43_44 (lot Stockage allégé) : copie
 * complète, livres retirés ou réindexés jamais recopiés, reprise sans doublon après interruption,
 * ancienne table et état supprimés à la fin.
 */
@RunWith(AndroidJUnit4::class)
class SearchIndexRebuilderTest {
    private lateinit var db: InkToneDatabase
    private lateinit var sqlite: SupportSQLiteDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), InkToneDatabase::class.java).build()
        sqlite = db.openHelper.writableDatabase
        sqlite.execSQL(
            "CREATE VIRTUAL TABLE sentence_search USING FTS4(publicationId TEXT NOT NULL, chapterIndex INTEGER NOT NULL, " +
                "resourceHref TEXT NOT NULL, charOffset INTEGER NOT NULL, text TEXT NOT NULL, tokenize=unicode61)",
        )
        // Par le DAO : une insertion SQL à la main cassait à chaque colonne ajoutée aux livres.
        kotlinx.coroutines.runBlocking {
            listOf("pub-a", "pub-b").forEach { id ->
                db.publicationDao().insert(
                    com.inktone.infrastructure.database.entity.PublicationEntity(
                        id = id, title = "Titre", subtitle = null, authors = emptyList(),
                        publisher = null, language = null, description = null, coverUri = null,
                        format = "EPUB", fileUri = "content://x/$id", fileHash = "hash-$id", fileSize = 1L,
                        chapterCount = 1, seriesName = null, seriesIndex = null, isFavorite = false,
                        subjects = emptyList(), isDrmProtected = false, importDate = 0L, lastOpened = null,
                    ),
                )
            }
        }
        sqlite.beginTransaction()
        try {
            // pub-gone : livre retiré de la bibliothèque, dont les phrases traînaient dans l'index.
            repeat(ROWS) { i ->
                val publication = listOf("pub-a", "pub-b", "pub-gone")[i % 3]
                sqlite.execSQL(
                    "INSERT INTO sentence_search (publicationId, chapterIndex, resourceHref, charOffset, text) VALUES (?, ?, ?, ?, ?)",
                    arrayOf(publication, i % 5, "ch${i % 5}.xhtml", i, "Phrase $i du livre $publication, une baleine passe."),
                )
            }
            sqlite.setTransactionSuccessful()
        } finally {
            sqlite.endTransaction()
        }
        SearchIndexRebuilder.scheduleRebuild(sqlite)
    }

    @After
    fun tearDown() { db.close() }

    private fun count(sql: String): Int = sqlite.query(sql).use { it.moveToFirst(); it.getInt(0) }

    private fun tableExists(name: String) = count("SELECT count(*) FROM sqlite_master WHERE name = '$name'") > 0

    @Test
    fun copie_tout_l_index_des_livres_presents_puis_supprime_l_ancienne_table() {
        val rebuilder = SearchIndexRebuilder(db, batchRows = 100)

        assertTrue(rebuilder.continueRebuild { true })

        val perBook = ROWS / 3
        assertEquals(perBook, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-a'"))
        assertEquals(perBook, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-b'"))
        assertEquals("un livre retiré n'est pas recopié", 0, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-gone'"))
        assertEquals("la recherche trouve le texte recopié", perBook * 2, count("SELECT count(*) FROM sentence_index WHERE text MATCH 'baleine'"))
        assertFalse(tableExists("sentence_search"))
        assertFalse(tableExists(SearchIndexRebuilder.STATE_TABLE))
        assertFalse(tableExists(SearchIndexRebuilder.SKIP_TABLE))
        assertNull(rebuilder.progress.value)
    }

    @Test
    fun les_lignes_recopiees_s_effacent_par_livre() = kotlinx.coroutines.test.runTest {
        assertTrue(SearchIndexRebuilder(db, batchRows = 100).continueRebuild { true })

        db.sentenceFtsDao().deleteForPublication("pub-a")

        assertEquals(0, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-a'"))
        assertEquals(ROWS / 3, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-b'"))
    }

    @Test
    fun un_livre_reindexe_pendant_la_reconstruction_n_est_pas_recopie() {
        val rebuilder = SearchIndexRebuilder(db, batchRows = 100)
        rebuilder.markReindexed("pub-b")

        assertTrue(rebuilder.continueRebuild { true })

        assertEquals(0, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-b'"))
        assertEquals(ROWS / 3, count("SELECT count(*) FROM sentence_index WHERE publicationId = 'pub-a'"))
    }

    @Test
    fun interrompue_elle_reprend_sans_doublon() {
        val rebuilder = SearchIndexRebuilder(db, batchRows = 100)
        var calls = 0

        assertFalse("arrêtée après deux lots, rien n'est fini", rebuilder.continueRebuild { calls++ < 2 })
        assertTrue(tableExists("sentence_search"))
        val partial = rebuilder.progress.value
        assertTrue("avancement partiel publié : $partial", partial != null && partial > 0f && partial < 1f)

        assertTrue("reprise jusqu'au bout", SearchIndexRebuilder(db, batchRows = 100).continueRebuild { true })
        assertEquals(ROWS / 3 * 2, count("SELECT count(*) FROM sentence_index"))
    }

    @Test
    fun sans_reconstruction_en_attente_il_ne_fait_rien() {
        assertTrue(SearchIndexRebuilder(db, batchRows = 100).continueRebuild { true })
        assertTrue(SearchIndexRebuilder(db, batchRows = 100).continueRebuild { true })
        assertFalse(SearchIndexRebuilder(db, batchRows = 100).isPending())
    }

    private companion object {
        const val ROWS = 1_500
    }
}
