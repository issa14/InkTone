package com.inktone.data.backup

import com.inktone.domain.model.Annotation
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.AnnotationKind
import com.inktone.domain.model.Bookmark
import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.FreeNoteCitation
import com.inktone.domain.model.SyncTombstone
import com.inktone.domain.model.TombstoneKind
import com.inktone.domain.model.FontFamily
import com.inktone.domain.model.PronunciationRule
import com.inktone.domain.model.ReadingMode
import com.inktone.domain.model.ReadingOverrides
import com.inktone.domain.model.ReadingSession
import com.inktone.domain.model.ReadingState
import com.inktone.domain.model.ReadingTheme
import com.inktone.domain.model.VocabularyReview
import com.inktone.domain.model.VocabularyWord
import com.inktone.domain.model.toHex
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.valueobject.LocatorText
import kotlinx.serialization.Serializable

/**
 * DTOs de serialisation (Tache 8.5) — separes des modeles de domaine
 * (qui restent purs Kotlin sans annotation de framework, Blueprint
 * §4.6/§12.5) plutot que d'annoter `Bookmark`/`ReadingState` etc.
 * directement avec `@Serializable`.
 */
@Serializable
data class BackupPayload(
    val appVersion: String,
    val createdAt: Long,
    val bookmarks: List<BookmarkBackup>,
    val pronunciationRules: List<PronunciationRuleBackup>,
    val readingStates: List<ReadingStateBackup>,
    val readingSessions: List<ReadingSessionBackup>,
    // Lot 9 — thèmes personnalisés, absents des exports antérieurs
    // (défaut vide : un import d'une sauvegarde pré-lot 9 ne perd rien
    // qu'elle ne contenait déjà pas).
    val customThemes: List<CustomThemeBackup> = emptyList(),
    // Lot 11, tâche 11.1 — absentes des exports antérieurs à ce lot
    // (BackupManager n'appelait pas AnnotationRepository, défaut hérité
    // du lot 6). Défaut vide : un import d'une sauvegarde pré-lot 11 ne
    // perd rien qu'elle ne contenait déjà pas.
    val annotations: List<AnnotationBackup> = emptyList(),
    // Audit UX D57/D58 — identité des livres d'une installation à l'autre :
    // l'identifiant d'un livre est tiré au hasard à chaque import, seule
    // l'empreinte de son fichier est commune. Absente des sauvegardes
    // antérieures : on retombe alors sur l'identifiant (même installation).
    val publications: List<PublicationKeyBackup> = emptyList(),
    // Audit UX D61 — suppressions de signets et d'annotations, pour que la synchronisation les
    // propage. Absentes des sauvegardes antérieures (défaut vide : rien n'est supprimé à tort).
    val deletions: List<TombstoneBackup> = emptyList(),
    // Notes libres, absentes des sauvegardes antérieures (défaut vide).
    val freeNotes: List<FreeNoteBackup> = emptyList(),
    // Carnet de vocabulaire, absent des sauvegardes antérieures (défaut vide).
    val vocabulary: List<VocabularyWordBackup> = emptyList(),
)

/** Suppression d'un signet, d'une annotation, d'une note libre ou d'un mot du carnet ([TombstoneKind]), et quand. */
@Serializable
data class TombstoneBackup(
    val id: String,
    val kind: String,
    val deletedAt: Long,
)

/**
 * Identifiant d'un livre sur l'appareil qui a produit la sauvegarde, l'empreinte de son fichier,
 * et ses métadonnées éditables (titre, auteurs, date de dernière édition) — la date arbitre leur
 * propagation entre appareils. Absents des sauvegardes antérieures : la métadonnée est alors
 * `null` et n'est jamais appliquée. Les étiquettes ont leur propre date : éditer le titre sur un
 * appareil et les étiquettes sur l'autre ne fait rien perdre ; les genres choisis aussi.
 */
@Serializable
data class PublicationKeyBackup(
    val id: String,
    val fileHash: String,
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val metadataUpdatedAt: Long? = null,
    val tags: List<String> = emptyList(),
    val tagsUpdatedAt: Long? = null,
    /** Noms des genres choisis ; `null` avec une date = retour aux genres déduits. */
    val chosenGenres: List<String>? = null,
    val genresUpdatedAt: Long? = null,
)

@Serializable
data class LocatorBackup(
    val resourceHref: String,
    val chapterIndex: Int,
    val paragraphIndex: Int? = null,
    val charOffset: Int,
    // Contexte textuel de la position (ADR-027) : une position venue d'un autre appareil
    // reste ré-ancrable. Absent des sauvegardes antérieures.
    val textBefore: String? = null,
    val textAfter: String? = null,
    val pageOffsetY: Float? = null,
)

@Serializable
data class BookmarkBackup(
    val id: String,
    val publicationId: String,
    val locator: LocatorBackup,
    val title: String? = null,
    val note: String? = null,
    val createdAt: Long,
    // Absent des sauvegardes antérieures : 0 = jamais modifié depuis sa création.
    val updatedAt: Long = 0,
)

