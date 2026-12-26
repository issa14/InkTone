package com.inktone.data.repository

import com.inktone.data.mapper.toDomain
import com.inktone.data.mapper.toColumn
import com.inktone.data.mapper.toEntity
import com.inktone.data.mapper.toGenresColumn
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.Publication
import com.inktone.domain.model.SeriesGrouping
import com.inktone.domain.service.SeriesNormalizer
import com.inktone.domain.model.SeriesStatus
import com.inktone.domain.model.isFinishedAt
import com.inktone.domain.model.Tags
import com.inktone.domain.model.hasTag
import com.inktone.domain.model.Genre
import com.inktone.domain.model.genresOf
import com.inktone.domain.model.isInGenre
import com.inktone.domain.model.withSeriesGenres
import com.inktone.domain.repository.PublicationRepository
import com.inktone.infrastructure.database.dao.PublicationDao
import com.inktone.infrastructure.database.dao.PublicationTagsDao
import com.inktone.infrastructure.database.dao.ReadingStateDao
import com.inktone.infrastructure.database.entity.PublicationEntity
import com.inktone.infrastructure.database.entity.ReadingStateEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class RoomPublicationRepository @Inject constructor(
    private val dao: PublicationDao,
    private val readingStateDao: ReadingStateDao,
    private val tagsDao: PublicationTagsDao,
) : PublicationRepository {
    // Conversion hors du fil principal : désérialiser les sommaires de toute la bibliothèque
    // y prenait jusqu'à une seconde (profil du retour du Lecteur), figeant les transitions.
    override fun observeAll(): Flow<List<Publication>> =
        dao.observeAll().map { it.toLibrary() }.flowOn(Dispatchers.Default)

    override fun observeFiltered(mode: FilterMode, value: String?): Flow<List<Publication>> = when (mode) {
        FilterMode.ALL -> observeAll()
        // GENRE/BY_AUTHOR : listes serialisees en colonne (StringListConverter,
        // separateur non imprimable) - pas fiables a matcher en SQL brut. Une
        // seule requete (observeAll) filtree cote Kotlin, pas de N+1 (K8).
        FilterMode.GENRE -> observeAll().map { list -> list.filter { it.isInGenre(value) } }
        // TAG : casse et accents ignorés (tagKey), hors de portée d'une comparaison SQL.
        FilterMode.TAG -> observeAll().map { list -> if (value == null) emptyList() else list.filter { it.hasTag(value) } }
        // SERIES : la route transporte la clé canonique, pas un libellé. Le filtrage se fait sur la
        // clé calculée par la passe globale ; le nom brut n'est jamais un repli, sans quoi une
        // métadonnée poubelle écartée par le calcul réapparaîtrait ici.
        FilterMode.SERIES -> observeAll()
            .map { list -> list.filter { SeriesGrouping.keyOf(it) == SeriesNormalizer.normalize(value.orEmpty()) } }
        FilterMode.BY_AUTHOR -> observeAll().map { list -> list.filter { value in it.authors } }
        // Terminé / En cours suivent la progression affichée, plus l'index de
        // chapitre (audit UX B2, D31) : deux requêtes, filtrées côté Kotlin (K8).
        FilterMode.READ, FilterMode.IN_PROGRESS ->
            combine(observeAll(), readingStateDao.observeAll()) { publications, states ->
                filterByReadingStatus(publications, states, finished = mode == FilterMode.READ)
            }.flowOn(Dispatchers.Default)
        // Filtre SQL, livres repris de la bibliothèque entière : ils y portent les genres de leur série.
        else -> combine(dao.observeFiltered(mode.name, value), observeAll()) { filtered, library ->
            val byId = library.associateBy { it.id }
            filtered.map { byId[it.id] ?: it.toDomain() }
        }.flowOn(Dispatchers.Default)
    }

    override suspend fun getById(id: String): Publication? = dao.getById(id)?.toDomain()?.withTomeGenres()
    override suspend fun getByFileHash(hash: String): Publication? = dao.getByFileHash(hash)?.toDomain()?.withTomeGenres()

    private fun List<PublicationEntity>.toLibrary(): List<Publication> = map { it.toDomain() }.withSeriesGenres()

    /** Genres de sa série pour un livre lu seul, seulement s'il n'en a pas en propre. */
    private suspend fun Publication.withTomeGenres(): Publication {
        if (chosenGenres != null || genresOf(subjects).isNotEmpty()) return this
        val key = SeriesGrouping.keyOf(this) ?: return this
        val tomes = dao.getBySeriesKey(key).filter { it.id != id }.map { it.toDomain() }
        return (tomes + this).withSeriesGenres().last()
    }
    override suspend fun insert(publication: Publication) = dao.insert(publication.toEntity())
    override suspend fun update(publication: Publication) = dao.update(publication.toEntity())
    override suspend fun delete(id: String) = dao.delete(id)
    override suspend fun setFavorite(id: String, isFavorite: Boolean) = dao.setFavorite(id, isFavorite)
    override suspend fun setPinned(id: String, isPinned: Boolean) = dao.setPinned(id, isPinned)
    override suspend fun setLanguage(id: String, language: String) = dao.setLanguage(id, language)
    override suspend fun setLastOpened(id: String, lastOpened: Long) = dao.setLastOpened(id, lastOpened)
    override suspend fun setCoverUri(id: String, coverUri: String?) = dao.setCoverUri(id, coverUri)
    override suspend fun setCover(id: String, coverUri: String?, aspectRatio: Float?, chosen: Boolean) =
        dao.setCover(id, coverUri, aspectRatio, chosen)

    override suspend fun setOnlineMetadata(id: String, description: String?, subjects: List<String>?) {
        description?.let { dao.setDescription(id, it) }
        subjects?.let { dao.setSubjects(id, it) }
    }

    override suspend fun setCoverAspectRatio(id: String, aspectRatio: Float?) = dao.setCoverAspectRatio(id, aspectRatio)
    override suspend fun setFinishedAtIfAbsent(id: String, finishedAt: Long) = dao.setFinishedAtIfAbsent(id, finishedAt)
    override suspend fun clearFinishedAt(id: String) = dao.clearFinishedAt(id)

    override suspend fun setMetadata(id: String, title: String, authors: List<String>, updatedAt: Long) {
        // Lecture-modification-écriture : `@Update` écrit l'entité entière, les convertisseurs
        // y sont garantis (contrairement à un `List<String>` lié dans un `@Query`, jamais fait ici).
        val current = dao.getById(id) ?: return
        dao.update(current.copy(title = title, authors = authors, metadataUpdatedAt = updatedAt))
    }

    override suspend fun setTags(tagsById: Map<String, List<String>>, updatedAt: Long) =
        tagsDao.setTags(tagsById.mapValues { (_, tags) -> Tags.normalize(tags) }, updatedAt)

    override suspend fun setChosenGenres(genresById: Map<String, Set<Genre>?>, updatedAt: Long) =
        tagsDao.setChosenGenres(genresById.mapValues { (_, genres) -> genres?.toGenresColumn() }, updatedAt)

    override suspend fun setDerivedSeries(
        id: String,
        normalizedKey: String?,
        displayName: String?,
        status: SeriesStatus?,
        version: Int,
        source: com.inktone.domain.model.SeriesSource?,
        derivedIndex: Float?,
    ) {
        // Une surcharge manuelle n'est jamais réécrite : on n'avance que la version, pour que
        // la passe globale ne la reprenne pas à chaque passage.
        val current = dao.getById(id) ?: return
        if (current.seriesManualOverride) {
            dao.setSeriesDerivedVersion(id, version)
        } else {
            dao.setDerivedSeries(id, normalizedKey, displayName, status?.name, source?.name, derivedIndex, version)
        }
    }

    override suspend fun overrideSeries(id: String, seriesName: String?, seriesIndex: Float?) {
        val canonical = SeriesNormalizer.canonicalize(seriesName, seriesIndex, authors = emptyList())
        dao.overrideSeries(
            id = id,
            seriesName = seriesName?.trim()?.takeIf { it.isNotEmpty() },
            seriesIndex = seriesIndex,
            normalizedKey = canonical?.normalizedKey,
            displayName = canonical?.displayName,
            status = canonical?.status?.name,
            version = SeriesNormalizer.DERIVATION_VERSION,
        )
    }

    override suspend fun setFileUri(id: String, fileUri: String) = dao.setFileUri(id, fileUri)

    override suspend fun setCropsPdfMargins(id: String, cropsMargins: Boolean) = dao.setCropsPdfMargins(id, cropsMargins)
    override suspend fun setShowsPdfSpreads(id: String, showsSpreads: Boolean) = dao.setShowsPdfSpreads(id, showsSpreads)

    override suspend fun setReadsRightToLeft(id: String, rightToLeft: Boolean) = dao.setReadsRightToLeft(id, rightToLeft)
    override suspend fun setPdfLayout(id: String, layout: com.inktone.domain.model.PdfLayout) = dao.setPdfLayout(id, layout.name)
    override suspend fun setLocatorAnchorVersion(id: String, version: Int) = dao.setLocatorAnchorVersion(id, version)
    override suspend fun setSearchIndexVersion(id: String, version: Int) = dao.setSearchIndexVersion(id, version)
    override suspend fun setRefreshFailedFor(id: String, versions: String?) = dao.setRefreshFailedFor(id, versions)
    override suspend fun setChapterHeadings(id: String, chapterHeadings: com.inktone.domain.model.ChapterHeadings) =
        dao.setChapterHeadings(id, chapterHeadings.toColumn())
    override suspend fun setChapterLengths(id: String, chapterLengths: ChapterLengths) =
        dao.setChapterLengths(id, chapterLengths.toColumn())

    override suspend fun setChapterStructure(id: String, chapterCount: Int, chapterLengths: ChapterLengths) {
        require(chapterLengths.values.size == chapterCount) { "chapterLengths doit compter exactement chapterCount chapitres" }
        dao.setChapterStructure(id, chapterCount, chapterLengths.toColumn())
    }
    override suspend fun resetAllCoversToDefault() = dao.resetAllCovers()

    // ───── Audit fix : COUNT pour le dashboard ─────
    override suspend fun countFiltered(mode: FilterMode): Int = when (mode) {
        FilterMode.READ, FilterMode.IN_PROGRESS ->
            filterByReadingStatus(dao.observeAll().first().map { it.toDomain() }, readingStateDao.getAll(), finished = mode == FilterMode.READ).size
        else -> dao.countFiltered(mode.name)
    }

    private fun filterByReadingStatus(
        publications: List<Publication>,
        states: List<ReadingStateEntity>,
        finished: Boolean,
    ): List<Publication> {
        val locators = states.associate { it.publicationId to it.toDomain().locator }
        return publications.mapNotNull { publication ->
            val locator = locators[publication.id]
            val isFinished = publication.finishedAt != null ||
                (locator != null && publication.isFinishedAt(locator))
            if (!isFinished && locator == null) return@mapNotNull null
            publication.takeIf { isFinished == finished }
        }
    }
}
