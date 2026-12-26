package com.inktone.feature.reader

import com.inktone.domain.model.AnnotationsExport
import com.inktone.domain.model.AnnotationsExportFormat
import com.inktone.domain.model.PageTapZones
import com.inktone.domain.model.ReaderOrientation
import com.inktone.domain.model.progressionPercent
import com.inktone.core.ui.percentText
import com.inktone.domain.usecase.NaturalVoiceOffer
import com.inktone.core.ui.UiText
import com.inktone.domain.valueobject.ContentLanguage
import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.AnnotationKind
import com.inktone.domain.model.Bookmark
import com.inktone.domain.model.Chapter
import com.inktone.domain.model.ChapterLengths
import com.inktone.domain.model.EffectiveReadingSettings
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.DictionaryChoice
import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.InstalledDictionary
import com.inktone.domain.model.OnlineDictionary
import com.inktone.domain.model.ImportedFont
import com.inktone.domain.model.PdfLayout
import com.inktone.domain.model.PublicationFormat
import com.inktone.domain.model.ReadingOverrides
import com.inktone.domain.model.ReadingTheme
import com.inktone.domain.model.SleepTimerState
import com.inktone.domain.model.TableOfContentsEntry
import com.inktone.domain.model.UserPreferences
import com.inktone.domain.model.fixedPageProgression
import com.inktone.domain.model.VoiceProfile
import com.inktone.domain.service.EpubResourceResolver
import com.inktone.domain.valueobject.Locator
import com.inktone.feature.reader.navigation.NavigationMode
import com.inktone.domain.usecase.AnnotationPassage

/** B.1 — Mode de lecture : défilement vertical ou paginé horizontal. */
enum class ReadingMode { SCROLL, PAGED }