@Serializable
data class PronunciationRuleBackup(
    val id: String,
    val originalText: String,
    val replacementText: String,
    val isRegex: Boolean = false,
    val isEnabled: Boolean = true,
    val wholeWord: Boolean = false,
    val label: String? = null,
)

@Serializable
data class ReadingStateBackup(
    val publicationId: String,
    val locator: LocatorBackup,
    val lastReadAt: Long,
    val voiceProfileId: String? = null,
    val overrideTheme: String? = null,
    val overrideFontSize: Int? = null,
)

@Serializable
data class CustomThemeBackup(
    val id: String,
    val displayName: String,
    val backgroundColorHex: String,
    val textColorHex: String,
    val accentColorHex: String,
    val highlightColorHex: String,
    val fontFamily: String,
)

@Serializable
data class AnnotationBackup(
    val id: String,
    val publicationId: String,
    val startLocator: LocatorBackup,
    val endLocator: LocatorBackup,
    val color: String,
    val kind: String = "HIGHLIGHT",
    val content: String? = null,
    val excerpt: String? = null,
    val isPinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Note libre ; [publicationId] désigne le livre sur l'appareil d'origine, `null` si la note est indépendante. */
@Serializable
data class FreeNoteBackup(
    val id: String,
    val title: String? = null,
    val content: String = "",
    val publicationId: String? = null,
    val color: String? = null,
    val isPinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val citations: List<FreeNoteCitationBackup> = emptyList(),
)

/** Mot du carnet et ses révisions ; [publicationId] désigne le livre sur l'appareil d'origine. */
@Serializable
data class VocabularyWordBackup(
    val headword: String,
    val definition: String,
    val sentence: String? = null,
    val bookTitle: String? = null,
    val publicationId: String? = null,
    val locator: LocatorBackup? = null,
    val lookedUpAt: Long,
    val reviewStreak: Int = 0,
    val nextReviewAt: Long = 0L,
)

@Serializable
data class FreeNoteCitationBackup(
    val id: String,
    val annotationId: String,
    val publicationId: String,
    val publicationTitle: String? = null,
    val excerpt: String,
    val locator: LocatorBackup,
)

@Serializable
data class ReadingSessionBackup(
    val id: String,
    val publicationId: String,
    val startedAt: Long,
    val endedAt: Long?,
    val mode: String,
    val sentencesRead: Int = 0,
    val wordsRead: Int = 0,
    val visualDurationMs: Long = 0,
    val ttsDurationMs: Long = 0,
    // Absent des sauvegardes d'avant D29 : voir toDomain.
    val visualWordsRead: Int = 0,
    // Compatibilité ascendante (Lot 22, tâche 13) : les exports antérieurs ne
    // portaient que `durationMs` (total calculé), sans distinguer visuel/TTS.
    // Conservé en lecture pour ne rien perdre d'une sauvegarde préexistante.
    val durationMs: Long = 0,
)

fun Locator.toBackup(): LocatorBackup =
    LocatorBackup(
        resourceHref = resourceHref,
        chapterIndex = chapterIndex,
        paragraphIndex = paragraphIndex,
        charOffset = charOffset,
        textBefore = text?.before,
        textAfter = text?.after,
        pageOffsetY = pageOffsetY,
    )
fun LocatorBackup.toDomain(): Locator = Locator(
    resourceHref, chapterIndex, paragraphIndex, charOffset,
    pageOffsetY = pageOffsetY,
    text = if (textBefore != null && textAfter != null) LocatorText(textBefore, textAfter) else null,
)

fun Bookmark.toBackup(): BookmarkBackup = BookmarkBackup(id, publicationId, locator.toBackup(), title, note, createdAt, updatedAt)
fun BookmarkBackup.toDomain(): Bookmark =
    Bookmark(id, publicationId, locator.toDomain(), title, note, createdAt = createdAt, updatedAt = if (updatedAt == 0L) createdAt else updatedAt)

fun VocabularyWord.toBackup(): VocabularyWordBackup = VocabularyWordBackup(
    headword, definition, sentence, bookTitle, publicationId, locator?.toBackup(), lookedUpAt, review.streak, review.nextAt,
)
fun VocabularyWordBackup.toDomain(): VocabularyWord = VocabularyWord(
    headword, definition, sentence, bookTitle, publicationId, locator?.toDomain(), lookedUpAt, VocabularyReview(reviewStreak, nextReviewAt),
)

fun SyncTombstone.toBackup(): TombstoneBackup = TombstoneBackup(id, kind.name, deletedAt)
fun TombstoneBackup.toDomain(): SyncTombstone? =
    runCatching { TombstoneKind.valueOf(kind) }.getOrNull()?.let { SyncTombstone(id, it, deletedAt) }

fun PronunciationRule.toBackup(): PronunciationRuleBackup =
    PronunciationRuleBackup(id, originalText, replacementText, isRegex, isEnabled, wholeWord, label)
fun PronunciationRuleBackup.toDomain(): PronunciationRule =
    PronunciationRule(id, originalText, replacementText, isRegex, isEnabled, wholeWord, label)

fun ReadingState.toBackup(): ReadingStateBackup = ReadingStateBackup(
    publicationId, locator.toBackup(), lastReadAt, voiceProfileId,
    // Lot 9 — id de thème (String), plus un enum.
    overrides?.theme, overrides?.fontSize,
)
fun ReadingStateBackup.toDomain(): ReadingState = ReadingState(
    publicationId, locator.toDomain(), lastReadAt, voiceProfileId,
    if (overrideTheme != null || overrideFontSize != null) {
        ReadingOverrides(overrideTheme, overrideFontSize)
    } else {
        null
    },
)

fun ReadingTheme.toBackup(): CustomThemeBackup = CustomThemeBackup(
    id, displayName, backgroundColorHex, textColorHex, accentColorHex, highlightColorHex, fontFamily.name,
)
fun CustomThemeBackup.toDomain(): ReadingTheme = ReadingTheme(
    id = id, displayName = displayName, isBuiltIn = false,
    backgroundColorHex = backgroundColorHex, textColorHex = textColorHex,
    accentColorHex = accentColorHex, highlightColorHex = highlightColorHex,
    fontFamily = FontFamily.valueOf(fontFamily),
)

fun Annotation.toBackup(): AnnotationBackup = AnnotationBackup(
    id, publicationId, startLocator.toBackup(), endLocator.toBackup(),
    color.toHex(), kind.name, content, excerpt, isPinned, createdAt, updatedAt,
)
fun AnnotationBackup.toDomain(): Annotation = Annotation(
    id = id, publicationId = publicationId,
    startLocator = startLocator.toDomain(), endLocator = endLocator.toDomain(),
    // Lot 23, décision 7 — `AnnotationColor.parse` lit aussi bien un ancien
    // nom d'enum (sauvegarde antérieure à ce Lot) qu'un hex courant : une
    // sauvegarde plus ancienne reste restaurable sans erreur.
    color = AnnotationColor.parse(color), kind = AnnotationKind.valueOf(kind), content = content, excerpt = excerpt,
    isPinned = isPinned, createdAt = createdAt, updatedAt = updatedAt,
)

fun ReadingSession.toBackup(): ReadingSessionBackup =
    ReadingSessionBackup(
        id = id, publicationId = publicationId, startedAt = startedAt, endedAt = endedAt,
        mode = mode.name, sentencesRead = sentencesRead, wordsRead = wordsRead,
        visualDurationMs = visualDurationMs, ttsDurationMs = ttsDurationMs, durationMs = durationMs,
        visualWordsRead = visualWordsRead,
    )
fun ReadingSessionBackup.toDomain(): ReadingSession = ReadingSession(
    id = id, publicationId = publicationId, startedAt = startedAt, endedAt = endedAt,
    mode = ReadingMode.valueOf(mode), sentencesRead = sentencesRead,
    wordsRead = wordsRead,
    // Un export antérieur (avant la tâche 13) ne portait que `durationMs` :
    // le reporter en visuel évite de perdre la durée des sessions existantes.
    visualDurationMs = if (visualDurationMs == 0L && ttsDurationMs == 0L && durationMs > 0) durationMs else visualDurationMs,
    ttsDurationMs = ttsDurationMs,
    // Une sauvegarde d'avant la séparation n'a pas ce champ : un fragment sans narration était lu à l'écran.
    visualWordsRead = if (visualWordsRead == 0 && ttsDurationMs == 0L) wordsRead else visualWordsRead.coerceAtMost(wordsRead),
)

fun FreeNote.toBackup(): FreeNoteBackup = FreeNoteBackup(
    id = id,
    title = title,
    content = content,
    publicationId = publicationId,
    color = color?.toHex(),
    isPinned = isPinned,
    createdAt = createdAt,
    updatedAt = updatedAt,
    citations = citations.map { it.toBackup() },
)
fun FreeNoteBackup.toDomain(): FreeNote = FreeNote(
    id = id, title = title, content = content, publicationId = publicationId,
    citations = citations.map { it.toDomain() },
    color = color?.let { AnnotationColor.parse(it) }, isPinned = isPinned,
    createdAt = createdAt, updatedAt = updatedAt,
)

fun FreeNoteCitation.toBackup(): FreeNoteCitationBackup = FreeNoteCitationBackup(
    id = id,
    annotationId = annotationId,
    publicationId = publicationId,
    publicationTitle = publicationTitle,
    excerpt = excerpt,
    locator = locator.toBackup(),
)

fun FreeNoteCitationBackup.toDomain(): FreeNoteCitation = FreeNoteCitation(
    id = id,
    annotationId = annotationId,
    publicationId = publicationId,
    publicationTitle = publicationTitle,
    excerpt = excerpt,
    locator = locator.toDomain(),
)
