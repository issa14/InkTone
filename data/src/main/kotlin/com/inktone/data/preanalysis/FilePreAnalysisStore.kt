package com.inktone.data.preanalysis

import com.inktone.domain.model.Chapter
import com.inktone.domain.service.PreAnalysisStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémentation fichier de [PreAnalysisStore] (Lot 22, Palier A).
 *
 * ## Disposition (format 3)
 *
 * Un RÉPERTOIRE par publication, sous `cacheDir/preanalysis/<id>/` :
 * - `header.json` : version du format, version du parseur, `fileHash` de
 *   la source, et la liste ordonnée des hrefs de chapitres ;
 * - `<n>.json` : le chapitre de rang `n` dans cette liste.
 *
 * [loadChapter] ne lit que l'en-tête et le chapitre demandé. Le format 1
 * (un seul objet JSON) puis le format 2 (en-tête puis chapitres, dans un
 * même fichier) obligeaient à désérialiser le livre ENTIER — 25 Mo pour un
 * gros livre, ~10 s sur V2206 — pour afficher un seul chapitre.
 *
 * Toute pré-analyse dont l'en-tête diverge (format, parseur, `fileHash`)
 * n'est **jamais** servie (décision 1) ; elle est reconstruite à la
 * prochaine ouverture du livre.
 *
 * Cache plafonné à [MAX_BYTES] ([trimToBudget]) : la date de modification
 * du répertoire d'un livre est sa dernière lecture, touchée à chaque
 * [loadChapter] ; le livre lu le moins récemment sort le premier.
 *
 * Purge explicite ([delete]) : aucun `ON DELETE CASCADE` de Room
 * (décision 1, critère de sortie testé). Les fichiers plats des formats 1
 * et 2 (`<id>.prea`) sont supprimés à la réécriture et à la purge.
 *
 * **Sûr pour le thread principal** : toute lecture/écriture de fichier et
 * toute (dé)sérialisation passent par [Dispatchers.IO].
 */
