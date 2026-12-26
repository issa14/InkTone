package com.inktone.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadableFormatsTest {

    private val zip = "PK\u0003\u0004".toByteArray()

    @Test
    fun `l'extension vient du nom, puis de l'adresse, puis du type, puis du contenu`() {
        assertEquals("cbz", downloadedFileExtension("Tome 1.cbz", "https://ex.com/a.epub", null, zip))
        assertEquals("cbz", downloadedFileExtension("download", "https://ex.com/tome.cbz?key=1", null, zip))
        assertEquals("docx", downloadedFileExtension("12", "https://ex.com/get/12", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", zip))
        assertEquals("epub", downloadedFileExtension("12", "https://ex.com/get/12", "application/octet-stream", zip))
    }

    @Test
    fun `le contenu dement un type annonce a tort`() {
        assertEquals("pdf", downloadedFileExtension("livre.epub", "https://ex.com/livre.epub", "application/epub+zip", "%PDF-1.7".toByteArray()))
        assertEquals("epub", downloadedFileExtension(null, "https://ex.com/get/12", "text/plain", zip))
        assertEquals("txt", downloadedFileExtension(null, "https://ex.com/get/12", "text/plain", "Il etait".toByteArray()))
    }

    @Test
    fun `un livre recomposable passe avant une page fixe, un format inconnu en dernier`() {
        assertTrue(downloadPreference("application/epub+zip", "") < downloadPreference("application/x-mobipocket-ebook", ""))
        assertTrue(downloadPreference("application/x-mobipocket-ebook", "") < downloadPreference("application/pdf", ""))
        assertTrue(downloadPreference("application/pdf", "") < downloadPreference("application/x-cbr", "https://ex.com/a.cbr"))
    }

    @Test
    fun `une page web n'est pas un livre a telecharger`() {
        assertNull(downloadableFormatLabel("text/html", "https://ex.com/acheter.html"))
        assertEquals("CBZ", downloadableFormatLabel("application/vnd.comicbook+zip", "https://ex.com/12"))
    }
}
