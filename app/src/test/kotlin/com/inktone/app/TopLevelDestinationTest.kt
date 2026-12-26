package com.inktone.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TopLevelDestinationTest {

    private val allRoutes = TopLevelDestination.entries.flatMap { it.routes }

    @Test
    fun une_route_appartient_au_plus_a_un_onglet() {
        assertEquals(allRoutes.size, allRoutes.toSet().size)
    }

    @Test
    fun chaque_onglet_commence_par_sa_route_racine() {
        TopLevelDestination.entries.forEach { tab ->
            assertEquals(tab.name, tab.route::class, tab.routes.first())
        }
    }

    @Test
    fun les_ecrans_de_detail_gardent_l_onglet_de_leur_parent() {
        assertTrue(GenresRoute::class in TopLevelDestination.LIBRARY.routes)
        assertTrue(TagsRoute::class in TopLevelDestination.LIBRARY.routes)
        assertTrue(LibraryDetailRoute::class in TopLevelDestination.LIBRARY.routes)
    }

    @Test
    fun les_statistiques_gardent_l_onglet_plus() {
        listOf(StatisticsRoute::class, BookStatisticsRoute::class)
            .forEach { assertTrue(it.simpleName, it in TopLevelDestination.MORE.routes) }
    }

    @Test
    fun les_ecrans_de_tache_ouverts_depuis_plus_n_ont_pas_de_barre() {
        listOf(
            SettingsRoute::class, PronunciationRulesRoute::class, DictionariesRoute::class, DictionaryCatalogRoute::class, ThemeGalleryRoute::class,
            ThemeStudioRoute::class, SyncRoute::class, OpdsRoute::class, AboutRoute::class,
            ReadingJournalRoute::class, VocabularyRoute::class,
        ).forEach { assertFalse(it.simpleName, it in allRoutes) }
    }

    @Test
    fun le_lecteur_l_onboarding_et_la_recherche_n_ont_pas_d_onglet() {
        listOf(ReaderRoute::class, OnboardingRoute::class, SearchRoute::class)
            .forEach { assertFalse(it.simpleName, it in allRoutes) }
    }
}