@Singleton
class FilePreAnalysisStore @Inject constructor(
    cacheDir: File,
) : PreAnalysisStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val baseDir = File(cacheDir, "preanalysis")

    override suspend fun save(publicationId: String, fileHash: String, chapters: List<Chapter>) {
        withContext(Dispatchers.IO) { writeAtomically(publicationId, fileHash, chapters) }
    }

    /**
     * Écrit dans un répertoire temporaire, puis le substitue d'un seul
     * renommage : un lecteur ne voit jamais un en-tête annonçant des
     * chapitres pas encore écrits.
     */
    private fun writeAtomically(publicationId: String, fileHash: String, chapters: List<Chapter>) {
        baseDir.mkdirs()
        val target = dirFor(publicationId)
        val tmp = File(baseDir, "$publicationId.tmp").apply { deleteRecursively(); mkdirs() }
        try {
            chapters.forEachIndexed { index, chapter ->
                File(tmp, chapterFileName(index)).writeText(json.encodeToString(ChapterDto.serializer(), chapter.toDto()))
            }
            val header = PreAnalysisHeader(FORMAT_VERSION, PARSER_VERSION, fileHash, chapters.map { it.href })
            File(tmp, HEADER_FILE).writeText(json.encodeToString(PreAnalysisHeader.serializer(), header))
            target.deleteRecursively()
            check(tmp.renameTo(target)) { "Remplacement de la pré-analyse impossible : $target" }
        } finally {
            if (tmp.exists()) tmp.deleteRecursively()
        }
        legacyFileFor(publicationId).delete()
    }

    override suspend fun loadChapter(publicationId: String, fileHash: String, chapterHref: String): Chapter? =
        withContext(Dispatchers.IO) {
            runCatching {
                val header = readHeader(publicationId)?.takeIf { it.isValidFor(fileHash) } ?: return@runCatching null
                val index = header.chapterHrefs.indexOf(chapterHref).takeIf { it >= 0 } ?: return@runCatching null
                val dir = dirFor(publicationId)
                val chapter = json.decodeFromString(ChapterDto.serializer(), File(dir, chapterFileName(index)).readText()).toDomain()
                dir.setLastModified(System.currentTimeMillis())
                chapter
            }.getOrNull()
        }

    override suspend fun isFresh(publicationId: String, fileHash: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { readHeader(publicationId)?.isValidFor(fileHash) == true }.getOrDefault(false)
    }

    override suspend fun delete(publicationId: String) {
        withContext(Dispatchers.IO) {
            dirFor(publicationId).deleteRecursively()
            legacyFileFor(publicationId).delete()
        }
    }

    override suspend fun exists(publicationId: String): Boolean = withContext(Dispatchers.IO) {
        dirFor(publicationId).isDirectory || legacyFileFor(publicationId).exists()
    }

    override suspend fun trimToBudget() {
        withContext(Dispatchers.IO) { trim(MAX_BYTES) }
    }

    /** Garde les livres lus le plus récemment tant que leur total tient dans [budget] ; supprime le reste. */
    internal fun trim(budget: Long) {
        val entries = baseDir.listFiles() ?: return
        // Fichiers plats des formats 1 et 2 : jamais relus, toujours en trop.
        entries.filter { it.isFile && it.name.endsWith(".prea") }.forEach { it.delete() }
        var kept = 0L
        entries.filter { it.isDirectory && !it.name.endsWith(".tmp") }
            .sortedByDescending { it.lastModified() }
            .forEach { dir ->
                val size = dir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
                if (kept + size <= budget) kept += size else dir.deleteRecursively()
            }
    }

    /** En-tête, ou `null` s'il est absent ou illisible (pré-analyse d'un ancien format). */
    private fun readHeader(publicationId: String): PreAnalysisHeader? {
        val file = File(dirFor(publicationId), HEADER_FILE)
        if (!file.exists()) return null
        return json.decodeFromString(PreAnalysisHeader.serializer(), file.readText())
    }

    private fun PreAnalysisHeader.isValidFor(fileHash: String): Boolean =
        formatVersion == FORMAT_VERSION && parserVersion == PARSER_VERSION && this.fileHash == fileHash

    private fun dirFor(publicationId: String): File = File(baseDir, publicationId)

    /** Fichier plat des formats 1 et 2, à supprimer dès qu'il est remplacé. */
    private fun legacyFileFor(publicationId: String): File = File(baseDir, "$publicationId.prea")

    private fun chapterFileName(index: Int): String = "$index.json"

    companion object {
        const val HEADER_FILE = "header.json"

        /**
         * Plafond du cache : ≈ 35 livres de taille moyenne (2,9 Mo mesurés sur 538 livres), soit
         * bien plus que les livres réellement en cours ; même ordre que le cache audio (Lot 22).
         */
        const val MAX_BYTES = 100L * 1024 * 1024

        /** Version du format de sérialisation — incrémenter à tout changement de schéma. */
        const val FORMAT_VERSION = 3

        /**
         * Version de la sortie du parseur — incrémenter à toute évolution du parsing.
         * 3 : découpage en phrases revu (audit UX D70), texte et offsets inchangés.
         * 4 : `<br>` rendu en saut de ligne (audit UX D12), même longueur de texte donc offsets
         *     inchangés ; les positions sont ré-ancrées par leur contexte (ADR-027).
         * 5 : espaces regroupées comme en HTML (audit UX D14) : les offsets de TOUT le
         *     texte changent, les positions sont ré-ancrées par leur contexte (ADR-027).
         * 6 : texte inchangé ; force la réindexation de la recherche (tokeniseur unicode61, audit UX D8).
         * 7 : listes, tableaux et citations en un bloc par élément (audit UX D13) : blocs et offsets changent,
         *     les positions sont ré-ancrées par leur contexte (ADR-027).
         * 8 : le CSS retire le contenu masqué (display:none), les offsets changent ; italique et gras
         *     par CSS (audit UX D16).
         * 9 : ancres des chapitres (audit UX B5), texte et offsets inchangés.
         * 10 : blocs centrés par le livre (audit UX D16), texte et offsets inchangés.
         * 11 : plus de chapitre ajouté pour une image de couverture (audit UX D1) : les index
         *     de chapitre changent, les positions suivent leur fichier.
         * 12 : alignement à droite et retrait de première ligne posés par le livre (audit UX D16),
         *     texte et offsets inchangés.
         * 13 : phrases découpées dans la langue du livre (Lot Lecture anglaise), texte et
         *     offsets inchangés.
         * 14 : figurines et symboles placés dans la ligne, sur une espace « chiffre » (images
         *     en ligne) ; le texte des paragraphes qui en contiennent change.
         * 15 : une rangée de tableau forme un paragraphe, cellules côte à côte ; les blocs et
         *     les offsets des tableaux changent.
         * 17 : puces, numéros et retrait des listes, texte et offsets inchangés.
         * 18 : un conteneur mis en italique ou en gras par le CSS garde un bloc par paragraphe ;
         *     les blocs et offsets de ces conteneurs changent, les positions sont ré-ancrées
         *     par leur contexte (ADR-027).
         * 19 : petites capitales, casse (`text-transform`) et chasse fixe en styles de texte,
         *     texte et offsets inchangés.
         * 20 : sélecteurs CSS composés et cascade par spécificité ; le contenu masqué par un
         *     sélecteur composé est retiré, les offsets de ces livres changent et les positions
         *     sont ré-ancrées par leur contexte (ADR-027).
         * 21 : tailles de police du CSS, par paragraphe et par passage ; texte et offsets inchangés.
         * 22 : marges de début du CSS et retraits suspendus ; texte et offsets inchangés.
         * 23 : tableaux en grille ; une cellule à plusieurs paragraphes devient une seule plage.
         * 24 : sens d'écriture (`dir`, `direction`) ; texte et offsets inchangés.
         * 25 : formules MathML écrites en ligne au lieu de leurs jetons collés.
         * 26 : espaces verticaux propres du livre (marges) ; texte et offsets inchangés.
         * 27 : polices intégrées au livre (`@font-face`) et passages qui les demandent.
         * 28 : marges verticales des conteneurs, fusionnées avec celles de leurs paragraphes.
         * 29 : tableaux à cellules fusionnées sur plusieurs rangées (`rowspan`) dessinés en grille.
         * 30 : retrait de début d'un texte de droite à gauche tiré de sa marge de droite.
         * 31 : polices intégrées en WOFF 1 retenues.
         * 32 : retraits en pourcentage de la largeur du texte.
         * 33 : marges verticales en pourcentage, résolues à la largeur du texte.
         * 34 : retrait de fin des paragraphes (`margin-right`).
         * 35 : espaces au-dessus des titres et des images, en tête de chapitre, marges intérieures verticales.
         * 36 : retraits de début et de fin des titres.
         * 37 : couleurs du texte.
         * 38 : polices intégrées en WOFF 2.
         * 39 : un bloc par paragraphe sous une balise en ligne (`<font>`, `<span>`, `<a>`) et dans
         *     `<aside>`, `<header>`, `<dd>`… ; imbrication bornée. Les offsets de ces livres changent
         *     et les positions sont ré-ancrées par leur contexte (ADR-027). Exposants et indices
         *     posés par `vertical-align`.
         */
        const val PARSER_VERSION = 39
    }
}
