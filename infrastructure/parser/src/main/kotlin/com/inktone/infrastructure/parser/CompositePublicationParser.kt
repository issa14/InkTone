package com.inktone.infrastructure.parser

import com.inktone.domain.model.Publication
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.service.CoverExtractionResult
import com.inktone.domain.service.FileStorageService
import com.inktone.domain.service.ParseResult
import com.inktone.domain.service.PublicationParser
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Point d'entrée unique injecté dans le domaine (lié à l'interface
 * PublicationParser via Hilt) — sélectionne le bon parser par extension
 * de fichier.
 *
 * Bug réel corrigé (lot 2a) : la détection testait `.endsWith(".txt")`
 * sur `fileUri` lui-même — une URI SAF `content://` est opaque, elle ne
 * contient jamais le nom de fichier, donc un TXT importé depuis le vrai
 * sélecteur de fichiers finissait toujours sur `readiumParser` (échec).
 * Passe par [FileStorageService.getFileName] pour résoudre le vrai nom.
 *
 * PDF ajouté au Lot 12 (tâche 12.2) — même heuristique par extension que
 * `ImportPublicationUseCase.formatOf` (domain), dette de duplication déjà
 * présente avant ce lot et étendue ici plutôt que corrigée (écart déclaré,
 * voir décision actée 11 du plan).
 */
@Singleton
class CompositePublicationParser @Inject constructor(
    private val readiumParser: ReadiumPublicationParser,
    private val txtParser: TxtPublicationParser,
    private val pdfParser: PdfPublicationParser,
    private val comicParser: ComicPublicationParser,
    private val fileStorageService: FileStorageService,
) : PublicationParser {

    override val supportedFormats = readiumParser.supportedFormats + txtParser.supportedFormats +
        pdfParser.supportedFormats + comicParser.supportedFormats

    override suspend fun parse(fileUri: String): ParseResult = delegateFor(fileUri).parse(fileUri)

    /**
     * Dispatch sur le format PERSISTÉ, jamais sur le nom de fichier : le
     * format est connu depuis l'import, et [delegateFor] coûte une requête
     * au fournisseur SAF à chaque appel.
     */
    override suspend fun openForReading(publication: Publication): ParseResult = when (publication.format) {
        PublicationFormat.EPUB -> readiumParser
        PublicationFormat.PDF -> pdfParser
        PublicationFormat.CBZ -> comicParser
        PublicationFormat.TXT -> txtParser
    }.openForReading(publication)

    override suspend fun extractCover(fileUri: String): CoverExtractionResult = delegateFor(fileUri).extractCover(fileUri)

    private suspend fun delegateFor(fileUri: String): PublicationParser {
        val fileName = fileStorageService.getFileName(fileUri) ?: fileUri
        return when {
            fileName.endsWith(".txt", ignoreCase = true) -> txtParser
            fileName.endsWith(".pdf", ignoreCase = true) -> pdfParser
            fileName.endsWith(".cbz", ignoreCase = true) -> comicParser
            else -> readiumParser
        }
    }
}
