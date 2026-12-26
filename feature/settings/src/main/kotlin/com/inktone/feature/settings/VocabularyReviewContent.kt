package com.inktone.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.LocalBottomBarInset

/** Séance de révision : le mot et sa phrase d'abord, le sens à la demande, puis le verdict du lecteur. */
@Composable
internal fun VocabularyReviewContent(session: ReviewSession, onIntent: (VocabularyIntent) -> Unit) {
    BackHandler { onIntent(VocabularyIntent.CloseReview) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = InkToneSpacing.lg, end = InkToneSpacing.lg, bottom = LocalBottomBarInset.current + InkToneSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.lg),
    ) {
        val word = session.current
        if (word == null) {
            ReviewSummary(session, onClose = { onIntent(VocabularyIntent.CloseReview) })
            return@Column
        }
        LinearProgressIndicator(
            progress = { session.learnedCount.toFloat() / session.total },
            // Le compte écrit dessous dit la même chose.
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
        )
        Text(
            stringResource(R.string.vocabulary_review_progress, session.learnedCount, session.total),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InkToneCard(modifier = Modifier.fillMaxWidth().weight(1f)) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(InkToneSpacing.xl),
                verticalArrangement = Arrangement.spacedBy(InkToneSpacing.lg, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(word.headword, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                word.sentence?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyLarge,
                        fontStyle = FontStyle.Italic,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (session.isRevealed) {
                    Text(
                        word.definition,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
        if (session.isRevealed) {
            Row(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md)) {
                OutlinedButton(onClick = { onIntent(VocabularyIntent.Answer(remembered = false)) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.vocabulary_review_forgotten))
                }
                Button(onClick = { onIntent(VocabularyIntent.Answer(remembered = true)) }, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.vocabulary_review_known))
                }
            }
        } else {
            Button(onClick = { onIntent(VocabularyIntent.Reveal) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.vocabulary_review_reveal))
            }
        }
    }
}

@Composable
private fun ReviewSummary(session: ReviewSession, onClose: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(InkToneSpacing.lg), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.vocabulary_review_done), style = MaterialTheme.typography.headlineSmall)
        Text(
            pluralStringResource(R.plurals.vocabulary_review_result, session.total, session.rememberedCount, session.total),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.vocabulary_review_close)) }
    }
}
