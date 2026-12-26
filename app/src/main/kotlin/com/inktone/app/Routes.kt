package com.inktone.app

import kotlinx.serialization.Serializable

/**
 * Routes typées (Tâche 9bis.0.1/9bis.2) — Compose Navigation 2.8+,
 * remplace l'état `AppScreen` à 3 cas (Phase 7) et les chaînes de
 * caractères du legacy (`"reader/{bookId}?jumpChapter=..."`). Le
 * compilateur garantit la cohérence des arguments, plus de
 * désérialisation manuelle de query params.
 *
 * `ReaderRoute` reprend les primitifs déjà définis par
 * `ReaderIntent.OpenPublication` (feature/reader) plutôt que le
 * `jumpChapter`/`jumpSentence` du plan initial — `MainActivity` n'a pas
 * le droit de dépendre de `domain` (Blueprint §12.4), ces champs sont
 * déjà la forme primitive utilisée pour franchir cette frontière.
 */
@Serializable
data class ReaderRoute(
    val publicationId: String,
    val targetResourceHref: String? = null,
    val targetChapterIndex: Int? = null,
    val targetCharOffset: Int? = null,
    val targetParagraphIndex: Int? = null,
    val targetPageOffsetY: Float? = null,
    val targetTextBefore: String? = null,
    val targetTextAfter: String? = null,
    /** Lot 4, tâche 4.7 — arrivée depuis « Marque-pages et notes » : flash différé du passage visé. */
    val flashOnArrival: Boolean = false,
    /** Bouton Play de la carte Reprendre : démarre le TTS automatiquement à l'arrivée. */
    val autoStartTts: Boolean = false,
    /** Onglet Notes : la cible ouvre un détour, la position de lecture ne bouge pas (lot Détour). */
    val asDetour: Boolean = false,
)

@Serializable
object LibraryRoute

/** Lot 10 — premier lancement uniquement (UserPreferences.hasSeenOnboarding). */
@Serializable
object OnboardingRoute

/** Onglet Lecture : livre en cours, objectif du jour, récemment ouverts (Lot Navigation basse). */
@Serializable
object ReadingRoute

/**
 * Recherche plein texte. [publicationId] : livre ouvert dans le Lecteur, la
 * recherche y est limitée ; `null` : toute la bibliothèque (audit UX A3).
 * [query] : texte cherché d'emblée, sélectionné dans le Lecteur.
 */
@Serializable
data class SearchRoute(val publicationId: String? = null, val query: String? = null)

@Serializable
data object SettingsRoute

/** Lot 11, tâche 11.6 — dernière des 4 destinations masquées au lot 1 (drawer). */
@Serializable
object SyncRoute

/** Lot 13, tâche 13.6 — destination « Catalogues OPDS » (drawer b4, ADR-023). */
@Serializable
data class OpdsRoute(
    /** Arrivée depuis la bibliothèque vide : le catalogue de livres gratuits s'ouvre directement (audit UX 3). */
    val openFreeBooks: Boolean = false,
)

/**
 * Vue web d'un catalogue site web (ADR-033). Le nom de [catalogId] est lu par
 * `WebCatalogViewModel.CATALOG_ID_KEY` : les deux changent ensemble.
 */
@Serializable
data class WebCatalogRoute(val catalogId: String)

@Serializable
object PronunciationRulesRoute

/** Dictionnaires hors ligne, ouverts depuis les Réglages. */
@Serializable
object DictionariesRoute

/** Dictionnaires libres à télécharger, ouverts depuis les dictionnaires. */
@Serializable
object DictionaryCatalogRoute

/** Mots cherchés pendant la lecture, ouverts depuis Plus. */
@Serializable
object VocabularyRoute

@Serializable
object StatisticsRoute

/** Onglet Plus : statistiques, synchronisation, catalogues, réglages (Lot Navigation basse, palier C). */
@Serializable
object PlusRoute

@Serializable
data class BookStatisticsRoute(val bookId: String)

/** Journal de lecture, ouvert sur [month] (1 à 12) de [year]. */
@Serializable
data class ReadingJournalRoute(val year: Int, val month: Int)

@Serializable
object BookmarksRoute

@Serializable
data class FreeNoteEditorRoute(val noteId: String? = null)

@Serializable
object AboutRoute

/** Lot 9 — pied de drawer, "Thèmes" réactivé. */
@Serializable
object ThemeGalleryRoute

/** Lot 9 — themeId null = création (carte pointillée), non-null = édition (icône crayon). */
@Serializable
data class ThemeStudioRoute(val themeId: String? = null)

/**
 * Lot 2a.4 — écran de détail Séries/Genres/Étiquettes, un seul écran réutilisable
 * pour les trois cas. `category` reste une chaîne brute ("series"/"genre"/"tag")
 * plutôt que l'enum `LibraryDetailCategory` de `feature:library` : ce
 * module n'a pas le plugin kotlinx.serialization (seuls `app`/`data`
 * l'ont), même raison que les primitifs de [ReaderRoute].
 */
@Serializable
data class LibraryDetailRoute(val category: String, val value: String)

/** Écran « Infos du livre » : correction du titre et des auteurs (point P2). */
@Serializable
data class PublicationInfoRoute(val publicationId: String)

/** Genres de la bibliothèque, ouverts depuis les filtres de Livres. */
@Serializable
object GenresRoute

/** Étiquettes du lecteur, ouvertes depuis les filtres de Livres. */
@Serializable
object TagsRoute

/** Séries de la bibliothèque, ouvertes depuis les filtres de Livres. */
@Serializable
object SeriesRoute

