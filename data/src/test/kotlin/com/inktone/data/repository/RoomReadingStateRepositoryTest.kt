package com.inktone.data.repository

import com.inktone.core.testing.fake.FakePublicationRepository
import java.time.Clock

import com.inktone.data.mapper.toEntity
import com.inktone.domain.model.ReadingOverrides
import com.inktone.domain.model.ReadingState
import com.inktone.domain.valueobject.Locator
import com.inktone.infrastructure.database.dao.ReadingStateDao
import com.inktone.infrastructure.database.entity.ReadingStateEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Audit UX D20 : la narration (position) et le Lecteur (surcharges) lisaient puis
 * réécrivaient la même ligne ; l'une pouvait écraser le changement de l'autre.
 */
class RoomReadingStateRepositoryTest {

    private class SlowDao : ReadingStateDao {
        private val rows = MutableStateFlow<Map<String, ReadingStateEntity>>(emptyMap())
        override suspend fun get(publicationId: String): ReadingStateEntity? {
            val read = rows.value[publicationId]
            delay(5)
            return read
        }
        override fun observe(publicationId: String): Flow<ReadingStateEntity?> = rows.map { it[publicationId] }
        override suspend fun getAll(): List<ReadingStateEntity> = rows.value.values.toList()
        override fun observeAll(): Flow<List<ReadingStateEntity>> = rows.map { it.values.toList() }
        override suspend fun save(entity: ReadingStateEntity) {
            rows.value = rows.value + (entity.publicationId to entity)
        }
        override suspend fun delete(publicationId: String) {
            rows.value = rows.value - publicationId
        }
    }

    private fun state(chapter: Int, overrides: ReadingOverrides? = null) = ReadingState(
        publicationId = "pub",
        locator = Locator(resourceHref = "ch$chapter.xhtml", chapterIndex = chapter, charOffset = 0),
        lastReadAt = 0L,
        overrides = overrides,
    )

    @Test
    fun `une position et une surcharge ecrites en meme temps se conservent toutes les deux`() = runBlocking {
        val dao = SlowDao()
        dao.save(state(0).toEntity())
        val repository = RoomReadingStateRepository(dao, FakePublicationRepository(), Clock.systemUTC())

        listOf(
            async(Dispatchers.Default) { repository.update("pub") { it!!.copy(overrides = ReadingOverrides(theme = "sepia_vintage")) } },
            async(Dispatchers.Default) { repository.update("pub") { it!!.copy(locator = state(7).locator) } },
        ).awaitAll()

        val result = repository.get("pub")!!
        assertEquals("sepia_vintage", result.overrides?.theme)
        assertEquals(7, result.locator.chapterIndex)
    }

    // ───── Date de fin de lecture (lot Statistiques du lecteur, palier E) ─────

    private class SimpleDao : ReadingStateDao {
        val rows = MutableStateFlow<Map<String, ReadingStateEntity>>(emptyMap())
        override suspend fun get(publicationId: String): ReadingStateEntity? = rows.value[publicationId]
        override fun observe(publicationId: String): Flow<ReadingStateEntity?> = rows.map { it[publicationId] }
        override suspend fun getAll(): List<ReadingStateEntity> = rows.value.values.toList()
        override fun observeAll(): Flow<List<ReadingStateEntity>> = rows.map { it.values.toList() }
        override suspend fun save(entity: ReadingStateEntity) {
            rows.value = rows.value + (entity.publicationId to entity)
        }
        override suspend fun delete(publicationId: String) {
            rows.value = rows.value - publicationId
        }
    }

    private class MutableClock(var now: Long) : Clock() {
        override fun getZone(): java.time.ZoneId = java.time.ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?): Clock = this
        override fun instant(): java.time.Instant = java.time.Instant.ofEpochMilli(now)
    }

    /** PDF de trois pages : il est terminé quand la position atteint la dernière. */
    private suspend fun pdf(publications: FakePublicationRepository) = publications.insert(
        com.inktone.domain.model.Publication(
            id = "pub", title = "Un PDF", format = com.inktone.domain.model.PublicationFormat.PDF,
            fileUri = "content://pub", fileHash = "h", fileSize = 10, chapterCount = 3, importDate = 0L,
        ),
    )

    @Test
    fun `la fin du livre est datee la premiere fois que la position l atteint, jamais reecrite`() = runBlocking {
        val publications = FakePublicationRepository()
        pdf(publications)
        val clock = MutableClock(1_000L)
        val repository = RoomReadingStateRepository(SimpleDao(), publications, clock)

        repository.save(state(1))
        assertEquals("pas encore terminé", null, publications.getById("pub")?.finishedAt)

        repository.save(state(2))
        assertEquals(1_000L, publications.getById("pub")?.finishedAt)

        // Relecture un autre jour : retour au début puis nouvelle fin, la première date reste.
        clock.now = 1_000L + DAY_MS
        repository.save(state(0))
        assertEquals(1_000L, publications.getById("pub")?.finishedAt)
        repository.update("pub") { state(2) }
        assertEquals(1_000L, publications.getById("pub")?.finishedAt)
    }

    @Test
    fun `quitter la fin le jour meme retire la date, un passage a la fin n est pas une lecture achevee`() = runBlocking {
        val publications = FakePublicationRepository()
        pdf(publications)
        val clock = MutableClock(1_000L)
        val repository = RoomReadingStateRepository(SimpleDao(), publications, clock)

        repository.save(state(2))
        clock.now = DAY_MS - 1 // même jour (UTC), à la dernière milliseconde
        repository.update("pub") { state(1) }
        assertEquals(null, publications.getById("pub")?.finishedAt)

        // La vraie fin, plus tard, est datée à son tour.
        clock.now = 1_000L + 2 * DAY_MS
        repository.save(state(2))
        assertEquals(1_000L + 2 * DAY_MS, publications.getById("pub")?.finishedAt)
    }

    private companion object {
        const val DAY_MS = 86_400_000L
    }
}