data class ReaderUiState(
    // 3b.3 — titre/auteur du livre, alimentés à l'ouverture de la
    // publication (ReaderViewModel.openPublication). Source unique pour
    // la barre du haut (3b.5) : jamais rechargés depuis un repository
    // dans le composable.
    val title: String? = null,
    val author: String? = null,
    /** Couverture du livre, pour la citation partagée en image. */
    val coverUri: String? = null,
    val chapters: List<Chapter> = emptyList(),
    val currentChapterIndex: Int = 0,
    // Longueurs de TOUS les chapitres du livre (`Publication.chapterLengths`,
    // calculées à l'import), base de `bookProgression`. `null` = inconnues
    // (livre en attente de rattrapage) : aucune progression affichée.
    // Remplace l'ancien cumul des seuls chapitres CHARGÉS en mémoire, qui
    // affichait la progression dans le chapitre comme celle du livre.
    val chapterLengths: ChapterLengths? = null,
    val tableOfContents: List<TableOfContentsEntry> = emptyList(),
    val currentSentenceIndex: Int = 0,
    // Caractère en haut de l'écran, qui affine la phrase courante sans la doubler : la
    // bascule défilement/pages et la reprise retombent sur la ligne, pas sur le début du
    // paragraphe ou de la page. Ignoré hors de la phrase courante (voir `viewportCharOffset`).
    val currentCharOffset: Int? = null,
    val isPlaying: Boolean = false,
    // Narration mise en pause par la lectrice : la phrase où elle reprendra reste
    // marquée, atténuée (audit UX 9). Faux dès que la lecture repart.
    val isNarrationPaused: Boolean = false,
    /** Écoute restante dans le chapitre narré de ce livre, au rythme de la voix ; `null` : inconnue. */
    val narrationChapterRemainingMs: Long? = null,
    val isTocVisible: Boolean = false,
    // Deja resolu via EffectiveReadingSettings.resolve() (Tache 1.3) au
    // moment de l'ouverture (Tache 4.7) - ReaderScreen ne connait jamais
    // ReadingOverrides ni UserPreferences separement, seulement ce
    // resultat final.
    val effectiveSettings: EffectiveReadingSettings = EffectiveReadingSettings(ReadingTheme.DEFAULT.id, 18),
    // Lot 9 — ReadingTheme complet (couleurs + police) résolu depuis
    // `effectiveSettings.theme` (un id) via ThemeRepository. Source
    // unique de rendu couleur/police du lecteur — ThemeColors.kt en
    // dérive, jamais un `when` sur un enum fermé.
    val resolvedTheme: ReadingTheme = ReadingTheme.DEFAULT,
    /** Bascule automatiquement sur le thème sombre choisi quand le système est en mode sombre. */
    val readingThemeFollowsSystem: Boolean = false,
    /** Identifiant de la police importée sélectionnée (`null` = police intégrée). */
    val customFontId: String? = null,
    /** Polices TTF/OTF importées par le lecteur. */
    val importedFonts: List<ImportedFont> = emptyList(),
    // Palier 3f.1/3f.3 — sélection libre au mot (appui long + glissement,
    // PAGED et SCROLL), seul modèle de sélection de texte du lecteur
    // depuis le retrait de l'ancien modèle par phrase (palier 3f.5 —
    // Selection/SelectionContainer contrôlé de Compose étant internal,
    // voir git blame pour l'historique). Offsets de caractère ABSOLUS
    // dans le chapitre, calés sur les bornes de mot
    // (TextLayoutResult.getWordBoundary par l'appelant).
    val freeSelectionAnchorOffset: Int? = null,
    val freeSelectionFocusOffset: Int? = null,
    // Lot 24, tâche 1 — id de l'annotation créée par le popup de sélection
    // en cours (null = aucune annotation appliquée pour cette sélection).
    // Un second tap sur une couleur/un type modifie CETTE annotation
    // (UpdateAnnotationUseCase) plutôt que d'en créer une nouvelle.
    // Réinitialisé par ClearFreeSelection et par tout changement de
    // freeSelectionRange (nouvelle sélection = nouvelle annotation).
    val pendingAnnotationId: String? = null,
    val annotations: List<Annotation> = emptyList(),
    // Lot 22, tâche 12 — réglage global (UserPreferences.recentAnnotationColors),
    // observé en continu, même patron que readerMarginStep/isTextJustified.
    val recentAnnotationColors: List<AnnotationColor> = emptyList(),
    // Réglages globaux du menu de sélection : « Définir », par langue de livre, et « Demander à
    // l'IA » (composant Android aplati, `paquet/classe`).
    val dictionaryChoices: Map<ContentLanguage, DictionaryChoice> = emptyMap(),
    val assistantApp: String? = null,
    val bookmarks: List<Bookmark> = emptyList(),
    val isBookmarkListVisible: Boolean = false,
    // Lot 21, tâche 5 — id du signet venant d'être créé par le toggle, en
    // attente d'une note OPTIONNELLE (dialogue non bloquant, fermable).
    // null = aucun dialogue à proposer. Consommé une seule fois par
    // ReaderScreen (SaveBookmarkNote ou DismissBookmarkNotePrompt).
    val pendingBookmarkNoteId: String? = null,
    // Surcharge par publication actuellement active (Tache 8.2) - null =
    // aucune surcharge, les reglages globaux s'appliquent tels quels.
    val currentOverrides: ReadingOverrides? = null,
    // Tache 9bis.3.3 - null = minuteur desactive.
    val sleepTimer: SleepTimerState? = null,
    // Tache 9bis.3.6 - observe en continu (UserPreferences.readingRulerEnabled,
    // Tache 9bis.5), pas resolu une seule fois comme effectiveSettings :
    // c'est un reglage global, pas une cascade overrides/preferences.
    val isReadingRulerEnabled: Boolean = false,
    /** Les touches de volume tournent la page ou font défiler le texte (audit UX D75). */
    val volumeKeysTurnPages: Boolean = false,
    /** Zones d'appui qui tournent la page en mode pages. */
    val pageTapZones: PageTapZones = PageTapZones.EDGES,
    /** Un glissement vertical au bord gauche règle la luminosité. */
    val brightnessSwipeEnabled: Boolean = false,
    val readerOrientation: ReaderOrientation = ReaderOrientation.SYSTEM,
    /** L'heure s'affiche dans la ligne de statut (audit UI P2-4). */
    val statusLineShowsClock: Boolean = true,
    val statusLineShowsBattery: Boolean = true,
    // A.3 — Message d'erreur surfacé quand le parsing ou l'ouverture
    // échoue. null = pas d'erreur, l'écran affiche le contenu normal.
    val errorMessage: UiText? = null,
    // Échec de la narration (moteur en panne) : message passager, la page
    // reste affichée — contrairement à errorMessage, qui remplace l'écran.
    val narrationError: UiText? = null,
    /** Texte de la note de bas de page affichée en fenêtre (audit UX D15), ou null. */
    val footnote: Footnote? = null,
    val installedDictionaries: List<InstalledDictionary> = emptyList(),
    /** Langue déclarée du livre, même si l'app ne sait pas la lire à voix haute ; `null` si elle est inconnue. */
    val declaredLanguage: String? = null,
    /** Mot affiché par la feuille du dictionnaire, ou null. */
    val dictionaryLookup: DictionaryLookup? = null,
    /** Normal, ou Détour : la position affichée n'est pas écrite (lot Détour, `ReadingNavigationReducer`). */
    val navigationMode: NavigationMode = NavigationMode.Normal,
    // B.1 — Mode de lecture actif (scroll vertical ou paginé horizontal).
    val readingMode: ReadingMode = ReadingMode.SCROLL,
    // 3d.1 — profil vocal actif résolu (même repli que playCurrentSentence,
    // voir ReaderViewModel.resolveVoiceProfile) : source unique pour la
    // vitesse affichée et le nom de voix, jamais recalculé localement dans
    // ReaderTtsPanel.
    val activeVoiceProfile: VoiceProfile? = null,
    // 3d.2 — réglage global (UserPreferences.lineHeightMultiplier), observé
    // en continu comme isReadingRulerEnabled : pas de surcharge par
    // publication, voir doc du lot 3d.
    val lineHeightMultiplier: Float = 1.4f,
    // P4 (plan polissage Pareto) — confort de lecture visuelle, même patron
    // d'observation continue que lineHeightMultiplier (réglage global, pas de
    // surcharge par publication).
    //
    // `readerMarginStep` alimente une seule valeur en dp côté ReaderScreen,
    // consommée à la fois par la MESURE de pagination et par le rendu : deux
    // sources distinctes feraient déborder le texte hors de la page mesurée.
    val readerMarginStep: Int = UserPreferences.MARGIN_STEP_DEFAULT,
    /** Cran d'espacement entre paragraphes (`0..2`), partagé entre mesure paginée et défilement. */
    val paragraphSpacingStep: Int = UserPreferences.PARAGRAPH_SPACING_STEP_DEFAULT,
    /** Espacement des lettres en em (`0.0f` = défaut). */
    val letterSpacingEm: Float = UserPreferences.LETTER_SPACING_DEFAULT,
    /** Cran de graisse du texte (`0..2` : normal, moyen, semi-gras). */
    val fontWeightStep: Int = UserPreferences.FONT_WEIGHT_STEP_DEFAULT,
    /** Justification + césure (les deux ensemble, voir UserPreferences.textJustified). */
    val isTextJustified: Boolean = false,
    /** Le livre fait se suivre ses pages de droite à gauche : le mode Pages tourne dans ce sens. */
    val pagesRightToLeft: Boolean = false,
    /** Empêche l'extinction de l'écran pendant la lecture visuelle. */
    val keepScreenOn: Boolean = false,
    // 3d.3 — réglage global (UserPreferences.readerBrightness), même
    // patron d'observation continue que lineHeightMultiplier. null =
    // valeur système, appliqué à la fenêtre par ReaderBrightnessEffect.
    val readerBrightness: Float? = null,
    // 3d.5 — rappel de repos oculaire, indépendant du minuteur de sommeil
    // TTS (voir SleepTimerPanel, section 2). enabled/intervalMinutes :
    // réglage global miroir de UserPreferences (même patron que
    // lineHeightMultiplier/readerBrightness). isVisible/countdownS :
    // état ponctuel du popup, jamais persisté.
    val eyeRestReminderEnabled: Boolean = true,
    val eyeRestReminderIntervalMinutes: Int = 60,
    val isEyeRestReminderVisible: Boolean = false,
    val eyeRestReminderCountdownS: Int = EYE_REST_REMINDER_COUNTDOWN_S,
    // 3e.2 — réglage global (UserPreferences.reduceMotion), même patron
    // d'observation continue que isReadingRulerEnabled/lineHeightMultiplier.
    // Distinct de reducedMotionDuration() (core/designsystem) qui lit le
    // réglage système d'accessibilité, pas ce réglage applicatif — les deux
    // coexistent, le surlignage mot-à-mot ne respecte aujourd'hui que le
    // premier.
    val reduceMotion: Boolean = false,
    // Lot 21, tâche 9 — vitesse d'auto-scroll visuel (mode SCROLL
    // uniquement), réglage global observé en continu comme reduceMotion.
    // 0 = désactivé ; le rendu n'auto-scrolle JAMAIS quand reduceMotion est
    // actif, quelle que soit cette valeur.
    val autoScrollSpeed: Int = 0,
    // Lot 4, tâche 4.7 — cible de flash en attente de la fin de mise en
    // page du chapitre visé (la mesure est asynchrone depuis 3a, voir
    // ChapterPaginationState). Consommée une seule fois par
    // ReaderViewModel.onChapterLayoutCompleted, jamais rejouée ensuite.
    val pendingHighlightTarget: PendingHighlightTarget? = null,
    // Voix naturelle proposée avant la première narration (audit UX 2), qui attend la réponse.
    val voiceOffer: NaturalVoiceOffer? = null,
    // Lot 12, Palier 2 (tache 12.9) — format de la publication ouverte,
    // jamais reporte dans l'etat avant ce lot. EPUB par defaut : c'est le
    // seul format ouvert avant que ce champ n'existe, aucune valeur
    // initiale ambigue introduite pour l'existant.
    val publicationFormat: PublicationFormat = PublicationFormat.EPUB,
    // Lot Lecture anglaise — langue du livre ouvert : césure du texte justifié.
    val contentLanguage: ContentLanguage = ContentLanguage.FRENCH,
    /**
     * Le document de rendu PDF (PDFium) est ouvert et utilisable.
     *
     * Bug reel trouve sur appareil (2026-08-26) : `openPublication` peuple
     * l'etat AVANT d'ouvrir le document (volontairement, pour qu'un echec
     * s'affiche sur le meme ecran). L'ecran composait donc, mesurait son
     * viewport et demandait sa premiere page pendant que `fixedPageDocument`
     * etait encore nul — `renderPdfPage` rendait `null`, et l'effet de rendu
     * ne repartait JAMAIS, ses cles (page, taille) ne changeant plus. Page
     * noire definitive, sans erreur ni log : le symptome « la lecture de PDF
     * ne marche pas » remonte par les premiers beta-testeurs.
     *
     * Ce drapeau est une cle d'effet : il fait repartir le rendu au moment
     * ou le document devient reellement disponible.
     */
    val isFixedPageReady: Boolean = false,
    // Plan v3, Palier 3.6 — résolveur d'images EPUB, null pour PDF/TXT
    val epubResourceResolver: EpubResourceResolver? = null,
    // Plan v3, Palier 3.6 — ID de la publication ouverte (pour EpubImageKey)
    val publicationId: String = "",
    // Ratio de defilement vertical [0f..1f] au sein de la page PDF
    // courante (decision actee 7 du plan, Palier 1) - seul equivalent de
    // `currentSentenceIndex` pour un format sans notion de phrase.
    val pageOffsetY: Float = 0f,
    // Lot 12, tâche 12.11 — inversion forcee sur pages scannees (sans
    // texte extrait). Desactivee par defaut : une page image pure
    // conserve son rendu original. Activee manuellement via l'intent
    // ToggleForcePdfInversion (pas de persistence, ecart declare).
    val forcePdfInversion: Boolean = false,
    /** PDF affiché sans ses marges, choix enregistré pour ce livre. */
    val cropsPdfMargins: Boolean = false,
    /** Disposition des pages d'un PDF, enregistrée pour ce livre. */
    val pdfLayout: PdfLayout = PdfLayout.PAGED,
    /** Double page d'un PDF en paysage, enregistrée pour ce livre. */
    val showsPdfSpreads: Boolean = false,
    /** Pages PDF chargées et sans texte (images scannées). */
    val textlessPdfPages: Set<Int> = emptySet(),
) {
    val currentChapter: Chapter? get() = chapters.getOrNull(currentChapterIndex)
    val hasNextChapter: Boolean get() = currentChapterIndex < chapters.lastIndex
    val hasPreviousChapter: Boolean get() = currentChapterIndex > 0

    /**
     * Caractère du chapitre en haut de l'écran : [currentCharOffset] s'il tombe dans la phrase
     * courante, sinon le début de celle-ci ; `null` sans phrase.
     */
    val viewportCharOffset: Int?
        get() {
            val sentence = currentChapter?.sentences?.getOrNull(currentSentenceIndex) ?: return null
            return currentCharOffset?.takeIf { it in sentence.startOffset..sentence.endOffset } ?: sentence.startOffset
        }

    /**
     * ADR-017 volet 2, premier temps — le TTS est désormais disponible sur
     * PDF, à la granularité de la phrase (les `Sentence` sont extraites
     * page par page par `PdfPublicationParser`). Le surlignage mot-à-mot
     * reste hors périmètre : il demande des `BoundingBox` par mot, que ce
     * volet ne fournit pas encore — un PDF s'écoute, il ne se surligne pas.
     *
     * Un PDF entièrement scanné (aucune page ne porte de texte) n'a rien à
     * narrer : les commandes TTS sont alors masquées plutôt que présentes
     * et sans effet. Le test ne vaut QUE pour le PDF, dont les chapitres
     * sont chargés d'un bloc à l'ouverture ; pour un EPUB, `sentences` est
     * vide tant que le chapitre n'a pas été parsé paresseusement, et s'y
     * fier masquerait le bouton sur tous les livres.
     */
    val supportsTts: Boolean
        get() = !publicationFormat.hasFixedPages || chapters.any { it.sentences.isNotEmpty() }

    /**
     * Tache 9bis.3.2 — progression du LIVRE ENTIER, pas du chapitre.
     * Calculée sur [chapterLengths] (tous les chapitres, connus dès
     * l'import) : l'ancien dénominateur ne comptait que les chapitres
     * CHARGÉS, si bien qu'un livre rouvert au milieu du chapitre 10
     * affichait ≈ 50 %. `null` = inconnue — l'interface n'affiche alors
     * aucun pourcentage, jamais une estimation.
     */
    val bookProgression: Float?
        get() {
            // Lot 12, tache 12.9 — PDF : page = chapitre, pageOffsetY
            // remplace le role de currentSentenceIndex.
            if (publicationFormat.hasFixedPages) {
                return fixedPageProgression(currentChapterIndex, pageOffsetY, chapters.size)
            }
            val chapter = currentChapter ?: return null
            val sentence = chapter.sentences.getOrNull(currentSentenceIndex)
            // Indexé par POSITION (currentChapterIndex), comme les longueurs
            // — jamais par `chapter.index`, qui peut en diverger.
            val locator = Locator(
                resourceHref = chapter.href,
                chapterIndex = currentChapterIndex,
                charOffset = sentence?.startOffset ?: 0,
            )
            // Même calcul que la Bibliothèque (`Publication.progressionAt`) :
            // O(1), cumul précalculé dans ChapterLengths.
            return chapterLengths?.progressionAt(locator)
        }

    /**
     * Une page PDF pas encore chargée est présumée textuelle dès que le document
     * porte du texte : la tenir pour scannée l'affichait blanche en thème sombre,
     * un instant à chaque changement de page. Les pages qui précèdent le premier
     * texte (couverture) sont sondées à l'ouverture.
     */
    fun pdfPageHasText(pageIndex: Int): Boolean {
        if (chapters.getOrNull(pageIndex)?.sentences?.isNotEmpty() == true) return true
        if (pageIndex in textlessPdfPages) return false
        val firstTextPage = chapters.indexOfFirst { it.sentences.isNotEmpty() }
        return firstTextPage in 0 until pageIndex
    }

    /**
     * Repère de la puce de retour d'un détour : entrée du sommaire atteinte à l'ancre, titre du
     * fichier seulement sans sommaire (comme le panneau du sommaire), sinon sa progression (même
     * calcul que [bookProgression]) ; `null` hors détour ou si inconnu. Avec un sommaire, le titre
     * du fichier n'est souvent qu'un nom interne (« part0011 »).
     */
    val detourReturnLabel: UiText?
        get() {
            val anchor = (navigationMode as? NavigationMode.Detour)?.returnAnchor ?: return null
            val title = if (tableOfContents.isNotEmpty()) {
                tableOfContentsPath(
                    entries = tableOfContents,
                    chapterIndex = anchor.chapterIndex,
                    offset = anchor.charOffset,
                    anchorsOf = { index -> chapters.getOrNull(index)?.anchors.orEmpty() },
                    bookTitle = this.title,
                ).lastOrNull()
            } else {
                chapters.getOrNull(anchor.chapterIndex)?.title?.trim()?.takeIf { it.isNotEmpty() }
            }
            title?.let { return UiText.Verbatim(it) }
            val progression = if (publicationFormat.hasFixedPages) {
                fixedPageProgression(anchor.chapterIndex, anchor.pageOffsetY ?: 0f, chapters.size)
            } else {
                chapterLengths?.progressionAt(anchor)
            }
            return progression?.let { percentText(progressionPercent(it)) }
        }

    /** Plage de caractères (bornes inclusives, offsets absolus au chapitre) de la sélection libre en cours, ou `null`. */
    val freeSelectionRange: IntRange?
        get() {
            val anchor = freeSelectionAnchorOffset ?: return null
            val focus = freeSelectionFocusOffset ?: anchor
            return minOf(anchor, focus)..maxOf(anchor, focus)
        }

    /**
     * Tâche 3c.3 — état du toggle « Marquer cette page » du panneau
     * Marque-pages. Adressage par `Locator`/`Sentence` (Blueprint K3 :
     * jamais de numéro de page pour un signet), pas par page virtuelle —
     * un signet existe « à cette position » s'il tombe dans la phrase
     * actuellement ciblée (`currentSentenceIndex`), source unique de
     * position déjà utilisée par la création de signet et la persistance
     * (voir `ReaderViewModel.persistPosition`).
     */
    val isCurrentPageBookmarked: Boolean
        get() = bookmarkOnCurrentPage(pageSentences = null) != null

    fun isBookmarkedOnPage(pageSentences: IntRange?): Boolean = bookmarkOnCurrentPage(pageSentences) != null

    /**
     * Signet qui se trouve sur la page courante, `null` s'il n'y en a pas.
     *
     * [pageSentences] est la plage de phrases de la page virtuelle qui contient
     * la phrase courante (celle que compte la ligne de statut). Sans elle, ou si
     * elle ne contient pas la phrase courante, seule cette phrase compte. Un
     * signet posé plus haut sur la même page restait méconnu après un défilement
     * d'un paragraphe ou un changement de taille de texte : le bouton proposait
     * d'en créer un second à quelques lignes (audit UX D51).
     */
    fun bookmarkOnCurrentPage(pageSentences: IntRange?): Bookmark? {
        // Lot 12, tache 12.9, decision actee 21 — granularite page,
        // pas phrase : un PDF n'a pas de « phrase courante » suivie en
        // navigation manuelle.
        if (publicationFormat.hasFixedPages) {
            return bookmarks.firstOrNull { it.locator.chapterIndex == currentChapterIndex }
        }
        val chapter = currentChapter ?: return null
        val sentences = chapter.sentences
        val current = sentences.getOrNull(currentSentenceIndex) ?: return null
        val first = pageSentences?.takeIf { currentSentenceIndex in it }?.let { sentences.getOrNull(it.first) }
        val last = pageSentences?.takeIf { currentSentenceIndex in it }?.let { sentences.getOrNull(it.last) }
        val start = first?.startOffset ?: current.startOffset
        val end = last?.endOffset ?: current.endOffset
        return bookmarks.firstOrNull { bookmark ->
            bookmark.locator.chapterIndex == chapter.index && bookmark.locator.charOffset in start until end
        }
    }

    // 3b.4 — le micro-indicateur ETA (B.6) est retiré : absent de la
    // cible, il occupait la même zone que StatusLineBar quand le HUD est
    // masqué. Retrait consigné dans UX_FLOW_DESIGN.md (3b.8) : l'ETA
    // était une information réelle, sa suppression est un choix
    // d'alignement, pas une évidence.
}

