package com.inktone.infrastructure.database.entity

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

/**
 * Index FTS4 sur le texte des phrases (Blueprint §6.9, Tâche 7.3). Une
 * ligne par `Sentence` extraite — pas par `Chapter` entier, pour permettre
 * un extrait précis autour du terme trouvé et un `Locator` exact vers le
 * résultat (`chapterIndex` + `charOffset` de la `Sentence`, pas juste
 * « quelque part dans ce chapitre »).
 *
 * Tokeniseur `unicode61` : insensible à la casse et aux accents, « eleve » trouve « Élève »
 * (audit UX D8). Le tokeniseur par défaut n'ignore ni l'un ni l'autre.
 *
 * Seul `text` est indexé : la recherche ne porte que sur lui (`text MATCH`), et indexer aussi
 * l'identifiant du livre, le chemin du chapitre et les positions doublait la taille de l'index
 * (4,2 Go mesurés sur 538 livres, lot Stockage allégé). L'index fusionne ses segments au fil des
 * insertions (`automerge`, posé à sa création).
 *
 * Table `sentence_index` (MIGRATION_43_44) ; l'ancienne `sentence_search` est recopiée puis
 * supprimée par lots en arrière-plan ([SearchIndexRebuilder]).
 */
@Fts4(
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    notIndexed = ["publicationId", "chapterIndex", "resourceHref", "charOffset"],
)
@Entity(tableName = "sentence_index")
data class SentenceFtsEntity(
    val publicationId: String,
    val chapterIndex: Int,
    val resourceHref: String,
    val charOffset: Int,
    val text: String, // seule colonne indexée
)
