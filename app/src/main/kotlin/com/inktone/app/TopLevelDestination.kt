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
 * une route absente de toutes les listes (Lecteur, onboarding, recherche)
 * masque la barre.
 */
enum class TopLevelDestination(
    val label: String,
    val symbol: AppSymbol,
    val route: Any,
    val routes: List<KClass<*>>,
) {
    READING("Lecture", AppSymbol.ReadingNow, ReadingRoute, listOf(ReadingRoute::class)),
    LIBRARY("Livres", AppSymbol.Books, LibraryRoute, listOf(LibraryRoute::class, GenresRoute::class, LibraryDetailRoute::class)),
    NOTES("Notes", AppSymbol.Bookmarks, BookmarksRoute, listOf(BookmarksRoute::class)),
    // D8 : tout ce que Plus ouvre garde la barre, onglet Plus surligné. Exception : le
    // journal de lecture, écran de contenu plein format, sans barre (lot Statistiques du lecteur).
    MORE(
        "Plus",
        AppSymbol.More,
        PlusRoute,
        listOf(
            PlusRoute::class, StatisticsRoute::class, BookStatisticsRoute::class, SyncRoute::class, OpdsRoute::class,
            SettingsRoute::class, PronunciationRulesRoute::class, ThemeGalleryRoute::class, ThemeStudioRoute::class,
            AboutRoute::class,
        ),
    ),
}

/** Onglet de la destination courante, ou `null` si la barre doit être masquée. */
fun NavDestination.topLevelDestination(): TopLevelDestination? =
    TopLevelDestination.entries.firstOrNull { tab -> tab.routes.any { hasRoute(it) } }