/** 3d.5 — durée du compte à rebours du popup de repos oculaire (UX_FLOW_DESIGN.md §Minuteur). */
const val EYE_REST_REMINDER_COUNTDOWN_S = 60

/**
 * Lot 4, tâche 4.7 — cible exprimée en [Locator], jamais en index de page
 * (un index de page ne vaut que pour un couple style/viewport donné,
 * invariant posé au lot 3b). `sentenceIndex` est déjà résolu par
 * `navigateToLocator` au moment de la navigation, pas recalculé ici.
 */
data class PendingHighlightTarget(val chapterIndex: Int, val sentenceIndex: Int)


sealed interface ReaderIntent {
    /**
     * Champs `target*` : position à rejoindre après ouverture, décomposée
     * en primitifs plutôt qu'un `Locator` — `MainActivity` (module `app`)
     * construit cet intent et ne dépend pas directement de `domain`
     * (Blueprint §12.4) ; `Locator` est reconstruit ici, dans
     * `feature/reader`.
     */
    data class OpenPublication(
        val publicationId: String,
        val targetResourceHref: String? = null,
        val targetChapterIndex: Int? = null,
        val targetCharOffset: Int? = null,
        val targetParagraphIndex: Int? = null,
        val targetPageOffsetY: Float? = null,
        val targetTextBefore: String? = null,
        val targetTextAfter: String? = null,
        /** Lot 4, tâche 4.7 — arrivée depuis « Marque-pages et notes » : flash différé du passage visé. */
        val flashOnArrival: Boolean = false,
        /** Bouton Play de la carte Reprendre : démarre le TTS automatiquement à l'arrivée. */
        val autoStartTts: Boolean = false,
        /** Onglet Notes : la cible ouvre un détour, la position engagée ne bouge pas (lot Détour). */
        val asDetour: Boolean = false,
    ) : ReaderIntent

