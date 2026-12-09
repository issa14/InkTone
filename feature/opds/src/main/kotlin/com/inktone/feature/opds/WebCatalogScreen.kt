package com.inktone.feature.opds

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.resolve
import kotlinx.coroutines.launch

/**
 * Vue web d'un catalogue site web (plan Catalogues web, tâche 1.5, ADR-033) : le
 * site tel quel, sous une barre sobre. Les livres EPUB, PDF et TXT que la page
 * télécharge rejoignent la bibliothèque. Le retour remonte l'historique de la
 * page avant de fermer l'écran.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebCatalogScreen(
    viewModel: WebCatalogViewModel = hiltViewModel(),
    onBack: () -> Unit = {},
    onOpenPublication: (String) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resources = context.resources
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var webView by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                WebCatalogEffect.Close -> onBack()
                is WebCatalogEffect.ShowMessage -> snackbarHostState.showSnackbar(effect.message.resolve(resources))
                is WebCatalogEffect.DownloadComplete -> {
                    val result = snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.opds_added_to_library, effect.bookTitle),
                        actionLabel = resources.getString(R.string.opds_read_now),
                    )
                    if (result == SnackbarResult.ActionPerformed) onOpenPublication(effect.publicationId)
                }
            }
        }
    }

    val goBack = {
        val view = webView
        if (view != null && view.canGoBack()) view.goBack() else onBack()
    }
    BackHandler(onBack = goBack)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            state.pageTitle ?: state.catalogName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val host = (state.currentUrl ?: state.startUrl)?.let { Uri.parse(it).host }
                        if (host != null) {
                            Text(
                                host,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = goBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                actions = {
                    IconButton(onClick = { webView?.reload() }) {
                        AppIcon(AppSymbol.Refresh, contentDescription = stringResource(R.string.opds_web_refresh))
                    }
                    IconButton(
                        onClick = {
                            val url = state.currentUrl ?: state.startUrl ?: return@IconButton
                            if (!openInBrowser(context, url)) {
                                scope.launch { snackbarHostState.showSnackbar(resources.getString(R.string.opds_web_no_browser)) }
                            }
                        },
                    ) {
                        AppIcon(AppSymbol.OpenInBrowser, contentDescription = stringResource(R.string.opds_web_open_in_browser))
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            val startUrl = state.startUrl
            if (startUrl != null) {
                AndroidView(
                    factory = { ctx ->
                        catalogWebView(ctx, viewModel::onIntent).apply {
                            loadUrl(state.currentUrl ?: startUrl)
                            webView = this
                        }
                    },
                    onRelease = { view ->
                        webView = null
                        view.destroy()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (state.progress < 100) {
                LinearProgressIndicator(
                    progress = { state.progress / 100f },
                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
                )
            }
        }
    }
}

/**
 * `WebView` d'un site de livres. JavaScript et le stockage DOM restent actifs, les
 * sites en ont besoin ; l'accès aux fichiers et aux contenus de l'appareil est
 * fermé, et seules les adresses `http(s)` s'ouvrent dans la vue.
 */
@SuppressLint("SetJavaScriptEnabled")
private fun catalogWebView(context: Context, onIntent: (WebCatalogIntent) -> Unit): WebView =
    WebView(context).apply {
        settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
            // Sites pensés pour l'ordinateur : vus en entier, agrandis au pincement.
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
        }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase()
                return scheme != "http" && scheme != "https"
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                onIntent(WebCatalogIntent.ProgressChanged(0))
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) {
                onIntent(WebCatalogIntent.UrlChanged(url))
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                onIntent(WebCatalogIntent.ProgressChanged(newProgress))
            }

            override fun onReceivedTitle(view: WebView, title: String?) {
                onIntent(WebCatalogIntent.TitleReceived(title.orEmpty()))
            }
        }
        setDownloadListener { fileUrl, userAgent, contentDisposition, mimeType, _ ->
            val fileName = URLUtil.guessFileName(fileUrl, contentDisposition, mimeType)
            onIntent(WebCatalogIntent.DownloadRequested(fileUrl, fileName, mimeType, pageUrl = this@apply.url, userAgent = userAgent))
        }
    }

/** Ouvre [url] dans le navigateur ; faux si aucune application ne le peut. */
private fun openInBrowser(context: Context, url: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    true
} catch (_: ActivityNotFoundException) {
    false
}
