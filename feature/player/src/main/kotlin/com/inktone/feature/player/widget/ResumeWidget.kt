package com.inktone.feature.player.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.domain.service.PlaybackSession
import com.inktone.domain.usecase.ObserveResumePublicationUseCase
import com.inktone.feature.player.R
import com.inktone.feature.player.system.AppShortcutActions
import com.inktone.feature.player.system.toggleFromOutside
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.R as UiR

/** Dépendances du widget, hors de portée de l'injection par constructeur (Glance l'instancie). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface ResumeWidgetEntryPoint {
    fun resumeWidgetSource(): ResumeWidgetSource
    fun playbackSession(): PlaybackSession
    fun observeResumePublication(): ObserveResumePublicationUseCase
}

private fun Context.widgetEntryPoint(): ResumeWidgetEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, ResumeWidgetEntryPoint::class.java)

/** Ce que dessine une version du widget : l'état et sa couverture déjà décodée. */
private data class WidgetContent(val state: ResumeWidgetState, val cover: Bitmap?)

/**
 * Widget d'écran d'accueil « Reprendre » : couverture, titre, chapitre ou auteur et bouton de
 * narration ; à partir de deux rangées, l'auteur et la progression en plus. Couleurs du fond
 * d'écran (Material You) par `GlanceTheme`. Un appui ouvre le livre, le bouton le fait écouter
 * sans ouvrir l'app.
 */
class ResumeWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Responsive(setOf(COMPACT, TALL))

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val source = context.widgetEntryPoint().resumeWidgetSource()
        val contents = source.state.mapLatest { WidgetContent(it, source.cover(it.book?.coverUri)) }
        val initial = contents.first()
        provideContent {
            val content by contents.collectAsState(initial)
            GlanceTheme {
                ResumeWidgetContent(content)
            }
        }
    }

    companion object {
        private val COMPACT = DpSize(180.dp, 40.dp)
        private val TALL = DpSize(180.dp, 100.dp)
    }

    @Composable
    private fun ResumeWidgetContent(content: WidgetContent) {
        val context = LocalContext.current
        val size = LocalSize.current
        val tall = size.height >= TALL.height
        val book = content.state.book
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .background(GlanceTheme.colors.widgetBackground)
                .widgetCorners()
                .padding(InkToneSpacing.md)
                .clickable(actionStartActivity(openAppIntent(context, resume = book != null))),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (book == null) {
                Column(modifier = GlanceModifier.defaultWeight()) {
                    Text(context.getString(R.string.widget_nothing_in_progress), style = titleStyle(), maxLines = 1)
                    Text(context.getString(R.string.widget_choose_book), style = secondaryStyle(), maxLines = 1)
                }
                return@Row
            }
            content.cover?.let { cover ->
                val coverHeight = (size.height - InkToneSpacing.md * 2).coerceIn(MIN_COVER_HEIGHT, MAX_COVER_HEIGHT)
                Image(
                    provider = ImageProvider(cover),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = GlanceModifier.size(coverHeight * 2 / 3, coverHeight).cornerRadius(COVER_RADIUS),
                )
                Spacer(GlanceModifier.width(InkToneSpacing.md))
            }
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(book.title, style = titleStyle(), maxLines = if (tall) 2 else 1)
                val status = when {
                    content.state.isPaused -> context.getString(R.string.player_paused)
                    else -> book.chapter
                }
                if (tall) {
                    book.author?.let { Text(it, style = secondaryStyle(), maxLines = 1) }
                    status?.let { Text(it, style = secondaryStyle(), maxLines = 1) }
                    book.progressPercent?.let { percent ->
                        Spacer(GlanceModifier.height(InkToneSpacing.sm))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LinearProgressIndicator(
                                progress = percent / 100f,
                                modifier = GlanceModifier.defaultWeight().height(PROGRESS_HEIGHT),
                                color = GlanceTheme.colors.primary,
                                backgroundColor = GlanceTheme.colors.secondaryContainer,
                            )
                            Spacer(GlanceModifier.width(InkToneSpacing.sm))
                            Text(context.getString(UiR.string.format_percent, percent), style = secondaryStyle(), maxLines = 1)
                        }
                    }
                } else {
                    (status ?: book.author)?.let { Text(it, style = secondaryStyle(), maxLines = 1) }
                }
            }
            Spacer(GlanceModifier.width(InkToneSpacing.sm))
            if (book.canBeNarrated) CircleIconButton(
                imageProvider = ImageProvider(
                    if (content.state.isPlaying) DesignR.drawable.ic_symbol_pause else DesignR.drawable.ic_symbol_play_filled,
                ),
                contentDescription = context.getString(
                    if (content.state.isPlaying) DesignR.string.common_pause else DesignR.string.common_listen,
                ),
                onClick = actionRunCallback<ToggleNarrationAction>(),
                backgroundColor = GlanceTheme.colors.primary,
                contentColor = GlanceTheme.colors.onPrimary,
            )
        }
    }

    @Composable
    private fun titleStyle() = TextStyle(
        color = GlanceTheme.colors.onSurface,
        fontSize = 15.sp,
        // Graisse moyenne par la famille système : Glance n'offre que gras ou normal.
        fontFamily = FontFamily("sans-serif-medium"),
    )

    @Composable
    private fun secondaryStyle() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp)
}

/** Le livre par le chemin du raccourci « Reprendre », ou l'app telle quelle sans livre. */
private fun openAppIntent(context: Context, resume: Boolean): Intent {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    return if (resume) intent.setAction(AppShortcutActions.RESUME_READING) else intent
}

/** Bouton du widget : lecture/pause de la narration, ou démarrage du livre de reprise. */
class ToggleNarrationAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val entryPoint = context.widgetEntryPoint()
        val resumeId = entryPoint.observeResumePublication()().first()?.id
        withContext(Dispatchers.Main) { entryPoint.playbackSession().toggleFromOutside(resumeId) }
    }
}

class ResumeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ResumeWidget()
}

/** Arrondi du système pour les widgets (Android 12+), celui des autres widgets de l'écran. */
private fun GlanceModifier.widgetCorners(): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        this
    }

private val COVER_RADIUS: Dp = 6.dp
private val MIN_COVER_HEIGHT: Dp = 36.dp
private val MAX_COVER_HEIGHT: Dp = 96.dp
private val PROGRESS_HEIGHT: Dp = 4.dp
