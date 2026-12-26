package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryLanguagesTest {

    private fun dictionary(name: String) = InstalledDictionary("1", name, 1)

    @Test
    fun `les langues se lisent dans le nom des dictionnaires proposes`() {
        assertEquals(DictionaryLanguages("fr", "fr"), DictionaryLanguages.ofName("reader.dict FR"))
        assertEquals(DictionaryLanguages("fr", "en"), DictionaryLanguages.ofName("reader.dict FR-EN"))
        assertEquals(DictionaryLanguages("fr", "es"), DictionaryLanguages.ofName("français-español FreeDict+WikDict dictionary (fr-es)"))
        assertNull(DictionaryLanguages.ofName("XMLittré"))
    }

    @Test
    fun `seul un dictionnaire de la langue du livre, sans traduction, definit`() {
        assertTrue(dictionary("reader.dict FR").defines("fr"))
        assertFalse(dictionary("reader.dict FR").defines("en"))
        assertFalse(dictionary("FreeDict (fr-en)").defines("fr"))
        assertTrue(dictionary("FreeDict (fr-en)").covers("fr"))
        assertTrue("un dictionnaire ajouté par fichier n'est pas écarté", dictionary("XMLittré").defines("fr"))
        assertTrue("livre sans langue", dictionary("reader.dict FR").defines(null))
    }
}
