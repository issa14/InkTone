package com.inktone.domain.usecase

import com.inktone.core.testing.fake.FakeOpdsCatalogRepository
import com.inktone.core.testing.fake.FakeOpdsCredentialsStore
import com.inktone.domain.model.CatalogKind
import com.inktone.domain.model.OpdsCatalog
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Nature d'un catalogue (OPDS ou site web) à l'ajout et à la modification. */
class CatalogKindUseCaseTest {

    private val repo = FakeOpdsCatalogRepository()
    private val store = FakeOpdsCredentialsStore()
    private val add = AddCatalogUseCase(repo, store)
    private val update = UpdateCatalogUseCase(repo, store)

    @Test
    fun un_catalogue_ajoute_sans_nature_est_un_flux_opds() = runTest {
        val id = add("Gutenberg", "https://gutenberg.org/opds", null, null)

        assertEquals(CatalogKind.OPDS, repo.getById(id)!!.kind)
    }

    @Test
    fun un_site_web_ajoute_garde_sa_nature() = runTest {
        val id = add("BEQ", "https://beq.ebooksgratuits.com", null, null, CatalogKind.WEB)

        assertEquals(CatalogKind.WEB, repo.getById(id)!!.kind)
    }

    @Test
    fun un_site_web_refuse_des_identifiants_basic() = runTest {
        val result = runCatching { add("BEQ", "https://beq.ebooksgratuits.com", "alice", "pw", CatalogKind.WEB) }

        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun modifier_sans_nature_conserve_celle_du_catalogue() = runTest {
        val id = add("BEQ", "https://beq.ebooksgratuits.com", null, null, CatalogKind.WEB)

        update(id, "Bibliothèque du Québec", "https://beq.ebooksgratuits.com", null, null)

        assertEquals(CatalogKind.WEB, repo.getById(id)!!.kind)
    }

    @Test
    fun passer_en_site_web_efface_recherche_et_identifiants() = runTest {
        val id = add("Privé", "https://ex.com/opds", "alice", "pw")
        repo.updateSearchTemplate(id, "https://ex.com/search?q={searchTerms}")
        assertTrue(store.hasCredentials(id))

        update(id, "Privé", "https://ex.com/opds", null, null, CatalogKind.WEB)

        val catalog = repo.getById(id)!!
        assertEquals(CatalogKind.WEB, catalog.kind)
        assertNull(catalog.searchTemplateUrl)
        assertFalse(store.hasCredentials(id))
    }

    @Test
    fun un_site_web_ne_peut_porter_de_recherche_opensearch() {
        assertThrows(IllegalArgumentException::class.java) {
            OpdsCatalog("id", "Site", "https://ex.com", "https://ex.com/s?q={searchTerms}", false, CatalogKind.WEB)
        }
    }
}
