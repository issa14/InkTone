package com.inktone.infrastructure.parser

import org.readium.r2.shared.publication.presentation.presentation
import org.readium.r2.shared.publication.epub.layoutOf
import org.readium.r2.shared.publication.epub.EpubLayout
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterContent
import com.inktone.domain.model.DocumentModel
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.Publication as DomainPublication
import com.inktone.domain.model.TableOfContentsEntry
import com.inktone.domain.service.CoverExtractionResult
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationMetadata
import com.inktone.domain.service.PublicationParser
import org.readium.r2.shared.publication.Metadata
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.services.content.DefaultContentService
import org.readium.r2.shared.publication.services.content.contentServiceFactory
import org.readium.r2.shared.publication.services.content.iterators.HtmlResourceContentIterator
import org.readium.r2.shared.publication.services.cover
import org.readium.r2.shared.publication.services.isProtected
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.shared.util.toUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémente PublicationParser (Tâche 1.7) via Readium 3.0.0 — encapsulé
 * ici, jamais exposé au-delà de ce module (ADR-011). Portée de la Tâche
 * 3.2 : ouverture + métadonnées uniquement. L'extraction en DocumentModel
 * (Chapter/Sentence avec offsets) est la Tâche 3.4, pas celle-ci — ne pas
 * anticiper dessus tant que le guide d'extraction Readium n'est pas
 * vérifié séparément.
 *
 * Packages vérifiés contre les sources réelles du tag 3.0.0 du dépôt
 * `readium/kotlin-toolkit` avant écriture (voir avertissement du plan de
 * Tâche 3.2) : la racine est toujours `org.readium.r2.*` à cette version
 * — le renommage en `org.readium.*` n'a pas encore eu lieu en 3.0.0,
 * contrairement à ce que la branche `develop` pourrait laisser supposer.
 */