    data object NextChapter : ReaderIntent
    data object PreviousChapter : ReaderIntent
    data class JumpToChapter(val chapterIndex: Int) : ReaderIntent

    /** Entrée du sommaire : le chapitre, puis son ancre [fragment] si elle est connue (audit UX B5). */
    data class OpenTocEntry(val chapterIndex: Int, val fragment: String?) : ReaderIntent

    /**
     * Renvoi d'un lien du texte : ouvre un détour (la puce ramène à l'endroit quitté). Une
     * ancre introuvable dans le chapitre courant ne bouge rien.
     */
    data class OpenLink(val chapterIndex: Int, val fragment: String?) : ReaderIntent
    data class OpenFootnote(val path: String, val fragment: String) : ReaderIntent

    /** Appel de note vers un chapitre du livre : la note s'affiche en fenêtre, sans quitter la page. */
    data class OpenNote(val chapterIndex: Int, val fragment: String) : ReaderIntent
    data object DismissFootnote : ReaderIntent
    /**
     * Cherche [term] dans les dictionnaires hors ligne ; depuis un article ouvert, garde le mot quitté.
     * [charOffset] : place du mot dans le chapitre, absente d'un renvoi suivi d'un article à l'autre.
     */
    data class LookUpWord(val term: String, val charOffset: Int? = null) : ReaderIntent

