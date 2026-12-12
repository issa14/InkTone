package com.inktone.feature.library

import com.inktone.domain.model.Publication
import java.util.Locale

/** Statut de lecture d'une saga, dérivé des états de ses volumes. */
enum class SeriesSagaStatus { A_DEMARRER, EN_COURS, TERMINEE }

/**
 * Progression de lecture d'une série, calculée par [seriesProgress] : règles
 * partagées entre la grille Séries et le détail d'une série — jamais deux
 * calculs pour la même question.
 *
 * Un tome numéroté est un [Publication.seriesEffectiveIndex] **entier**
 * (`1f`, `2f`…) ; les index décimaux (`1,5`) ont un repère à l'écran mais ne
 * comptent ni dans [numberedCount] ni dans les trous. Sans aucun numéroté,
 * le statut et le tome ciblé retombent sur tous les volumes du groupe.
 */
data class SeriesProgress(
    /** Index entiers distincts, triés croissants. */
    val numberedIndexes: List<Float>,
    /** Parmi [numberedIndexes], ceux dont **tous** les livres sont terminés. */
    val readIndexes: List<Float>,
    /**
     * Index entiers manquants de 1 (ou du premier présent s'il vaut 0) jusqu'au dernier présent :
     * une série qui commence au T3 a perdu T1 et T2. Rien n'est supposé après le dernier.
     */
    val missingIndexes: List<Float>,
    val status: SeriesSagaStatus,
    /** Livre à proposer (« Continuer », « Commencer », « Relire »), jamais null hors série vide. */
    val targetedPublicationId: String?,
    /** Index du livre ciblé, null quand il est sans numéro (repère « HS »). */
    val targetedIndex: Float?,
    val numberedCount: Int,
    val numberedReadCount: Int,
) {
    val hasNumberedVolumes: Boolean get() = numberedCount > 0
}

/**
 * Tome numéroté : index entier non négatif. `index - index.toInt() == 0f`
 * tolère les valeurs comme `2.0f` lues depuis les métadonnées.
 */
internal fun isIntegerVolumeIndex(index: Float): Boolean = index >= 0f && index - index.toInt() == 0f

/**
 * Repère de tome affiché devant une ligne du détail : « T1 », « T1,5 »
 * (séparateur décimal français). `null` sans numéro — l'écran affiche alors
 * « HS » via ses resources, le repère numérique n'est pas traduisible.
 */
internal fun tomeLabel(index: Float?): String? = when {
    index == null -> null
    isIntegerVolumeIndex(index) -> "T${index.toInt()}"
    else -> "T" + String.format(Locale.FRENCH, "%.1f", index)
}

/**
 * Progression d'une série. [startedIds] : livres ayant un état de reprise
 * ([com.inktone.domain.model.ReadingState]) — un livre entamé dont la
 * progression est inconnue reste « en cours ».
 */
fun seriesProgress(
    books: List<Publication>,
    startedIds: Set<String>,
): SeriesProgress {
    val finished: (Publication) -> Boolean = { it.finishedAt != null }
    val startedUnfinished: (Publication) -> Boolean = { it.id in startedIds && it.finishedAt == null }

    val numberedBooks = books.filter { it.seriesEffectiveIndex?.let(::isIntegerVolumeIndex) == true }
    val indexes = numberedBooks.mapNotNull { it.seriesEffectiveIndex }.distinct().sorted()

    if (indexes.isEmpty()) {
        // Pas de tome numéroté : le statut et la cible portent sur tous les volumes,
        // dans l'ordre des titres (ordre d'affichage du détail sans numéros).
        val ordered = books.sortedBy { it.title }
        return SeriesProgress(
            numberedIndexes = emptyList(),
            readIndexes = emptyList(),
            missingIndexes = emptyList(),
            status = sagaStatusOf(ordered, finished, startedUnfinished),
            targetedPublicationId = targetOf(ordered, startedUnfinished, finished)?.id,
            targetedIndex = null,
            numberedCount = 0,
            numberedReadCount = 0,
        )
    }

    val byIndex = numberedBooks.groupBy { it.seriesEffectiveIndex }
    val read = indexes.filter { index -> byIndex.getValue(index).all(finished) }
    val present = indexes.mapTo(HashSet()) { it.toInt() }
    val missing = (minOf(1, indexes.first().toInt())..indexes.last().toInt())
        .filterNot { it in present }
        .map { it.toFloat() }

    val targetIndex = indexes.firstOrNull { index -> byIndex.getValue(index).any(startedUnfinished) }
        ?: indexes.firstOrNull { index -> byIndex.getValue(index).none(finished) }
        ?: indexes.firstOrNull()
    val targetBook = targetIndex?.let { index ->
        val copies = byIndex.getValue(index)
        copies.firstOrNull(startedUnfinished)
            ?: copies.firstOrNull { !finished(it) }
            ?: copies.first()
    }

    return SeriesProgress(
        numberedIndexes = indexes,
        readIndexes = read,
        missingIndexes = missing,
        status = sagaStatusOf(numberedBooks, finished, startedUnfinished),
        targetedPublicationId = targetBook?.id,
        targetedIndex = targetIndex,
        numberedCount = indexes.size,
        numberedReadCount = read.size,
    )
}

/**
 * Terminée : tous les volumes de la portée sont lus. À démarrer : ni un seul
 * volume lu ni un seul entamé. En cours : tout le reste — un tome entamé, ou
 * un tome lu suivi d'un tome vierge, compte déjà comme une saga en cours.
 */
private fun sagaStatusOf(
    scope: List<Publication>,
    finished: (Publication) -> Boolean,
    startedUnfinished: (Publication) -> Boolean,
): SeriesSagaStatus = when {
    scope.isNotEmpty() && scope.all(finished) -> SeriesSagaStatus.TERMINEE
    scope.none(finished) && scope.none(startedUnfinished) -> SeriesSagaStatus.A_DEMARRER
    else -> SeriesSagaStatus.EN_COURS
}

/** Tome entamé non terminé, sinon premier non lu, sinon le premier (relecture). */
private fun targetOf(
    ordered: List<Publication>,
    startedUnfinished: (Publication) -> Boolean,
    finished: (Publication) -> Boolean,
): Publication? = ordered.firstOrNull(startedUnfinished)
    ?: ordered.firstOrNull { !finished(it) }
    ?: ordered.firstOrNull()
