package com.inktone.app

import androidx.annotation.StringRes
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import com.inktone.core.designsystem.AppSymbol
import kotlin.reflect.KClass

/**
 * Onglets de la barre de navigation basse (Lot Navigation basse), dans leur
 * ordre d'affichage. Libellés courts : un quart de largeur par onglet doit
 * suffire en grande police ; le titre de chaque écran reste le nom complet.
 * [routes] rattache à l'onglet sa route racine puis ses écrans de détail, qui
 * gardent la barre et l'onglet surligné (décision D4) ;
 * une route absente de toutes les listes (Lecteur, onboarding, recherche)
 * masque la barre.
 */
enum class TopLevelDestination(
    @StringRes val labelRes: Int,
    val symbol: AppSymbol,
    val route: Any,
    val routes: List<KClass<*>>,
) {
    READING(R.string.tab_reading, AppSymbol.ReadingNow, ReadingRoute, listOf(ReadingRoute::class)),
    LIBRARY(R.string.tab_books, AppSymbol.Books, LibraryRoute, listOf(LibraryRoute::class, GenresRoute::class, TagsRoute::class, LibraryDetailRoute::class)),
    NOTES(R.string.tab_notes, AppSymbol.Bookmarks, BookmarksRoute, listOf(BookmarksRoute::class)),
    // D8 révisé : seuls les écrans que l'on consulte gardent la barre. Réglages, thèmes,
    // synchronisation, catalogues et À propos sont des écrans de tâche, quittés par la flèche ;
    // le journal de lecture, contenu plein format, n'en a pas non plus.
    MORE(
        R.string.tab_more,
        AppSymbol.More,
        PlusRoute,
        listOf(PlusRoute::class, StatisticsRoute::class, BookStatisticsRoute::class),
    ),
}

/** Onglet de la destination courante, ou `null` si la barre doit être masquée. */
fun NavDestination.topLevelDestination(): TopLevelDestination? =
    TopLevelDestination.entries.firstOrNull { tab -> tab.routes.any { hasRoute(it) } }
