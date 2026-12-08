package com.inktone.feature.statistics

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.ui.UiText
import com.inktone.core.ui.durationText
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.model.authorForDisplay
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingSessionRepository
import com.inktone.domain.repository.ReadingStateRepository
import com.inktone.domain.model.estimatedRemainingReadingMs
import com.inktone.domain.model.progressionAt
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Item d'historique temporel pour l'écran de détail par ouvrage
 * (Lot Statistiques Palier 4).
 *
 * **Décision de conception — pourquoi l'historique est purement
 * temporel et ignore les chapitres :**
 *
 * 1. **Instabilité structurelle des chapitres.** Les fichiers EPUB
 *    mal formés ou les PDF ne garantissent pas une table des matières
 *    fiable. Un index de chapitre basé sur `chapterIndex` peut pointer
 *    vers une ressource inexistante ou un découpage arbitraire selon
 *    le parseur — afficher "Chapitre 3" alors que le livre n'en a que
 *    2 est pire que de ne rien afficher.
 *
 * 2. **Incohérence des micro-sessions.** Une session TTS de 4 minutes
 *    peut ne pas faire avancer l'index de chapitre. Afficher le même
 *    chapitre pour 15 sessions consécutives donne l'illusion que
 *    l'utilisateur n'avance pas, alors qu'il progresse réellement dans
 *    le texte. L'information temporelle (dates, durées) est plus
 *    honnête et plus stable.
 *
 * 3. **Séparation des responsabilités.** L'index de chapitre appartient
 *    au domaine de la reprise de lecture (`ReadingState`), pas à celui
 *    de l'activité (`ReadingSession`). Mélanger les deux dans
 *    l'historique viole la single responsibility : `ReadingState`
 *    répond à "où reprendre ?", `ReadingSession` répond à "quand et
 *    combien de temps a-t-on lu ?". L'écran de détail affiche
 *    l'historique d'activité, pas l'historique de progression.
 */
data class SessionHistoryItem(
    val date: UiText,
    val timeRange: UiText,
    val duration: UiText,
    val isVisual: Boolean,
    val isTts: Boolean,
    // Tache 7.3 — ventilation par mode pour les sessions mixtes. Arrondies
    // à partir du total (jamais indépendamment) pour garantir
    // visualMinutes + ttsMinutes == totalMinutes.
    val totalMinutes: Int,
    val visualMinutes: Int,
    val ttsMinutes: Int,
    val accessibilityLabel: UiText,
) {
    val isMixed: Boolean get() = isVisual && isTts
}

/**
 * État de l'écran de détail par ouvrage (Palier 4).
 */
sealed interface BookDetailUiState {
    data object Loading : BookDetailUiState
    data class Ready(
        val bookTitle: String,
        val bookAuthor: String,
        val availableBooks: List<BookSelectorItem>,
        val wpm: UiText,
        /** Temps restant estimé, `null` sans estimation possible. */
        val remainingTime: UiText?,
        val history: List<SessionHistoryItem>,
    ) : BookDetailUiState
}

data class BookSelectorItem(
    val id: String,
    val title: String,
)

@HiltViewModel
class BookStatisticsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val readingSessionRepository: ReadingSessionRepository,
    private val publicationRepository: PublicationRepository,
    private val readingStateRepository: ReadingStateRepository,
) : ViewModel() {

    private val bookId: String = savedStateHandle.get<String>("bookId") ?: ""

    val state: StateFlow<BookDetailUiState> = flow {
        val publication = publicationRepository.getById(bookId)
        val sessions = readingSessionRepository.getByPublicationId(bookId)

        // Sélecteur : DISTINCT publicationId (SQL, pas getAll)
        val distinctIds = readingSessionRepository.getDistinctPublicationIds()
        val availableBooks = distinctIds.mapNotNull { id ->
            publicationRepository.getById(id)?.let { BookSelectorItem(it.id, it.title) }
        }.sortedBy { it.title }

        // KPIs
        val wpm = computeWpm(sessions)
        // Audit UX D28 : l'estimation reposait sur « chapitres × 3000 mots »,
        // indépendante de la position — elle ne diminuait jamais en lisant.
        // Même calcul que l'écran principal des statistiques.
        val progression = publication?.let { pub ->
            readingStateRepository.get(pub.id)?.locator?.let(pub::progressionAt)
        }
        val remainingTime = estimatedRemainingReadingMs(
            timeSpentMs = sessions.sumOf { it.durationMs },
            progression = progression,
            totalChars = publication?.chapterLengths?.total,
            averageWpm = wpm,
        )
            ?.let(::duration)

        // Heures au format de la langue (« 14:05 », “2:05 PM”).
        val history = sessions.sortedByDescending { it.startedAt }.map { session ->
            val start = UiText.Date(session.startedAt, "jmm")
            val end = session.endedAt?.let { UiText.Date(it, "jmm") }
            val isVisual = session.visualDurationMs > 0
            val isTts = session.ttsDurationMs > 0

            // Tache 7.3 — arrondir le total puis répartir, jamais arrondir
            // les trois indépendamment (sinon 30 + 15 peut afficher 46).
            val totalMinutes = TimeUnit.MILLISECONDS.toMinutes(session.durationMs + 30_000L).toInt()
            val visualMinutes = if (session.durationMs > 0) {
                Math.round(session.visualDurationMs.toDouble() / session.durationMs * totalMinutes).toInt()
            } else 0
            val ttsMinutes = totalMinutes - visualMinutes

            SessionHistoryItem(
                date = UiText.Date(session.startedAt, "dMMMMy"),
                timeRange = if (end != null) UiText(R.string.stats_time_range, start, end) else start,
                duration = duration(session.durationMs),
                isVisual = isVisual,
                isTts = isTts,
                totalMinutes = totalMinutes,
                visualMinutes = visualMinutes,
                ttsMinutes = ttsMinutes,
                accessibilityLabel = when {
                    isVisual && isTts -> UiText.Plural(
                        R.plurals.stats_session_mixed, totalMinutes, listOf(totalMinutes, visualMinutes, ttsMinutes),
                    )
                    isVisual -> UiText.Plural(R.plurals.stats_session_reading, totalMinutes)
                    else -> UiText.Plural(R.plurals.stats_session_listening, totalMinutes)
                },
            )
        }

        emit(
            BookDetailUiState.Ready(
                bookTitle = publication?.title ?: bookId,
                bookAuthor = publication?.authors?.firstOrNull()?.authorForDisplay() ?: "",
                availableBooks = availableBooks,
                wpm = UiText(R.string.stats_words_per_minute, wpm),
                remainingTime = remainingTime,
                history = history,
            )
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BookDetailUiState.Loading)

    /**
     * Vitesse de lecture, sur les seuls mots lus à l'écran (même règle que
     * `ReadingSessionDao.getRecentSessionsWithWords`, et pour la même raison) :
     * la vitesse d'un fragment narré n'est que celle du synthétiseur, réglée par
     * l'utilisateur — la mesurer ne lui apprend rien.
     */
    private fun computeWpm(sessions: List<ReadingSession>): Int {
        val visualSessions = sessions.filter {
            it.visualWordsRead > 0 && it.visualDurationMs > 0
        }
        if (visualSessions.isEmpty()) return 0
        val totalWords = visualSessions.sumOf { it.visualWordsRead }
        val totalMinutes = visualSessions.sumOf { it.visualDurationMs } / 60_000.0
        return if (totalMinutes > 0) (totalWords / totalMinutes).toInt() else 0
    }

    private fun duration(ms: Long): UiText = durationText(TimeUnit.MILLISECONDS.toMinutes(ms))
}