@OptIn(ExperimentalReadiumApi::class)
@Singleton
class ReadiumPublicationParser @Inject constructor(
    @ApplicationContext private val context: Context,
    private val coverStorage: CoverStorage,
    // Ouverture PARTAGÉE avec EpubChapterParser et ReadiumResourceResolver
    // pour la lecture (K2) — voir [openForReading]. Valeur par défaut pour
    // les tests instrumentés qui construisent ce parseur directement ; Hilt
    // injecte, lui, le singleton.
    private val registry: ReadiumPublicationRegistry = ReadiumPublicationRegistry(context),
) : PublicationParser {

    override val supportedFormats = listOf(PublicationFormat.EPUB)

    // Instanciation paresseuse — coûteuse, un seul jeu de composants
    // Readium réutilisé pour tous les parses de la durée de vie du singleton.
    private val httpClient by lazy { DefaultHttpClient() }
    private val assetRetriever by lazy {
        AssetRetriever(contentResolver = context.contentResolver, httpClient = httpClient)
    }
    private val publicationOpener by lazy {
        PublicationOpener(
            publicationParser = DefaultPublicationParser(
                context,
                httpClient = httpClient,
                assetRetriever = assetRetriever,
                // Pas de pdfFactory : PDF hors périmètre v1 (ADR-017).
                pdfFactory = null,
            ),
            // Prerequis verifie contre les sources 3.0.0 (Tache 3.4, absent
            // du plan d'origine) : publication.content() renvoie null tant
            // que ce ContentService n'est pas enregistre explicitement —
            // DefaultPublicationParser ne le fait pas de lui-meme.
            onCreatePublication = {
                servicesBuilder.contentServiceFactory = DefaultContentService.createFactory(
                    resourceContentIteratorFactories = listOf(HtmlResourceContentIterator.Factory()),
                )
            },
        )
    }

    /**
     * Parsing d'IMPORT : ouverture dédiée de l'archive (l'import n'a pas de
     * session de lecture à partager) et extraction de la couverture.
     */
    override suspend fun parse(fileUri: String): ParseResult = withContext(Dispatchers.IO) {
        val url = if (fileUri.contains("://")) {
            Uri.parse(fileUri).toAbsoluteUrl()
                ?: return@withContext ParseResult.Corrupted("URI non absolue: $fileUri")
        } else {
            File(fileUri).toUrl()
        }

        val asset = assetRetriever.retrieve(url).getOrElse {
            return@withContext ParseResult.Corrupted("Echec de lecture de l'asset: $it")
        }

        val publication = publicationOpener.open(asset, allowUserInteraction = false).getOrElse {
            return@withContext ParseResult.Corrupted("Echec d'ouverture de la publication: $it")
        }

        // Instance propre à ce parsing, jamais partagée : refermée ici (elle
        // ne l'était jamais — un descripteur de fichier perdu par import,
        // et désormais par régénération de pré-analyse).
        try {
            structureOf(publication, fileUri, extractCover = true)
        } finally {
            publication.close()
        }
    }

    /**
     * Ouverture pour LECTURE (voir [PublicationParser.openForReading]) : la
     * [Publication][org.readium.r2.shared.publication.Publication] vient du
     * [registry], celle-là même que [EpubChapterParser] (texte) et
     * [ReadiumResourceResolver] (images) réutilisent ensuite. Avant, ce
     * parseur ouvrait sa propre instance puis la jetait, et le résolveur
     * rouvrait l'archive aussitôt après : deux ouvertures par livre ouvert
     * (~600 ms de plus mesurés sur V2206). Libérée avec le reste de la
     * session par `ChapterParser.invalidate` (fermeture du Lecteur).
     */
    override suspend fun openForReading(publication: DomainPublication): ParseResult = withContext(Dispatchers.IO) {
        registry.register(publication.id, publication.fileUri)
        val readium = try {
            registry.getOrOpen(publication.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext ParseResult.Corrupted(e.message ?: "Echec d'ouverture de la publication")
        }
        structureOf(readium, publication.fileUri, extractCover = false)
    }

    /**
     * Lot 19 — ré-extrait la couverture sans re-parser le contenu. Ouvre
     * l'EPUB (une seconde ouverture ZIP dédiée, hors import — K2 ne
     * s'applique qu'à l'import, jamais à une opération ponctuelle de
     * reconstruction) et réutilise [extractAndSaveCover]. Un échec
     * d'ouverture retourne [CoverExtractionResult.Failure] — l'appelant ne
     * doit pas écraser la couverture existante.
     */
    override suspend fun extractCover(fileUri: String): CoverExtractionResult = withContext(Dispatchers.IO) {
        val url = if (fileUri.contains("://")) {
            Uri.parse(fileUri).toAbsoluteUrl()
                ?: return@withContext CoverExtractionResult.Failure
        } else {
            File(fileUri).toUrl()
        }

        val asset = assetRetriever.retrieve(url).getOrElse { return@withContext CoverExtractionResult.Failure }
        val publication = publicationOpener.open(asset, allowUserInteraction = false)
            .getOrElse { return@withContext CoverExtractionResult.Failure }
        val saved = extractAndSaveCover(publication, fileUri)
        CoverExtractionResult.Success(saved?.path, saved?.aspectRatio)
    }

    /**
     * Extrait d'une publication DÉJÀ OUVERTE uniquement les métadonnées, la
     * TOC et les coquilles de chapitres (sans contenu). Les chapitres
     * retournés ont un [ChapterContent.Rich] avec `blocks` vide — le contenu
     * réel est chargé à la demande via [EpubChapterParser.parseChapter].
     *
     * @param extractCover vrai à l'import seulement ([parse]) : extraire,
     *   décoder et réécrire la couverture est un effet de bord d'import,
     *   jamais d'une ouverture pour lecture ([openForReading]).
     */
    private suspend fun structureOf(
        publication: org.readium.r2.shared.publication.Publication,
        fileUri: String,
        extractCover: Boolean,
    ): ParseResult {
        val metadata = publication.metadata.toDomain().let { readium ->
            // Plusieurs auteurs selon Readium : un traducteur ou un préfacier peut s'y trouver.
            if (readium.authors.size < 2) {
                readium
            } else {
                EpubCreatorRoles.readAuthors(context, fileUri)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { readium.copy(authors = it) }
                    ?: readium
            }
        }
        val cover = if (extractCover) extractAndSaveCover(publication, fileUri) else null

        // Coquilles de chapitres : index, href, title, contenu vide
        val readingOrderChapters = publication.readingOrder.mapIndexed { index, link ->
            Chapter(
                index = index,
                href = link.href.toString(),
                title = link.title?.takeIf { it.isNotBlank() },
                content = ChapterContent.Rich(blocks = emptyList()),
                sentences = emptyList(),
            )
        }

        // Bug réel trouvé sur appareil (éditions fantasy type "La Première
        // Loi", "L'Arcane des Épées") : écran noir, bloqué sur
        // "Chapitre 1 (1/1)", 0,0% de progression — la page de couverture
        // est marquée linear="no" dans l'OPF (donc absente de
        // readingOrder, reléguée dans Publication.resources) ou identifiable
        // uniquement via le <guide> EPUB2 (que Readium 3.0.0 n'analyse pas
        // du tout). Sans repli, le seul chapitre réellement chargé est une
        // page de titre quasi vide.
        val coverHref = resolveCoverHref(publication, fileUri)
        val coverPrepended = coverHref != null && readingOrderChapters.none { it.href.sameHrefAs(coverHref) }
        val chapters = if (coverPrepended) {
            val coverChapter = Chapter(
                index = 0,
                href = coverHref!!,
                title = null,
                content = ChapterContent.Rich(blocks = emptyList()),
                sentences = emptyList(),
            )
            listOf(coverChapter) + readingOrderChapters.map { it.copy(index = it.index + 1) }
        } else {
            readingOrderChapters
        }

        // TOC (même logique que DocumentModelExtractor). Bug réel trouvé
        // sur appareil : quand la couverture est ajoutée en tête (ci-dessus),
        // `chapterIndex` doit être décalé du même montant, sinon chaque
        // entrée de la TOC pointe vers le chapitre PRÉCÉDENT le sien
        // (celui qu'elle référençait avant le décalage) — et la dernière
        // entrée de la TOC ne pointe plus vers rien de valide.
        val chapterIndexOffset = if (coverPrepended) 1 else 0
        val readingOrderUrls = publication.readingOrder.map { it.href.resolve().removeFragment() }
        val toc = publication.tableOfContents.flatMap { link -> toTocEntries(link, readingOrderUrls, chapterIndexOffset) }

        return ParseResult.Success(
            documentModel = DocumentModel(
                chapters = chapters,
                tableOfContents = toc,
                resources = emptyList(),
            ),
            isDrmProtected = publication.isProtected,
            metadata = metadata.copy(
                coverUri = cover?.path,
                coverAspectRatio = cover?.aspectRatio,
                isFixedLayout = isFixedLayout(publication),
            ),
        )
    }

    /** Toutes les pages du livre à mise en page fixe : une couverture fixe seule ne compte pas. */
    private fun isFixedLayout(publication: org.readium.r2.shared.publication.Publication): Boolean {
        val presentation = publication.metadata.presentation
        return publication.readingOrder.isNotEmpty() &&
            publication.readingOrder.all { presentation.layoutOf(it) == EpubLayout.FIXED }
    }

    /**
     * Identifie le href de la PAGE de couverture, même quand elle est
     * absente de `readingOrder` (linear="no" ou repérable uniquement via
     * `<guide>` EPUB2).
     *
     * 1. `Publication.linkWithRel("cover")` : couvre `properties=
     *    "cover-image"` du manifeste ET `<meta name="cover">` EPUB2, mais
     *    désigne l'IMAGE de couverture, que le Lecteur ne peut pas lire comme
     *    un chapitre. Elle n'est retenue que si c'est une page (XHTML, HTML) ;
     *    sinon la couverture reste dans la bibliothèque et la fiche du livre,
     *    sans chapitre ajouté (audit UX D1).
     * 2. [EpubGuideCoverResolver] : repli pour une page de couverture que
     *    Readium ne peut pas déduire (`<guide><reference type="cover">`).
     */
    @OptIn(ExperimentalReadiumApi::class)
    private fun resolveCoverHref(publication: org.readium.r2.shared.publication.Publication, fileUri: String): String? {
        publication.linkWithRel("cover")
            ?.takeIf { it.mediaType?.isHtml == true || it.href.toString().isPageHref() }
            ?.let { return it.href.toString() }
        return EpubGuideCoverResolver.findCoverHref(context, fileUri)
    }

    /**
     * Extrait la couverture depuis Readium et la sauvegarde dans le cache
     * interne de l'app. Retourne le chemin local du fichier ou null.
     *
     * Readium 3.0.0 fournit [Publication.cover] qui retourne un [Bitmap]
     * déjà décodé — [Publication.coverLink] est déprécié.
     */
    @OptIn(ExperimentalReadiumApi::class)
    private suspend fun extractAndSaveCover(
        publication: org.readium.r2.shared.publication.Publication,
        fileUri: String,
    ): SavedCover? = withContext(Dispatchers.IO) {
        // `Publication.cover()` ne sait rien tirer d'un EPUB2 dont la
        // couverture n'est declaree que dans `<guide>` (ni `<meta
        // name="cover">`, ni `properties="cover-image"`) — cas reel des
        // editions Calibre, tous les tomes de Harry Potter compris. Le
        // repli [EpubGuideCoverResolver.findCoverImageBytes] lit alors
        // l'image directement dans l'archive ; voir son KDoc.
        // Dernier repli : la première page, quand rien ne désigne la couverture.
        val bitmap = publication.cover()
            ?: (EpubGuideCoverResolver.findCoverImageBytes(context, fileUri)
                ?: EpubGuideCoverResolver.findFirstPageCoverImageBytes(context, fileUri))
                ?.let { bytes -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
            ?: return@withContext null

        val coverFile = coverStorage.coverFileFor(fileUri)
        // Réduite à l'enregistrement : décodée à chaque vignette, une image en
        // pleine résolution coûtait 200 ms à plus d'une seconde par couverture
        // pendant le défilement de la Bibliothèque (mesuré sur appareil).
        val stored = bitmap.scaledToMaxHeight(MAX_STORED_COVER_HEIGHT_PX)

        try {
            FileOutputStream(coverFile).use { out ->
                stored.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            SavedCover(coverFile.absolutePath, stored.aspectRatio())
        } catch (e: Exception) {
            android.util.Log.w("ReadiumParser", "Échec sauvegarde couverture pour $fileUri", e)
            null
        } finally {
            if (stored !== bitmap) stored.recycle()
            bitmap.recycle()
        }
    }

    /**
     * Tâche 6.1.1 : forme de `Metadata` vérifiée contre les classes réelles
     * du jar `readium-shared-3.0.0` (title/authors/subjects/belongsToSeries
     * déjà aplatis en `String`/`List<Contributor>` par Readium — pas de
     * `LocalizedString` à résoudre ici). `belongsToSeries` fournit à la
     * fois le nom de série (`Contributor.name`) et l'index
     * (`Contributor.position`, `Double?` — converti en `Float?`).
     */
    private fun Metadata.toDomain(): PublicationMetadata {
        val series = belongsToSeries.firstOrNull()
        return PublicationMetadata(
            title = title,
            subtitle = null,
            authors = authors.mapNotNull { it.name },
            publisher = publishers.firstOrNull()?.name,
            language = language?.code,
            description = description,
            seriesName = series?.name,
            seriesIndex = series?.position?.toFloat(),
            subjects = subjects.mapNotNull { it.name },
        )
    }

    /**
     * Convertit un [Link] Readium en [TableOfContentsEntry] avec résolution
     * du chapterIndex par correspondance de href (sans fragment).
     * Même logique que [DocumentModelExtractor.toTocEntry].
     *
     * @param chapterIndexOffset décalage à appliquer (1 quand la couverture
     *   a été ajoutée en tête de `chapters` — voir [structureOf], sinon 0).
     *   Bug réel trouvé sur appareil : `readingOrderUrls` reste indexé sur
     *   `publication.readingOrder` (non décalé), alors que `chapters`
     *   (utilisé par le lecteur pour charger le contenu par index) l'est —
     *   sans ce décalage, chaque entrée de la TOC ouvrait le chapitre
     *   PRÉCÉDENT le sien, et la dernière entrée pointait au-delà de la fin.
     */
    private fun toTocEntries(
        link: Link,
        readingOrderUrls: List<org.readium.r2.shared.util.Url>,
        chapterIndexOffset: Int,
    ): List<TableOfContentsEntry> {
        val chapterIndex = readingOrderUrls.indexOf(link.href.resolve().removeFragment())
        val children = link.children.flatMap { child -> toTocEntries(child, readingOrderUrls, chapterIndexOffset) }
        // Une entrée dont la cible n'est pas dans l'ordre de lecture n'est plus
        // renvoyée en silence au premier chapitre (audit UX D5) : elle disparaît,
        // ses sous-entrées valides sont conservées à sa place.
        if (chapterIndex < 0) return children
        return listOf(
            TableOfContentsEntry(
                title = link.title ?: "",
                chapterIndex = chapterIndex + chapterIndexOffset,
                children = children,
                fragment = link.href.resolve().fragment?.takeIf { it.isNotBlank() },
            ),
        )
    }

    /**
     * Compare deux hrefs sans fragment, insensible à la casse — même bug
     * réel qu'ailleurs (accès ZIP Android sensible à la casse, K variante) :
     * sans ce repli, un href de couverture retrouvé sous une casse
     * différente de celle déjà présente dans `readingOrder` créerait un
     * doublon (couverture affichée deux fois) au lieu d'être reconnu comme
     * déjà présent.
     */
    private fun String.sameHrefAs(other: String): Boolean =
        substringBefore('#').equals(other.substringBefore('#'), ignoreCase = true)
}

/** Vrai pour une adresse de page de livre (XHTML, HTML), faux pour une image ou tout autre fichier. */
private fun String.isPageHref(): Boolean =
    substringBefore('#').substringBefore('?').lowercase().let { it.endsWith(".xhtml") || it.endsWith(".html") || it.endsWith(".htm") }

/** Hauteur des couvertures enregistrées : la plus grande vue (fiche du livre) n'en demande pas plus. */
internal const val MAX_STORED_COVER_HEIGHT_PX = 900

private fun Bitmap.scaledToMaxHeight(maxHeight: Int): Bitmap {
    if (height <= maxHeight) return this
    val width = (width.toLong() * maxHeight / height).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(this, width, maxHeight, true)
}
