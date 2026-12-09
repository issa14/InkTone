package com.inktone.data.repository

import com.inktone.core.testing.fake.FakeOpdsCredentialsStore
import com.inktone.domain.model.CatalogKind
import com.inktone.domain.model.OpdsCatalog
import com.inktone.infrastructure.database.dao.CatalogDao
import com.inktone.infrastructure.database.entity.CatalogEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** Nature d'un catalogue entre la base et le domaine (plan Catalogues web, tâche 1.2). */
class RoomOpdsCatalogRepositoryTest {

    private class InMemoryCatalogDao : CatalogDao {
        val rows = MutableStateFlow<Map<String, CatalogEntity>>(emptyMap())
        override fun observeAll(): Flow<List<CatalogEntity>> = rows.map { it.values.sortedBy(CatalogEntity::createdAt) }
        override suspend fun getById(id: String): CatalogEntity? = rows.value[id]
        override suspend fun upsert(entity: CatalogEntity) { rows.value = rows.value + (entity.id to entity) }
        override suspend fun delete(id: String) { rows.value = rows.value - id }
    }

    private val dao = InMemoryCatalogDao()
    private val credentials = FakeOpdsCredentialsStore()
    private val repository = RoomOpdsCatalogRepository(dao, credentials)

    private fun row(kind: String, searchTemplateUrl: String? = null) =
        CatalogEntity("cat-1", "Catalogue", "https://ex.com/", searchTemplateUrl, createdAt = 1L, kind = kind)

    @Test
    fun un_site_web_enregistre_se_relit_en_site_web() = runTest {
        repository.add(OpdsCatalog("cat-1", "BEQ", "https://beq.ebooksgratuits.com/", null, false, CatalogKind.WEB))

        assertEquals("WEB", dao.rows.value.getValue("cat-1").kind)
        assertEquals(CatalogKind.WEB, repository.getById("cat-1")!!.kind)
    }

    @Test
    fun une_nature_inconnue_en_base_se_relit_en_flux_opds() = runTest {
        dao.upsert(row(kind = "FUTURE"))

        assertEquals(CatalogKind.OPDS, repository.getById("cat-1")!!.kind)
    }

    @Test
    fun un_site_web_en_base_ne_porte_ni_recherche_ni_identifiants() = runTest {
        dao.upsert(row(kind = "WEB", searchTemplateUrl = "https://ex.com/s?q={searchTerms}"))
        credentials.setCredentials("cat-1", "alice", "pw")

        val catalog = repository.getById("cat-1")!!
        assertNull(catalog.searchTemplateUrl)
        assertFalse(catalog.hasCredentials)
    }
}
