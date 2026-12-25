package com.inktone.core.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.inktone.core.designsystem.InkToneSegmentedControl
import com.inktone.core.designsystem.InkToneSpacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Partage d'un passage : aperçu des cartes en image, avec leur fond et la note au choix, ou
 * le texte seul ([shareText]). L'aperçu montre les images mêmes qui partent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuoteShareSheet(
    content: QuoteCardContent,
    shareText: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var style by remember { mutableStateOf(lastQuoteCardStyle(context)) }
    val hasNote = !content.note.isNullOrBlank()
    // Éteinte par défaut : une note est souvent écrite pour soi.
    var includeNote by rememberSaveable { mutableStateOf(false) }
    var cards by remember { mutableStateOf<QuoteCards?>(null) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(content, style, includeNote) {
        cards = withContext(Dispatchers.Default) { renderQuoteCards(context, content, style, includeNote) }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = InkToneSpacing.xl)
                .padding(bottom = InkToneSpacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(R.string.passage_share),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(InkToneSpacing.md))
            QuotePreview(cards)
            Spacer(Modifier.height(InkToneSpacing.md))
            InkToneSegmentedControl(
                options = QuoteCardStyle.entries,
                selected = style,
                onSelect = {
                    style = it
                    rememberQuoteCardStyle(context, it)
                },
                optionLabel = { stringResource(it.label) },
                modifier = Modifier.fillMaxWidth(),
            )
            if (hasNote) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(value = includeNote, role = Role.Switch, onValueChange = { includeNote = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.quote_card_include_note),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = includeNote, onCheckedChange = null)
                }
            }
            Spacer(Modifier.height(InkToneSpacing.lg))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.sm)) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        context.shareText(shareText)
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.quote_card_share_text)) }
                Button(
                    onClick = {
                        val images = cards?.pages ?: return@Button
                        scope.launch {
                            shareImages(context, images)
                            onDismiss()
                        }
                    },
                    enabled = cards != null,
                    modifier = Modifier.weight(1f),
                ) {
                    val count = cards?.pages?.size ?: 1
                    Text(
                        if (count == 1) {
                            stringResource(R.string.quote_card_share_image)
                        } else {
                            pluralStringResource(R.plurals.quote_card_share_images, count, count)
                        },
                    )
                }
            }
            // Android 10 et plus : écrire dans la galerie n'y demande aucune permission.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                TextButton(
                    onClick = {
                        val images = cards?.pages ?: return@TextButton
                        saving = true
                        scope.launch {
                            val saved = withContext(Dispatchers.IO) { saveToGallery(context, images) }
                            saving = false
                            val message = if (saved != null) R.string.quote_card_saved else R.string.export_failed
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = cards != null && !saving,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.quote_card_save)) }
            }
        }
    }
}

/** La carte, ou les cartes à faire défiler d'un balayage, entières quelle que soit leur hauteur. */
@Composable
private fun QuotePreview(cards: QuoteCards?) {
    // Hauteur fixe : les boutons ne bougent pas quand la carte s'allonge ou que le rendu arrive.
    val previewModifier = Modifier.fillMaxWidth().height(PREVIEW_HEIGHT)
    if (cards == null) {
        Box(previewModifier, contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .aspectRatio(QUOTE_CARD_WIDTH.toFloat() / QUOTE_CARD_HEIGHT, matchHeightConstraintsFirst = true)
                    .clip(MaterialTheme.shapes.medium)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        }
        return
    }
    val pager = rememberPagerState { cards.pages.size }
    HorizontalPager(state = pager, modifier = previewModifier, pageSpacing = InkToneSpacing.md) { page ->
        // Le nombre de cartes change avec la note : l'ancienne page peut ne plus exister.
        cards.pages.getOrNull(page)?.let { image ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Image(
                bitmap = image.asImageBitmap(),
                contentDescription = if (cards.pages.size > 1) {
                    stringResource(R.string.quote_card_preview_page, page + 1, cards.pages.size)
                } else {
                    stringResource(R.string.quote_card_preview)
                },
                modifier = Modifier
                    .aspectRatio(image.width.toFloat() / image.height, matchHeightConstraintsFirst = true)
                    .clip(MaterialTheme.shapes.medium),
            ) }
        }
    }
    if (cards.pages.size > 1) {
        Text(
            if (cards.truncated) {
                stringResource(R.string.quote_card_truncated, cards.pages.size)
            } else {
                stringResource(R.string.quote_card_pages, pager.currentPage + 1, cards.pages.size)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = InkToneSpacing.sm),
        )
    }
}

private val QuoteCardStyle.label: Int
    get() = when (this) {
        QuoteCardStyle.LIGHT -> R.string.quote_card_style_light
        QuoteCardStyle.SEPIA -> R.string.quote_card_style_sepia
        QuoteCardStyle.DARK -> R.string.quote_card_style_dark
    }

private suspend fun shareImages(context: Context, images: List<Bitmap>) {
    val uris = try {
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Chaque partage remplace le précédent.
            dir.listFiles { file -> file.name.startsWith(QUOTE_FILE_PREFIX) }?.forEach { it.delete() }
            // Nom changeant : une app qui garde en cache le fichier par son nom montrerait l'ancienne carte.
            val stamp = System.currentTimeMillis()
            images.mapIndexed { index, image ->
                val file = File(dir, "$QUOTE_FILE_PREFIX$stamp-${index + 1}.png")
                file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            }
        }
    } catch (e: IOException) {
        Toast.makeText(context, R.string.export_failed, Toast.LENGTH_LONG).show()
        return
    }
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.single())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    send.type = "image/png"
    // Le sélecteur ne transmet le droit de lecture que pour les URI portées par le ClipData.
    send.clipData = ClipData.newRawUri(null, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, null))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.export_no_app, Toast.LENGTH_LONG).show()
    }
}

private val PREVIEW_HEIGHT = 360.dp

private const val QUOTE_FILE_PREFIX = "citation-"

// Choix purement visuel, propre à cet appareil : il n'entre ni dans les préférences synchronisées ni dans la sauvegarde.
private const val QUOTE_PREFS = "quote_card"
private const val QUOTE_STYLE_KEY = "style"

private fun lastQuoteCardStyle(context: Context): QuoteCardStyle {
    val name = context.getSharedPreferences(QUOTE_PREFS, Context.MODE_PRIVATE).getString(QUOTE_STYLE_KEY, null)
    return QuoteCardStyle.entries.firstOrNull { it.name == name } ?: QuoteCardStyle.LIGHT
}

private fun rememberQuoteCardStyle(context: Context, style: QuoteCardStyle) {
    context.getSharedPreferences(QUOTE_PREFS, Context.MODE_PRIVATE).edit().putString(QUOTE_STYLE_KEY, style.name).apply()
}
