package com.inktone.data.repository

import com.inktone.data.mapper.toDomain
import com.inktone.data.mapper.toEntity
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.isFinishedAt
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.repository.ReadingStateRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import com.inktone.infrastructure.database.dao.ReadingStateDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

/**
 * Tout chemin qui enregistre une position (Lecteur, narration, synchronisation, conflit) passe
 * ici : c'est donc ici que la fin d'un livre est datée, la première fois que la position l'atteint.
 */
class RoomReadingStateRepository @Inject constructor(
    private val dao: ReadingStateDao,
    private val publicationRepository: PublicationRepository,
    private val clock: Clock,
) : ReadingStateRepository {
    override suspend fun get(publicationId: String): ReadingState? = dao.get(publicationId)?.toDomain()
    override fun observe(publicationId: String): Flow<ReadingState?> =
        dao.observe(publicationId).map { it?.toDomain() }
    override fun observeAll(): Flow<List<ReadingState>> =
        dao.observeAll().map { states -> states.map { it.toDomain() } }
    override suspend fun getAll(): List<ReadingState> = dao.getAll().map { it.toDomain() }
    override suspend fun save(state: ReadingState) {
        dao.save(state.toEntity())
        dateFinish(state)
    }

    private val updateMutex = Mutex()

    override suspend fun update(publicationId: String, transform: (ReadingState?) -> ReadingState) =
        updateMutex.withLock {
            val state = transform(dao.get(publicationId)?.toDomain())
            dao.save(state.toEntity())
            dateFinish(state)
        }
    override suspend fun delete(publicationId: String) = dao.delete(publicationId)

    /**
     * Date la fin du livre la première fois que [state] l'atteint. Une position qui quitte la fin
     * le jour même où elle a été datée retire la date : un passage à la fin (saut par le sommaire,
     * la barre de progression) n'est pas une lecture achevée. Plus tard, c'est une relecture, et
     * le livre reste terminé à sa date.
     */
    private suspend fun dateFinish(state: ReadingState) {
        val publication = publicationRepository.getById(state.publicationId) ?: return
        val finishedAt = publication.finishedAt
        val isFinished = publication.isFinishedAt(state.locator)
        when {
            finishedAt == null && isFinished -> publicationRepository.setFinishedAtIfAbsent(publication.id, clock.millis())
            finishedAt != null && !isFinished && dayOf(finishedAt) == dayOf(clock.millis()) ->
                publicationRepository.clearFinishedAt(publication.id)
        }
    }

    private fun dayOf(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(clock.zone).toLocalDate()
}
