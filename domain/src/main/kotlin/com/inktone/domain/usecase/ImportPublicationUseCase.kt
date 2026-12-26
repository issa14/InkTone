package com.inktone.domain.usecase

import com.inktone.domain.model.ChapterHeadings
import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.detectPublicationFormat
import com.inktone.domain.model.fileExtension
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.repository.PublicationRepository
import com.inktone.domain.service.ChapterParser
import com.inktone.domain.service.ConvertibleDocument
import com.inktone.domain.service.DocumentConversion
import com.inktone.domain.service.DocumentConverter
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationMetadata
import com.inktone.domain.service.PublicationParser
import com.inktone.domain.service.PDF_TEXT_VERSION
import com.inktone.domain.service.SEARCH_INDEX_VERSION
import com.inktone.domain.service.SearchService
import com.inktone.domain.service.SeriesNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/**
 * Importe une publication depuis une URI SAF.
 *
 * Orchestration pure (Tâche 6.1) — chaque primitive (hash, détection de
 * doublons, parsing, extraction DRM/multi-chapitres) existe déjà depuis
 * les Phases 1/2/4 ; ce Use Case ne fait que les enchaîner dans l'ordre
 * qui respecte K2/K7.
 *
 * Contrat :
 * - Entrée : URI SAF d'un fichier sélectionné par l'utilisateur.
 * - Sortie : un [ImportResult] typé — jamais d'exception pour un cas
 *   métier attendu (Blueprint §7.11).
 */
