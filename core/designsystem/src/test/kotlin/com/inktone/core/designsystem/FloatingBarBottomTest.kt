package com.inktone.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingBarBottomTest {

    @Test
    fun `la barre descend vers le trait de gestes, jamais sur les boutons`() {
        assertEquals("trait de gestes", 12, floatingBarBottom(navigation = 24, tappable = 0))
        assertEquals("boutons", 48, floatingBarBottom(navigation = 48, tappable = 48))
        assertEquals("trait masqué", 0, floatingBarBottom(navigation = 0, tappable = 0))
    }
}
