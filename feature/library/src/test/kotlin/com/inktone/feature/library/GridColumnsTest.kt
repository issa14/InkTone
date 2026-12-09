package com.inktone.feature.library

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Audit UX 27 : la grille garde des titres lisibles en grande police. */
class GridColumnsTest {

    @Test
    fun trois_colonnes_sur_telephone_jusqu_a_une_police_de_1_3() {
        assertEquals(3, gridColumnsFor(384.dp, 1f))
        assertEquals(3, gridColumnsFor(384.dp, 1.3f))
    }

    @Test
    fun deux_colonnes_en_tres_grande_police() {
        assertEquals(2, gridColumnsFor(384.dp, 2f))
    }

    @Test
    fun la_largeur_ajoute_des_colonnes() {
        assertEquals(6, gridColumnsFor(800.dp, 1f))
    }
}
