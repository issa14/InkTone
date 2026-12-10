package com.inktone.infrastructure.parser

import android.graphics.BitmapFactory
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterOpening
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.service.PreAnalysisStore
import com.inktone.domain.service.PreAnalysisScheduler
import com.inktone.domain.service.PreAnalysisBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.resource.Resource
import java.io.ByteArrayInputStream
import java.util.Collections
import java.util.Optional
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import org.jsoup.Jsoup

/**
 * Implémente [ChapterParser] pour les EPUB via Readium (accès aux
 * ressources ZIP) et [JsoupChapterParser] (parsing HTML → BookBlock).
 *
 * ## Architecture
 *
 * - **[ReadiumPublicationRegistry]** : ouvre le ZIP et expose les
 *   `InputStream` des ressources du spine — partagé avec
 *   [ReadiumResourceResolver] (K2 : une seule `Publication` Readium par
 *   `publicationId`, jamais une par consommateur).
 * - **JsoupChapterParser** : parse le XHTML → [Chapter] avec
 *   [com.inktone.domain.model.BookBlock], styles inline et offsets globaux.
 * - **Cache LRU** : 5 MB par octets (pas par entrées), éviction automatique.
 * - **Dispatcher dédié** : `epub-parser` (2 threads) — pas de contention
 *   avec `Dispatchers.Default` (utilisé par Compose pour la mesure/layout).
 * - **Semaphore(2)** : limite le parallélisme à 2 parses simultanés.
 *
 * ## Cycle de vie
 *
 * - [parseChapter] : parsing synchrone (suspend), avec cache et semaphore.
 * - [preload] : lancement asynchrone, retourne un [Job] annulable.
 * - [invalidate] : ferme la `Publication` Readium (via le registre partagé)
 *   et vide le cache pour une `publicationId` donnée (appelé à la
 *   fermeture du lecteur).
 * - [registerPublication] : enregistre le mapping `publicationId → fileUri`
 *   avant tout appel à [parseChapter] (appelé après l'import).
 */
