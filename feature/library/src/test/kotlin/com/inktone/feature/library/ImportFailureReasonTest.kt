package com.inktone.feature.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImportFailureReasonTest {

    @Test
    fun `un livre a mise en page fixe dit pourquoi son rendu differe`() {
        assertEquals(R.string.import_note_fixed_layout, importFailureReason("success_fixed_layout"))
        assertNull(importFailureReason("success"))
    }
}
