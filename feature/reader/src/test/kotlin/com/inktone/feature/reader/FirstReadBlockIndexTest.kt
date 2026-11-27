package com.inktone.feature.reader

import androidx.compose.foundation.lazy.LazyListItemInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Garde-fou K3 : la reprise en mode défilement ne recule pas à l'ouverture. */
class FirstReadBlockIndexTest {

    private fun item(index: Int, offset: Int, size: Int) = object : LazyListItemInfo {
        override val index = index
        override val key: Any = index
        override val offset = offset
        override val size = size
    }

    @Test
    fun un_paragraphe_loge_dans_la_marge_haute_n_est_pas_la_position_de_lecture() {
        // Après scrollToItem(12) : le 11 finit pile au début de la zone de texte, dans la marge.
        val visible = listOf(item(11, offset = -300, size = 300), item(12, offset = 0, size = 200), item(13, offset = 200, size = 400))
        assertEquals(12, firstReadBlockIndex(visible))
    }

    @Test
    fun un_paragraphe_qui_deborde_sous_la_marge_reste_la_position_de_lecture() {
        val visible = listOf(item(11, offset = -300, size = 301), item(12, offset = 1, size = 200))
        assertEquals(11, firstReadBlockIndex(visible))
    }

    @Test
    fun aucune_position_sans_paragraphe_mesure() {
        assertNull(firstReadBlockIndex(emptyList()))
    }
}
