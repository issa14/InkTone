package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookBlockTest {

    @Test
    fun `ParagraphBlock a un globalOffsetRange non null`() {
        val block = BookBlock.ParagraphBlock(
            richText = StyledText.plain("Bonjour le monde."),
            globalOffsetRange = 0 until 18,
        )
        assertNotNull(block.globalOffsetRange)
        assertEquals(0, block.globalOffsetRange!!.first)
        assertEquals(17, block.globalOffsetRange!!.last) // IntRange.last est inclusif
    }

    @Test(expected = IllegalArgumentException::class)
    fun `ParagraphBlock avec globalOffsetRange vide leve une exception`() {
        BookBlock.ParagraphBlock(
            richText = StyledText.plain(""),
            globalOffsetRange = IntRange.EMPTY,
        )
    }

    @Test
    fun `HeadingBlock a un niveau valide`() {
        val block = BookBlock.HeadingBlock(
            level = 1,
            richText = StyledText.plain("Titre"),
            globalOffsetRange = 0..4,
        )
        assertEquals(1, block.level)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `HeadingBlock niveau 0 leve une exception`() {
        BookBlock.HeadingBlock(
            level = 0,
            richText = StyledText.plain("Titre"),
            globalOffsetRange = 0..4,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `HeadingBlock niveau 7 leve une exception`() {
        BookBlock.HeadingBlock(
            level = 7,
            richText = StyledText.plain("Titre"),
            globalOffsetRange = 0..4,
        )
    }

    @Test
    fun `ImageBlock a globalOffsetRange null`() {
        val block = BookBlock.ImageBlock(href = "cover.png", alt = "Couverture")
        assertNull(block.globalOffsetRange)
    }

    @Test
    fun `ImageBlock conserve les dimensions intrinseques`() {
        val block = BookBlock.ImageBlock(
            href = "cover.png",
            alt = "Couverture",
            intrinsicWidth = 200,
            intrinsicHeight = 100,
        )
        assertEquals(200, block.intrinsicWidth)
        assertEquals(100, block.intrinsicHeight)
    }

    @Test
    fun `SeparatorBlock a globalOffsetRange null`() {
        val block = BookBlock.SeparatorBlock
        assertNull(block.globalOffsetRange)
    }

    @Test
    fun `approxByteSize est coherent entre les types de blocs`() {
        val paragraphBlock = BookBlock.ParagraphBlock(
            richText = StyledText.plain("Hello"),
            globalOffsetRange = 0..4,
        )
        val headingBlock = BookBlock.HeadingBlock(
            level = 1,
            richText = StyledText.plain("Hello"),
            globalOffsetRange = 0..4,
        )
        val imageBlock = BookBlock.ImageBlock(href = "img.png")
        val separatorBlock = BookBlock.SeparatorBlock

        // Tous les approxByteSize doivent être > 0
        assertTrue(paragraphBlock.approxByteSize > 0)
        assertTrue(headingBlock.approxByteSize > 0)
        assertTrue(imageBlock.approxByteSize > 0)
        assertTrue(separatorBlock.approxByteSize > 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un element de liste sans retrait leve une exception`() {
        BookBlock.ParagraphBlock(
            richText = StyledText.plain("Un"),
            globalOffsetRange = 0..1,
            listMarker = ListMarker(ListMarkerStyle.DISC),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un retrait negatif leve une exception`() {
        BookBlock.ParagraphBlock(richText = StyledText.plain("Un"), globalOffsetRange = 0..1, startIndentEm = -1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un retrait en pourcentage au-dela de la largeur leve une exception`() {
        BookBlock.ParagraphBlock(richText = StyledText.plain("Un"), globalOffsetRange = 0..1, startIndentFraction = 1.5f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un retrait de fin negatif leve une exception`() {
        BookBlock.ParagraphBlock(richText = StyledText.plain("Un"), globalOffsetRange = 0..1, endIndentEm = -1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un retrait de fin en pourcentage au-dela de la largeur leve une exception`() {
        BookBlock.ParagraphBlock(richText = StyledText.plain("Un"), globalOffsetRange = 0..1, endIndentFraction = 1.5f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un retrait suspendu en pourcentage ne remonte pas au-dela du bord de debut`() {
        BookBlock.ParagraphBlock(
            richText = StyledText.plain("Un"),
            globalOffsetRange = 0..1,
            startIndentFraction = 0.05f,
            firstLineIndentFraction = -0.1f,
        )
    }

    @Test
    fun `un espace propre se resout a la largeur du texte, borne`() {
        val space = SpaceBefore(listOf(BookLength(1f), BookLength(0f, 0.1f)), listOf(BookLength(0.5f)))
        assertEquals("1 em l'emporte sur 10 % de 8 em", 0.5f, space.inEm(8f))
        assertEquals("10 % de 25 em l'emporte sur 1 em", 2f, space.inEm(25f))
        assertEquals("plafonne", SpaceBefore.MAX_EM, space.inEm(100f))
        assertEquals("indiscernable de l'ecart courant", 0f, SpaceBefore(listOf(BookLength(0.8f)), listOf(BookLength(0.5f))).inEm(20f))
    }

    @Test
    fun `l'espace en tete de chapitre a un plafond plus haut`() {
        val gap = listOf(BookLength(0f, 0.3f))
        assertEquals(SpaceBefore.MAX_EM, SpaceBefore(gap).inEm(30f))
        assertEquals(9f, SpaceBefore(gap, atChapterStart = true).inEm(30f))
        assertEquals(SpaceBefore.MAX_CHAPTER_START_EM, SpaceBefore(gap, atChapterStart = true).inEm(100f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `un espace propre a au moins une marge`() {
        SpaceBefore(emptyList())
    }

    @Test
    fun `seuls les styles numerotes sont ordonnes`() {
        assertEquals(
            listOf(ListMarkerStyle.DECIMAL, ListMarkerStyle.LOWER_ALPHA, ListMarkerStyle.UPPER_ALPHA, ListMarkerStyle.LOWER_ROMAN, ListMarkerStyle.UPPER_ROMAN),
            ListMarkerStyle.entries.filter { it.isOrdered },
        )
    }
}
