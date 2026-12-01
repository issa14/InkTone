package com.inktone.infrastructure.parser

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.service.FixedPageDocument
import com.inktone.domain.service.FixedPageOpenResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer

/**
 * Lot 12, tache 12.7 - verifie le contrat FixedPageRenderer sur
 * appareil reel : cycle de vie ouvert/ferme distinct du parser (decision
 * actee 14), rendu correct, echec type plutot que null silencieux
 * (correction de relecture du contrat). Mesure de performance PDFium sur
 * fixture-large.pdf - remplace les chiffres MuPDF de la recherche
 * initiale (decision actee 19), consignee ici plutot qu'assertee comme
 * seuil pass/fail.
 */
@RunWith(AndroidJUnit4::class)
class PdfPageRendererImplTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun renderer() = PdfPageRendererImpl(LocalFileStorageService())

    private fun copyFixture(name: String): File =
        File(context.cacheDir, name).apply {
            context.assets.open(name).use { i -> outputStream().use { i.copyTo(it) } }
        }

    @Test
    fun ouvre_et_rend_une_page_d_un_pdf_valide() = runTest {
        val file = copyFixture("fixture-valid.pdf")
        val openResult = renderer().open(file.absolutePath)

        check(openResult is FixedPageOpenResult.Success)
        val document = openResult.document
        try {
            assertEquals(1, document.pageCount)
            assertTrue("le rendu doit produire une page", document.renderWhole(0, widthPx = 300) != null)
        } finally {
            document.close()
        }
    }

    @Test
    fun rendu_hors_bornes_renvoie_null_jamais_une_exception() = runTest {
        val file = copyFixture("fixture-valid.pdf")
        val openResult = renderer().open(file.absolutePath)

        check(openResult is FixedPageOpenResult.Success)
        val document = openResult.document
        try {
            assertEquals(null, document.pageSize(99))
            val region = FixedPageRegion.wholePage(10, 10)
            assertEquals(false, document.render(99, region, ByteBuffer.allocateDirect(region.byteCount)))
        } finally {
            document.close()
        }
    }

    @Test
    fun ouverture_d_un_pdf_protege_renvoie_un_echec_type() = runTest {
        val file = copyFixture("fixture-password.pdf")
        val result = renderer().open(file.absolutePath)
        assertTrue(result is FixedPageOpenResult.Failed)
    }

    @Test
    fun mesure_le_rendu_de_pages_sur_un_pdf_volumineux() = runTest {
        val file = copyFixture("fixture-large.pdf")
        val openResult = renderer().open(file.absolutePath)
        check(openResult is FixedPageOpenResult.Success)
        val document = openResult.document
        try {
            assertEquals(220, document.pageCount)

            val samples = listOf(0, 50, 100, 150, 219)
            val timingsMs = samples.map { pageIndex ->
                val start = System.nanoTime()
                val page = document.renderWhole(pageIndex, widthPx = 1080)
                val elapsed = (System.nanoTime() - start) / 1_000_000
                assertTrue("page $pageIndex doit se rendre", page != null)
                elapsed
            }
            Log.i(
                "PdfPageRendererImplTest",
                "rendu 1080px, 5 pages echantillonnees sur 220 (${Build.MODEL}) : $timingsMs ms",
            )
        } finally {
            document.close()
        }
    }

    @Test
    fun un_document_lu_par_descripteur_survit_a_la_fermeture_du_flux() = runTest {
        rendSousPressionMemoire(LocalFileStorageService())
    }

    /** Fournisseur sans fichier positionnable : le document lit un tableau en mémoire, qu'il doit retenir. */
    @Test
    fun un_document_lu_en_memoire_survit_au_ramasse_miettes() = runTest {
        val local = LocalFileStorageService()
        rendSousPressionMemoire(
            object : FileStorageService by local {
                override suspend fun openInputStream(uri: String): InputStream? =
                    local.openInputStream(uri)?.use { it.readBytes().inputStream() }
            },
        )
    }

    @Test
    fun un_rendu_demande_apres_la_fermeture_est_sans_effet() = runTest {
        val openResult = renderer().open(copyFixture("fixture-valid.pdf").absolutePath)
        check(openResult is FixedPageOpenResult.Success)
        openResult.document.close()
        openResult.document.close()
        assertEquals(null, openResult.document.renderWhole(0, widthPx = 300))
    }

    private suspend fun rendSousPressionMemoire(storage: FileStorageService) {
        val file = copyFixture("fixture-valid.pdf")
        val openResult = PdfPageRendererImpl(storage).open(file.absolutePath)

        check(openResult is FixedPageOpenResult.Success)
        val document = openResult.document
        try {
            @Suppress("ExplicitGarbageCollectionCall")
            System.gc()
            // Allocation reelle : un System.gc() seul reste une suggestion,
            // la pression memoire force un vrai passage.
            repeat(40) { ByteArray(1 shl 20) }
            @Suppress("ExplicitGarbageCollectionCall")
            System.gc()

            val pixels = document.renderWhole(0, widthPx = 300)
            assertTrue("le rendu doit encore fonctionner apres GC", pixels != null)
            assertTrue("une page rendue ne peut pas etre vide", pixels!!.any { it.toInt() != 0 })
        } finally {
            document.close()
        }
    }

    /** Une région doit montrer exactement ce que montre le même rectangle de la page entière. */
    @Test
    fun une_region_est_la_decoupe_de_la_page_entiere() = runTest {
        val openResult = renderer().open(copyFixture("fixture-valid.pdf").absolutePath)
        check(openResult is FixedPageOpenResult.Success)
        val document = openResult.document
        try {
            val width = 600
            val height = (width / document.pageSize(0)!!.aspect).toInt()
            val whole = document.renderWhole(0, width)!!
            val region = FixedPageRegion(width, height, left = 30, top = 40, widthPx = 400, heightPx = 300)
            val buffer = ByteBuffer.allocateDirect(region.byteCount)
            assertTrue(document.render(0, region, buffer))

            var inked = 0
            var different = 0
            for (y in 0 until region.heightPx) for (x in 0 until region.widthPx) {
                val cut = buffer.get((y * region.widthPx + x) * 4).toInt() and 0xFF
                val full = whole[((y + region.top) * width + x + region.left) * 4].toInt() and 0xFF
                if (full < 128) inked++
                if (kotlin.math.abs(cut - full) > 8) different++
            }
            assertTrue("la region doit contenir de l'encre", inked > 0)
            assertEquals(0, different)
        } finally {
            document.close()
        }
    }

    private suspend fun FixedPageDocument.renderWhole(pageIndex: Int, widthPx: Int): ByteArray? {
        val size = pageSize(pageIndex) ?: return null
        val region = FixedPageRegion.wholePage(widthPx, (widthPx / size.aspect).toInt())
        val buffer = ByteBuffer.allocateDirect(region.byteCount)
        if (!render(pageIndex, region, buffer)) return null
        return ByteArray(region.byteCount).also(buffer::get)
    }
}
