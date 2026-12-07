package com.inktone.feature.player

import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.RectangleShape
import com.inktone.core.designsystem.InkToneSpacing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.ImageRequest
import java.io.File
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.inktone.core.designsystem.Motion
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import com.inktone.core.designsystem.NarrationPlayButton
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.designsystem.reducedMotionDuration
import com.inktone.domain.service.PlaybackSessionState

/**
 * Barre de lecture persistante affichée sous le contenu de tous les écrans
 * hors Lecteur (P2, plan polissage Pareto).
 *
 * Depuis le palier P1-d, quitter le Lecteur ne coupe plus la narration : sans
 * cette barre, la voix continuerait sans qu'aucun contrôle ne soit visible
 * dans l'application — il faudrait sortir vers le volet de notifications pour
 * la mettre en pause. Elle rend visible ce que la session sait déjà, et
 * n'introduit aucun second état (K3).
 *
 * Un appui sur la barre ramène au Lecteur, sur le livre réellement narré
 * (`PlaybackMetadata.publicationId`) — jamais sur le dernier livre ouvert, qui
 * peut être un autre.
 */
@Composable
fun MiniPlayerBar(
    onOpenReader: (publicationId: String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Vrai sur l'écran Lecture, seul à montrer le livre en cours avec son
     * bouton « Écouter ». C'est l'appelant qui le sait (`InkToneNavHost`
     * connaît la destination) ; ce composable ne devine pas où il est affiché.
     */
    isCurrentBookShown: Boolean = false,
    /** Forme de la barre : arrondie quand elle flotte au-dessus de la barre d'onglets. */
    shape: Shape = RectangleShape,
    viewModel: MiniPlayerViewModel = hiltViewModel(),
) {
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val metadata by viewModel.metadata.collectAsStateWithLifecycle()
    val resumePublicationId by viewModel.resumePublicationId.collectAsStateWithLifecycle()

    MiniPlayerContent(
        state = MiniPlayerUiState(
            sessionState = sessionState,
            isPlaying = isPlaying,
            title = metadata.title,
            author = metadata.author,
            coverUri = metadata.coverUri,
            publicationId = metadata.publicationId,
            // Doublon seulement si les deux conditions tiennent : le livre en
            // cours est à l'écran ET c'est le livre narré.
            isRedundantWithCurrentBook = isCurrentBookShown &&
                metadata.publicationId != null &&
                metadata.publicationId == resumePublicationId,
        ),
        onIntent = viewModel::onIntent,
        onOpenReader = onOpenReader,
        modifier = modifier,
        shape = shape,
    )
}

/**
 * Contenu sans état du mini-lecteur — séparé de [MiniPlayerBar] sur le modèle
 * établi ailleurs dans le dépôt, pour que le comportement (visibilité,
 * libellés, commandes émises) soit testable sans graphe Hilt ni session réelle.
 */
@Composable
internal fun MiniPlayerContent(
    state: MiniPlayerUiState,
    onIntent: (MiniPlayerIntent) -> Unit,
    onOpenReader: (publicationId: String) -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
) {
    val sessionState = state.sessionState
    val isPlaying = state.isPlaying
    val isVisible = state.isVisible
    // P5 — durée du système de design plutôt qu'une valeur locale ; le
    // mouvement réduit reste appliqué, désormais par construction.
    val spec = Motion.tween<Float>()
    val slideSpec = Motion.tween<androidx.compose.ui.unit.IntOffset>()

    AnimatedVisibility(
        visible = isVisible,
        enter = slideInVertically(slideSpec) { it } + fadeIn(spec),
        exit = slideOutVertically(slideSpec) { it } + fadeOut(spec),
        modifier = modifier,
    ) {
        Surface(
            shape = shape,
            tonalElevation = 3.dp,
            shadowElevation = 3.dp,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    // Edge-to-edge : cette barre est le dernier élément de la
                    // colonne racine, hors de tout `Scaffold` — rien ne lui
                    // applique l'inset du bas. Sans ce padding, ses commandes
                    // passeraient sous la barre de navigation système. Il est
                    // posé sur le contenu et non sur la `Surface`, pour que le
                    // fond, lui, continue de peindre jusqu'au bord.
                    .navigationBarsPadding()
                    .clickable(enabled = state.publicationId != null) {
                        state.publicationId?.let(onOpenReader)
                    }
                    .padding(start = InkToneSpacing.lg, end = InkToneSpacing.xs, top = InkToneSpacing.sm, bottom = InkToneSpacing.sm),
            ) {
                if (!state.coverUri.isNullOrBlank()) {
                    MiniCoverThumbnail(coverUri = state.coverUri)
                    Spacer(Modifier.width(InkToneSpacing.md))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.title.orEmpty(),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val subtitle = state.author
                        ?: stringResource(if (sessionState == PlaybackSessionState.PAUSED) R.string.player_paused else R.string.player_narrating)
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { onIntent(MiniPlayerIntent.PreviousSentence) }) {
                    AppIcon(AppSymbol.SentencePrevious, contentDescription = stringResource(DesignR.string.common_previous_sentence))
                }
                NarrationPlayButton(
                    isPlaying = isPlaying,
                    onClick = { onIntent(MiniPlayerIntent.PlayPause) },
                    containerColor = Color.Transparent,
                    contentColor = LocalContentColor.current,
                    size = 48.dp,
                    shape = CircleShape,
                )
                IconButton(onClick = { onIntent(MiniPlayerIntent.NextSentence) }) {
                    AppIcon(AppSymbol.SentenceNext, contentDescription = stringResource(DesignR.string.common_next_sentence))
                }
                IconButton(onClick = { onIntent(MiniPlayerIntent.Stop) }) {
                    AppIcon(AppSymbol.Close, contentDescription = stringResource(DesignR.string.common_stop_narration))
                }
            }
        }
    }
}

@Composable
private fun MiniCoverThumbnail(coverUri: String) {
    val context = LocalContext.current
    val model = androidx.compose.runtime.remember(coverUri) {
        if (coverUri.startsWith("content://")) Uri.parse(coverUri) else File(coverUri)
    }
    var loadFailed by androidx.compose.runtime.remember(model) { androidx.compose.runtime.mutableStateOf(false) }
    if (loadFailed) return
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 48.dp)
            .clip(shape)
            .border(BorderStroke(0.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)), shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(model)
                .crossfade(reducedMotionDuration(Motion.DURATION_FAST_MS))
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onState = { if (it is AsyncImagePainter.State.Error) loadFailed = true },
        )
    }
}
