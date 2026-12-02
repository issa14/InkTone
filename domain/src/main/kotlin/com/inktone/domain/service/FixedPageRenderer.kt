package com.inktone.domain.service

import com.inktone.domain.model.FixedPageLink
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import com.inktone.domain.model.PageArea
import java.nio.ByteBuffer

/**
 * Contrat de rendu bitmap pour un format à pagination fixe (PDF, Lot 12,
 * Palier 2) — implémenté par `infrastructure/parser`, jamais exposé
 * au-delà (même discipline que [PublicationParser]/`TtsEngine`).
 * `feature/reader` ne référence jamais le binding PDFium directement :
 * la règle de dépendance l'interdit (Blueprint §4.7,
 * `checkArchitectureRules`).
 *
 * Cycle de vie distinct de [PublicationParser] : [open] retourne un
 * document qui reste vivant pour toute la session de lecture (navigation
 * entre pages), jamais rouvert à chaque page — fermé explicitement via
 * [FixedPageDocument.close], jamais laissé au ramasse-miettes pour
 * libérer les ressources natives.
 */
interface FixedPageRenderer {
    suspend fun open(fileUri: String): FixedPageOpenResult
}

/**
 * Distingue succès et raison d'échec (Blueprint §7.11) — jamais un
 * `null` silencieux comme une première version de ce contrat l'avait
 * fait (corrigé en relecture) : un fichier déplacé, une permission SAF
 * révoquée ou un échec natif à l'ouverture n'ont pas la même cause, et
 * l'appelant doit pouvoir l'afficher.
 */
sealed interface FixedPageOpenResult {
    data class Success(val document: FixedPageDocument) : FixedPageOpenResult
    data class Failed(val reason: String) : FixedPageOpenResult
}

interface FixedPageDocument : AutoCloseable {
    val pageCount: Int

    /** Dimensions de la page, `null` si elle est hors bornes ou illisible. */
    suspend fun pageSize(pageIndex: Int): FixedPageSize?

    /**
     * Écrit dans [target] les pixels RVBA 8 bits de [region], ligne par ligne,
     * depuis le début du tampon. [target] est direct et d'au moins
     * [FixedPageRegion.byteCount] octets ; l'appelant le réutilise d'un rendu à
     * l'autre. `false` sur un échec ponctuel (page corrompue, document fermé),
     * jamais une exception : l'appelant affiche un état d'erreur par page.
     */
    suspend fun render(pageIndex: Int, region: FixedPageRegion, target: ByteBuffer): Boolean

    /** Liens de la page qui mènent quelque part ; vide si elle n'en a pas ou est illisible. */
    suspend fun links(pageIndex: Int): List<FixedPageLink>

    /**
     * Offset, dans le texte de la page (celui de son `Chapter`, espace des `Locator`),
     * du caractère sous le point ([x], [y]) en fractions de la page ; `null` loin de
     * tout texte.
     */
    suspend fun textOffsetAt(pageIndex: Int, x: Float, y: Float): Int?

    /** Rectangles qu'occupe la plage [start, [endExclusive]) du texte de la page, ligne par ligne. */
    suspend fun textAreas(pageIndex: Int, start: Int, endExclusive: Int): List<PageArea>

    override fun close()
}
