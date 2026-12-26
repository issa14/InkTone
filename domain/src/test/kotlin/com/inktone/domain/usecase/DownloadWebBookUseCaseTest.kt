package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakeOpdsDownloadScheduler
import com.inktone.domain.service.WebDownloadContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadWebBookUseCaseTest {

    private val scheduler = FakeOpdsDownloadScheduler()
    private val download = DownloadWebBookUseCase(scheduler)

    @Test
    fun un_epub_est_mis_en_telechargement_sous_le_nom_du_fichier() {
        val result = download("https://beq.ebooksgratuits.com/vents/Verne_Tour.epub", "Verne_Tour.epub", "application/epub+zip", "web-1")

        assertTrue(result is WebBookDownloadResult.Scheduled)
        assertEquals("Verne Tour", (result as WebBookDownloadResult.Scheduled).bookTitle)
        assertEquals(1, scheduler.enqueued.size)
    }

    @Test
    fun la_page_et_le_user_agent_accompagnent_le_telechargement() {
        download("https://ex.com/a.epub", "a.epub", null, "web-1", pageUrl = "https://ex.com/livres.htm", userAgent = "Mozilla/5.0 WebView")

        assertEquals(WebDownloadContext("https://ex.com/livres.htm", "Mozilla/5.0 WebView"), scheduler.webContexts.single())
    }

    @Test
    fun un_pdf_et_un_txt_sont_acceptes_par_leur_extension() {
        assertTrue(download("https://ex.com/a.pdf", "a.pdf", "application/octet-stream", "web-1") is WebBookDownloadResult.Scheduled)
        assertTrue(download("https://ex.com/b.TXT", "b.TXT", null, "web-1") is WebBookDownloadResult.Scheduled)
    }

    @Test
    fun un_fichier_sans_extension_connue_est_accepte_par_son_type_mime() {
        val result = download("https://ex.com/get?id=12", "get.bin", "application/epub+zip; charset=binary", "web-1")

        assertTrue(result is WebBookDownloadResult.Scheduled)
    }

    @Test
    fun un_mobi_est_accepte() {
        val result = download("https://ex.com/livre.mobi", "livre.mobi", "application/x-mobipocket-ebook", "web-1")

        assertTrue(result is WebBookDownloadResult.Scheduled)
    }

    @Test
    fun un_cbr_est_refuse_sans_rien_lancer() {
        val result = download("https://ex.com/bd.cbr", "bd.cbr", "application/x-cbr", "web-1")

        assertEquals(WebBookDownloadResult.UnsupportedFormat, result)
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun une_adresse_blob_n_est_pas_telechargeable() {
        val result = download("blob:https://ex.com/1234", "livre.epub", "application/epub+zip", "web-1")

        assertEquals(WebBookDownloadResult.NotDownloadable, result)
        assertTrue(scheduler.enqueued.isEmpty())
    }
}
