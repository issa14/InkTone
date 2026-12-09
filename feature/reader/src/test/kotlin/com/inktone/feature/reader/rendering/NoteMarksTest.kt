package com.inktone.feature.reader.rendering

import androidx.compose.ui.text.buildAnnotatedString
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.valueobject.Locator
import org.junit.Assert.assertEquals
import org.junit.Test

/** Audit UX 16 : seule la fin d'un passage noté porte un repère, dans le bloc où il finit. */
class NoteMarksTest {

    private fun annotation(start: Int, end: Int, note: String?) = Annotation(
        id = "an-$start", publicationId = "pub-1",
        startLocator = Locator(resourceHref = "ch0.xhtml", chapterIndex = 0, charOffset = start),
        endLocator = Locator(resourceHref = "ch0.xhtml", chapterIndex = 0, charOffset = end),
        color = AnnotationColor.YELLOW, content = note, createdAt = 0L, updatedAt = 0L,
    )

    /** Bloc couvrant les offsets globaux 100 à 119, texte local de 20 caractères. */
    private fun marksFor(annotation: Annotation): List<Int> {
        val text = buildAnnotatedString {
            append("a".repeat(20))
            val localEnd = (minOf(annotation.endLocator.charOffset, 120) - 100).coerceIn(0, 20)
            addNoteMark(annotation, globalEndExclusive = 120, localEndExclusive = localEnd)
        }
        return noteMarkOffsets(text)
    }

    @Test
    fun une_note_qui_finit_dans_le_bloc_y_pose_son_repere_sur_son_dernier_caractere() {
        assertEquals(listOf(9), marksFor(annotation(start = 102, end = 110, note = "Voir Leibniz")))
    }

    @Test
    fun un_surlignage_sans_note_n_a_pas_de_repere() {
        assertEquals(emptyList<Int>(), marksFor(annotation(start = 102, end = 110, note = null)))
        assertEquals(emptyList<Int>(), marksFor(annotation(start = 102, end = 110, note = "  ")))
    }

    @Test
    fun une_note_qui_continue_au_bloc_suivant_n_y_pose_pas_de_repere() {
        assertEquals(emptyList<Int>(), marksFor(annotation(start = 110, end = 130, note = "Suite")))
    }
}