class ImportPublicationUseCase(
    private val publicationParser: PublicationParser,
    private val publicationRepository: PublicationRepository,
    private val fileStorageService: FileStorageService,
    private val searchService: SearchService,
    private val chapterParser: ChapterParser,
    private val currentParserVersion: Int,
    private val documentConverter: DocumentConverter? = null,
) {
    // Protege la section verification+insertion (Tache 6.3, K2) : plusieurs
    // invocations concurrentes de la meme instance (ImportWorker parallelise,
    // meme importPublication injecte une seule fois) peuvent partager un
    // hash identique. Le parsing (couteux) reste hors verrou.
    private val duplicateCheckMutex = Mutex()

    suspend operator fun invoke(fileUri: String): ImportResult {
        // 1. Hash AVANT de parser — evite de parser un doublon inutilement
        //    (le parsing d'un gros EPUB n'est pas gratuit, cf. Blueprint §11.2).
        val hash = fileStorageService.computeSha256(fileUri)
            ?: return ImportResult.Corrupted("Impossible de lire le fichier")

        // Verification rapide hors verrou - evite de parser un doublon deja
        // connu (le cas courant, non concurrent). Insuffisante seule sous
        // execution parallele (Tache 6.3) : deux imports concurrents du
        // meme hash peuvent tous deux la franchir avant que l'un des deux
        // insere - d'ou la reverification protegee par mutex plus bas.
        publicationRepository.getByFileHash(hash)?.let {
            return ImportResult.Duplicate(existingPublicationId = it.id)
        }

        // Le livre vit désormais dans le stockage de l'application (ADR-028,
        // audit UX D55) : le fichier d'origine n'est plus lu qu'ici. Tout ce
        // qui suit, analyse comprise, travaille sur la copie.
        val originalName = fileStorageService.getFileName(fileUri) ?: fileUri
        val convertible = documentConverter?.let { ConvertibleDocument.of(originalName) }
        if (convertible != null) return importConverted(fileUri, originalName, convertible, hash)
        val header = fileStorageService.openInputStream(fileUri)?.use { it.readNBytes(SNIFF_BYTES) } ?: ByteArray(0)
        // Le format détecté donne son extension à la copie : tout le reste (analyse,
        // lecture) choisit son parseur par elle (audit UX D23).
        val fileName = "${originalName.substringBeforeLast('.', originalName)}.${detectPublicationFormat(originalName, header).fileExtension}"
        val storedUri = fileStorageService.copyToLibrary(fileUri, fileName, hash)
            ?: return ImportResult.Corrupted(COPY_FAILED)
        return importCopy(fileUri, storedUri, fileName, hash)
    }

    /** Le livre est l'EPUB tiré du document ; son empreinte reste celle du fichier d'origine, qu'un second import reconnaît. */
    private suspend fun importConverted(fileUri: String, originalName: String, kind: ConvertibleDocument, hash: String): ImportResult {
        val title = originalName.substringBeforeLast('.').removeSuffix(".fb2")
        val epub = when (val conversion = documentConverter?.toEpub(fileUri, kind, title)) {
            is DocumentConversion.Success -> conversion.epub
            DocumentConversion.DrmProtected -> return ImportResult.DrmProtected("Livre protégé par DRM")
            DocumentConversion.Unreadable, null -> return ImportResult.Corrupted("Document illisible ou vide")
        }
        val storedUri = try {
            fileStorageService.copyToLibrary("file://${epub.absolutePath}", "$title.epub", hash)
        } finally {
            withContext(NonCancellable) { epub.delete() }
        } ?: return ImportResult.Corrupted(COPY_FAILED)
        return importCopy(fileUri, storedUri, "$title.epub", hash)
    }

    private suspend fun importCopy(fileUri: String, storedUri: String, fileName: String, hash: String): ImportResult {
        val result = try {
            importStored(fileUri, storedUri, fileName, hash)
        } catch (e: Throwable) {
            withContext(NonCancellable) { discardCopy(storedUri, sourceUri = fileUri, hash = hash) }
            throw e
        }
        if (result !is ImportResult.Success) discardCopy(storedUri, sourceUri = fileUri, hash = hash)
        return result
    }

    /**
     * Retire la copie d'un import qui n'a pas abouti. Jamais celle d'un livre
     * en base : un import concurrent du même fichier, détecté comme doublon,
     * a écrit la même copie (nommée par l'empreinte) que le livre trouvé.
     */
    private suspend fun discardCopy(storedUri: String, sourceUri: String, hash: String) {
        if (storedUri == sourceUri) return
        if (publicationRepository.getByFileHash(hash)?.fileUri == storedUri) return
        fileStorageService.deleteOwnedFile(storedUri)
    }

    private suspend fun importStored(
        sourceUri: String,
        fileUri: String,
        fileName: String,
        hash: String,
    ): ImportResult {
        // 2. Parser (gere deja DRM et extraction multi-chapitres, Phases 3/4)
        val parseResult = publicationParser.parse(fileUri)
        val publication = when (parseResult) {
            is ParseResult.DrmProtected -> return ImportResult.DrmProtected(parseResult.message)
            is ParseResult.Corrupted -> return ImportResult.Corrupted(parseResult.message)
            is ParseResult.UnsupportedFormat -> return ImportResult.UnsupportedFormat(parseResult.format)
            is ParseResult.Success -> buildPublication(parseResult, sourceUri, fileUri, fileName, hash)
        }
        // Sur par construction : toute branche non-Success du when ci-dessus
        // est retournee immediatement, donc parseResult est forcement
        // ParseResult.Success ici.
        val documentModel = (parseResult as ParseResult.Success).documentModel

        // 3. Reverification + insertion atomiques sous verrou - seule
        // section vraiment critique. Aucune permission durable a prendre :
        // la publication pointe sur sa copie privee (ADR-028). L'indexation
        // (couteuse, cf. commentaire du Mutex) reste HORS verrou, comme le
        // parsing — sinon elle serialiserait tous les imports concurrents
        // (Tache 6.3) sur une section censee ne proteger que la verification
        // de doublon.
        val insertResult = duplicateCheckMutex.withLock {
            publicationRepository.getByFileHash(hash)?.let {
                return@withLock ImportResult.Duplicate(existingPublicationId = it.id)
            }
            publicationRepository.insert(publication)
            ImportResult.Success(publication, isFixedLayout = parseResult.metadata.isFixedLayout)
        }
        if (insertResult !is ImportResult.Success) return insertResult

        // Peuplement de l'index a l'import (Tache 7.3.2, decision actee).
        // Best-effort, jamais fatal a l'import (Blueprint §7.11, contrat de
        // classe ci-dessus) : la publication est deja inseree a ce stade,
        // un echec d'indexation degrade juste la recherche pour ce livre,
        // jamais l'import lui-meme. Si l'app est tuee avant que ceci
        // s'execute, meme degradation - limite connue, non traitee ici
        // (pas une perte de donnees).
        //
        // Plan v3 : pour les formats a parsing PARESSEUX, le DocumentModel
        // issu du parsing plus haut n'est qu'une coquille -
        // chapter.sentences y est vide, donc indexPublication n'indexerait
        // rien. On parse chaque chapitre via ChapterParser (seul point du
        // plan qui accepte ce cout : Tache 7.3, mesure par
        // ImportBenchmarkTest), puis on indexe les chapitres parsés en un
        // seul lot, sans transaction FTS par chapitre.
        //
        // Le PDF a rejoint ce cas le 2026-08-26 : son parseur extrayait
        // jusque-la tout le livre a chaque parse, y compris a l'ouverture du
        // lecteur (7 970 ms pour 994 pages, mesure appareil). Le cout total
        // de l'import est inchange — il est seulement paye ICI, une fois,
        // dans le worker, au lieu de l'etre a chaque ouverture.
        // TXT reste eagerly peuple par son parseur.
        try {
            if (publication.format == PublicationFormat.EPUB || publication.format == PublicationFormat.PDF) {
                chapterParser.registerPublication(publication.id, fileUri, publication.contentLanguage)
                // Longueurs à la position de chaque chapitre : un chapitre
                // illisible compte pour 0 plutôt que de décaler les suivants.
                val lengthChapters = mutableListOf<Chapter>()
                // Index complet seulement si chaque chapitre a été lu puis indexé (audit UX D11).
                var indexComplete = true
                documentModel.chapters.forEachIndexed { position, shell ->
                    // Un chapitre illisible n'interrompt ni l'indexation ni les
                    // longueurs du reste du livre (audit UX D56) : le Lecteur
                    // tolère ce chapitre, l'import aussi.
                    val chapter = try {
                        // L'index renvoyé par le parseur ignore la couverture
                        // ajoutée en tête (audit UX D2) : la position dans
                        // l'ordre de lecture, celle du Lecteur, fait foi.
                        chapterParser.parseChapter(publication.id, shell.href).copy(index = position)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    if (chapter == null) {
                        indexComplete = false
                        lengthChapters += shell.copy(index = position)
                        return@forEachIndexed
                    }
                    lengthChapters += chapter
                }
                try {
                    searchService.indexPublication(
                        publication.id,
                        documentModel.copy(chapters = lengthChapters),
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    indexComplete = false
                }
                if (indexComplete) publicationRepository.setSearchIndexVersion(publication.id, SEARCH_INDEX_VERSION)
                // Longueurs sans objet pour un PDF, dont la progression se compte en pages.
                if (publication.format == PublicationFormat.PDF) {
                    publicationRepository.setLocatorAnchorVersion(publication.id, PDF_TEXT_VERSION)
                }
                if (publication.format == PublicationFormat.EPUB) {
                    // Pas de pré-analyse persistée : elle n'est gardée que pour les livres
                    // ouverts (cache plafonné, lot Stockage allégé). Un livre neuf n'a aucune
                    // position à ancrer : il est ancré pour ce parseur d'emblée, sans quoi le
                    // rafraîchissement de fond le réanalyserait aussitôt.
                    publicationRepository.setLocatorAnchorVersion(publication.id, currentParserVersion)
                    // Progression : longueurs du livre ENTIER, tirées des
                    // chapitres déjà parsés ci-dessus (aucun accès ZIP de
                    // plus, K2), dans l'ordre de lecture des coquilles.
                    publicationRepository.setChapterLengths(publication.id, ChapterLengths.of(lengthChapters))
                    // Repères du sommaire, situés par les ancres des mêmes chapitres : sans eux,
                    // Notes, signets et notification nommaient le fichier (« Chapitre 9 ») jusqu'au
                    // démarrage suivant, seul moment où le rattrapage les posait (audit UX 14).
                    publicationRepository.setChapterHeadings(
                        publication.id,
                        ChapterHeadings.of(documentModel.tableOfContents, lengthChapters),
                    )
                }
                chapterParser.invalidate(publication.id)
            } else if (publication.format == PublicationFormat.TXT) {
                searchService.indexPublication(publication.id, documentModel)
                publicationRepository.setSearchIndexVersion(publication.id, SEARCH_INDEX_VERSION)
                // TXT : chapitres peuplés d'emblée par son parseur.
                publicationRepository.setChapterLengths(publication.id, ChapterLengths.of(documentModel.chapters))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Degradation silencieuse assumee (voir commentaire ci-dessus) —
            // rien a logger ici, ImportPublicationUseCase est un module
            // domain pur (pas de dependance Android/Log, ADR-011).
        }
        return insertResult
    }

    private suspend fun buildPublication(
        result: ParseResult.Success,
        sourceUri: String,
        fileUri: String,
        fileName: String,
        hash: String,
    ): Publication {
        val metadata: PublicationMetadata = result.metadata
        // Forme canonique de la série : calculée une fois à l'import, la donnée brute restant
        // dans `seriesName`. `null` quand le livre n'appartient à aucune série, ou quand la
        // métadonnée est une catégorie : la passe globale cherchera alors dans le titre.
        val declared = SeriesNormalizer.declaredSeries(
            rawSeriesName = metadata.seriesName,
            metadataIndex = metadata.seriesIndex,
            title = metadata.title ?: fileName,
            authors = metadata.authors,
        )?.takeUnless { it.garbage }
        val size = fileStorageService.getFileSize(sourceUri) ?: 0L
        val format = formatOf(fileName)
        val now = System.currentTimeMillis()

        return Publication(
            id = UUID.randomUUID().toString(),
            // Titre jamais vide (invariant du domaine, Publication.init) : à défaut de
            // métadonnées (TXT, EPUB au titre absent de l'OPF), le nom du fichier
            // d'origine sans son extension.
            title = metadata.title?.takeIf { it.isNotBlank() } ?: fileName.substringBeforeLast('.', fileName),
            subtitle = metadata.subtitle,
            authors = metadata.authors,
            publisher = metadata.publisher,
            language = metadata.language,
            description = metadata.description,
            format = format,
            fileUri = fileUri,
            fileHash = hash,
            fileSize = size,
            chapterCount = result.documentModel.chapters.size,
            // Lot 12, tache 12.4 : jamais depuis PublicationMetadata (pas
            // ce champ) - derive du DocumentModel deja construit, qui
            // coincide par construction avec chapterCount pour un PDF
            // (page = chapitre, PdfPublicationParser).
            pageCount = result.documentModel.chapters.size.takeIf { format.hasFixedPages },
            // La donnée brute reste intacte ; la forme dérivée (clé, nom affiché, statut) est
            // calculée une seule fois ici, pour que le filtre Séries n'ait qu'une clé à comparer.
            seriesName = metadata.seriesName?.trim()?.takeIf { it.isNotEmpty() },
            seriesIndex = metadata.seriesIndex,
            seriesNormalizedKey = declared?.key,
            seriesDisplayName = declared?.displayName,
            seriesStatus = declared?.status,
            seriesSource = declared?.let { com.inktone.domain.model.SeriesSource.METADATA },
            seriesDerivedIndex = declared?.index,
            seriesDerivedVersion = if (declared != null) SeriesNormalizer.DERIVATION_VERSION else 0,
            subjects = metadata.subjects,
            isDrmProtected = result.isDrmProtected,
            importDate = now,
            coverUri = metadata.coverUri,
            coverAspectRatio = metadata.coverAspectRatio,
            readsRightToLeft = metadata.readsRightToLeft,
        )
    }

    // Meme heuristique par extension que CompositePublicationParser
    // (infrastructure/parser) — coherence du choix de format entre
    // "quel parser appeler" et "quel PublicationFormat stocker". PDF
    // ajoute au Lot 12 (tache 12.4) - duplication de l'heuristique deja
    // presente avant ce lot entre les deux fichiers, etendue ici plutot
    // que corrigee (ecart declare, decision actee 11 du plan).
    // Prend le nom de fichier resolu (fileStorageService.getFileName),
    // jamais l'URI SAF brute qui ne le contient pas (bug corrige lot 2a).
    private fun formatOf(fileName: String): PublicationFormat = when {
        fileName.endsWith(".txt", ignoreCase = true) -> PublicationFormat.TXT
        fileName.endsWith(".pdf", ignoreCase = true) -> PublicationFormat.PDF
        fileName.endsWith(".cbz", ignoreCase = true) -> PublicationFormat.CBZ
        else -> PublicationFormat.EPUB
    }
}

private const val COPY_FAILED = "Impossible de copier le livre dans l'application (espace insuffisant ?)"

sealed interface ImportResult {
    /** [isFixedLayout] : importé, mais affiché recomposé (voir `PublicationMetadata.isFixedLayout`). */
    data class Success(val publication: Publication, val isFixedLayout: Boolean = false) : ImportResult
    data class Duplicate(val existingPublicationId: String) : ImportResult
    data class DrmProtected(val message: String) : ImportResult
    data class Corrupted(val message: String) : ImportResult
    data class UnsupportedFormat(val format: String) : ImportResult
}

/** Octets lus au début d'un fichier pour en reconnaître le format (D23). */
private const val SNIFF_BYTES = 512