    /** Mot cherché dans une autre application : retenu au carnet, avec le sens que l'app en connaît s'il y en a un. */
    data class RememberWord(val term: String, val charOffset: Int) : ReaderIntent
    data object PreviousDictionaryWord : ReaderIntent

    /** Installe le dictionnaire proposé par la fenêtre, puis y cherche de nouveau le mot. */
    data class InstallDictionary(val dictionary: OnlineDictionary) : ReaderIntent
    data object CloseDictionary : ReaderIntent
    data object ToggleToc : ReaderIntent
    data object PlayCurrentSentence : ReaderIntent
    data object Pause : ReaderIntent

    /**
     * Sélection libre au mot (appui long + glissement, PAGED et SCROLL).
     * `anchorOffset`/`focusOffset` : offsets de caractère absolus dans le
     * chapitre, déjà calés sur des bornes de mot par l'appelant
     * (`PagedChapterContent.PageBlock`/`ReaderScreen.ParagraphText`, via
     * la sélection native de `BasicTextField`) — ce ViewModel ne fait que
     * les stocker.
     */
    data class SetFreeSelection(val anchorOffset: Int, val focusOffset: Int) : ReaderIntent
    data object ClearFreeSelection : ReaderIntent

    /**
     * Tâche 3c.4 — `content` : texte de la note associée (popup de
     * sélection, action « Note »), `null` pour un simple surlignage
     * (action « Surligner »). `Annotation.content` existe depuis la
     * Tâche 7.1 (`content: String?`), jamais rempli avant ce lot — pas de
     * migration Room nécessaire, `null` reste distinct d'une note vidée
     * volontairement (voir `Annotation.kt`).
     */
    // Lot 23, tâche 4 — `kind` comble le trou trouvé à la vérification
    // device du Lot 22 : `AnnotationKind` existait déjà (rendu +
    // migration) mais rien ne permettait de le choisir, toute annotation
    // devenait `HIGHLIGHT` par défaut.
    data class ConfirmAnnotation(
        val color: AnnotationColor,
        val kind: AnnotationKind = AnnotationKind.HIGHLIGHT,
        val content: String? = null,
    ) : ReaderIntent

