package com.inktone.feature.settings

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.domain.model.VocabularyWord
import com.inktone.core.designsystem.R as DesignR

/** Mots cherchés pendant la lecture. Titre porté par la barre (InkToneNavHost). */
@Composable
fun VocabularyScreen(
    /** Ouvre le livre à l'endroit où le mot a été cherché. */
    onNavigateToReader: (publicationId: String, resourceHref: String, chapterIndex: Int, charOffset: Int) -> Unit,
    viewModel: VocabularyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    state.session?.let { session ->
        VocabularyReviewContent(session, viewModel::onIntent)
        return
    }
    VocabularyContent(
        words = state.words,
        dueCount = state.dueCount,
        onReview = { viewModel.onIntent(VocabularyIntent.StartReview) },
        onOpenWord = { word ->
            val publicationId = word.publicationId
            val locator = word.locator
            if (publicationId != null && locator != null) {
                onNavigateToReader(publicationId, locator.resourceHref, locator.chapterIndex, locator.charOffset)
            }
        },
        onDelete = { viewModel.onIntent(VocabularyIntent.RequestDelete(it)) },
        onShare = { words ->
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vocabularyAsText(words))
            context.startActivity(Intent.createChooser(send, null))
        },
    )
    state.pendingDelete?.let { headword ->
        AlertDialog(
            onDismissRequest = { viewModel.onIntent(VocabularyIntent.CancelDelete) },
            title = { Text(stringResource(R.string.vocabulary_delete_title, headword)) },
            text = { Text(stringResource(R.string.vocabulary_delete_message)) },
            confirmButton = {
                TextButton(onClick = { viewModel.onIntent(VocabularyIntent.ConfirmDelete) }) {
                    Text(stringResource(R.string.vocabulary_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onIntent(VocabularyIntent.CancelDelete) }) { Text(stringResource(DesignR.string.common_cancel)) }
            },
        )
    }
}

@Composable
internal fun VocabularyContent(
    words: List<VocabularyWord>?,
    dueCount: Int,
    onReview: () -> Unit,
    onOpenWord: (VocabularyWord) -> Unit,
    onDelete: (String) -> Unit,
    onShare: (List<VocabularyWord>) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = InkToneSpacing.lg,
            end = InkToneSpacing.lg,
            bottom = LocalBottomBarInset.current + InkToneSpacing.lg,
        ),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
    ) {
        if (words == null) return@LazyColumn
        if (words.isEmpty()) {
            item {
                Text(
                    stringResource(R.string.vocabulary_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = InkToneSpacing.xs),
                )
            }
            return@LazyColumn
        }
        if (dueCount > 0) {
            item(key = REVIEW_BUTTON_KEY) {
                Button(onClick = onReview, modifier = Modifier.fillMaxWidth()) {
                    Text(pluralStringResource(R.plurals.vocabulary_review_start, dueCount, dueCount))
                }
            }
        }
        items(words, key = { it.headword }) { word ->
            WordCard(word, onOpen = { onOpenWord(word) }, onDelete = { onDelete(word.headword) }, modifier = Modifier.animateItem())
        }
        item {
            OutlinedButton(onClick = { onShare(words) }, modifier = Modifier.fillMaxWidth()) {
                AppIcon(AppSymbol.Share, contentDescription = null, modifier = Modifier.padding(end = InkToneSpacing.sm))
                Text(stringResource(R.string.vocabulary_share))
            }
        }
    }
}

/** Contient une espace en tête, qu'aucun mot-vedette ne porte. */
private const val REVIEW_BUTTON_KEY = " review"

@Composable
private fun WordCard(word: VocabularyWord, onOpen: () -> Unit, onDelete: () -> Unit, modifier: Modifier = Modifier) {
    val canOpen = word.publicationId != null && word.locator != null
    InkToneCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .then(if (canOpen) Modifier.clickable(onClickLabel = stringResource(R.string.vocabulary_open_book), onClick = onOpen) else Modifier)
                .padding(start = InkToneSpacing.lg, top = InkToneSpacing.sm, bottom = InkToneSpacing.md, end = InkToneSpacing.xs),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f).padding(top = InkToneSpacing.xs), verticalArrangement = Arrangement.spacedBy(InkToneSpacing.xs)) {
                Text(word.headword, style = MaterialTheme.typography.titleMedium)
                if (word.definition.isNotEmpty()) Text(word.definition, style = MaterialTheme.typography.bodyMedium)
                word.sentence?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                word.bookTitle?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = onDelete) {
                AppIcon(AppSymbol.Delete, contentDescription = stringResource(R.string.vocabulary_delete, word.headword))
            }
        }
    }
}
