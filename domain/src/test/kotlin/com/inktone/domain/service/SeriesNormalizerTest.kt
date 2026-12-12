package com.inktone.domain.service

import com.inktone.domain.model.SeriesStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeriesNormalizerTest {

    // ─── normalize : les variantes se regroupent sans fusion agressive ─────────────────────────

    @Test
    fun `casse, accents et ligatures donnent la meme cle`() {
        val keys = listOf(
            "Les Gardiens des Âmes",
            "Les gardiens des âmes",
            "Les Gardiens des Ames",
            "LES GARDIENS DES ÂMES",
        ).map(SeriesNormalizer::normalize).distinct()

        assertEquals(listOf("les gardiens des ames"), keys)
    }

    @Test
    fun `la ligature oe se replie en oe`() {
        assertEquals(SeriesNormalizer.normalize("Les sept Sœurs"), SeriesNormalizer.normalize("Les sept Soeurs"))
        assertEquals("les sept soeurs", SeriesNormalizer.normalize("Les sept Sœurs"))
    }

    @Test
    fun `les apostrophes courbes et droites se replient pareil`() {
        assertEquals(SeriesNormalizer.normalize("L'Assassin"), SeriesNormalizer.normalize("L’Assassin"))
    }

    @Test
    fun `la ponctuation et les espaces multiples se replient en un espace`() {
        assertEquals("la roue du temps", SeriesNormalizer.normalize("  La   Roue  du Temps — "))
    }

    @Test
    fun `deux series qui partagent un mot court restent distinctes`() {
        assertNormalizeDifferent("Les Gardiens des Âmes", "Les Gardiens du Nord")
        assertNormalizeDifferent("La Roue du Temps", "Le Temps des Tempêtes")
    }

    // ─── extractIndex : tome fiable, pas de faux positif ──────────────────────────────────────

    @Test
    fun `un numero de tome colle en fin de nom est retire`() {
        val parsed = SeriesNormalizer.extractIndex("Les Immortels 01")
        assertEquals("Les Immortels", parsed.baseName)
        assertEquals(1f, parsed.index)
    }

    @Test
    fun `les suffixes explicites sont retires en chiffres comme en romains`() {
        assertEquals(3f, SeriesNormalizer.extractIndex("Les Immortels Tome 3").index)
        assertEquals(2f, SeriesNormalizer.extractIndex("Les Immortels Vol. 2").index)
        assertEquals(4f, SeriesNormalizer.extractIndex("Les Immortels Livre IV").index)
        assertEquals(5f, SeriesNormalizer.extractIndex("Les Immortels #5").index)
        assertEquals(3f, SeriesNormalizer.extractIndex("Les Immortels n° 3").index)
    }

    @Test
    fun `un marqueur de tome au milieu du nom donne le nom de serie et le tome`() {
        val parsed = SeriesNormalizer.extractIndex("Harry Potter - Tome 4 : La coupe de feu")

        assertEquals("Harry Potter", parsed.baseName)
        assertEquals(4f, parsed.index)
        assertEquals("harry potter", SeriesNormalizer.normalize(parsed.baseName))
    }

    @Test
    fun `un marqueur au milieu du nom ne casse pas un titre sans tome`() {
        assertNull(SeriesNormalizer.extractIndex("La Guerre des mondes").index)
    }

    @Test
    fun `un index decimal explicite est conserve`() {
        assertEquals(1.5f, SeriesNormalizer.extractIndex("Les Immortels Tome 1,5").index)
    }

    @Test
    fun `un chiffre final d'un nom d'un seul mot n'est pas un tome`() {
        assertNull(SeriesNormalizer.extractIndex("Secteur 7").index)
        assertNull(SeriesNormalizer.extractIndex("Réservoir 13").index)
        assertNull(SeriesNormalizer.extractIndex("1984").index)
    }

    @Test
    fun `un romain nu n'est jamais un tome`() {
        val parsed = SeriesNormalizer.extractIndex("Star Wars V")
        assertNull(parsed.index)
        assertEquals("Star Wars V", parsed.baseName)
    }

    @Test
    fun `le nom sans tome garde sa casse et ses accents pour l'affichage`() {
        val parsed = SeriesNormalizer.extractIndex("Les Gardiens des Âmes 02")
        assertEquals("Les Gardiens des Âmes", parsed.baseName)
        assertEquals(2f, parsed.index)
    }

    // ─── classify : catégories génériques ignorées, nom d'auteur à confirmer ──────────────────

    @Test
    fun `les categories generiques sont ignorees`() {
        listOf("Littérature", "littérature classique", "Romans", "Collection", "Divers").forEach {
            assertEquals(SeriesStatus.IGNORED, SeriesNormalizer.classify(it, emptyList()))
        }
    }

    @Test
    fun `un nom en forme de prenom-nom est une serie valide`() {
        listOf("May Moore", "Mila Vasquez", "Nina Guerrera", "Black Wings", "Harry Bosch").forEach {
            assertEquals(SeriesStatus.VALID, SeriesNormalizer.classify(it, emptyList()))
        }
    }

    @Test
    fun `un nom de serie egal a un auteur est suspect`() {
        assertEquals(SeriesStatus.SUSPICIOUS, SeriesNormalizer.classify("Stephen King", listOf("Stephen King")))
    }

    @Test
    fun `une vraie serie avec article reste valide`() {
        listOf("Les Immortels", "La Roue du Temps", "Les Gardiens des Âmes").forEach {
            assertEquals(SeriesStatus.VALID, SeriesNormalizer.classify(it, emptyList()))
        }
    }

    @Test
    fun `un nom d'un seul mot reste valide meme en majuscule initiale`() {
        assertEquals(SeriesStatus.VALID, SeriesNormalizer.classify("Dune", emptyList()))
    }

    // ─── canonicalize : la forme complète ─────────────────────────────────────────────────────

    @Test
    fun `canonicalize regroupe les variantes de tome`() {
        val a = SeriesNormalizer.canonicalize("Les Immortels 01")!!
        val b = SeriesNormalizer.canonicalize("les immortels Tome 2")!!
        val c = SeriesNormalizer.canonicalize("Les Immortels 03")!!

        assertEquals(a.normalizedKey, b.normalizedKey)
        assertEquals(a.normalizedKey, c.normalizedKey)
        assertEquals(listOf(1f, 2f, 3f), listOf(a.index, b.index, c.index))
        assertEquals("Les Immortels", a.displayName)
    }

    @Test
    fun `canonicalize renvoie null pour un nom vide`() {
        assertNull(SeriesNormalizer.canonicalize(null))
        assertNull(SeriesNormalizer.canonicalize("   "))
    }

    @Test
    fun `l'index des metadonnees prime sur le suffixe`() {
        val canonical = SeriesNormalizer.canonicalize("Les Immortels 02", metadataIndex = 4.5f)!!
        assertEquals(4.5f, canonical.index)
        assertEquals("Les Immortels", canonical.displayName)
    }

    @Test
    fun `la donnee brute est conservee telle quelle`() {
        val canonical = SeriesNormalizer.canonicalize("  Les Gardiens des Âmes 02 ")!!
        assertEquals("Les Gardiens des Âmes 02", canonical.raw)
    }

    @Test
    fun `les lettres nordiques et slaves se replient sans decomposition NFKD`() {
        assertEquals(SeriesNormalizer.normalize("Jo Nesbo"), SeriesNormalizer.normalize("Jo Nesbø"))
        assertEquals("strasse", SeriesNormalizer.normalize("Straße"))
        assertEquals("lodz", SeriesNormalizer.normalize("Łódź"))
        assertEquals("dorde", SeriesNormalizer.normalize("Đorđe"))
    }

    @Test
    fun `les nombres ecrits et les romains derriere un marqueur sont lus`() {
        assertEquals(2f, SeriesNormalizer.extractIndex("Les Dieux du campus Tome Deux").index)
        assertEquals(4f, SeriesNormalizer.extractIndex("Un Trône pour des Sœurs : Tome Numéro Quatre").index)
        assertEquals(3f, SeriesNormalizer.extractIndex("La Guerre et la Paix - Tome III").index)
        assertEquals(8f, SeriesNormalizer.extractIndex("Le Chemin des dagues, T8").index)
    }

    @Test
    fun `l'index Calibre a 1 est corrige par le numero ecrit, jamais dans l'autre sens`() {
        val corrected = SeriesNormalizer.declaredSeries("Les Immortels 02", 1f, "Les Immortels 02", emptyList())!!
        assertEquals(2f, corrected.index)

        val kept = SeriesNormalizer.declaredSeries("Les Immortels", 3f, "Un titre", emptyList())!!
        assertEquals(3f, kept.index)

        val fromTitle = SeriesNormalizer.declaredSeries(
            "May Moore", 1f, "May Moore T2 : Ne Jamais Avouer", listOf("Blake Pierce"),
        )!!
        assertEquals(2f, fromTitle.index)
    }

    @Test
    fun `zero n'est jamais un tome`() {
        val declared = SeriesNormalizer.declaredSeries("Shogun", 0f, "Shogun - Intégrale", emptyList())!!
        assertNull(declared.index)
    }

    @Test
    fun `les metadonnees poubelle sont identifiees sans etre supprimees`() {
        listOf(
            "Littérature" to 18f,
            "Epub commercial" to 8085f,
            "A lire***" to 12f,
            "Intégrale" to 12f,
            "Thriller" to 31f,
            "..." to null,
        ).forEach { (name, index) ->
            val declared = SeriesNormalizer.declaredSeries(name, index, "Un titre", emptyList())
            assertEquals("« $name » doit être poubelle", true, declared?.garbage)
        }
    }

    private fun assertNormalizeDifferent(a: String, b: String) {
        val (ka, kb) = SeriesNormalizer.normalize(a) to SeriesNormalizer.normalize(b)
        assertEquals("« $a » et « $b » ne doivent pas partager la clé $ka", false, ka == kb)
    }
}