    /**
     * Tâche 3c.3 — remplace `CreateBookmark` (Tâche 7.2) : le bouton du
     * panneau Marque-pages est un **toggle**, pas un simple ajout — il
     * retire le signet existant à la position courante s'il y en a déjà
     * un, plutôt que d'en créer un doublon.
     */
    data object ToggleBookmarkAtCurrentPosition : ReaderIntent

    /**
     * Comme [ToggleBookmarkAtCurrentPosition], en reconnaissant un signet
     * posé n'importe où sur la page affichée : [pageSentences] est la plage de
     * phrases de la page virtuelle courante, connue de l'écran seul (audit UX D51).
     */
    data class ToggleBookmarkOnPage(val pageSentences: IntRange?) : ReaderIntent
    data object ToggleBookmarkList : ReaderIntent
    data class DeleteBookmark(val id: String) : ReaderIntent

    /**
     * Lot 21, tâche 5 — note optionnelle d'un signet. Le signet est créé
     * immédiatement par le toggle (le geste rapide reste rapide) ; ce
     * dialogue n'est qu'une PROPOSITION, fermable sans conséquence via
     * [DismissBookmarkNotePrompt]. `note` vide ou blanche → note nulle,
     * le signet reste valide.
     */
    data class SaveBookmarkNote(val note: String) : ReaderIntent
    data object DismissBookmarkNotePrompt : ReaderIntent

    /**
     * Lot 22, tâche 11 — édition de la note d'un signet existant depuis
     * `BookmarkPanel`, distinct de [SaveBookmarkNote] (celui-ci répond à
     * [pendingBookmarkNoteId], propre à la proposition post-création via
     * Snackbar — la réutiliser ici redéclencherait ce Snackbar). `note`
     * vide ou blanche → note nulle, même règle que [SaveBookmarkNote].
     */
    data class EditBookmarkNote(val id: String, val note: String) : ReaderIntent

    /**
     * Suppression d'une annotation. [offerUndo] : le menu du texte supprime sans confirmer et
     * propose de rétablir ([ReaderEffect.AnnotationDeleted]) ; `BookmarkPanel` confirme avant.
     */
    data class DeleteAnnotation(val id: String, val offerUndo: Boolean = false) : ReaderIntent

    /** Rétablit une annotation supprimée, à l'identique (action « Annuler » du message). */
    data class RestoreAnnotation(val annotation: Annotation) : ReaderIntent

    /** Couleur et type d'une annotation posée, changés depuis son menu dans le texte. */
    data class UpdateAnnotationStyle(val id: String, val color: AnnotationColor, val kind: AnnotationKind) : ReaderIntent

    /** Lance la narration à la phrase qui contient [locator] (« Lire d'ici » d'une annotation). */
    data class ReadAloudFrom(val locator: Locator) : ReaderIntent

    /** Copie le texte complet couvert par les Locators d'un surlignage ou d'une note. */
    data class CopyAnnotationPassage(val id: String) : ReaderIntent

    /** Partage le passage complet d'un surlignage ou d'une note, avec son livre et sa note. */
    data class ShareAnnotationPassage(val id: String) : ReaderIntent

    /** Exporte toutes les annotations du livre dans [format] ; [share] faux : enregistrement dans un fichier. */
    data class ExportAnnotations(val format: AnnotationsExportFormat, val share: Boolean) : ReaderIntent

    /** Lot 22, tâche 11 — édition de note depuis `BookmarkPanel` (onglet Notes). */
    data class UpdateAnnotationNote(val id: String, val content: String?) : ReaderIntent

    /**
     * Lot 21, tâche 9 — règle la vitesse d'auto-scroll visuel
     * (`UserPreferences.autoScrollSpeed`, `0` = désactivé). Le réglage est
     * global (même patron que reduceMotion), pas une surcharge par
     * publication.
     */
    data class SetAutoScrollSpeed(val speed: Int) : ReaderIntent

    /** Navigue vers un `Locator` arbitraire — signet (Tâche 7.2) ou résultat de recherche (Tâche 7.5). */
    data class NavigateToLocator(val locator: Locator) : ReaderIntent

    /**
     * Ouvre une note, un surlignage ou un signet sans déplacer la lecture : détour, la
     * position engagée reste celle d'avant jusqu'au retour ou à une adoption (lot Détour).
     */
    data class OpenInDetour(val locator: Locator) : ReaderIntent

    /** Puce « Revenir à votre lecture » : retour à la position engagée, sans écriture. */
    data object ReturnToDetourAnchor : ReaderIntent

    /**
     * Résultat choisi dans une recherche lancée depuis ce Lecteur : la
     * recherche se referme et ce Lecteur s'y déplace, sans en empiler un
     * second (audit UX A3). Types primitifs : `app` ne dépend pas du domaine.
     */
    data class GoToSearchResult(val resourceHref: String, val chapterIndex: Int, val charOffset: Int) : ReaderIntent

    /**
     * Lot 4, tâche 4.7 — envoyé par `ReaderScreen` quand la mise en page du
     * chapitre [chapterIndex] est confirmée complète (voir
     * `ChapterPaginationState.measurement`). Ne déclenche le flash que si
     * une cible en attente vise ce chapitre précis.
     */
    data class ChapterLayoutCompleted(val chapterIndex: Int) : ReaderIntent

    /**
     * Tâche 8.2 — écrit la surcharge par publication (`ReadingState.overrides`)
     * via `UpdateReadingStateUseCase`. `null` efface la surcharge : les
     * réglages globaux (`UserPreferences`) reprennent la main.
     */
    data class SetOverrides(val overrides: ReadingOverrides?) : ReaderIntent

    /**
     * Taille du texte choisie dans le Lecteur. Écrite dans les réglages
     * globaux, sauf si ce livre a ses propres réglages (audit UX A8).
     */
    data class SetFontSize(val fontSize: Int) : ReaderIntent

    /** Thème choisi dans le Lecteur — même règle que [SetFontSize]. */
    data class SetReadingTheme(val themeId: String) : ReaderIntent
    data class SetReadingThemeFollowsSystem(val enabled: Boolean) : ReaderIntent
    data class SetSystemDarkMode(val isDark: Boolean) : ReaderIntent

