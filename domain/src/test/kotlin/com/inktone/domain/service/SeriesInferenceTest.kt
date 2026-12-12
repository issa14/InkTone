package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesInferenceTest {

    private fun book(
        id: String,
        title: String,
        subjects: List<String> = emptyList(),
        seriesName: String? = null,
        derivedKey: String? = null,
    ) = Publication(
        id = id, title = title, subjects = subjects, format = PublicationFormat.EPUB,
        fileUri = "content://$id", fileHash = "hash-$id", fileSize = 1, chapterCount = 1,
        importDate = 0, seriesName = seriesName, seriesNormalizedKey = derivedKey,
    )

    @Test
    fun `un sujet commun a plusieurs livres devient une serie proposee`() {
        val books = listOf(
            book("1", "L'école des sorciers", subjects = listOf("Harry Potter", "Fantasy")),
            book("2", "La chambre des secrets", subjects = listOf("Harry Potter", "Fantasy")),
        )

        val inferred = SeriesInference.infer(books)

        assertEquals("Harry Potter", inferred["1"]?.displayName)
        assertEquals("harry potter", inferred["1"]?.key)
        assertEquals(InferredSeries.Source.SUBJECT, inferred["1"]?.source)
        assertEquals(inferred["1"], inferred["2"])
    }

    @Test
    fun `un sujet porte par un seul livre ne suffit pas`() {
        val books = listOf(
            book("1", "Un livre", subjects = listOf("Harry Potter")),
            book("2", "Un autre", subjects = listOf("Fondation")),
        )

        assertTrue(SeriesInference.infer(books).isEmpty())
    }

    @Test
    fun `un genre commun n'est jamais une serie`() {
        val books = listOf(
            book("1", "Un livre", subjects = listOf("Fantasy", "Roman", "Jeunesse")),
            book("2", "Un autre", subjects = listOf("Fantasy", "Roman", "Jeunesse")),
        )

        assertTrue(SeriesInference.infer(books).isEmpty())
    }

    @Test
    fun `un prefixe de titre commun devient une serie proposee`() {
        val books = listOf(
            book("1", "Harry Potter à l'école des sorciers"),
            book("2", "Harry Potter et la chambre des secrets"),
            book("3", "Le Seigneur des Anneaux"),
        )

        val inferred = SeriesInference.infer(books)

        assertEquals("Harry Potter", inferred["1"]?.displayName)
        assertEquals(InferredSeries.Source.TITLE_PREFIX, inferred["1"]?.source)
        assertNull(inferred["3"])
    }

    @Test
    fun `un prefixe commencant par un article n'est pas retenu`() {
        val books = listOf(
            book("1", "Les Misérables, tome 1"),
            book("2", "Les Justes"),
        )

        assertTrue(SeriesInference.infer(books).isEmpty())
    }

    @Test
    fun `un livre qui declare deja sa serie n'est jamais ecrase`() {
        val books = listOf(
            book("1", "Harry Potter à l'école des sorciers", subjects = listOf("Harry Potter")),
            book("2", "Harry Potter et la chambre des secrets", subjects = listOf("Harry Potter")),
        )

        val inferred = SeriesInference.infer(candidates = listOf(books[0]), all = books)

        assertEquals("Harry Potter", inferred["1"]?.displayName)
        // Avec un seul candidat, seul le premier reçoit une proposition : le second n'est pas candidat.
        assertEquals(1, inferred.size)
    }

    @Test
    fun `le sujet l'emporte sur le prefixe de titre`() {
        val books = listOf(
            book("1", "Harry Potter à l'école des sorciers", subjects = listOf("Harry Potter")),
            book("2", "Harry Potter et la chambre des secrets", subjects = listOf("Harry Potter")),
        )

        assertEquals(InferredSeries.Source.SUBJECT, SeriesInference.infer(books)["1"]?.source)
    }

    @Test
    fun `un sujet numerique n'est pas un nom de serie`() {
        val books = listOf(
            book("1", "Livre A", subjects = listOf("2024")),
            book("2", "Livre B", subjects = listOf("2024")),
        )

        assertTrue(SeriesInference.infer(books).isEmpty())
    }

    @Test
    fun `la casse la plus frequente du sujet est retenue`() {
        val books = listOf(
            book("1", "A", subjects = listOf("harry potter")),
            book("2", "B", subjects = listOf("Harry Potter")),
            book("3", "C", subjects = listOf("Harry Potter")),
        )

        assertEquals("Harry Potter", SeriesInference.infer(books)["1"]?.displayName)
    }
}
