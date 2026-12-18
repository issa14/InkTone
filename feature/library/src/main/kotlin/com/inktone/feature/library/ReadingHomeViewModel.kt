package com.inktone.feature.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.Publication
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.estimatedRemainingReadingMs
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.service.hasSessionFor
import com.inktone.domain.service.PlaybackSessionState
import com.inktone.domain.usecase.CurrentBookState
import com.inktone.domain.usecase.GetCurrentBookUseCase
import com.inktone.domain.usecase.GetStatisticsUseCase
import com.inktone.domain.usecase.NaturalVoiceOfferUseCase
import com.inktone.domain.usecase.StatisticsResult
import com.inktone.domain.usecase.resumePublication
import com.inktone.feature.library.di.IoDispatcher
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Écran Lecture (Lot Navigation basse, tâche B.1). Livre en cours, récents et
 * progression viennent de la même source que la Bibliothèque et Récents
 * (flux Room live) ; temps passé sur le livre et vitesse de lecture viennent
 * des use cases des Statistiques, pour un temps restant identique aux deux
 * écrans. L'objectif quotidien se lit dans les préférences, comme aux
 * Statistiques.
 */
@HiltViewModel
class ReadingHomeViewModel @Inject constructor(
    publicationRepository: PublicationRepository,
    readingStateRepository: ReadingStateRepository,
    getStatistics: GetStatisticsUseCase,
    getCurrentBook: GetCurrentBookUseCase,
    preferencesRepository: PreferencesRepository,
    private val playbackSession: PlaybackSession,
    private val naturalVoiceOffer: NaturalVoiceOfferUseCase,
    @IoDispatcher private val defaultDispatcher: CoroutineDispatcher,
) : ViewModel() {

    private val _state = MutableStateFlow(ReadingHomeUiState())
    val state: StateFlow<ReadingHomeUiState> = _state.asStateFlow()

    private val _effects = Channel<ReadingHomeEffect>(Channel.BUFFERED)
    val effects = _effects.receiveAsFlow()

    init {
        val library = combine(
            publicationRepository.observeFiltered(FilterMode.ALL),
            readingStateRepository.observeAll(),
        ) { publications, readingStates -> publications to readingStates }
        val narration = combine(playbackSession.metadata, playbackSession.sessionState) { metadata, sessionState ->
            metadata.publicationId.takeIf {
                sessionState == PlaybackSessionState.PLAYING || sessionState == PlaybackSessionState.BUFFERING
            }
        }
        viewModelScope.launch {
            combine(
                library,
                getStatistics(),
                getCurrentBook(),
                preferencesRepository.observe(),
                narration,
            ) { (publications, readingStates), stats, bookStats, prefs, narratingId ->
                buildState(publications, readingStates, stats, bookStats, prefs.dailyGoalMinutes, narratingId)
            }.flowOn(defaultDispatcher).collect { _state.value = it.copy(voiceOffer = _state.value.voiceOffer) }
        }
    }

    fun onIntent(intent: ReadingHomeIntent) {
        when (intent) {
            ReadingHomeIntent.ContinueReading -> _state.value.currentBook?.let { book ->
                viewModelScope.launch { _effects.send(ReadingHomeEffect.NavigateToReader(book.id)) }
            }
            // Livre à commencer : l'écouter en fait le livre en cours.
            ReadingHomeIntent.ToggleListening -> _state.value.run { currentBook ?: suggestedBook }?.let { book ->
                // Pause et reprise basculent tout de suite ; seul un démarrage peut attendre la proposition.
                if (playbackSession.hasSessionFor(book.id)) {
                    playbackSession.togglePlayPause()
                    return
                }
                viewModelScope.launch {
                    val offer = naturalVoiceOffer.offerFor(book.contentLanguage)
                    if (offer == null) {
                        playbackSession.startNarration(book.id)
                    } else {
                        _state.value = _state.value.copy(voiceOffer = PendingVoiceOffer(offer, book.id))
                    }
                }
            }
            is ReadingHomeIntent.AnswerVoiceOffer -> _state.value.voiceOffer?.let { pending ->
                _state.value = _state.value.copy(voiceOffer = null)
                viewModelScope.launch {
                    naturalVoiceOffer.answer(pending.offer, intent.install)
                    playbackSession.startNarration(pending.publicationId)
                }
            }
            ReadingHomeIntent.DismissVoiceOffer -> _state.value = _state.value.copy(voiceOffer = null)
            is ReadingHomeIntent.OpenPublication -> viewModelScope.launch {
                _effects.send(ReadingHomeEffect.NavigateToReader(intent.publicationId))
            }
        }
    }

    private fun buildState(
        publications: List<Publication>,
        readingStates: List<ReadingState>,
        stats: StatisticsResult,
        bookStats: CurrentBookState?,
        dailyGoalMinutes: Int,
        narratingPublicationId: String?,
    ): ReadingHomeUiState {
        val progressMap = computeProgressMap(publications, readingStates)
        val startedIds = startedPublicationIds(readingStates)
        val currentBook = publications.resumePublication(readingStates)
        // Sans livre de reprise, tout livre ouvert est terminé (règle de `resumePublication`).
        val finishedBook = if (currentBook == null) {
            publications.filter { it.lastOpened != null }.maxByOrNull { it.lastOpened!! }
        } else {
            null
        }
        val byImport = publications.sortedByDescending { it.importDate }
        val suggestedBook = if (currentBook == null && finishedBook == null) {
            byImport.firstOrNull { it.id !in startedIds } ?: byImport.firstOrNull()
        } else {
            null
        }
        val shownId = (currentBook ?: finishedBook ?: suggestedBook)?.id
        val remainingMs = bookStats
            ?.takeIf { it.id == currentBook?.id }
            ?.let { estimatedRemainingReadingMs(it.totalBookTimeMs, it.progressPercent, it.totalChars, stats.averageWpm) }
        return ReadingHomeUiState(
            isLoading = false,
            hasBooks = publications.isNotEmpty(),
            currentBook = currentBook,
            finishedBook = finishedBook,
            suggestedBook = suggestedBook,
            hasUnreadBooks = publications.any { it.id !in startedIds },
            currentBookProgressPercent = currentBook?.let { progressMap[it.id] },
            remainingMinutes = remainingMs?.let { TimeUnit.MILLISECONDS.toMinutes(it) },
            isCurrentBookNarrating = currentBook != null && currentBook.id == narratingPublicationId,
            goal = DailyGoalState(
                todayMinutes = stats.todayReadingMinutes,
                goalMinutes = dailyGoalMinutes,
                streakDays = stats.currentStreakDays,
                recordDays = stats.maxStreakDays,
            ).takeIf { suggestedBook == null },
            recentBooks = publications
                .filter { it.id in startedIds && it.id != shownId }
                .sortedByDescending { it.lastOpened ?: 0L }
                .take(RECENT_BOOKS_LIMIT),
            newBooks = if (suggestedBook == null) {
                emptyList()
            } else {
                byImport.filter { it.id != shownId && it.id !in startedIds }.take(RECENT_BOOKS_LIMIT)
            },
            progressMap = progressMap,
        )
    }

    private companion object {
        const val RECENT_BOOKS_LIMIT = 30
    }
}
