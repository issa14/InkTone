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
        assertTrue(LibraryDetailRoute::class in TopLevelDestination.LIBRARY.routes)
        assertTrue(BookStatisticsRoute::class in TopLevelDestination.STATISTICS.routes)
    }

    @Test
    fun le_lecteur_l_onboarding_et_les_reglages_n_ont_pas_d_onglet() {
        listOf(
            ReaderRoute::class, OnboardingRoute::class, SettingsRoute::class, SearchRoute::class,
            SyncRoute::class, OpdsRoute::class, ThemeGalleryRoute::class, AboutRoute::class,
        ).forEach { assertFalse(it.simpleName, it in allRoutes) }
    }
}
