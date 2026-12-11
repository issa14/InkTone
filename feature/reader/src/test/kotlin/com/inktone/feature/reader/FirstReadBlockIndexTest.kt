package com.inktone.feature.reader

import androidx.compose.foundation.lazy.LazyListItemInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Garde-fou K3 : la position remontée en mode défilement ne recule pas, ni à l'ouverture ni au changement de chapitre. */
class FirstReadBlockIndexTest {

    private fun item(index: Int, offset: Int, size: Int, chapter: Int = 3) = object : LazyListItemInfo {
        override val index = index
        override val key: Any = "$chapter-${index * 100}"
        override val offset = offset
        override val size = size
    }

    @Test
    fun un_paragraphe_loge_dans_la_marge_haute_n_est_pas_la_position_de_lecture() {
        // Après scrollToItem(12) : le 11 finit pile au début de la zone de texte, dans la marge.
        val visible = listOf(item(11, offset = -300, size = 300), item(12, offset = 0, size = 200), item(13, offset = 200, size = 400))
        assertEquals(12, firstReadBlockIndex(visible, chapterIndex = 3))
    }

    @Test
    fun un_paragraphe_qui_deborde_sous_la_marge_reste_la_position_de_lecture() {
        val visible = listOf(item(11, offset = -300, size = 301), item(12, offset = 1, size = 200))
        assertEquals(11, firstReadBlockIndex(visible, chapterIndex = 3))
    }

    @Test
    fun aucune_position_sans_paragraphe_mesure() {
        assertNull(firstReadBlockIndex(emptyList(), chapterIndex = 3))
    }

    @Test
    fun une_liste_encore_sur_l_ancien_chapitre_ne_donne_aucune_position() {
        // Navigation vers le chapitre 3 : la liste montre encore le chapitre 0 le temps d'une mise en page.
        val visible = listOf(item(0, offset = 0, size = 200, chapter = 0), item(1, offset = 200, size = 200, chapter = 0))
        assertNull(firstReadBlockIndex(visible, chapterIndex = 3))
    }

    @Test
    fun la_cle_d_un_paragraphe_donne_son_chapitre() {
        assertEquals(12, chapterOfScrollBlockKey("12-4500"))
        assertEquals(3, chapterOfScrollBlockKey("3-b7"))
        assertNull(chapterOfScrollBlockKey(42))
        assertNull(chapterOfScrollBlockKey("sans-chapitre"))
    }
}
