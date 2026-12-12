package com.inktone.infrastructure.opds

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Cookies posés le temps d'une seule requête et de ses redirections. Un serveur qui pose un
 * cookie puis redirige vers une page qui l'exige bouclait sans fin sans eux (« Too many
 * follow-up requests ») ; rien n'est gardé au-delà, aucun cookie ne passe d'un appel à l'autre.
 */
private class RequestCookieJar : CookieJar {
    private val cookies = mutableListOf<Cookie>()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        cookies.forEach { fresh ->
            this.cookies.removeAll { it.name == fresh.name && it.domain == fresh.domain && it.path == fresh.path }
            this.cookies += fresh
        }
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return cookies.filter { it.expiresAt > now && it.matches(url) }
    }
}

/** Client dont les cookies vivent le temps d'un appel ; partage le pool de connexions de [this]. */
internal fun OkHttpClient.withRequestCookies(): OkHttpClient = newBuilder().cookieJar(RequestCookieJar()).build()
