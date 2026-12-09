package com.inktone.infrastructure.opds

import android.webkit.CookieManager
import javax.inject.Inject
import javax.inject.Singleton

/** Cookies de la vue web des catalogues, pour une adresse donnée (ADR-033). */
interface WebCookieSource {
    /** En-tête `Cookie` que la vue web enverrait à [url], ou null. */
    fun cookieHeaderFor(url: String): String?
}

/** Lit le `CookieManager` partagé par toutes les `WebView` de l'app. */
@Singleton
class WebViewCookieSource @Inject constructor() : WebCookieSource {
    override fun cookieHeaderFor(url: String): String? = CookieManager.getInstance().getCookie(url)
}
