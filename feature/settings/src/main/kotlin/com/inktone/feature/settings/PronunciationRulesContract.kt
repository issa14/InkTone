package com.inktone.feature.settings

import androidx.annotation.StringRes
import com.inktone.domain.model.PronunciationRuleProblem

/**
 * Message affiché sous le formulaire de saisie. `null` pour un texte
 * d'origine vide : le bouton désactivé suffit, un message rouge dès
 * l'ouverture du formulaire vide serait un reproche avant toute saisie.
 */
@StringRes
internal fun PronunciationRuleProblem.message(): Int? = when (this) {
    PronunciationRuleProblem.BLANK_ORIGINAL -> null
    PronunciationRuleProblem.INVALID_PATTERN -> R.string.pronunciation_invalid_pattern
    PronunciationRuleProblem.MATCHES_EMPTY_TEXT -> R.string.pronunciation_matches_empty
    PronunciationRuleProblem.INVALID_GROUP_REFERENCE -> R.string.pronunciation_invalid_group
}
