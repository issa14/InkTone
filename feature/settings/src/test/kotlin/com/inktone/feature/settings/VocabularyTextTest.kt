package com.inktone.feature.settings

import com.inktone.domain.model.VocabularyWord
import org.junit.Assert.assertEquals
import org.junit.Test

class VocabularyTextTest {

    @Test
    fun chaque_mot_tient_sur_une_ligne_de_quatre_colonnes() {
        val words = listOf(
            VocabularyWord("phare", "Tour\tà feu", "Le phare\ns'alluma.", "Le livre", null, null, 0L),
            VocabularyWord("cheval", "Animal", null, null, null, null, 0L),
        )
        assertEquals("phare\tTour à feu\tLe phare s'alluma.\tLe livre\ncheval\tAnimal\t\t", vocabularyAsText(words))
    }
}