    /**
     * « Pour ce livre uniquement ». Activé : la taille et le thème affichés
     * sont figés pour ce livre, et les réglages suivants n'y changent que
     * lui. Désactivé : la surcharge est effacée, le livre suit de nouveau
     * les réglages généraux.
     */
    data class SetBookSpecificSettings(val enabled: Boolean) : ReaderIntent

    /** Le message d'échec de la narration a été affiché. */
    data object DismissNarrationError : ReaderIntent

    /** Arme le minuteur pour [minutes], ou le désactive si `null` ; à l'échéance, la narration s'arrête. */
    data class SetSleepTimer(val minutes: Int?) : ReaderIntent

    /** Arrête la narration à la fin du chapitre en cours. */
    data object SetSleepTimerAtChapterEnd : ReaderIntent

    /** A.3 — Efface le message d'erreur affiché dans le Reader. */
    data object DismissError : ReaderIntent

    /** Réponse à la proposition de voix naturelle : les deux choix lancent la narration. */
    data class AnswerVoiceOffer(val install: Boolean) : ReaderIntent

    /** Proposition fermée sans choix : la narration n'est pas lancée. */
    data object DismissVoiceOffer : ReaderIntent

    /**
     * A.3 — Audit v1.0.0 (AUDIT_CONSOLIDATION_V1.md, B3) : ré-essaie
     * d'ouvrir la publication courante après un échec d'ouverture/parsing
     * (efface l'erreur puis relance [ReaderIntent.OpenPublication]).
     * Avant l'audit, le seul bouton d'erreur se contentait d'effacer le
     * message, laissant un écran vide sans CTA.
     */
    data object RetryOpen : ReaderIntent

    /**
     * Panneau TTS (Tâche B.3) — recule/avance d'une phrase dans le
     * chapitre courant. Coupe l'audio en cours ; reprend la lecture sur
     * la nouvelle phrase seulement si elle était déjà en cours (sinon se
     * contente de déplacer la position, sans déclencher l'audio).
     */
    data object SkipToPreviousSentence : ReaderIntent
    data object SkipToNextSentence : ReaderIntent

    /** B.1 — Bascule entre mode scroll et mode paginé. */
    data object ToggleReadingMode : ReaderIntent

    /**
     * Tâche 3c.1/3c.1bis — remonte la position atteinte par un geste
     * manuel : la phrase la plus haute visible pendant un défilement
     * (mode SCROLL), ou la première phrase de la page affichée après un
     * swipe (mode PAGED). Source unique de `currentSentenceIndex` avec la
     * navigation manuelle et le TTS : jamais un second système de
     * position. `ReaderScreen`/`PagedChapterContent` ne l'émettent que
     * pour un geste d'origine utilisateur (jamais l'auto-scroll/auto-page
     * TTS, voir gardes `isProgrammaticScroll`/`isProgrammaticPageChange`).
     */
    data class UpdateScrollPosition(
        val sentenceIndex: Int,
        /** Page de [sentenceIndex] et de la cible du détour, mesurées (`pageIndexAt`) ; `null` si non mesurées. */
        val pageIndex: Int? = null,
        val detourTargetPageIndex: Int? = null,
        /** Caractère en haut de l'écran, dans la phrase [sentenceIndex] ; `null` = son début. */
        val charOffset: Int? = null,
    ) : ReaderIntent

    /**
     * Lot 12, tache 12.9 — miroir de [UpdateScrollPosition] pour le
     * format PDF : remonte le ratio de defilement vertical au sein de la
     * page courante (geste de panoramique, `FixedPageContent`), jamais
     * emis par les autres formats.
     */
    data class UpdatePageOffset(val offsetY: Float) : ReaderIntent

    /**
     * 3d.1 — écrit la vitesse sur le profil vocal actif (jamais sur
     * `UserPreferences` : la vitesse appartient au profil, voir doc du lot
     * 3d, tâche 3d.1). Persiste immédiatement, contrairement à l'ancien
     * `onSpeedChange` vide.
     */
    data class SetTtsSpeed(val speed: Float) : ReaderIntent


    /** 3d.2 — réglage global d'interligne, voir `ReaderUiState.lineHeightMultiplier`. */
    data class SetLineHeight(val multiplier: Float) : ReaderIntent

    /** P4 — cran de marge latérale (voir `UserPreferences.MARGIN_STEP_RANGE`). */
    data class SetReaderMarginStep(val step: Int) : ReaderIntent

    /** P4 — cran d'espacement entre paragraphes (`UserPreferences.PARAGRAPH_SPACING_STEP_RANGE`). */
    data class SetParagraphSpacingStep(val step: Int) : ReaderIntent

    /** Espacement des lettres en em (`UserPreferences.LETTER_SPACING_RANGE`). */
    data class SetLetterSpacing(val em: Float) : ReaderIntent

    /** Cran de graisse du texte (`UserPreferences.FONT_WEIGHT_STEP_RANGE`). */
    data class SetFontWeightStep(val step: Int) : ReaderIntent

    /** P4 — justification du texte, césure comprise. */
    data class SetTextJustified(val justified: Boolean) : ReaderIntent

    /** Réglette de lecture, réglage propre : elle ne s'obtenait qu'avec le préréglage Accessibilité (audit UX A11). */
    data class SetReadingRulerEnabled(val enabled: Boolean) : ReaderIntent

    /** Touches de volume pour tourner la page, réglage global désactivé par défaut. */
    data class SetVolumeKeysTurnPages(val enabled: Boolean) : ReaderIntent
    data class SetStatusLineShowsClock(val enabled: Boolean) : ReaderIntent
    data class SetStatusLineShowsBattery(val enabled: Boolean) : ReaderIntent
    data class SetPageTapZones(val zones: PageTapZones) : ReaderIntent
    data class SetBrightnessSwipeEnabled(val enabled: Boolean) : ReaderIntent
    data class SetReaderOrientation(val orientation: ReaderOrientation) : ReaderIntent

