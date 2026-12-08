package com.inktone.feature.reader

import com.inktone.domain.model.BookBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Une clé en double fait planter la liste du mode défilement (même image deux fois dans un chapitre). */
class ScrollBlockKeyTest {

    @Test
    fun une_image_repetee_et_des_separateurs_gardent_des_cles_uniques() {
        val image = BookBlock.ImageBlock(href = "OEBPS/Image00005.jpg")
        val blocks = listOf(image, BookBlock.SeparatorBlock, image, BookBlock.SeparatorBlock)

        val keys = blocks.mapIndexed { index, block -> scrollBlockKey(3, index, block) }

        assertEquals(keys.size, keys.toSet().size)
        assertTrue(keys.all { it.startsWith("3-") })
    }
}
