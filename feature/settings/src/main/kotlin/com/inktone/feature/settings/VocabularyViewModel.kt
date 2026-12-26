package com.inktone.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.domain.model.VocabularyWord
import com.inktone.domain.model.dueForReview
import com.inktone.domain.repository.VocabularyRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

data class VocabularyUiState(
    /** `null` tant que la liste n'est pas lue : l'état vide ne clignote pas à l'ouverture. */
    val words: List<VocabularyWord>? = null,
    /** Mots que proposerait une séance de révision maintenant. */
    val dueCount: Int = 0,
    val session: ReviewSession? = null,
    /** Mot dont la suppression attend d'être confirmée. */
    val pendingDelete: String? = null,
)

/** Séance de révision : un mot à la fois, un mot oublié revient avant la fin. */
data class ReviewSession(
    val queue: List<VocabularyWord>,
    val total: Int,
    /** Mots sus du premier coup. */
    val rememberedCount: Int = 0,
    val forgotten: Set<String> = emptySet(),
    val isRevealed: Boolean = false,
) {
    val current: VocabularyWord? get() = queue.firstOrNull()
    val learnedCount: Int get() = total - queue.size

    fun answered(remembered: Boolean): ReviewSession {
        val word = current ?: return this
        val rest = queue.drop(1)
        return copy(
            queue = if (remembered) rest else rest + word,
            rememberedCount = rememberedCount + if (remembered && word.headword !in forgotten) 1 else 0,
            forgotten = if (remembered) forgotten else forgotten + word.headword,
            isRevealed = false,
        )
    }
}

sealed interface VocabularyIntent {
    data class RequestDelete(val headword: String) : VocabularyIntent
    data object ConfirmDelete : VocabularyIntent
    data object CancelDelete : VocabularyIntent
    data object StartReview : VocabularyIntent
    data object Reveal : VocabularyIntent
    data class Answer(val remembered: Boolean) : VocabularyIntent
    data object CloseReview : VocabularyIntent
}

@HiltViewModel
class VocabularyViewModel @Inject constructor(
    private val repository: VocabularyRepository,
    private val clock: Clock,
) : ViewModel() {

    private val session = MutableStateFlow<ReviewSession?>(null)
    private val pendingDelete = MutableStateFlow<String?>(null)

    val state: StateFlow<VocabularyUiState> = combine(repository.observe(), session, pendingDelete) { words, session, pendingDelete ->
        VocabularyUiState(words, words.dueForReview(clock.millis()).size.coerceAtMost(MAX_SESSION_WORDS), session, pendingDelete)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VocabularyUiState())

    fun onIntent(intent: VocabularyIntent) {
        when (intent) {
            is VocabularyIntent.RequestDelete -> pendingDelete.value = intent.headword
            VocabularyIntent.ConfirmDelete -> pendingDelete.getAndUpdate { null }?.let { viewModelScope.launch { repository.delete(it) } }
            VocabularyIntent.CancelDelete -> pendingDelete.value = null
            VocabularyIntent.StartReview -> {
                val due = state.value.words.orEmpty().dueForReview(clock.millis()).take(MAX_SESSION_WORDS)
                if (due.isNotEmpty()) session.value = ReviewSession(due, due.size)
            }
            VocabularyIntent.Reveal -> session.update { it?.copy(isRevealed = true) }
            is VocabularyIntent.Answer -> answer(intent.remembered)
            VocabularyIntent.CloseReview -> session.value = null
        }
    }

    private fun answer(remembered: Boolean) {
        val current = session.value ?: return
        val word = current.current ?: return
        // La première réponse compte seule : un mot oublié puis revu dans la même séance reste à réapprendre.
        if (word.headword !in current.forgotten) {
            viewModelScope.launch { repository.setReview(word.headword, word.review.answered(remembered, clock.millis())) }
        }
        session.value = current.answered(remembered)
    }

    private companion object {
        /** Assez court pour se faire d'une traite ; les autres mots attendent la séance suivante. */
        const val MAX_SESSION_WORDS = 20
    }
}

/** Un mot par ligne, en colonnes séparées par des tabulations : le format qu'importent Anki et les tableurs. */
internal fun vocabularyAsText(words: List<VocabularyWord>): String = words.joinToString("\n") { word ->
    listOf(word.headword, word.definition, word.sentence.orEmpty(), word.bookTitle.orEmpty())
        .joinToString("\t") { it.replace(LINE_OR_TAB, " ").trim() }
}

private val LINE_OR_TAB = Regex("[\\t\\r\\n]+")
