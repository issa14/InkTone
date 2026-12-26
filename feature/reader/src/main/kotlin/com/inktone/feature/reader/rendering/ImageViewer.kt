package com.inktone.feature.reader.rendering

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Precision
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.feature.reader.R

/** Ouvre une illustration du livre dans la visionneuse ; fourni par l'écran du Lecteur, absent ailleurs. */
val LocalImageViewer = staticCompositionLocalOf<((href: String, alt: String?) -> Unit)?> { null }

/**
 * Gestes d'une illustration dans la page : l'appui garde son rôle de page ([onTap]), l'appui
 * long ouvre la visionneuse. TalkBack reçoit la même action, nommée.
 */
@Composable
internal fun Modifier.bookImageGestures(href: String, alt: String?, onTap: () -> Unit): Modifier {
    val latestOnTap = rememberUpdatedState(onTap)
    val open = LocalImageViewer.current
        ?: return pointerInput(Unit) { detectTapGestures { latestOnTap.value() } }
    val haptics = LocalHapticFeedback.current
    val label = stringResource(R.string.image_viewer_open)
    return pointerInput(href, open) {
        detectTapGestures(
            onTap = { latestOnTap.value() },
            onLongPress = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                open(href, alt)
            },
        )
    }.semantics {
        onLongClick(label) {
            open(href, alt)
            true
        }
    }
}

/**
 * Visionneuse plein écran d'une illustration : l'image entière au départ, pincement jusqu'à
 * ×8, double appui pour zoomer au point touché. L'image est décodée à sa résolution d'origine
 * (bornée), pas à la largeur de la page : un texte fin doit rester net une fois agrandi.
 */
@Composable
internal fun ImageViewer(publicationId: String, href: String, alt: String?, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        ImmersiveDialogWindow()
        val context = LocalContext.current
        val request = remember(publicationId, href) {
            ImageRequest.Builder(context)
                .data(EpubImageKey(publicationId, href))
                .size(MAX_DECODED_SIDE_PX)
                .precision(Precision.INEXACT)
                .build()
        }
        val painter = rememberAsyncImagePainter(request)
        var zoom by remember { mutableStateOf(ImageZoom()) }
        var viewport by remember { mutableStateOf(Size.Zero) }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onSizeChanged { viewport = it.toSize() }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { zoom = zoom.toggled(it, viewport, painter.intrinsicSize) })
                }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, gestureZoom, _ ->
                        zoom = zoom.transformed(gestureZoom, centroid, pan, viewport, painter.intrinsicSize)
                    }
                },
        ) {
            Image(
                painter = painter,
                contentDescription = alt,
                contentScale = ContentScale.Fit,
                colorFilter = LocalReaderImageFilter.current,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    },
            )
            IconButton(
                onClick = onDismiss,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.Black.copy(alpha = CLOSE_BUTTON_ALPHA),
                    contentColor = Color.White,
                ),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(InkToneSpacing.sm),
            ) {
                AppIcon(AppSymbol.Close, contentDescription = stringResource(R.string.image_viewer_close))
            }
        }
    }
}

/** La visionneuse occupe tout l'écran, encoche comprise ; les barres système reviennent d'un glissement. */
@Composable
internal fun ImmersiveDialogWindow() {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (window != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            WindowCompat.getInsetsController(window, view).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {}
    }
}

// Côté maximal décodé : assez pour lire un tableau scanné zoomé, sans bitmap démesuré.
private const val MAX_DECODED_SIDE_PX = 4096
private const val CLOSE_BUTTON_ALPHA = 0.5f
