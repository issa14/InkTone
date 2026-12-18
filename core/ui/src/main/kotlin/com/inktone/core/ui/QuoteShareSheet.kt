package com.inktone.core.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
 * Partage d'un passage : aperçu de la carte en image, avec son fond et la note au choix, ou
 * le texte seul ([shareText], le partage d'avant). L'aperçu est l'image même qui part.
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
    var card by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(content, style, includeNote) {
        card = withContext(Dispatchers.Default) { renderQuoteCard(context, content, style, includeNote) }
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
            // Même format que l'image : rien ne saute quand le rendu arrive.
            val previewModifier = Modifier
                .fillMaxWidth(0.72f)
                .aspectRatio(QUOTE_CARD_WIDTH.toFloat() / QUOTE_CARD_HEIGHT)
                .clip(MaterialTheme.shapes.medium)
            val rendered = card
            if (rendered != null) {
                Image(
                    bitmap = rendered.asImageBitmap(),
                    contentDescription = stringResource(R.string.quote_card_preview),
                    modifier = previewModifier,
                )
            } else {
                Box(previewModifier.background(MaterialTheme.colorScheme.surfaceVariant))
            }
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
                        val image = card ?: return@Button
                        scope.launch {
                            shareImage(context, image)
                            onDismiss()
                        }
                    },
                    enabled = card != null,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.quote_card_share_image)) }
            }
        }
    }
}

private val QuoteCardStyle.label: Int
    get() = when (this) {
        QuoteCardStyle.LIGHT -> R.string.quote_card_style_light
        QuoteCardStyle.SEPIA -> R.string.quote_card_style_sepia
        QuoteCardStyle.DARK -> R.string.quote_card_style_dark
    }

private suspend fun shareImage(context: Context, image: Bitmap) {
    val uri = try {
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            // Un seul fichier gardé : chaque partage remplace le précédent.
            dir.listFiles { file -> file.name.startsWith(QUOTE_FILE_PREFIX) }?.forEach { it.delete() }
            // Nom changeant : une app qui garde en cache le fichier par son nom montrerait l'ancienne carte.
            val file = File(dir, "$QUOTE_FILE_PREFIX${System.currentTimeMillis()}.png")
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }
    } catch (e: IOException) {
        Toast.makeText(context, R.string.export_failed, Toast.LENGTH_LONG).show()
        return
    }
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(send, null))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, R.string.export_no_app, Toast.LENGTH_LONG).show()
    }
}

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
