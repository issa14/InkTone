package com.inktone.feature.player.system

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.usecase.ObserveResumePublicationUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Lancement de l'app par un raccourci de l'icône. */
sealed interface ShortcutLaunchIntent {
    data object ResumeReading : ShortcutLaunchIntent
    data object Listen : ShortcutLaunchIntent
}

/** Où mener l'utilisateur après un raccourci. */
sealed interface ShortcutLaunchEffect {
    /** Le Lecteur, sur ce livre, au-dessus de l'onglet Lecture. */
    data class OpenReader(val publicationId: String) : ShortcutLaunchEffect

    /** L'onglet Lecture, où la narration se commande. */
    data object ShowReadingTab : ShortcutLaunchEffect
}

/** Résout le livre de reprise au moment du lancement et exécute l'action du raccourci. */
@HiltViewModel
class ShortcutLaunchViewModel @Inject constructor(
    private val playbackSession: PlaybackSession,
    private val observeResumePublication: ObserveResumePublicationUseCase,
) : ViewModel() {

    private val _effects = Channel<ShortcutLaunchEffect>(Channel.BUFFERED)
    val effects: Flow<ShortcutLaunchEffect> = _effects.receiveAsFlow()

    fun onIntent(intent: ShortcutLaunchIntent) {
        viewModelScope.launch {
            when (intent) {
                ShortcutLaunchIntent.ResumeReading -> {
                    val publicationId = observeResumePublication().first()?.id
                    _effects.send(publicationId?.let(ShortcutLaunchEffect::OpenReader) ?: ShortcutLaunchEffect.ShowReadingTab)
                }
                ShortcutLaunchIntent.Listen -> {
                    observeResumePublication.toListen().first()?.id?.let(playbackSession::listenTo)
                    _effects.send(ShortcutLaunchEffect.ShowReadingTab)
                }
            }
        }
    }
}
