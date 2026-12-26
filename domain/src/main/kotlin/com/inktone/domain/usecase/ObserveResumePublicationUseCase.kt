package com.inktone.domain.usecase

import kotlinx.coroutines.flow.combine

import com.inktone.domain.repository.ReadingStateRepository

import com.inktone.domain.model.isFinishedAt

import com.inktone.domain.model.ReadingState

import com.inktone.domain.model.Publication
import com.inktone.domain.repository.PublicationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Livre de REPRISE : le dernier ouvert (`lastOpened` le plus récent) qui n'est pas terminé.
 *
 * C'est le livre en cours de l'écran Lecture et des Statistiques ([GetCurrentBookUseCase],
 * audit UX D33). À ne pas confondre avec le livre **narré**
 * (`PlaybackMetadata.publicationId`) : celui que la session TTS joue, qui survit
 * à l'ouverture d'un autre livre.
 *
 * La règle elle-même vit dans [resumePublication] pour rester unique :
 * `ReadingHomeViewModel` la dérive de la liste qu'il observe déjà (aucune
 * requête supplémentaire), ce use case l'observe depuis le repository pour
 * les appelants qui n'ont pas cette liste — le mini-lecteur.
 */
class ObserveResumePublicationUseCase(
    private val publicationRepository: PublicationRepository,
    private val readingStateRepository: ReadingStateRepository,
) {
    operator fun invoke(): Flow<Publication?> =
        combine(publicationRepository.observeAll(), readingStateRepository.observeAll()) { publications, states ->
            publications.resumePublication(states)
        }.distinctUntilChanged()

    /**
     * Livre dont reprendre l'écoute : la même règle, sans les livres qui n'ont rien à lire à voix
     * haute. « Écouter » après une bande dessinée relance le livre d'avant plutôt que rien.
     */
    fun toListen(): Flow<Publication?> =
        combine(publicationRepository.observeAll(), readingStateRepository.observeAll()) { publications, states ->
            publications.filter { it.format.canHaveText }.resumePublication(states)
        }.distinctUntilChanged()
}

/**
 * Le livre de reprise d'une liste : le plus récemment ouvert parmi ceux que leur position
 * actuelle ([readingStates]) ne rend pas terminés ([isFinishedAt]), ou `null` s'il n'y en a
 * pas. Un livre terminé n'invite plus à reprendre ; relu depuis le début, il redevient en
 * cours. Fonction pure — SEULE définition de cette règle.
 */
fun List<Publication>.resumePublication(readingStates: List<ReadingState>): Publication? {
    val positions = readingStates.associate { it.publicationId to it.locator }
    return filter { publication ->
        publication.lastOpened != null && positions[publication.id]?.let { publication.isFinishedAt(it) } != true
    }.maxByOrNull { it.lastOpened!! }
}
