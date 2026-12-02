package com.inktone.core.testing.fake

import com.inktone.domain.model.FixedPageLink
import com.inktone.domain.model.FixedPageRegion
import com.inktone.domain.model.FixedPageSize
import com.inktone.domain.model.PageArea
import com.inktone.domain.service.FixedPageDocument
import com.inktone.domain.service.FixedPageOpenResult
import com.inktone.domain.service.FixedPageRenderer
import java.nio.ByteBuffer

/**
 * Renvoie toujours le même [FixedPageOpenResult], configurable par test —
 * pas de vrai rendu PDFium (réservé aux tests `androidTest`
 * d'infrastructure/parser, qui exigent le binding natif). Lot 12, Palier 2.
 */
class FakeFixedPageRenderer(
    private var result: FixedPageOpenResult = FixedPageOpenResult.Failed("non configuré par le test"),
) : FixedPageRenderer {

    fun setNextResult(result: FixedPageOpenResult) {
        this.result = result
    }

    override suspend fun open(fileUri: String): FixedPageOpenResult = result
}

/** Document minimal pour les tests qui ont besoin d'un `Success` exploitable. */
class FakeFixedPageDocument(
    override val pageCount: Int,
) : FixedPageDocument {
    var closed = false
        private set

    override suspend fun pageSize(pageIndex: Int): FixedPageSize? =
        if (pageIndex in 0 until pageCount) FixedPageSize(100, 100) else null

    override suspend fun render(pageIndex: Int, region: FixedPageRegion, target: ByteBuffer): Boolean =
        pageIndex in 0 until pageCount

    override suspend fun links(pageIndex: Int): List<FixedPageLink> = emptyList()

    override suspend fun textOffsetAt(pageIndex: Int, x: Float, y: Float): Int? = null

    override suspend fun textAreas(pageIndex: Int, start: Int, endExclusive: Int): List<PageArea> = emptyList()

    override fun close() {
        closed = true
    }
}
