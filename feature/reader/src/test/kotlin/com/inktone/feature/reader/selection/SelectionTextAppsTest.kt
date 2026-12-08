package com.inktone.feature.reader.selection

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionTextAppsTest {

    @Test
    fun `un mot ou une courte locution se definit`() {
        assertTrue(isDefinable("chandelier"))
        assertTrue(isDefinable("  pomme de terre "))
    }

    @Test
    fun `une phrase ne se definit pas`() {
        assertFalse(isDefinable("Il était une fois un roi"))
        assertFalse(isDefinable("anticonstitutionnellement-anticonstitutionnellement"))
        assertFalse(isDefinable("   "))
    }
}
