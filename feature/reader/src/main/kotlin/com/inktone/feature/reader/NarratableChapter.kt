package com.inktone.feature.reader

import com.inktone.domain.model.BookBlock
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent

/**
 * Page d'image sans texte (couverture, planche) : la narration la traverse. Un chapitre vide sans
 * image est tout autre chose, une analyse ratée, et ne se saute jamais en silence.
 */
internal fun Chapter.isImagePage(): Boolean =
    sentences.isEmpty() && (content as? ChapterContent.Rich)?.blocks.orEmpty().any { it is BookBlock.ImageBlock }
