package com.inktone.feature.reader

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.inktone.domain.model.FixedPageLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkAtTest {

    private val page = Rect(0f, 0f, 1_000f, 2_000f)
    private val toc = FixedPageLink(0.1f, 0.25f, 0.5f, 0.3f, targetPage = 17)

    @Test
    fun `un appui dans le lien le trouve, ailleurs non`() {
        assertEquals(toc, linkAt(listOf(toc), PageFrame.FULL, page, Offset(300f, 550f), slopPx = 0f))
        assertNull(linkAt(listOf(toc), PageFrame.FULL, page, Offset(800f, 550f), slopPx = 0f))
    }

    @Test
    fun `sur une page rognee le lien est cherche dans la page entiere`() {
        // Cadre 0,1–0,9 : le bord gauche affiché est à 10 % de la page.
        val frame = PageFrame(0.1f, 0.1f, 0.9f, 0.9f)
        // x affiché 0 → 0,1 de la page, y affiché 0,1875 × 0,8 + 0,1 = 0,25.
        assertEquals(toc, linkAt(listOf(toc), frame, page, Offset(10f, 375f), slopPx = 0f))
    }

    @Test
    fun `la marge du doigt et le plus petit lien l'emportent`() {
        val inner = FixedPageLink(0.2f, 0.26f, 0.25f, 0.28f, uri = "https://exemple.fr")
        assertEquals(inner, linkAt(listOf(toc, inner), PageFrame.FULL, page, Offset(220f, 540f), slopPx = 0f))
        assertEquals(toc, linkAt(listOf(toc), PageFrame.FULL, page, Offset(505f, 550f), slopPx = 10f))
    }
}
