package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FixedPageRegionTest {

    @Test
    fun `une region vide ou hors de la page est refusee`() {
        assertThrows(IllegalArgumentException::class.java) { FixedPageRegion(100, 100, 0, 0, 0, 10) }
        assertThrows(IllegalArgumentException::class.java) { FixedPageRegion(100, 100, -1, 0, 10, 10) }
        assertThrows(IllegalArgumentException::class.java) { FixedPageRegion(100, 100, 95, 0, 10, 10) }
    }

    @Test
    fun `la page entiere compte quatre octets par pixel`() {
        assertEquals(800, FixedPageRegion.wholePage(10, 20).byteCount)
    }

    @Test
    fun `une taille de page nulle est refusee`() {
        assertThrows(IllegalArgumentException::class.java) { FixedPageSize(0, 10) }
        assertEquals(0.5f, FixedPageSize(100, 200).aspect, 0f)
    }
}

class FixedPageLinkTest {

    @Test
    fun `un lien mene a une page ou a une adresse, jamais aux deux ni a rien`() {
        assertThrows(IllegalArgumentException::class.java) { FixedPageLink(0f, 0f, 1f, 1f) }
        assertThrows(IllegalArgumentException::class.java) { FixedPageLink(0f, 0f, 1f, 1f, targetPage = 2, uri = "https://a") }
        assertThrows(IllegalArgumentException::class.java) { FixedPageLink(0.5f, 0f, 0.5f, 1f, targetPage = 2) }
    }

    @Test
    fun `la marge rattrape un doigt pose a cote`() {
        val link = FixedPageLink(0.2f, 0.2f, 0.4f, 0.3f, targetPage = 3)
        assertEquals(true, link.contains(0.3f, 0.25f))
        assertEquals(false, link.contains(0.45f, 0.25f))
        assertEquals(true, link.contains(0.45f, 0.25f, slopX = 0.06f))
    }
}
