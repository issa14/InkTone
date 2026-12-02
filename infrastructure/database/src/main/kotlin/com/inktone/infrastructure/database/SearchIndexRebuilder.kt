package com.inktone.infrastructure.database

import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reconstruit l'index de recherche `sentence_index` à partir de l'ancienne table `sentence_search`
 * (MIGRATION_43_44), en arrière-plan et par lots :
 *
 * 1. copie des lignes par plages de `docid`, chaque lot dans une transaction qui avance aussi
 *    l'état ; interrompue, la copie reprend au lot suivant, sans doublon ;
 * 2. suppression par lots de l'ancienne table ([Fts4TablePurger]) ;
 * 3. `optimize` du nouvel index, puis suppression de l'état.
 *
 * Copier plutôt que réanalyser les EPUB : les phrases sont déjà en base, la réanalyse de toute la
 * bibliothèque coûterait des dizaines de minutes de calcul.
 *
 * Un livre réindexé ou supprimé pendant la reconstruction est noté ([markReindexed]) : ses
 * anciennes lignes ne sont plus recopiées, sans quoi elles s'ajouteraient à son nouvel index.
 */
@Singleton
class SearchIndexRebuilder internal constructor(
    private val database: InkToneDatabase,
    private val batchRows: Int,
) {
    @Inject constructor(database: InkToneDatabase) : this(database, BATCH_ROWS)

    private val db: SupportSQLiteDatabase get() = database.openHelper.writableDatabase

    private val _progress = MutableStateFlow<Float?>(null)

    /** Avancement de la reconstruction (0 à 1), `null` quand aucune n'est en cours. */
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    fun isPending(): Boolean = Fts4TablePurger.tableExists(db, STATE_TABLE)

    /** Relit l'avancement depuis la base (au démarrage, avant tout lot). */
    fun refreshProgress() {
        _progress.value = if (isPending()) readState().fraction else null
    }

    /** À appeler avant de vider ou d'écrire l'index d'un livre pendant la reconstruction. */
    fun markReindexed(publicationId: String) {
        if (!isPending()) return
        db.execSQL("INSERT OR IGNORE INTO $SKIP_TABLE (publicationId) VALUES (?)", arrayOf(publicationId))
    }

    /**
     * Avance la reconstruction tant que [shouldContinue] le permet.
     *
     * @return vrai quand elle est terminée (ou qu'il n'y en avait pas), faux s'il reste du travail.
     */
    fun continueRebuild(shouldContinue: () -> Boolean): Boolean {
        if (!isPending()) {
            _progress.value = null
            return true
        }
        refreshProgress()
        while (shouldContinue() && copyNextBatch()) {
            refreshProgress()
        }
        if (!readState().copyDone) return false
        if (!Fts4TablePurger.purge(db, OLD_TABLE, shouldContinue)) return false
        if (!shouldContinue()) return false
        db.execSQL("INSERT INTO $NEW_TABLE($NEW_TABLE) VALUES('optimize')")
        db.execSQL("DROP TABLE IF EXISTS $SKIP_TABLE")
        db.execSQL("DROP TABLE IF EXISTS $STATE_TABLE")
        _progress.value = null
        return true
    }

    /** Copie le lot suivant ; faux quand il ne reste rien à copier. */
    private fun copyNextBatch(): Boolean {
        val database = db
        database.beginTransaction()
        try {
            val state = readState()
            if (state.copyDone) return false
            // Borne haute du lot : le BATCH_ROWS-ième docid restant, ou le dernier de la table.
            val upper = database.query(
                "SELECT docid FROM $OLD_TABLE WHERE docid > ? ORDER BY docid LIMIT 1 OFFSET ${batchRows - 1}",
                arrayOf(state.lastCopiedDocid),
            ).use { if (it.moveToFirst()) it.getLong(0) else state.maxDocid }
            val lastDocidBefore = SentenceIndexRanges.lastDocid(database)
            database.execSQL(
                """
                INSERT INTO $NEW_TABLE (publicationId, chapterIndex, resourceHref, charOffset, text)
                SELECT publicationId, chapterIndex, resourceHref, charOffset, text FROM $OLD_TABLE
                WHERE docid > ? AND docid <= ?
                    AND publicationId IN (SELECT id FROM publications)
                    AND publicationId NOT IN (SELECT publicationId FROM $SKIP_TABLE)
                ORDER BY docid
                """.trimIndent(),
                arrayOf(state.lastCopiedDocid, upper),
            )
            SentenceIndexRanges.recordAfter(database, lastDocidBefore)
            database.execSQL("UPDATE $STATE_TABLE SET lastCopiedDocid = ? WHERE id = 0", arrayOf(upper))
            database.setTransactionSuccessful()
            return true
        } finally {
            database.endTransaction()
        }
    }

    private data class State(val lastCopiedDocid: Long, val maxDocid: Long, val oldTableExists: Boolean) {
        /** Copie finie : tout est passé, ou l'ancienne table est déjà purgée (reprise après la copie). */
        val copyDone: Boolean get() = !oldTableExists || lastCopiedDocid >= maxDocid
        val fraction: Float get() = if (copyDone || maxDocid <= 0) 1f else lastCopiedDocid.toFloat() / maxDocid
    }

    private fun readState(): State {
        val database = db
        val (last, max) = database.query("SELECT lastCopiedDocid, maxDocid FROM $STATE_TABLE WHERE id = 0").use {
            if (it.moveToFirst()) it.getLong(0) to it.getLong(1) else 0L to 0L
        }
        return State(last, max, Fts4TablePurger.tableExists(database, OLD_TABLE))
    }

    companion object {
        internal const val NEW_TABLE = "sentence_index"
        internal const val OLD_TABLE = "sentence_search"
        internal const val STATE_TABLE = "search_index_rebuild"
        internal const val SKIP_TABLE = "search_index_rebuild_skip"

        /** 20 000 lignes ≈ une fraction de seconde par transaction sur Snapdragon 680. */
        private const val BATCH_ROWS = 20_000

        /**
         * Fusion des segments au fil des insertions : sans elle, l'index construit livre après livre
         * gardait des dizaines de segments jamais fusionnés. Réglage persistant de la table FTS4.
         */
        fun enableAutomerge(db: SupportSQLiteDatabase) {
            db.execSQL("INSERT INTO $NEW_TABLE($NEW_TABLE) VALUES('automerge=8')")
        }

        /** Crée l'état de reconstruction si l'ancienne table existe ; sans elle, rien à reconstruire. */
        fun scheduleRebuild(db: SupportSQLiteDatabase) {
            if (!Fts4TablePurger.tableExists(db, OLD_TABLE)) return
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS $STATE_TABLE (id INTEGER PRIMARY KEY NOT NULL CHECK (id = 0), " +
                    "lastCopiedDocid INTEGER NOT NULL, maxDocid INTEGER NOT NULL)",
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS $SKIP_TABLE (publicationId TEXT PRIMARY KEY NOT NULL)")
            db.execSQL(
                "INSERT OR IGNORE INTO $STATE_TABLE (id, lastCopiedDocid, maxDocid) " +
                    "SELECT 0, 0, IFNULL(MAX(docid), 0) FROM $OLD_TABLE",
            )
        }
    }
}
