package com.inktone.domain.service

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.SeriesStatus
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesDiagnosticsTest {

    private fun book(
        id: String,
        title: String,
        series: String? = null,
        index: Float? = null,
        subjects: List<String> = emptyList(),
        key: String? = null,
        display: String? = null,
        status: SeriesStatus? = null,
        version: Int = 0,
        authors: List<String> = emptyList(),
    ) = Publication(
        id = id, title = title, format = PublicationFormat.EPUB, fileUri = "content://$id",
        fileHash = "hash-$id", fileSize = 1, chapterCount = 1, importDate = 0, authors = authors,
        seriesName = series, seriesIndex = index, subjects = subjects,
        seriesNormalizedKey = key, seriesDisplayName = display, seriesStatus = status,
        seriesDerivedVersion = version,
    )

    @Test
    fun `le rapport montre la metadonnee, la forme derivee et le groupe`() {
        val books = listOf(
            book("1", "Les Immortels 01", series = "Les Immortels 01", index = 1f, key = "les immortels",
                display = "Les Immortels", status = SeriesStatus.VALID, version = 1),
            book("2", "Les Immortels 02", series = "Les Immortels 02", index = 2f, key = "les immortels",
                display = "Les Immortels", status = SeriesStatus.VALID, version = 1),
        )

        val report = SeriesDiagnostics.report(books)

        assertTrue(report, report.contains("groupes=1"))
        assertTrue(report, report.contains("GROUPE « Les Immortels » key=les immortels livres=2 tomes=2"))
        assertTrue(report, report.contains("serieBrute=Les Immortels 01"))
        assertTrue(report, report.contains("groupe=2"))
    }

    @Test
    fun `le rapport dit pourquoi un livre sans serie n'en a pas`() {
        val books = listOf(
            book("1", "Harry Potter à l'école des sorciers", subjects = listOf("Harry Potter"), authors = listOf("J.K. Rowling")),
            book("2", "Harry Potter et la chambre des secrets", subjects = listOf("Harry Potter"), authors = listOf("J.K. Rowling")),
            book("3", "Un livre isolé"),
        )

        val report = SeriesDiagnostics.report(books)

        assertTrue(report, report.contains("deduction=TITLE_PREFIX « Harry Potter »"))
        assertTrue(report, report.contains("serieBrute=-"))
        assertTrue(report, report.contains("Un livre isolé"))
        assertTrue(report, report.contains("motif=aucun"))
    }

    @Test
    fun `une bibliotheque vide ne fait pas echouer le rapport`() {
        assertTrue(SeriesDiagnostics.report(emptyList()).contains("vide"))
    }
}