    /** Dictionnaire retenu pour les livres en [language] (menu de sélection). */
    data class ChooseDictionary(val language: ContentLanguage, val choice: DictionaryChoice) : ReaderIntent

    /** Application d'IA retenue pour « Demander à l'IA » (menu de sélection). */
    data class ChooseAssistantApp(val component: String) : ReaderIntent

    /**
     * Correctif Lot 21 — jusqu'ici aucun écran ne permettait de choisir
     * la famille de police depuis le Lecteur : `SettingsIntent.SetFontFamily`
     * (feature/settings) n'était dispatché par aucune UI, rendant
     * OpenDyslexic (hors préréglage d'accessibilité) et Source Serif 4
     * inatteignables malgré leur rendu réel (Lot 21, tâches 1 et 10).
     */
    data class SetFontFamily(val fontFamily: FontFamily) : ReaderIntent
    data class SelectCustomFont(val fontId: String) : ReaderIntent
    data class ImportFont(val uri: String) : ReaderIntent
    data class DeleteImportedFont(val fontId: String) : ReaderIntent

    /** P4 — maintien de l'écran allumé pendant la lecture visuelle. */
    data class SetKeepScreenOn(val enabled: Boolean) : ReaderIntent

    /** 3d.3 — luminosité de la fenêtre du lecteur. `null` = valeur système. */
    data class SetReaderBrightness(val value: Float?) : ReaderIntent

    /** 3d.5 — active/désactive le rappel de repos oculaire (réglage global). */
    data class SetEyeRestReminderEnabled(val enabled: Boolean) : ReaderIntent

    /** 3d.5 — intervalle du rappel de repos oculaire, en minutes (stepper ±15min). */
    data class SetEyeRestReminderInterval(val minutes: Int) : ReaderIntent

    /**
     * 3d.5 — « Reprendre » du popup de repos oculaire : reprend le TTS
     * immédiatement s'il était actif, relance l'intervalle complet.
     */
    data object ResumeFromEyeRestReminder : ReaderIntent

    /**
     * 3d.5 — « Reporter » du popup de repos oculaire : ne reprend PAS le
     * TTS, reprogramme l'échéance à +10 min (snooze court, distinct de
     * l'intervalle configuré).
     */
    data object SnoozeEyeRestReminder : ReaderIntent

    /**
     * Lot 12, tâche 12.11 — force l'inversion de luminance sur les pages
     * PDF scannées (sans texte extrait), normalement exclues de
     * l'inversion automatique. Désactivé par défaut, non persisté
     * (écart déclaré : pas d'UI de réglage encore exposée).
     */
    data object ToggleForcePdfInversion : ReaderIntent

    /** Marges des pages d'un PDF rognées ou non, pour ce livre. */
    data class SetPdfMarginsCropped(val cropped: Boolean) : ReaderIntent

    /** Disposition des pages d'un PDF, pour ce livre. */
    data class SetPdfLayout(val layout: PdfLayout) : ReaderIntent

    /** Double page d'un PDF en paysage, pour ce livre. */
    data class SetPdfSpreads(val shows: Boolean) : ReaderIntent

    /** Sens dans lequel se tournent les pages fixes de ce livre (manga). */
    data class SetPagesRightToLeft(val rightToLeft: Boolean) : ReaderIntent

    /** Mode Texte d'un PDF : texte des pages à l'écran et de leurs voisines, à charger. */
    data class LoadPdfPages(val pages: IntRange) : ReaderIntent

    /** Appui long sur une page PDF : sélectionner le mot à [offset] de la page [pageIndex]. */
    data class SelectPdfWord(val pageIndex: Int, val offset: Int) : ReaderIntent
}

sealed interface ReaderEffect {
    /** [isComplete] faux : seul l'extrait stocké a pu être repris, l'écran le dit. */
    data class CopyPassage(val text: String, val isComplete: Boolean) : ReaderEffect
    data class SharePassage(val passage: AnnotationPassage, val note: String?) : ReaderEffect
    data object PassageUnavailable : ReaderEffect

    /** Annotation supprimée depuis le texte : le message propose de la rétablir. */
    data class AnnotationDeleted(val annotation: Annotation) : ReaderEffect

    /** Retour d'import d'une police TTF/OTF. */
    data class FontImportMessage(val message: UiText) : ReaderEffect

    /** Annotations du livre prêtes à sortir : l'écran les met en forme dans sa langue. */
    data class ExportAnnotations(val export: AnnotationsExport, val format: AnnotationsExportFormat, val share: Boolean) : ReaderEffect
    data object NothingToExport : ReaderEffect
}

/**
 * Position du caractère [offset] du chapitre : la phrase qui le contient, ou la suivante s'il
 * tombe entre deux (séparateur de paragraphes), avec le caractère ramené dans celle-ci.
 * `null` si le chapitre n'a aucune phrase à partir de là.
 */
internal fun Chapter.sentenceAtOffset(offset: Int): Pair<Int, Int>? {
    val sentence = sentences.firstOrNull { offset <= it.endOffset } ?: return null
    return sentence.index to maxOf(offset, sentence.startOffset)
}

/** Note ouverte en fenêtre ; [source] mène à sa place dans le livre, `null` si elle est hors des chapitres. */
data class Footnote(val text: String, val source: ReaderIntent.OpenLink? = null)

/**
 * Recherche affichée par la feuille du dictionnaire.
 *
 * @param entries articles trouvés ; `null` pendant la recherche, vide si aucun dictionnaire ne connaît le mot.
 * @param previousTerms mots quittés en suivant un renvoi, le plus récent en dernier.
 * @param offer dictionnaire de définitions de la langue du livre, quand il n'est pas installé.
 */
data class DictionaryLookup(
    val term: String,
    val entries: List<DictionaryEntry>? = null,
    val previousTerms: List<String> = emptyList(),
    val offer: OnlineDictionary? = null,
)

/** Installation demandée depuis la fenêtre du dictionnaire : [progress] de 0 à 1, `null` une fois finie, [failure] si elle a échoué. */
data class DictionaryInstall(val progress: Float? = null, val failure: UiText? = null)
