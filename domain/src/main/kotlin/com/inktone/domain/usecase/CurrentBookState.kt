package com.inktone.domain.usecase

/**
 * Livre en cours, tel que [GetCurrentBookUseCase] le résume : sa progression et le
 * temps déjà passé dessus. La mise en forme (temps restant, pourcentage) revient à
 * l'écran qui l'affiche, dans la langue de l'interface.
 */
data class CurrentBookState(
    val id: String,
    val title: String,
    val coverUri: String?,
    /** Progression 0..1 (`Publication.progressionAt`), `null` si inconnue. */
    val progressPercent: Float?,
    val totalBookTimeMs: Long = 0,
    /** Longueur du livre en caractères (`ChapterLengths.total`), `null` si inconnue. */
    val totalChars: Int? = null,
    /** Format de la couverture (`Publication.coverAspectRatio`), `null` si inconnu. */
    val coverAspectRatio: Float? = null,
)