@OptIn(ExperimentalReadiumApi::class)
@Singleton
class EpubChapterParser @Inject constructor(
    private val registry: ReadiumPublicationRegistry,
    private val jsoupParser: JsoupChapterParser,
    private val preAnalysisStore: PreAnalysisStore,
    private val publicationRepository: PublicationRepository,
    // Valeur par défaut (aucune planification) pour les tests instrumentés
    // qui construisent ce parseur directement ; Hilt injecte la vraie.
    private val preAnalysisScheduler: PreAnalysisScheduler = PreAnalysisScheduler { },
) : ChapterParser, PreAnalysisBuilder {

    // ---- Pré-analyse persistée (Lot 22, Palier A) ----

    // La pré-analyse est lue chapitre par chapitre (jamais le livre entier,
    // voir PreAnalysisStore.loadChapter). Seuls sont mémorisés, par
    // publication : le hash de la source (une requête Room de moins par
    // chapitre), et le constat « pré-analyse absente ou périmée » — pour ne
    // pas relire l'en-tête ni replanifier la régénération à chaque
    // chapitre. Vidés par [invalidate] ; le constat aussi par
    // [onPreAnalysisRewritten].
    private val fileHashes = ConcurrentHashMap<String, String>()
    private val stalePreAnalyses = ConcurrentHashMap.newKeySet<String>()

    /** Langue de découpage des phrases, par publication enregistrée. */
    private val languages = ConcurrentHashMap<String, ContentLanguage>()

    // ---- Cache LRU par octets ----

    private val cache = object : android.util.LruCache<String, Chapter>(MAX_CACHE_BYTES) {
        override fun sizeOf(key: String, value: Chapter): Int {
            // Estimation : somme des approxByteSize des blocs + sentences
            val blocksSize = when (val c = value.content) {
                is com.inktone.domain.model.ChapterContent.Rich -> c.blocks.sumOf { it.approxByteSize }
                else -> 0
            }
            val sentencesSize = value.sentences.sumOf { it.text.length * 2 }
            return blocksSize + sentencesSize + 128 // overhead fixe
        }
    }

    // ---- Dispatcher + Semaphore ----

    private val parserDispatcher = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "epub-parser").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private val semaphore = Semaphore(2)

    private val analysisDispatcher = Dispatchers.Default.limitedParallelism(1)

    // ---- API publique (ChapterParser) ----

    /**
     * Enregistre le mapping [publicationId] → [fileUri] et sa langue.
     *
     * Doit être appelé après l'import, avant tout [parseChapter] pour
     * cette publication. Idempotent : un appel ultérieur écrase l'ancien.
     */
    override fun registerPublication(publicationId: String, fileUri: String, language: ContentLanguage) {
        registry.register(publicationId, fileUri)
        languages[publicationId] = language
    }

    private fun languageOf(publicationId: String): ContentLanguage = languages[publicationId] ?: ContentLanguage.FRENCH

    override suspend fun parseChapter(
        publicationId: String,
        chapterHref: String,
        fragment: String?,
    ): Chapter {
        val cacheKey = "$publicationId:$chapterHref${fragment?.let { ":$it" } ?: ""}"
        cache.get(cacheKey)?.let { return it }

        // Lot 22, Palier A — consomme la pré-analyse persistée quand elle
        // existe (pas de re-parsing Jsoup ni re-BreakIterator). Un fragment
        // (#ancre) n'est jamais servi depuis le cache : ce dernier ne
        // stocke que des chapitres entiers.
        persistedChapterOrNull(publicationId, chapterHref, fragment)?.let { chapter ->
            cache.put(cacheKey, chapter)
            return chapter
        }

        return semaphore.withPermit {
            withContext(parserDispatcher) {
                val publication = registry.getOrOpen(publicationId)
                val link = resolveChapterLink(publication, chapterHref)
                val chapterIndex = publication.readingOrder.indexOf(link).coerceAtLeast(0)

                val chapter = imageChapterOrNull(publication, link, chapterHref, chapterIndex) ?: run {
                    val stream = openResourceStream(publication, link, chapterHref)
                    jsoupParser.parse(
                        inputStream = stream,
                        baseUrl = chapterHref,
                        chapterIndex = chapterIndex,
                        chapterHref = chapterHref,
                        fragment = fragment,
                        loadStyleSheet = styleSheetLoader(publication),
                        loadImageSize = imageSizeLoader(publication),
                        language = languageOf(publicationId),
                    )
                }
                cache.put(cacheKey, chapter)
                chapter
            }
        }
    }

    /**
     * Bug réel trouvé sur appareil : certains générateurs d'EPUB placent
     * directement l'item binaire (ex. `image/jpeg`, la couverture) dans le
     * `<spine>` au lieu d'un fichier XHTML qui l'enveloppe. Tenter un
     * parsing Jsoup sur des octets JPEG/PNG produit un document HTML vide
     * (aucun texte extractible) — écran noir, chapitre silencieusement
     * vide. Contourne complètement Jsoup pour ce cas : construit
     * directement un [Chapter] à un seul [BookBlock.ImageBlock].
     */
    private fun imageChapterOrNull(
        publication: Publication,
        link: Link,
        chapterHref: String,
        chapterIndex: Int,
    ): Chapter? {
        if (link.mediaType?.type?.equals("image", ignoreCase = true) != true) return null
        val imageSize = imageSizeLoader(publication)(chapterHref)
        return Chapter(
            index = chapterIndex,
            href = chapterHref,
            title = null,
            content = com.inktone.domain.model.ChapterContent.Rich(
                blocks = listOf(
                    com.inktone.domain.model.BookBlock.ImageBlock(
                        href = chapterHref,
                        alt = null,
                        intrinsicWidth = imageSize?.width,
                        intrinsicHeight = imageSize?.height,
                    ),
                ),
            ),
            sentences = emptyList(),
        )
    }

    // Hors de `analysisDispatcher` : une pré-analyse en cours ne doit pas retarder le sommaire.
    override suspend fun readOpenings(publicationId: String, chapterHrefs: List<String>): List<ChapterOpening> =
        withContext(Dispatchers.Default) {
            val publication = registry.getOrOpen(publicationId)
            chapterHrefs.map { href ->
                try {
                    val link = resolveChapterLink(publication, href)
                    if (link.mediaType?.type?.equals("image", ignoreCase = true) == true) return@map ChapterOpening.EMPTY
                    val body = Jsoup.parse(openResourceStream(publication, link, href), null, href).body()
                    val text = body.text()
                    ChapterOpening(
                        heading = body.selectFirst("h1, h2, h3, h4, h5, h6")?.text()?.takeIf { it.isNotBlank() },
                        leadText = text.take(OPENING_LEAD_LENGTH),
                        textLength = text.length,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ChapterOpening.EMPTY
                }
            }
        }

    override fun preload(
        publicationId: String,
        chapterHref: String,
        scope: CoroutineScope,
    ): Job = scope.launch(parserDispatcher) {
        semaphore.withPermit {
            val cacheKey = "$publicationId:$chapterHref"
            if (cache.get(cacheKey) != null) return@withPermit

            // Best-effort : un échec de préchargement ne doit jamais
            // remonter (structured concurrency ferait planter tout
            // preloadScope, cf. ReaderViewModel.preloadAdjacentChapters).
            // parseChapter() est le chemin qui surface l'erreur pour de
            // vrai quand l'utilisateur navigue effectivement vers ce
            // chapitre.
            // La pré-analyse persistée sert aussi le préchargement : sans
            // elle, chaque ouverture de livre refaisait le parsing Jsoup
            // complet des chapitres voisins, en concurrence CPU avec le
            // chapitre affiché.
            persistedChapterOrNull(publicationId, chapterHref, fragment = null)?.let { persisted ->
                cache.put(cacheKey, persisted)
                return@withPermit
            }

            val chapter = try {
                val publication = registry.getOrOpen(publicationId)
                val link = resolveChapterLink(publication, chapterHref)
                val chapterIndex = publication.readingOrder.indexOf(link).coerceAtLeast(0)

                imageChapterOrNull(publication, link, chapterHref, chapterIndex) ?: run {
                    val stream = openResourceStream(publication, link, chapterHref)
                    jsoupParser.parse(
                        inputStream = stream,
                        baseUrl = chapterHref,
                        chapterIndex = chapterIndex,
                        chapterHref = chapterHref,
                        loadStyleSheet = styleSheetLoader(publication),
                        loadImageSize = imageSizeLoader(publication),
                        language = languageOf(publicationId),
                    )
                }
            } catch (e: CancellationException) {
                throw e // ne jamais avaler l'annulation coopérative (D9)
            } catch (e: Exception) {
                return@withPermit
            }
            cache.put(cacheKey, chapter)
        }
    }

    // ---- Régénération de la pré-analyse (PreAnalysisBuilder) ----

    /**
     * Ouverture DÉTACHÉE de l'archive, refermée à la fin : jamais celle du
     * [registry] partagée avec une session de lecture (voir
     * [PreAnalysisBuilder]), jamais le cache LRU des chapitres.
     *
     * Un seul thread : c'est un travail de fond, qui ne doit pas disputer
     * le processeur (ni les deux threads de [parserDispatcher]) au chapitre
     * que l'utilisateur est en train d'ouvrir.
     */
    override suspend fun analyzeAll(fileUri: String, chapterHrefs: List<String>, language: ContentLanguage): List<Chapter> =
        withContext(analysisDispatcher) {
            val publication = registry.openDetached(fileUri)
            try {
                chapterHrefs.map { chapterHref ->
                    val link = resolveChapterLink(publication, chapterHref)
                    val chapterIndex = publication.readingOrder.indexOf(link).coerceAtLeast(0)
                    imageChapterOrNull(publication, link, chapterHref, chapterIndex) ?: jsoupParser.parse(
                        inputStream = openResourceStream(publication, link, chapterHref),
                        baseUrl = chapterHref,
                        chapterIndex = chapterIndex,
                        chapterHref = chapterHref,
                        loadStyleSheet = styleSheetLoader(publication),
                        loadImageSize = imageSizeLoader(publication),
                        language = language,
                    )
                }
            } finally {
                publication.close()
            }
        }

    /** Oublie le constat « pré-analyse absente ou périmée » : relue au prochain chapitre. */
    override fun onPreAnalysisRewritten(publicationId: String) {
        stalePreAnalyses -= publicationId
    }

    override fun invalidate(publicationId: String) {
        // Supprimer toutes les entrées du cache pour cette publication
        val prefix = "$publicationId:"
        cache.snapshot().keys.filter { it.startsWith(prefix) }.forEach { cache.remove(it) }

        // Oublie aussi ce qui est mémorisé sur la pré-analyse (le fichier
        // disque, lui, survit : [invalidate] ne purge que la mémoire — la
        // purge disque relève de la suppression de la publication, pas de la
        // fermeture du lecteur).
        fileHashes.remove(publicationId)
        stalePreAnalyses -= publicationId

        registry.release(publicationId)
    }

    /**
     * Sert le chapitre [chapterHref] depuis la pré-analyse persistée, ou
     * `null` si elle est absente, périmée (hash/version divergents), si
     * elle ne contient pas ce chapitre, ou si un fragment est demandé.
     */
    private suspend fun persistedChapterOrNull(
        publicationId: String,
        chapterHref: String,
        fragment: String?,
    ): Chapter? {
        if (fragment != null) return null
        if (publicationId in stalePreAnalyses) return null
        val fileHash = fileHashes[publicationId]
            ?: publicationRepository.getById(publicationId)?.fileHash?.also { fileHashes[publicationId] = it }
            ?: return null
        preAnalysisStore.loadChapter(publicationId, fileHash, chapterHref)?.let { return it }
        // Chapitre introuvable : soit la pré-analyse du livre est absente ou
        // périmée — cache plafonné, seuls les livres ouverts en ont une — et sa
        // construction est demandée ici, au moment même où le manque coûte
        // (idempotent) ; soit elle est valide mais ne contient pas ce href, et
        // seul ce chapitre passe par Jsoup.
        if (!preAnalysisStore.isFresh(publicationId, fileHash)) {
            stalePreAnalyses += publicationId
            preAnalysisScheduler.schedulePreAnalysis(publicationId)
        }
        return null
    }

    // ---- Interne ----

    /**
     * Résout [chapterHref] en [Link] Readium via [Url] + [Publication.linkWithHref]
     * — normalise le percent-encoding (K6, CLAUDE.md) au lieu d'une
     * comparaison de chaîne brute contre [Publication.readingOrder].
     * (`resourceWithHref(String)` fait la même chose mais est dépréciée en
     * 3.0.0 ; `Url.fromEpubHref` fait aussi la même chose mais est une API
     * interne Readium, non appelable ici.)
     */
    private fun resolveChapterLink(publication: Publication, chapterHref: String): Link {
        val url = Url(chapterHref)
            ?: throw IllegalStateException("Href de chapitre invalide : $chapterHref")
        return publication.linkWithHref(url)
            ?: throw IllegalStateException("Chapitre non trouvé dans le readingOrder : $chapterHref")
    }

    /**
     * Ouvre un [ByteArrayInputStream] sur la ressource XHTML d'un chapitre.
     */
    private suspend fun openResourceStream(publication: Publication, link: Link, chapterHref: String): ByteArrayInputStream {
        val resource: Resource = publication.get(link)
            ?: throw IllegalStateException("Ressource non trouvée dans l'EPUB : $chapterHref")

        val length = resource.length().getOrElse {
            throw IllegalStateException("Impossible de lire la longueur de la ressource : $chapterHref")
        }.toLong()

        val bytes = resource.read(0L until length).getOrElse {
            throw IllegalStateException("Impossible de lire la ressource : $chapterHref")
        }

        return ByteArrayInputStream(bytes)
    }

    /**
     * Lecteur de feuilles de style liées par un chapitre (audit UX D16). Le parseur Jsoup n'est pas
     * suspendu : la lecture s'y fait en bloquant, sur le thread de parsing déjà dédié.
     */
    private fun styleSheetLoader(publication: Publication): (String) -> String? = { path ->
        // Lue une fois par publication ouverte : chaque chapitre lie la même feuille. Le même
        // texte rendu à chaque chapitre est aussi ce qui évite à Jsoup de la réanalyser.
        val sheets = styleSheetTexts.getOrPut(publication) { ConcurrentHashMap() }
        sheets.getOrPut(path) { Optional.ofNullable(readStyleSheet(publication, path)) }.orElse(null)
    }

    private fun readStyleSheet(publication: Publication, path: String): String? = runBlocking {
        val url = Url(path)
        val link = url?.let { publication.linkWithHref(it) }
        val resource = link?.let { publication.get(it) }
        val length = resource?.length()?.getOrNull()?.toLong()
        if (resource == null || length == null) null
        else resource.read(0L until length).getOrNull()?.toString(Charsets.UTF_8)
    }

    /** Taille des images, lue une fois par publication ouverte : une figurine revient des centaines de fois. */
    private fun imageSizeLoader(publication: Publication): (String) -> ImageSize? = { path ->
        val sizes = imageSizes.getOrPut(publication) { ConcurrentHashMap() }
        sizes.getOrPut(path) { Optional.ofNullable(readImageSize(publication, path)) }.orElse(null)
    }

    private fun readImageSize(publication: Publication, path: String): ImageSize? = runBlocking {
        val resource = Url(path)?.let { publication.linkWithHref(it) }?.let { publication.get(it) }
        val length = resource?.length()?.getOrNull()?.toLong()
        val bytes = if (resource == null || length == null) null else resource.read(0L until length).getOrNull()
        bytes?.let {
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(it, 0, it.size, options)
            ImageSize(options.outWidth, options.outHeight).takeIf { size -> size.width > 0 && size.height > 0 }
        }
    }

    private val imageSizes: MutableMap<Publication, ConcurrentHashMap<String, Optional<ImageSize>>> =
        Collections.synchronizedMap(WeakHashMap())

    /** Par identité de publication, oubliées avec elle : une ouverture détachée ne reste pas en mémoire. */
    private val styleSheetTexts: MutableMap<Publication, ConcurrentHashMap<String, Optional<String>>> =
        Collections.synchronizedMap(WeakHashMap())

    private companion object {
        /** 5 MB en octets. */
        const val MAX_CACHE_BYTES = 5 * 1024 * 1024

        /** Début de texte gardé par chapitre : de quoi titrer une entrée de sommaire. */
        private const val OPENING_LEAD_LENGTH = 80
    }
}
