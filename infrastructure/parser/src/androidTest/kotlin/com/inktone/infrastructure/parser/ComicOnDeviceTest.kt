package com.inktone.infrastructure.parser

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import com.inktone.domain.service.FixedPageDocument
import com.inktone.domain.service.FixedPageOpenResult
import com.inktone.domain.service.ParseResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

/** BD de bout en bout sur le vrai décodeur d'images d'Android : couverture, page entière, région zoomée. */
@RunWith(AndroidJUnit4::class)
class ComicOnDeviceTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val storage = LocalFileStorageService()

    /** Quatre quarts de couleurs distinctes : une région décalée ou retournée se voit à sa couleur. */
    private fun quarters(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint()
        listOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).forEachIndexed { index, color ->
            paint.color = color
            val left = (index % 2) * width / 2f
            val top = (index / 2) * height / 2f
            canvas.drawRect(left, top, left + width / 2f, top + height / 2f, paint)
        }
        return ByteArrayOutputStream().also { bitmap.compress(format, 95, it) }.toByteArray()
    }

    private fun comic(name: String, vararg entries: Pair<String, ByteArray>): File =
        File(context.cacheDir, name).apply {
            ZipOutputStream(outputStream()).use { zip ->
                entries.forEach { (entry, bytes) ->
                    zip.putNextEntry(ZipEntry(entry))
                    zip.write(bytes)
                    zip.closeEntry()
                }
            }
        }

    private suspend fun FixedPageDocument.colorAt(page: Int, region: FixedPageRegion, x: Int, y: Int): Int? {
        val buffer = ByteBuffer.allocateDirect(region.byteCount)
        if (!render(page, region, buffer)) return null
        val bitmap = Bitmap.createBitmap(region.widthPx, region.heightPx, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(buffer)
        return bitmap.getPixel(x, y)
    }

    private fun assertColor(expected: Int, actual: Int?) {
        val color = checkNotNull(actual) { "page non rendue" }
        val near = abs(Color.red(expected) - Color.red(color)) < 40 && abs(Color.green(expected) - Color.green(color)) < 40 &&
            abs(Color.blue(expected) - Color.blue(color)) < 40
        assertTrue("attendu ${Integer.toHexString(expected)}, lu ${Integer.toHexString(color)}", near)
    }

    @Test
    fun rend_la_page_entiere_puis_la_region_demandee() = runTest {
        val file = comic(
            "quarts.cbz",
            "2.png" to quarters(400, 300, Bitmap.CompressFormat.PNG),
            "1.jpg" to quarters(2000, 3000, Bitmap.CompressFormat.JPEG),
            "3.jpg" to "pas une image".toByteArray(),
        )
        val document = (ComicPageRenderer(storage).open(file.absolutePath) as FixedPageOpenResult.Success).document
        try {
            assertEquals(3, document.pageCount)
            assertEquals(FixedPageSize(2000, 3000), document.pageSize(0))
            assertEquals(FixedPageSize(400, 300), document.pageSize(1))

            val whole = FixedPageRegion.wholePage(400, 600)
            assertColor(Color.RED, document.colorAt(0, whole, 50, 50))
            assertColor(Color.GREEN, document.colorAt(0, whole, 350, 50))
            assertColor(Color.BLUE, document.colorAt(0, whole, 50, 550))
            assertColor(Color.YELLOW, document.colorAt(0, whole, 350, 550))

            // Page zoomée quatre fois, coin bas droit : la région ne montre que le quart jaune.
            val zoomed = FixedPageRegion(1600, 2400, 1200, 1800, 400, 600)
            assertColor(Color.YELLOW, document.colorAt(0, zoomed, 5, 5))
            assertColor(Color.YELLOW, document.colorAt(0, zoomed, 395, 595))
            // Région à cheval sur le centre : les quatre couleurs y tombent à leur place.
            val center = FixedPageRegion(1600, 2400, 600, 900, 400, 600)
            assertColor(Color.RED, document.colorAt(0, center, 100, 100))
            assertColor(Color.YELLOW, document.colorAt(0, center, 300, 500))

            assertNull("une image corrompue reste un échec de page", document.pageSize(2))
            assertFalse(document.render(2, whole, ByteBuffer.allocateDirect(whole.byteCount)))
        } finally {
            document.close()
        }
    }

    @Test
    fun l_import_lit_la_fiche_et_enregistre_une_couverture_reduite() = runTest {
        val file = comic(
            "fiche.cbz",
            "ComicInfo.xml" to "<ComicInfo><Title>Titre</Title><Series>Serie</Series><Number>3</Number><Manga>YesAndRightToLeft</Manga></ComicInfo>".toByteArray(),
            "01.jpg" to quarters(2000, 3000, Bitmap.CompressFormat.JPEG),
            "02.jpg" to quarters(2000, 3000, Bitmap.CompressFormat.JPEG),
        )
        val result = ComicPublicationParser(storage, CoverStorage(context)).parse(file.absolutePath) as ParseResult.Success

        assertEquals(listOf("page-0", "page-1"), result.documentModel.chapters.map { it.href })
        assertEquals("Titre", result.metadata.title)
        assertEquals("Serie", result.metadata.seriesName)
        assertEquals(3f, result.metadata.seriesIndex)
        assertTrue(result.metadata.readsRightToLeft)
        val cover = checkNotNull(BitmapFactory.decodeFile(result.metadata.coverUri))
        assertEquals(900, cover.height)
        assertColor(Color.RED, cover.getPixel(20, 20))
        assertColor(Color.YELLOW, cover.getPixel(cover.width - 20, cover.height - 20))
    }

    @Test
    fun une_archive_rar_renommee_ou_sans_image_a_un_echec_type() = runTest {
        val rar = File(context.cacheDir, "rar.cbz").apply { writeBytes("Rar!0000000000000000000000".toByteArray()) }
        val empty = comic("vide.cbz", "lisez-moi.txt" to "rien".toByteArray())
        val parser = ComicPublicationParser(storage, CoverStorage(context))
        assertTrue(parser.parse(rar.absolutePath) is ParseResult.UnsupportedFormat)
        assertTrue(parser.parse(empty.absolutePath) is ParseResult.Corrupted)
        assertTrue(ComicPageRenderer(storage).open(empty.absolutePath) is FixedPageOpenResult.Failed)
    }
}
