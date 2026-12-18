package com.inktone.feature.library

import android.content.res.Resources
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.AnnotationsExportSheet
import com.inktone.core.ui.R as UiR
import com.inktone.core.ui.TextFile
import com.inktone.core.ui.UiText
import com.inktone.core.ui.positionText
import com.inktone.core.ui.rememberTextFileExporter
import com.inktone.core.ui.resolve
import com.inktone.domain.model.AnnotationsExport
import com.inktone.domain.model.AnnotationsExportFormat
import com.inktone.domain.model.annotationsExportFileName
import com.inktone.domain.model.render
import com.inktone.domain.repository.AnnotationRepository
import com.inktone.domain.usecase.ExportAnnotationsUseCase
import com.inktone.domain.valueobject.isFixedPage
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface AnnotationsExportEffect {
    data class Ready(val export: AnnotationsExport, val format: AnnotationsExportFormat, val share: Boolean) : AnnotationsExportEffect
    data object NothingToExport : AnnotationsExportEffect
}

/**
 * Export des annotations d'un livre depuis la bibliothèque. Vit au-dessus des écrans : la
 * feuille d'actions qui le déclenche se ferme avant que le fichier soit prêt.
 */
@HiltViewModel
class AnnotationsExportViewModel @Inject constructor(
    private val annotationRepository: AnnotationRepository,
    private val exportAnnotations: ExportAnnotationsUseCase,
) : ViewModel() {

    private val _effects = Channel<AnnotationsExportEffect>(Channel.BUFFERED)
    val effects: Flow<AnnotationsExportEffect> = _effects.receiveAsFlow()

    fun hasAnnotations(publicationId: String): Flow<Boolean> =
        annotationRepository.observeForPublication(publicationId).map { it.isNotEmpty() }.distinctUntilChanged()

    fun export(publicationId: String, format: AnnotationsExportFormat, share: Boolean) {
        viewModelScope.launch {
            val export = exportAnnotations(publicationId)
            _effects.send(export?.let { AnnotationsExportEffect.Ready(it, format, share) } ?: AnnotationsExportEffect.NothingToExport)
        }
    }
}

/** Ouvre l'export d'un livre ; `null` hors de [rememberAnnotationsExport], l'action n'est alors pas proposée. */
class AnnotationsExportLauncher internal constructor(
    internal val viewModel: AnnotationsExportViewModel,
) {
    internal var requestedId by mutableStateOf<String?>(null)

    fun hasAnnotations(publicationId: String): Flow<Boolean> = viewModel.hasAnnotations(publicationId)

    fun open(publicationId: String) {
        requestedId = publicationId
    }
}

val LocalAnnotationsExport = staticCompositionLocalOf<AnnotationsExportLauncher?> { null }

/**
 * Export des annotations pour tous les écrans : à fournir par [LocalAnnotationsExport], la
 * feuille posée par [AnnotationsExportSheetHost]. Sort aussi le fichier une fois prêt.
 */
@Composable
fun rememberAnnotationsExport(): AnnotationsExportLauncher {
    val viewModel: AnnotationsExportViewModel = hiltViewModel()
    val context = LocalContext.current
    val fileExporter = rememberTextFileExporter()
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AnnotationsExportEffect.Ready -> {
                    val file = effect.export.toTextFile(effect.format, context.resources)
                    if (effect.share) fileExporter.share(file) else fileExporter.save(file)
                }
                AnnotationsExportEffect.NothingToExport ->
                    Toast.makeText(context, UiR.string.annotations_export_empty, Toast.LENGTH_SHORT).show()
            }
        }
    }
    return remember(viewModel) { AnnotationsExportLauncher(viewModel) }
}

/** Feuille de choix du format et de la sortie, ouverte par [AnnotationsExportLauncher.open]. */
@Composable
fun AnnotationsExportSheetHost(launcher: AnnotationsExportLauncher) {
    val publicationId = launcher.requestedId ?: return
    AnnotationsExportSheet(
        onExport = { html, share ->
            launcher.viewModel.export(publicationId, if (html) AnnotationsExportFormat.HTML else AnnotationsExportFormat.MARKDOWN, share)
        },
        onDismiss = { launcher.requestedId = null },
    )
}

/** Fichier de l'export, rédigé dans la langue de l'interface. */
private fun AnnotationsExport.toTextFile(format: AnnotationsExportFormat, resources: Resources): TextFile = TextFile(
    name = annotationsExportFileName(bookTitle, format),
    mimeType = format.mimeType,
    content = render(
        format,
        untitledSection = { positionText(it.isFixedPage, it.chapterIndex).resolve(resources) },
        formatDate = { UiText.Date(it, "yMMMd").resolve(resources) },
    ),
)
