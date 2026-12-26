package com.inktone.infrastructure.parser

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.inktone.core.testing.fake.FakePreAnalysisStore
import com.inktone.core.testing.fake.FakePublicationRepository
import com.inktone.domain.service.ParseResult
import com.inktone.domain.valueobject.ContentLanguage
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** L'import libère le livre en finissant : un Lecteur déjà ouvert dessus doit pouvoir continuer. */
@RunWith(AndroidJUnit4::class)
class ReleasedPublicationTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun fixture(name: String) = File(context.cacheDir, "released-$name").apply {
        context.assets.open(name).use { input -> outputStream().use { input.copyTo(it) } }
    }

    @Test
    fun un_epub_libere_reste_lisible() = runTest {
        val file = fixture("fixture-hrefs-encodes.epub")
        val shells = (ReadiumPublicationParser(context, CoverStorage(context)).parse(file.absolutePath) as ParseResult.Success).documentModel.chapters
        val registry = ReadiumPublicationRegistry(context)
        val resolver = ReadiumResourceResolver(registry)
        val parser = EpubChapterParser(registry, JsoupChapterParser(), FakePreAnalysisStore(), FakePublicationRepository())
        parser.registerPublication("livre", file.absolutePath, ContentLanguage.FRENCH)
        resolver.open("livre", file.absolutePath)

        parser.invalidate("livre")

        assertTrue(shells.any { parser.parseChapter("livre", it.href).sentences.isNotEmpty() })
        assertNotNull(resolver.openStream("livre", shells.first().href))
        resolver.close()
    }

    @Test
    fun un_pdf_libere_reste_lisible() = runTest {
        val file = fixture("fixture-valid.pdf")
        val parser = PdfChapterParser(LocalFileStorageService())
        parser.registerPublication("livre", file.absolutePath, ContentLanguage.FRENCH)
        parser.parseChapter("livre", pageHref(0))

        parser.invalidate("livre")

        assertNotNull(parser.parseChapter("livre", pageHref(0)))
        parser.invalidate("livre")
    }
}
