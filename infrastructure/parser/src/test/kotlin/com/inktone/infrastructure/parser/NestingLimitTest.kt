package com.inktone.infrastructure.parser

import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Test

class NestingLimitTest {

    /** La pile d'un fil d'Android est bornée à un mégaoctet : l'essai s'y tient, quelle que soit la machine. */
    private fun paragraphsOf(html: String): List<String> {
        var result: Result<List<String>>? = null
        Thread(null, {
            result = runCatching {
                val chapter = JsoupChapterParser().parse(html.byteInputStream(), "c.xhtml", 0, "c.xhtml")
                chapter.sentences.map { it.text.trim() }
            }
        }, "lecture", 1L shl 20).apply { start(); join() }
        return result!!.getOrThrow()
    }

    @Test
    fun `des balises jamais refermees gardent chaque paragraphe`() {
        for (tag in listOf("div", "blockquote", "font", "ul><li")) {
            val expected = (1..1_000).map { "Ligne $it." }
            val html = expected.joinToString("", "<html><body>") { "<$tag><p>$it</p>" }

            assertEquals(tag, expected, paragraphsOf(html))
        }
    }

    @Test
    fun `une page ordinaire ne change pas`() {
        val html = "<div>".repeat(30) + "<p>Un <b><i>mot</i></b>.</p>" + "</div>".repeat(30)
        val body = Jsoup.parse(html).body()
        val before = body.html()

        limitNesting(body)

        assertEquals(before, body.html())
    }
}
