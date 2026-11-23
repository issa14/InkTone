package com.inktone.infrastructure.database

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Supprime une table FTS4 volumineuse sans jamais la libérer d'un bloc : un `DROP TABLE` de plusieurs
 * Go tient toutes les pages en mémoire et fait planter SQLite. Les tables auxiliaires de l'index sont
 * vidées par petits lots, chacun dans sa propre transaction, puis la table, devenue vide, est
 * supprimée instantanément.
 *
 * Idempotent et reprenable : interrompu, il reprend où il s'est arrêté à l'appel suivant ; sans
 * la table, il ne fait rien. Sert à l'ancien index `sentence_fts` (audit UX D8) et à
 * `sentence_search`, remplacée par `sentence_index` (lot Stockage allégé).
 */
object Fts4TablePurger {
    private const val BATCH_ROWS = 300

    /** Tables auxiliaires d'un index FTS4 et leur clé de ligne, de la plus volumineuse à la plus petite. */
    private fun shadowTables(table: String) = listOf(
        "${table}_segments" to "blockid",
        "${table}_docsize" to "docid",
        "${table}_content" to "docid",
        "${table}_segdir" to "rowid",
        "${table}_stat" to "rowid",
    )

    /** @return vrai si la table a été supprimée (ou n'existait pas), faux si le travail reste à finir. */
    fun purge(db: SupportSQLiteDatabase, table: String, shouldContinue: () -> Boolean = { true }): Boolean {
        if (!tableExists(db, table)) return true
        for ((shadow, key) in shadowTables(table)) {
            if (!tableExists(db, shadow)) continue
            while (shouldContinue()) {
                db.execSQL("DELETE FROM `$shadow` WHERE $key IN (SELECT $key FROM `$shadow` LIMIT $BATCH_ROWS)")
                if (!hasRows(db, shadow)) break
            }
            if (hasRows(db, shadow)) return false
        }
        db.execSQL("DROP TABLE IF EXISTS `$table`")
        return true
    }

    internal fun tableExists(db: SupportSQLiteDatabase, name: String): Boolean =
        db.query("SELECT 1 FROM sqlite_master WHERE name = ?", arrayOf(name)).use { it.moveToFirst() }

    private fun hasRows(db: SupportSQLiteDatabase, table: String): Boolean =
        db.query("SELECT 1 FROM `$table` LIMIT 1").use { it.moveToFirst() }
}
