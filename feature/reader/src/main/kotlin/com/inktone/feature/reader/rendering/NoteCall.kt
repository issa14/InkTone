package com.inktone.feature.reader.rendering

import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.StyledText

/**
 * Vrai si [href] est un appel de note dans [chapter] : un numéro ou un signe au fil d'une phrase.
 * Le même numéro en tête de paragraphe est celui de la note elle-même, dont le lien ramène au texte.
 */
internal fun isNoteCall(chapter: Chapter, href: String): Boolean =
    (chapter.content as? ChapterContent.Rich)?.blocks.orEmpty().any { block ->
        when (block) {
            is BookBlock.ParagraphBlock -> block.richText.callsNote(href)
            is BookBlock.HeadingBlock -> block.richText.callsNote(href)
            else -> false
        }
    }

private fun StyledText.callsNote(href: String): Boolean {
    // Un lien stylé (exposant dans des crochets) tient en plusieurs plages qui se suivent.
    val link = spans.filter { it.href == href }
    if (link.isEmpty()) return false
    val start = link.minOf { it.start }
    val label = plainText.substring(start, link.maxOf { it.end })
    return NOTE_MARK.matches(label.trim()) && plainText.substring(0, start).any(Char::isLetter)
}

private val NOTE_MARK = Regex("[\\[(]?\\s*(?:(?:note|n\\.)\\s*)?(?:\\d{1,4}|[a-z]|[ivxlc]{1,6}|\\*{1,4}|[†‡§¶])\\s*[])]?\\.?", RegexOption.IGNORE_CASE)
