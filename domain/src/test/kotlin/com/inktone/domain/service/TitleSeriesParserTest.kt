package com.inktone.domain.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleSeriesParserTest {

    private fun best(title: String): ParsedTitleSeries? = TitleSeriesParser.parse(title).firstOrNull()

    @Test
    fun `les motifs de prefixe sont lus`() {
        assertEquals("Harry Potter" to 1f, best("Harry Potter - T01 - Harry Potter à l'école des sorciers")?.let { it.seriesName to it.index })
        assertEquals("Boston Belles" to 2f, best("Boston Belles T2 : The Hunter")?.let { it.seriesName to it.index })
        assertEquals("Les Dossiers maudits" to 4f, best("Les Dossiers maudits Tome 4 - Sang et Maléfices")?.let { it.seriesName to it.index })
        assertEquals("Reverend Insanity" to 1f, best("Reverend Insanity, Vol.1- A Demon's Nature Doesn't Change")?.let { it.seriesName to it.index })
        assertEquals("Le Comte de Monte-Cristo" to 2f, best("Le Comte de Monte-Cristo - Tome II")?.let { it.seriesName to it.index })
        assertEquals("Les Immortels" to 1f, best("Les Immortels 01 - La Compagne")?.let { it.seriesName to it.index })
        assertEquals("Jack Reacher" to 3f, best("Jack Reacher 03 Des gages pour l'enfer")?.let { it.seriesName to it.index })
    }

    @Test
    fun `les motifs de suffixe et de crochets sont lus`() {
        assertEquals("Une enquête de Maya Gray" to 1f, best("La 1re Femme : Homicide (Une enquête de Maya Gray – Tome 1)")?.let { it.seriesName to it.index })
        assertEquals("Un Trône Pour Des Sœurs" to 2f, best("Une Cour de Voleurs (Un Trône Pour Des Sœurs, Tome Deux)")?.let { it.seriesName to it.index })
        assertEquals("L'Empire Brisé" to 1f, best("[L'Empire Brisé, T1] Le Prince Écorché")?.let { it.seriesName to it.index })
        assertEquals("Rougon-Macquart" to 11f, best("Au Bonheur des Dames [Rougon-Macquart XI]")?.let { it.seriesName to it.index })
        assertEquals("Un thriller à suspense de May Moore" to 5f, best("Ne Jamais Pardonner (Un thriller à suspense de May Moore — Tome 5) (French Edition)")?.let { it.seriesName to it.index })
    }

    @Test
    fun `un marqueur en tete avant les deux-points l'emporte sur le suffixe`() {
        val parsed = best("Éducation meurtrière T2 : Promotion funeste Scholomance - Leçon no 2")
        assertEquals("Éducation meurtrière", parsed?.seriesName)
        assertEquals(2f, parsed?.index)
    }

    @Test
    fun `un titre avec la serie apres l'oeuvre est lu`() {
        val parsed = best("Le Chemin des dagues: La Roue du Temps, T8 (BRA.FANTASY) (French Edition)")
        assertEquals("La Roue du Temps", parsed?.seriesName)
        assertEquals(8f, parsed?.index)
    }

    @Test
    fun `l'integrale dans une parenthese ne devient pas le nom de la serie`() {
        val parsed = best("Les annales de la Compagnie noire (L'Intégrale - Tome 4)")
        assertEquals("Les annales de la Compagnie noire", parsed?.seriesName)
        assertEquals(4f, parsed?.index)

        val range = best("L'Arcane des Épées - Intégrale (tomes 1 à 8)")
        assertEquals("L'Arcane des Épées", range?.seriesName)
        assertNull(range?.index)
    }

    @Test
    fun `un marqueur seul dans une parenthese prend le titre qui precede`() {
        assertEquals("L’ESPION X. 323" to 2f, best("L’ESPION X. 323 (Volume II) - LE CANON DU SOMMEIL")?.let { it.seriesName to it.index })
    }

    @Test
    fun `les titres qui ne sont pas des series ne produisent rien`() {
        listOf(
            "Secteur 7",
            "1984",
            "Fahrenheit 451",
            "61 heures",
            "Le train de 16h50",
            "Star Wars V",
            "2016 - Chanson douce",
            "La zone du dehors",
        ).forEach { title ->
            assertTrue("« $title » ne doit pas être lu comme une série", TitleSeriesParser.parse(title).isEmpty())
        }
    }

    @Test
    fun `un marqueur colle au nom reste attache au nom`() {
        assertEquals("la divine comedie", SeriesNormalizer.normalize(best("LA DIVINE COMÉDIE TOME I : L’ENFER")!!.seriesName))
        assertEquals(1f, best("LA DIVINE COMÉDIE TOME I : L’ENFER")?.index)
    }

    @Test
    fun `une plage de tomes ou un compte de livres n'est pas un tome`() {
        listOf(
            "Lemaitre Camille Verhoeven 001-003",
            "Commandant Camille Verhoeven 1-3",
            "A Game of Thrones 5-Book Bundle: A Song of Ice and Fire Series",
        ).forEach { title ->
            assertTrue(title, TitleSeriesParser.parse(title).none { it.pattern == ParsedTitleSeries.Pattern.BARE_NUMBER })
        }
    }

    @Test
    fun `un numero separe par des espaces reste un tome`() {
        assertEquals(3f, best("Jack Reacher 03 - Des gages pour l'enfer")?.index)
    }
}
