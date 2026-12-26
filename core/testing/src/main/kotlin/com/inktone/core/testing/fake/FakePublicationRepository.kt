package com.inktone.core.testing.fake

import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.FilterMode
import com.inktone.domain.model.Publication
import com.inktone.domain.model.Tags
import com.inktone.domain.model.hasTag
import com.inktone.domain.model.isInGenre
import com.inktone.domain.model.withSeriesGenres
import com.inktone.domain.repository.PublicationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class FakePublicationRepository : PublicationRepository {
    private val state = MutableStateFlow<List<Publication>>(emptyList())

    // Simule la jointure reading_states de RoomPublicationRepository
    // (Tache 6.5) sans reimplementer ReadingStateRepository ici — un
    // chapterIndex par publication, absent = UNREAD.
    private val readingProgress = MutableStateFlow<Map<String, Int>>(emptyMap())

    fun setChapterProgress(publicationId: String, chapterIndex: Int) {
        readingProgress.value = readingProgress.value + (publicationId to chapterIndex)
    }

    // Comme RoomPublicationRepository : les livres sans genre portent ceux de leur série.
    override fun observeAll(): Flow<List<Publication>> = state.map { it.withSeriesGenres() }

    override fun observeFiltered(mode: FilterMode, value: String?): Flow<List<Publication>> =
        combine(observeAll(), readingProgress) { publications, progress ->
            when (mode) {
                FilterMode.ALL -> publications
                FilterMode.FAVORITES -> publications.filter { it.isFavorite }
                FilterMode.SERIES -> publications.filter {
                    com.inktone.domain.model.SeriesGrouping.keyOf(it) ==
                        com.inktone.domain.service.SeriesNormalizer.normalize(value.orEmpty()) ||
                        it.seriesName == value
                }
                FilterMode.GENRE -> publications.filter { it.isInGenre(value) }
                FilterMode.TAG -> publications.filter { value != null && it.hasTag(value) }
                FilterMode.BY_AUTHOR -> publications.filter { value in it.authors }
                FilterMode.UNREAD -> publications.filter { it.id !in progress && it.finishedAt == null }
                FilterMode.IN_PROGRESS -> publications.filter { pub ->
                    val chapterIndex = progress[pub.id] ?: return@filter false
                    pub.finishedAt == null && chapterIndex < pub.chapterCount - 1
                }
                FilterMode.READ -> publications.filter { pub ->
                    pub.finishedAt != null ||
                        (progress[pub.id]?.let { chapterIndex -> chapterIndex >= pub.chapterCount - 1 } == true)
                }
            }
        }

    override suspend fun getById(id: String): Publication? =
        state.value.withSeriesGenres().firstOrNull { it.id == id }

    override suspend fun getByFileHash(hash: String): Publication? =
        state.value.withSeriesGenres().firstOrNull { it.fileHash == hash }

    override suspend fun insert(publication: Publication) {
        state.value = state.value + publication
    }

    override suspend fun update(publication: Publication) {
        state.value = state.value.map { if (it.id == publication.id) publication else it }
    }

    override suspend fun delete(id: String) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun setFavorite(id: String, isFavorite: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(isFavorite = isFavorite) else it }
    }

    override suspend fun setPinned(id: String, isPinned: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(isPinned = isPinned) else it }
    }

    override suspend fun setLanguage(id: String, language: String) {
        state.value = state.value.map { if (it.id == id) it.copy(language = language) else it }
    }

    override suspend fun setLastOpened(id: String, lastOpened: Long) {
        state.value = state.value.map { if (it.id == id) it.copy(lastOpened = lastOpened) else it }
    }

    override suspend fun setMetadata(id: String, title: String, authors: List<String>, updatedAt: Long) {
        state.value = state.value.map {
            if (it.id == id) it.copy(title = title, authors = authors, metadataUpdatedAt = updatedAt) else it
        }
    }

    override suspend fun setTags(tagsById: Map<String, List<String>>, updatedAt: Long) {
        state.value = state.value.map { publication ->
            val tags = tagsById[publication.id] ?: return@map publication
            publication.copy(tags = Tags.normalize(tags), tagsUpdatedAt = updatedAt)
        }
    }

    override suspend fun setCover(id: String, coverUri: String?, aspectRatio: Float?, chosen: Boolean) {
        state.value = state.value.map {
            if (it.id == id) it.copy(coverUri = coverUri, coverAspectRatio = aspectRatio, hasChosenCover = chosen) else it
        }
    }

    override suspend fun setOnlineMetadata(id: String, description: String?, subjects: List<String>?) {
        state.value = state.value.map {
            if (it.id == id) it.copy(description = description ?: it.description, subjects = subjects ?: it.subjects) else it
        }
    }

    override suspend fun setChosenGenres(genresById: Map<String, Set<com.inktone.domain.model.Genre>?>, updatedAt: Long) {
        state.value = state.value.map { publication ->
            if (publication.id !in genresById) return@map publication
            publication.copy(chosenGenres = genresById[publication.id], genresUpdatedAt = updatedAt)
        }
    }

    override suspend fun setDerivedSeries(
        id: String,
        normalizedKey: String?,
        displayName: String?,
        status: com.inktone.domain.model.SeriesStatus?,
        version: Int,
        source: com.inktone.domain.model.SeriesSource?,
        derivedIndex: Float?,
    ) {
        state.value = state.value.map {
            if (it.id != id) {
                it
            } else if (it.seriesManualOverride) {
                it.copy(seriesDerivedVersion = version)
            } else {
                it.copy(
                    seriesNormalizedKey = normalizedKey,
                    seriesDisplayName = displayName,
                    seriesStatus = status,
                    seriesSource = source,
                    seriesDerivedIndex = derivedIndex,
                    seriesDerivedVersion = version,
                )
            }
        }
    }

    override suspend fun overrideSeries(id: String, seriesName: String?, seriesIndex: Float?) {
        val canonical = com.inktone.domain.service.SeriesNormalizer
            .canonicalize(seriesName, seriesIndex, authors = emptyList())
        state.value = state.value.map {
            when {
                it.id != id -> it
                else -> it.copy(
                    seriesName = seriesName?.trim()?.takeIf { name -> name.isNotEmpty() },
                    seriesIndex = seriesIndex,
                    seriesNormalizedKey = canonical?.normalizedKey,
                    seriesDisplayName = canonical?.displayName,
                    seriesStatus = canonical?.status,
                    seriesSource = com.inktone.domain.model.SeriesSource.MANUAL,
                    seriesDerivedIndex = null,
                    seriesDerivedVersion = com.inktone.domain.service.SeriesNormalizer.DERIVATION_VERSION,
                    seriesManualOverride = true,
                )
            }
        }
    }

    override suspend fun setCoverAspectRatio(id: String, aspectRatio: Float?) {
        state.value = state.value.map { if (it.id == id) it.copy(coverAspectRatio = aspectRatio) else it }
    }

    override suspend fun setCoverUri(id: String, coverUri: String?) {
        state.value = state.value.map { if (it.id == id) it.copy(coverUri = coverUri) else it }
    }

    override suspend fun setFinishedAtIfAbsent(id: String, finishedAt: Long) {
        state.value = state.value.map { if (it.id == id && it.finishedAt == null) it.copy(finishedAt = finishedAt) else it }
    }

    override suspend fun clearFinishedAt(id: String) {
        state.value = state.value.map { if (it.id == id) it.copy(finishedAt = null) else it }
    }

    override suspend fun setCropsPdfMargins(id: String, cropsMargins: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(cropsPdfMargins = cropsMargins) else it }
    }

    override suspend fun setReadsRightToLeft(id: String, rightToLeft: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(readsRightToLeft = rightToLeft) else it }
    }

    override suspend fun setShowsPdfSpreads(id: String, showsSpreads: Boolean) {
        state.value = state.value.map { if (it.id == id) it.copy(showsPdfSpreads = showsSpreads) else it }
    }

    override suspend fun setPdfLayout(id: String, layout: com.inktone.domain.model.PdfLayout) {
        state.value = state.value.map { if (it.id == id) it.copy(pdfLayout = layout) else it }
    }

    override suspend fun setLocatorAnchorVersion(id: String, version: Int) {
        state.value = state.value.map { if (it.id == id) it.copy(locatorAnchorVersion = version) else it }
    }

    override suspend fun setFileUri(id: String, fileUri: String) {
        state.value = state.value.map { if (it.id == id) it.copy(fileUri = fileUri) else it }
    }

    override suspend fun setSearchIndexVersion(id: String, version: Int) {
        state.value = state.value.map { if (it.id == id) it.copy(searchIndexVersion = version) else it }
    }

    override suspend fun setRefreshFailedFor(id: String, versions: String?) {
        state.value = state.value.map { if (it.id == id) it.copy(refreshFailedFor = versions) else it }
    }

    override suspend fun setChapterHeadings(id: String, chapterHeadings: com.inktone.domain.model.ChapterHeadings) {
        state.value = state.value.map { if (it.id == id) it.copy(chapterHeadings = chapterHeadings) else it }
    }

    override suspend fun setChapterLengths(id: String, chapterLengths: ChapterLengths) {
        state.value = state.value.map { if (it.id == id) it.copy(chapterLengths = chapterLengths) else it }
    }

    override suspend fun setChapterStructure(id: String, chapterCount: Int, chapterLengths: ChapterLengths) {
        state.value = state.value.map {
            if (it.id == id) it.copy(chapterCount = chapterCount, chapterLengths = chapterLengths) else it
        }
    }

    override suspend fun resetAllCoversToDefault() {
        state.value = state.value.map { it.copy(coverUri = null, coverAspectRatio = null) }
    }

    // ───── Audit fix : COUNT pour le dashboard ─────
    override suspend fun countFiltered(mode: FilterMode): Int =
        state.value.count { pub ->
            val progress = readingProgress.value[pub.id]
            when (mode) {
                FilterMode.ALL -> true
                FilterMode.FAVORITES -> pub.isFavorite
                FilterMode.READ -> progress != null && progress >= pub.chapterCount - 1
                FilterMode.UNREAD -> progress == null
                FilterMode.IN_PROGRESS -> progress != null && progress < pub.chapterCount - 1
                else -> true
            }
        }
}
