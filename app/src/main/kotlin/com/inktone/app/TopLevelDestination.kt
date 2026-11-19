package com.inktone.app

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
 * une route absente de toutes les listes (Lecteur, onboarding, Réglages et ce
 * qu'ils ouvrent) masque la barre.
 */
enum class TopLevelDestination(
    val label: String,
    val symbol: AppSymbol,
    val route: Any,
    val routes: List<KClass<*>>,
) {
    // Palier A : l'onglet Lecture ouvre la liste des Récents, en attendant son
    // écran propre (palier B) ; libellé et icône sont déjà définitifs.
    READING("Lecture", AppSymbol.Reading, RecentsRoute, listOf(RecentsRoute::class)),
    LIBRARY("Livres", AppSymbol.Shelves, LibraryRoute, listOf(LibraryRoute::class, LibraryDetailRoute::class)),
    NOTES("Notes", AppSymbol.Bookmarks, BookmarksRoute, listOf(BookmarksRoute::class)),
    STATISTICS("Stats", AppSymbol.Stats, StatisticsRoute, listOf(StatisticsRoute::class, BookStatisticsRoute::class)),
}

/** Onglet de la destination courante, ou `null` si la barre doit être masquée. */
fun NavDestination.topLevelDestination(): TopLevelDestination? =
    TopLevelDestination.entries.firstOrNull { tab -> tab.routes.any { hasRoute(it) } }
