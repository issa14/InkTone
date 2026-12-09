package com.inktone.core.designsystem

import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Bibliothèque vide, dans les onglets Lecture et Livres : même étagère et même
 * titre en serif que la dernière page de l'onboarding, pour que l'arrivée
 * prolonge l'accueil. Centré tant que tout tient, défilable au-delà.
 */
@Composable
fun InkToneFirstBookState(
    message: String,
    onImportClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Sans fichier à importer, la lectrice trouve des livres gratuits (audit UX 3). */
    onFindFreeBooks: (() -> Unit)? = null,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val minHeight = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = minHeight)
                .padding(horizontal = 40.dp, vertical = InkToneSpacing.xl),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BookShelfIllustration(width = 96.dp)
            Spacer(Modifier.height(28.dp))
            Text(
                stringResource(R.string.common_no_books_yet),
                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = NarrativeAccentFamily, fontWeight = FontWeight.SemiBold, fontSize = 24.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 300.dp),
            )
            Spacer(Modifier.height(28.dp))
            Button(onClick = onImportClick, modifier = Modifier.heightIn(min = 50.dp)) { Text(stringResource(R.string.common_import_book)) }
            onFindFreeBooks?.let { onClick ->
                Spacer(Modifier.height(InkToneSpacing.sm))
                TextButton(onClick = onClick, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.common_find_free_books))
                }
            }
        }
    }
}
