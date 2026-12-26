package com.inktone.domain.usecase

import com.inktone.domain.model.FolderDocument
import com.inktone.domain.model.WatchedFolder
import com.inktone.domain.model.isImportableFileName
import com.inktone.domain.repository.WatchedFolderRepository
import com.inktone.domain.service.FolderScanner
import com.inktone.domain.service.ImportScheduler
import com.inktone.domain.service.WatchedFolderScheduler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchedFolderUseCasesTest {

    private class Repository : WatchedFolderRepository {
        val folder = MutableStateFlow<WatchedFolder?>(null)
        var seen = listOf<FolderDocument>()
        override fun observe(): Flow<WatchedFolder?> = folder
        override suspend fun get() = folder.value
        override suspend fun set(treeUri: String, name: String?) {
            folder.value = WatchedFolder(treeUri, name, null)
            seen = emptyList()
        }
        override suspend fun clear() {
            folder.value = null
            seen = emptyList()
        }
        override suspend fun seenDocuments() = seen
        override suspend fun recordScan(documents: List<FolderDocument>, scannedAt: Long) {
            seen = documents
            folder.value = folder.value?.copy(lastScanAt = scannedAt)
        }
    }

    private class Scanner : FolderScanner {
        var books: List<FolderDocument>? = emptyList()
        var grants = true
        val released = mutableListOf<String>()
        override suspend fun takePermission(treeUri: String) = grants
        override suspend fun releasePermission(treeUri: String) { released += treeUri }
        override suspend fun displayName(treeUri: String) = "Livres"
        override suspend fun listBooks(treeUri: String) = books
    }

    private class Scheduler : WatchedFolderScheduler {
        var scheduled = 0
        var cancelled = 0
        override fun schedule() { scheduled++ }
        override fun cancel() { cancelled++ }
    }

    private val repository = Repository()
    private val scanner = Scanner()
    private val scheduler = Scheduler()
    private val imported = mutableListOf<List<String>>()
    private val importScheduler = ImportScheduler { uris -> imported += uris; "session" }
    private val scan = ScanWatchedFolderUseCase(repository, scanner, importScheduler, now = { 42L })

    private fun doc(name: String, size: Long = 10, modified: Long = 1) = FolderDocument("content://tree/$name", size, modified)

    @Test
    fun la_premiere_verification_importe_tout_le_dossier() = runTest {
        repository.set("content://tree", "Livres")
        scanner.books = listOf(doc("a.epub"), doc("b.pdf"))

        assertEquals(WatchedFolderScan.Done(2), scan())

        assertEquals(listOf(listOf("content://tree/a.epub", "content://tree/b.pdf")), imported)
        assertEquals(42L, repository.get()!!.lastScanAt)
    }

    @Test
    fun seuls_les_fichiers_nouveaux_ou_modifies_sont_importes_ensuite() = runTest {
        repository.set("content://tree", "Livres")
        scanner.books = listOf(doc("a.epub"), doc("b.pdf"))
        scan()
        imported.clear()
        scanner.books = listOf(doc("a.epub"), doc("b.pdf", size = 20), doc("c.txt"))

        assertEquals(WatchedFolderScan.Done(2), scan())

        assertEquals(listOf(listOf("content://tree/b.pdf", "content://tree/c.txt")), imported)
    }

    @Test
    fun rien_de_neuf_n_enqueue_aucun_import() = runTest {
        repository.set("content://tree", "Livres")
        scanner.books = listOf(doc("a.epub"))
        scan()
        imported.clear()

        assertEquals(WatchedFolderScan.Done(0), scan())
        assertTrue(imported.isEmpty())
    }

    @Test
    fun un_dossier_inaccessible_ne_touche_pas_aux_fichiers_vus() = runTest {
        repository.set("content://tree", "Livres")
        scanner.books = listOf(doc("a.epub"))
        scan()
        scanner.books = null

        assertEquals(WatchedFolderScan.Unavailable, scan())
        assertEquals(1, repository.seen.size)
    }

    @Test
    fun sans_dossier_rien_n_est_verifie() = runTest {
        assertEquals(WatchedFolderScan.NotWatched, scan())
    }

    @Test
    fun choisir_un_dossier_lache_l_ancien_et_planifie() = runTest {
        repository.set("content://ancien", "Ancien")

        assertTrue(WatchFolderUseCase(repository, scanner, scheduler)("content://nouveau"))

        assertEquals("content://nouveau", repository.get()!!.treeUri)
        assertEquals(listOf("content://ancien"), scanner.released)
        assertEquals(1, scheduler.scheduled)
    }

    @Test
    fun un_acces_refuse_ne_surveille_rien() = runTest {
        scanner.grants = false

        assertFalse(WatchFolderUseCase(repository, scanner, scheduler)("content://tree"))

        assertNull(repository.get())
        assertEquals(0, scheduler.scheduled)
    }

    @Test
    fun arreter_la_surveillance() = runTest {
        repository.set("content://tree", "Livres")

        StopWatchingFolderUseCase(repository, scanner, scheduler)()

        assertNull(repository.get())
        assertEquals(listOf("content://tree"), scanner.released)
        assertEquals(1, scheduler.cancelled)
    }

    @Test
    fun seuls_les_formats_lus_par_l_import_comptent() {
        assertTrue(isImportableFileName("Dune.EPUB"))
        assertTrue(isImportableFileName("notes.txt"))
        assertTrue(isImportableFileName("Le phare.fb2.zip"))
        assertFalse(isImportableFileName("couverture.jpg"))
        assertFalse("un document de travail n'entre pas tout seul dans la bibliothèque", isImportableFileName("facture.docx"))
        assertFalse(isImportableFileName("courrier.odt"))
        assertTrue(isImportableFileName("livre.mobi"))
        assertFalse(isImportableFileName("livre.kfx"))
    }
}
