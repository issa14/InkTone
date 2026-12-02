package com.inktone.feature.reader

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/**
 * « Aller à une page » d'un PDF (audit UX B4, lot PDF premium 3.5) : une bande de
 * vignettes centrée sur la page courante, un curseur pour la parcourir vite, et le
 * numéro à saisir. [onGo] reçoit l'index (0 pour la première page).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GoToPageSheet(
    currentPageIndex: Int,
    pageCount: Int,
    pageSize: suspend (pageIndex: Int) -> FixedPageSize?,
    renderRegion: suspend (pageIndex: Int, region: FixedPageRegion, target: ByteBuffer) -> Boolean,
    pageColors: (pageIndex: Int) -> PdfPageColors,
    accentColor: androidx.compose.ui.graphics.Color,
    onGo: (pageIndex: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val thumbnailWidthPx = with(LocalDensity.current) { THUMBNAIL_WIDTH.roundToPx() }
    val currentPageSize by rememberUpdatedState(pageSize)
    val currentRenderRegion by rememberUpdatedState(renderRegion)
    val thumbnails = remember {
        PageThumbnails(thumbnailWidthPx, { currentPageSize(it) }, { page, region, target -> currentRenderRegion(page, region, target) })
    }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentPageIndex - CENTERING_OFFSET).coerceAtLeast(0),
    )
    // Page visée par le curseur ; la bande la suit.
    var sliderPage by remember { mutableFloatStateOf(currentPageIndex.toFloat()) }
    var input by remember { mutableStateOf((currentPageIndex + 1).toString()) }
    val typedPage = parsePageInput(input, pageCount)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(modifier = Modifier.padding(bottom = InkToneSpacing.xl)) {
            Text(
                "Aller à une page",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = InkToneSpacing.xl),
            )
            Spacer(Modifier.height(InkToneSpacing.lg))
            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = InkToneSpacing.xl),
                horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.md),
            ) {
                items(pageCount) { pageIndex ->
                    PageThumbnail(
                        pageIndex = pageIndex,
                        isCurrent = pageIndex == currentPageIndex,
                        thumbnails = thumbnails,
                        colors = pageColors(pageIndex),
                        accentColor = accentColor,
                        onClick = { onGo(pageIndex) },
                    )
                }
            }
            Spacer(Modifier.height(InkToneSpacing.lg))
            if (pageCount > 1) {
                Text(
                    "Page ${sliderPage.roundToInt() + 1} sur $pageCount",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = InkToneSpacing.xl),
                )
                Slider(
                    value = sliderPage,
                    onValueChange = { sliderPage = it },
                    valueRange = 0f..(pageCount - 1).toFloat(),
                    modifier = Modifier.padding(horizontal = InkToneSpacing.xl),
                )
                LaunchedEffect(sliderPage.roundToInt()) {
                    listState.scrollToItem((sliderPage.roundToInt() - CENTERING_OFFSET).coerceAtLeast(0))
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = InkToneSpacing.xl),
            ) {
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = input,
                    onValueChange = { input = it.filter(Char::isDigit).take(6) },
                    singleLine = true,
                    isError = input.isNotEmpty() && typedPage == null,
                    label = { Text("Numéro de page") },
                    supportingText = { Text("Entre 1 et $pageCount") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { typedPage?.let(onGo) }),
                    modifier = Modifier.weight(1f),
                )
                TextButton(enabled = typedPage != null, onClick = { typedPage?.let(onGo) }) { Text("Aller") }
            }
        }
    }
}

@Composable
private fun PageThumbnail(
    pageIndex: Int,
    isCurrent: Boolean,
    thumbnails: PageThumbnails,
    colors: PdfPageColors,
    accentColor: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    var image by remember(pageIndex) { mutableStateOf(thumbnails.cached(pageIndex)) }
    LaunchedEffect(pageIndex) {
        if (image == null) image = thumbnails.load(pageIndex)
    }
    val shape = RoundedCornerShape(4.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(THUMBNAIL_WIDTH)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Page ${pageIndex + 1}" },
    ) {
        // Cadre de hauteur fixe : une vignette qui arrive avec son vrai format ne
        // change pas la hauteur de la bande, donc ne redimensionne pas le panneau.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .width(THUMBNAIL_WIDTH)
                .height(THUMBNAIL_HEIGHT),
        ) {
            Box(
                modifier = Modifier
                    .aspectRatio(image?.let { it.width.toFloat() / it.height } ?: A4_ASPECT)
                    .clip(shape)
                    .background(colors.paper)
                    .then(if (isCurrent) Modifier.border(BorderStroke(2.dp, accentColor), shape) else Modifier),
            ) {
                image?.let {
                    Image(
                        bitmap = it,
                        contentDescription = null,
                        colorFilter = colors.filter,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Text(
            "${pageIndex + 1}",
            style = MaterialTheme.typography.labelSmall,
            color = if (isCurrent) accentColor else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = InkToneSpacing.xs),
        )
    }
}

/** Vignettes rendues à la demande, gardées tant que la bande peut y revenir. */
private class PageThumbnails(
    private val widthPx: Int,
    private val pageSize: suspend (Int) -> FixedPageSize?,
    private val renderRegion: suspend (Int, FixedPageRegion, ByteBuffer) -> Boolean,
) {
    private val cache = LruCache<Int, ImageBitmap>(MAX_THUMBNAILS)
    private val rendering = Mutex()
    private var buffer: ByteBuffer? = null

    fun cached(pageIndex: Int): ImageBitmap? = cache.get(pageIndex)

    suspend fun load(pageIndex: Int): ImageBitmap? = rendering.withLock {
        cache.get(pageIndex)?.let { return@withLock it }
        try {
            val size = pageSize(pageIndex) ?: return@withLock null
            val region = FixedPageRegion.wholePage(widthPx, (widthPx / size.aspect).roundToInt().coerceAtLeast(1))
            val target = (buffer?.takeIf { it.capacity() >= region.byteCount } ?: ByteBuffer.allocateDirect(region.byteCount))
                .also { buffer = it }
                .apply { clear() }
            if (!renderRegion(pageIndex, region, target)) return@withLock null
            withContext(Dispatchers.Default) {
                val bitmap = Bitmap.createBitmap(region.widthPx, region.heightPx, Bitmap.Config.ARGB_8888)
                target.rewind()
                bitmap.copyPixelsFromBuffer(target)
                bitmap.asImageBitmap()
            }.also { cache.put(pageIndex, it) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            null
        }
    }
}

/** Index de page (0 pour la première) d'un numéro saisi de 1 à [pageCount], `null` sinon. */
internal fun parsePageInput(input: String, pageCount: Int): Int? {
    val page = input.trim().toIntOrNull() ?: return null
    return if (page in 1..pageCount) page - 1 else null
}

private val THUMBNAIL_WIDTH = 64.dp

/** Hauteur d'une page A4 à cette largeur ; une page plus haute s'y inscrit, plus étroite. */
private val THUMBNAIL_HEIGHT = 90.dp

/** Pages laissées à gauche de la page visée, pour qu'elle tombe vers le milieu de la bande. */
private const val CENTERING_OFFSET = 2
private const val MAX_THUMBNAILS = 60
private const val A4_ASPECT = 210f / 297f
