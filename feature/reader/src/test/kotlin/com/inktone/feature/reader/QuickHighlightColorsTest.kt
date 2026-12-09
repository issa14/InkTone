package com.inktone.feature.reader

import com.inktone.domain.model.AnnotationColor
import org.junit.Assert.assertEquals
import org.junit.Test

/** Audit UX 10 : la barre de sélection propose d'abord les couleurs récentes. */
class QuickHighlightColorsTest {

    @Test
    fun sans_couleur_recente_la_palette_dans_son_ordre() {
        assertEquals(AnnotationColor.PRESETS, orderedAnnotationColors(emptyList()))
    }

    @Test
    fun les_recentes_viennent_en_tete_sans_doublon() {
        val custom = AnnotationColor(0xFF123456.toInt())
        val ordered = orderedAnnotationColors(listOf(custom, AnnotationColor.BLUE))
        assertEquals(listOf(custom, AnnotationColor.BLUE, AnnotationColor.YELLOW, AnnotationColor.GREEN), ordered.take(4))
        assertEquals(ordered.distinct(), ordered)
        assertEquals(6, ordered.size)
    }
}
