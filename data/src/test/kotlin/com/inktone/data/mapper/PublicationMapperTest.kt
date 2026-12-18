package com.inktone.data.mapper

import com.inktone.domain.model.ChapterHeading
import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Colonne `publications.chapterLengths` (CSV d'entiers, MIGRATION_32_33) :
 * une valeur illisible ou décalée est traitée comme ABSENTE — progression
 * inconnue, jamais un crash de la Bibliothèque ni une progression fausse.
 */
class PublicationMapperTest {

    private fun publication(chapterLengths: ChapterLengths?) = Publication(
        id = "pub", title = "Titre", format = PublicationFormat.EPUB, fileUri = "content://pub",
        fileHash = "hash", fileSize = 1L, chapterCount = 3, chapterLengths = chapterLengths, importDate = 0L,
    )

    @Test
    fun `aller-retour domaine - entite conserve les longueurs`() {
        val original = publication(ChapterLengths(listOf(0, 1520, 8840)))
        val entity = original.toEntity()

        assertEquals("0,1520,8840", entity.chapterLengths)
        assertEquals(original, entity.toDomain())
    }

    @Test
    fun `des etiquettes en double venues de la base sont nettoyees a la lecture`() {
        val entity = publication(null).toEntity().copy(tags = listOf("Club", " club ", "", "Prêté"), tagsUpdatedAt = 5L)

        val restored = entity.toDomain()

        assertEquals(listOf("Club", "Prêté"), restored.tags)
        assertEquals(5L, restored.tagsUpdatedAt)
    }

    @Test
    fun `genres choisis - aucun genre et genres deduits restent distincts`() {
        val none = publication(null).copy(chosenGenres = emptySet())
        val chosen = publication(null).copy(chosenGenres = setOf(com.inktone.domain.model.Genre.POLICIER, com.inktone.domain.model.Genre.FANTASY))

        assertEquals(emptySet<com.inktone.domain.model.Genre>(), none.toEntity().toDomain().chosenGenres)
        assertEquals("FANTASY,POLICIER", chosen.toEntity().chosenGenres)
        assertNull(publication(null).toEntity().chosenGenres)
        assertEquals(setOf(com.inktone.domain.model.Genre.THRILLER), publication(null).toEntity().copy(chosenGenres = "THRILLER,INCONNU").toDomain().chosenGenres)
    }

    @Test
    fun `longueurs absentes restent absentes`() {
        assertNull(publication(null).toEntity().toDomain().chapterLengths)
    }

    @Test
    fun `une colonne illisible est traitee comme absente`() {
        assertNull(chapterLengthsFromColumn("0,abc,12", chapterCount = 3))
        assertNull(chapterLengthsFromColumn("0,-4,12", chapterCount = 3))
    }

    @Test
    fun `un nombre de chapitres divergent est traite comme absent`() {
        assertNull(chapterLengthsFromColumn("10,20", chapterCount = 3))
    }

    @Test
    fun `un livre sans chapitre a une liste vide, pas une valeur absente`() {
        assertEquals(ChapterLengths(emptyList()), chapterLengthsFromColumn("", chapterCount = 0))
    }

    @Test
    fun `aller-retour domaine - entite conserve le sommaire`() {
        val headings = ChapterHeadings(listOf(ChapterHeading(1, 0, "Le départ"), ChapterHeading(1, 4200, "« Le phare »")))
        val original = publication(null).copy(chapterHeadings = headings)

        assertEquals(original, original.toEntity().toDomain())
    }

    @Test
    fun `un sommaire illisible est traite comme absent`() {
        assertNull(chapterHeadingsFromColumn("{pas du json"))
        assertNull(chapterHeadingsFromColumn("""[{"c":-1,"o":0,"t":"x"}]"""))
    }
}
