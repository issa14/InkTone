package com.inktone.feature.reader

import android.content.res.Resources
import com.inktone.core.ui.TextFile
import com.inktone.core.ui.UiText
import com.inktone.core.ui.positionText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.AnnotationsExport
import com.inktone.domain.model.AnnotationsExportFormat
import com.inktone.domain.model.annotationsExportFileName
import com.inktone.domain.model.render
import com.inktone.domain.valueobject.isFixedPage

/** Fichier de l'export, rédigé dans la langue de l'interface. */
internal fun AnnotationsExport.toTextFile(format: AnnotationsExportFormat, resources: Resources): TextFile = TextFile(
    name = annotationsExportFileName(bookTitle, format),
    mimeType = format.mimeType,
    content = render(
        format,
        untitledSection = { positionText(it.isFixedPage, it.chapterIndex).resolve(resources) },
        formatDate = { UiText.Date(it, "yMMMd").resolve(resources) },
    ),
)
