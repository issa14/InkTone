package com.inktone.feature.onboarding

import android.media.MediaPlayer
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.integerArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneBrand
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.NarrativeAccentFamily
import com.inktone.core.designsystem.cardContainer

/**
 * Page de livre narrée par la voix naturelle, aux couleurs du surlignage du Lecteur : un vrai
 * extrait Siwis, aligné mot à mot hors de l'APK (audit UX 24). Le son ne part qu'après un appui.
 * Sans extrait pour la langue de l'app, la page reste figée sur un mot, sans commande de lecture.
 */
@Composable
internal fun NarrationDemo(accent: Color) {
    val colors = MaterialTheme.colorScheme
    val firstSentence = stringResource(R.string.onboarding_demo_read) +
        stringResource(R.string.onboarding_demo_word) +
        stringResource(R.string.onboarding_demo_next) +
        stringResource(R.string.onboarding_demo_rest)
    val text = firstSentence + stringResource(R.string.onboarding_demo_after)
    val words = remember(text) { wordRanges(text) }
    // Mot figé hors lecture : celui que les chaînes désignent, au cœur de la première phrase.
    val restingWord = wordRanges(stringResource(R.string.onboarding_demo_read)).size
    val starts = integerArrayResource(R.array.onboarding_demo_word_starts_ms)
    val timeline = remember(starts.contentHashCode()) {
        starts.takeIf { it.size == words.size }?.let(::NarrationDemoTimeline)
    }

    val context = LocalContext.current
    val player = remember(timeline) { timeline?.let { MediaPlayer.create(context, R.raw.onboarding_demo_fr) } }
    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableIntStateOf(-1) }
    DisposableEffect(player) {
        player?.setOnCompletionListener {
            isPlaying = false
            positionMs = -1
        }
        onDispose { player?.release() }
    }
    // Quitter l'app coupe le son : un extrait qui continue en arrière-plan surprendrait.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && isPlaying) {
                player?.pause()
                isPlaying = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(isPlaying) {
        while (isPlaying && player != null) {
            withFrameMillis { }
            positionMs = player.currentPosition
        }
    }

    val active = when {
        timeline == null || positionMs < 0 -> restingWord
        else -> timeline.activeWordAt(positionMs)
    }
    val inFirstSentence = active < 0 || words[active].first < firstSentence.length
    val sentence = if (inFirstSentence) 0 until firstSentence.length else (firstSentence.length + 1) until text.length
    val styled = buildAnnotatedString {
        append(text)
        words.forEachIndexed { index, range ->
            if (range.first !in sentence) return@forEachIndexed
            val style = when {
                index < active -> SpanStyle(color = colors.onSurfaceVariant.copy(alpha = 0.6f))
                index == active -> SpanStyle(color = accent, fontWeight = FontWeight.SemiBold) // texte du livre
                else -> null
            }
            style?.let { addStyle(it, range.first, range.last + 1) }
        }
    }
    val progress = when {
        player == null -> 0.38f
        positionMs < 0 -> 0f
        else -> (positionMs.toFloat() / player.duration).coerceIn(0f, 1f)
    }

    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val pill = accent.copy(alpha = 0.18f)
    val sentenceTint = if (isAppInDarkTheme()) accent.copy(alpha = 0.14f) else Color(0xFFEDE8FA)

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(colors.cardContainer)
            .border(1.dp, colors.outlineVariant.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
            .padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 14.dp),
    ) {
        Text(
            stringResource(R.string.onboarding_demo_chapter),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.2.sp),
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(InkToneSpacing.md))
        Text(
            styled,
            style = MaterialTheme.typography.bodyLarge.copy(fontFamily = NarrativeAccentFamily, fontSize = 16.sp, lineHeight = 26.sp),
            color = colors.onSurface,
            onTextLayout = { layout = it },
            modifier = Modifier.drawBehind {
                val l = layout ?: return@drawBehind
                // Phrase en cours : une bande arrondie par ligne, comme dans le Lecteur.
                val firstLine = l.getLineForOffset(sentence.first)
                val lastLine = l.getLineForOffset(sentence.last)
                for (line in firstLine..lastLine) {
                    val left = if (line == firstLine) l.getHorizontalPosition(sentence.first, true) else l.getLineLeft(line)
                    val right = if (line == lastLine) l.getHorizontalPosition(sentence.last + 1, true) else l.getLineRight(line)
                    drawRoundRect(
                        color = sentenceTint,
                        topLeft = Offset(left - 2.dp.toPx(), l.getLineTop(line)),
                        size = Size(right - left + 4.dp.toPx(), l.getLineBottom(line) - l.getLineTop(line)),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                }
                val word = words.getOrNull(active) ?: return@drawBehind
                if (l.getLineForOffset(word.first) != l.getLineForOffset(word.last)) return@drawBehind
                val box = l.getBoundingBox(word.first).copy(right = l.getBoundingBox(word.last).right)
                val pad = 3.dp.toPx()
                drawRoundRect(
                    color = pill,
                    topLeft = Offset(box.left - pad, box.top),
                    size = Size(box.width + 2 * pad, box.height),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                )
            },
        )
        if (player != null) {
            Spacer(Modifier.height(InkToneSpacing.md))
            Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outlineVariant.copy(alpha = 0.4f)))
            Spacer(Modifier.height(InkToneSpacing.xs))
            // Toute la ligne lance la lecture : avant le premier appui, « Écouter » invite à le faire.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(
                        role = Role.Button,
                        onClick = {
                            if (isPlaying) {
                                player.pause()
                            } else {
                                if (positionMs < 0) player.seekTo(0)
                                player.start()
                            }
                            isPlaying = !isPlaying
                        },
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val label = stringResource(if (isPlaying) R.string.onboarding_demo_pause else R.string.onboarding_demo_play)
                Box(
                    Modifier.size(36.dp).clip(CircleShape).background(InkToneBrand.violet).semantics { contentDescription = label },
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPlaying) {
                        // Deux barres pleines : le symbole Pause n'existe qu'en contour, illisible sur ce disque.
                        Row(horizontalArrangement = Arrangement.spacedBy(InkToneSpacing.xs)) {
                            repeat(2) { Box(Modifier.size(width = 3.5.dp, height = 13.dp).clip(CircleShape).background(Color.White)) }
                        }
                    } else {
                        AppIcon(AppSymbol.Play, contentDescription = null, tint = Color.White, selected = true, modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(Modifier.width(InkToneSpacing.md))
                if (positionMs < 0 && !isPlaying) {
                    Text(
                        stringResource(R.string.onboarding_demo_listen),
                        style = MaterialTheme.typography.titleSmall,
                        color = accent,
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                } else {
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(colors.surfaceVariant)) {
                        Box(Modifier.fillMaxWidth(progress).height(4.dp).clip(CircleShape).background(accent))
                    }
                }
            }
        }
    }
}
