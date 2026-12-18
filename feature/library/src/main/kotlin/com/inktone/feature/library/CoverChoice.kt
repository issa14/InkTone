package com.inktone.feature.library

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.usecase.ChooseCoverUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/** Échec d'un changement de couverture, à signaler ; la couverture affichée reste inchangée. */
enum class CoverChoiceFailure { UNREADABLE_IMAGE, UNREADABLE_BOOK }

/**
 * Couverture choisie depuis la feuille Détails. Vit au-dessus des écrans : la copie de l'image
 * se poursuit si la feuille se ferme entre-temps.
 */
@HiltViewModel
class CoverChoiceViewModel @Inject constructor(
    private val chooseCover: ChooseCoverUseCase,
) : ViewModel() {

    private val _failures = Channel<CoverChoiceFailure>(Channel.BUFFERED)
    val failures: Flow<CoverChoiceFailure> = _failures.receiveAsFlow()

    fun choose(publicationId: String, imageUri: String) {
        viewModelScope.launch {
            if (!chooseCover.choose(publicationId, imageUri)) _failures.send(CoverChoiceFailure.UNREADABLE_IMAGE)
        }
    }

    fun restore(publicationId: String) {
        viewModelScope.launch {
            if (!chooseCover.restore(publicationId)) _failures.send(CoverChoiceFailure.UNREADABLE_BOOK)
        }
    }
}

/** Change la couverture d'un livre ; `null` hors de [rememberCoverChoice], la couverture n'est alors pas modifiable. */
class CoverChoiceLauncher internal constructor(private val viewModel: CoverChoiceViewModel) {
    fun choose(publicationId: String, imageUri: String) = viewModel.choose(publicationId, imageUri)
    fun restore(publicationId: String) = viewModel.restore(publicationId)
}

val LocalCoverChoice = staticCompositionLocalOf<CoverChoiceLauncher?> { null }

/** Changement de couverture pour tous les écrans, à fournir par [LocalCoverChoice] ; signale ses échecs. */
@Composable
fun rememberCoverChoice(): CoverChoiceLauncher {
    val viewModel: CoverChoiceViewModel = hiltViewModel()
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.failures.collect { failure ->
            val message = when (failure) {
                CoverChoiceFailure.UNREADABLE_IMAGE -> R.string.cover_choice_image_failed
                CoverChoiceFailure.UNREADABLE_BOOK -> R.string.cover_choice_restore_failed
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    return remember(viewModel) { CoverChoiceLauncher(viewModel) }
}
