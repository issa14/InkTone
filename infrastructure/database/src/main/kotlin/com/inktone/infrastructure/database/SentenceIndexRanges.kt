package com.inktone.infrastructure.database

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Tenue de `sentence_index_range` pour les écritures faites hors des DAO (migration, reconstruction
 * de l'index) : relève, dans l'ordre des `docid`, les suites de lignes d'un même livre.
 */
internal object SentenceIndexRanges {

    /** Dernier `docid` de l'index, 0 s'il est vide. Lecture inverse de l'index des docid, sans parcours. */
    fun lastDocid(db: SupportSQLiteDatabase): Long =
        db.query("SELECT docid FROM sentence_index ORDER BY docid DESC LIMIT 1")
            .use { if (it.moveToFirst()) it.getLong(0) else 0L }

    /**
     * Enregistre les plages des lignes de `docid` supérieur à [afterDocid]. Lu par pages bornées sur
     * le `docid` : un seul curseur sur tout l'index relisait ses lignes depuis le début à chaque
     * remplissage de fenêtre (CursorWindow), un coût quadratique sur des millions de lignes.
     */
    fun recordAfter(db: SupportSQLiteDatabase, afterDocid: Long) {
        val rows = sequence {
            var last = afterDocid
            while (true) {
                val page = db.query(
                    "SELECT docid, publicationId FROM sentence_index WHERE docid > ? ORDER BY docid LIMIT $PAGE_ROWS",
                    arrayOf<Any>(last),
                ).use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getLong(0) to cursor.getString(1)) }
                }
                yieldAll(page)
                if (page.size < PAGE_ROWS) break
                last = page.last().first
            }
        }
        runsOf(rows).forEach { (first, last, publicationId) ->
            db.execSQL(
                "INSERT INTO sentence_index_range (firstDocid, lastDocid, publicationId) VALUES (?, ?, ?)",
                arrayOf<Any>(first, last, publicationId),
            )
        }
    }

    /** Suites de lignes consécutives d'un même livre, `docid` croissants : (premier, dernier, livre). */
    fun runsOf(rows: Sequence<Pair<Long, String>>): Sequence<Triple<Long, Long, String>> = sequence {
        var current: Triple<Long, Long, String>? = null
        for ((docid, publicationId) in rows) {
            val run = current
            current = if (run != null && run.third == publicationId) {
                run.copy(second = docid)
            } else {
                run?.let { yield(it) }
                Triple(docid, docid, publicationId)
            }
        }
        current?.let { yield(it) }
    }

    private const val PAGE_ROWS = 10_000
}
