package com.inktone.core.testing.fake

import com.inktone.domain.service.OpdsDownloadScheduler
import com.inktone.domain.service.WebDownloadContext

/** Fake du scheduler de téléchargement OPDS — enregistre les enqueues, jamais de vrai WorkManager. */
class FakeOpdsDownloadScheduler : OpdsDownloadScheduler {
    val enqueued = mutableListOf<Triple<String, String?, String>>()

    /** Contexte web de chaque enqueue, aligné sur [enqueued]. */
    val webContexts = mutableListOf<WebDownloadContext?>()

    override fun enqueue(acquisitionHref: String, catalogId: String?, bookTitle: String, webContext: WebDownloadContext?): String {
        enqueued += Triple(acquisitionHref, catalogId, bookTitle)
        webContexts += webContext
        return "work-${enqueued.size}"
    }
}
