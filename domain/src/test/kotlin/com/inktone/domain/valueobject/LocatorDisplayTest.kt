package com.inktone.domain.valueobject

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocatorDisplayTest {

    @Test
    fun `une page de PDF est reconnue comme page fixe`() {
        assertTrue(Locator(resourceHref = "page-30", chapterIndex = 30, charOffset = 0).isFixedPage)
    }

    @Test
    fun `une ressource d'EPUB reste un chapitre, meme nommee comme une page`() {
        assertFalse(Locator("OEBPS/ch2.xhtml", 2, charOffset = 10).isFixedPage)
        assertFalse(Locator("OEBPS/page-3.xhtml", 2, charOffset = 0).isFixedPage)
        assertFalse(Locator("page-3.xhtml", 2, charOffset = 0).isFixedPage)
    }
}
