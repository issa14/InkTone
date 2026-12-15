package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.inktone.feature.reader.rendering.ImageZoom
import com.inktone.feature.reader.rendering.fittedSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageZoomTest {

    // Écran portrait, image paysage : ajustée à 1000 × 500, centrée.
    private val viewport = Size(1000f, 2000f)
    private val content = Size(2000f, 1000f)

    @Test
    fun l_image_est_ajustee_sans_rognage() {
        assertEquals(Size(1000f, 500f), fittedSize(viewport, content))
        assertEquals(viewport, fittedSize(viewport, Size.Unspecified))
    }

    @Test
    fun le_point_sous_les_doigts_reste_sous_les_doigts() {
        val centroid = Offset(800f, 1000f)
        val zoom = ImageZoom().transformed(2f, centroid, Offset.Zero, viewport, content)

        // Point de l'image sous le centroïde avant : 300 px à droite du centre. Après ×2 : 600 px,
        // compensés par un décalage de -300 px.
        assertEquals(2f, zoom.scale)
        assertEquals(Offset(-300f, 0f), zoom.offset)
    }

    @Test
    fun le_glissement_ne_decolle_pas_l_image_du_bord() {
        val zoomed = ImageZoom(scale = 2f)
        val dragged = zoomed.transformed(1f, Offset.Zero, Offset(5000f, 5000f), viewport, content)

        // Largeur zoomée 2000 sur 1000 : 500 px de marge de chaque côté. Hauteur zoomée 1000
        // sur 2000 : l'image tient en hauteur, aucun déplacement vertical.
        assertEquals(Offset(500f, 0f), dragged.offset)
    }

    @Test
    fun l_echelle_reste_entre_l_image_entiere_et_huit_fois() {
        assertEquals(1f, ImageZoom().transformed(0.2f, Offset.Zero, Offset.Zero, viewport, content).scale)
        assertEquals(8f, ImageZoom(scale = 6f).transformed(4f, Offset.Zero, Offset.Zero, viewport, content).scale)
    }

    @Test
    fun revenir_a_l_image_entiere_la_recentre() {
        val back = ImageZoom(scale = 3f, offset = Offset(400f, 0f))
            .transformed(0.1f, Offset(200f, 300f), Offset.Zero, viewport, content)

        assertEquals(ImageZoom(), back)
    }

    @Test
    fun le_double_appui_zoome_vers_le_point_touche_puis_revient() {
        val zoomed = ImageZoom().toggled(Offset(700f, 1000f), viewport, content)

        assertTrue(zoomed.isZoomed)
        assertEquals(ImageZoom.DOUBLE_TAP_SCALE, zoomed.scale)
        assertEquals(Offset(-300f, 0f), zoomed.offset)
        assertFalse(zoomed.toggled(Offset(700f, 1000f), viewport, content).isZoomed)
    }
}
