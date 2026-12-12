package com.inktone.data.backup

import com.inktone.domain.model.FreeNote
import com.inktone.domain.model.FreeNoteCitation
import com.inktone.domain.valueobject.Locator
import com.inktone.domain.valueobject.LocatorText
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** ADR-027 : le contexte textuel d'une position voyage avec la sauvegarde et la synchronisation. */
class BackupModelsTest {

    @Test
    fun `le contexte textuel fait l'aller-retour de la charge utile`() {
        val locator = Locator(
            "ch1.xhtml", 2, charOffset = 40,
            text = LocatorText(before = "avant le point", after = "après le point"),
        )

        val json = backupJson.encodeToString(locator.toBackup())
        val restored = backupJson.decodeFromString<LocatorBackup>(json).toDomain()

        assertEquals(locator.text, restored.text)
        assertEquals(locator, restored)
    }

    @Test
    fun `une sauvegarde anterieure sans contexte reste lisible`() {
        val legacy = """{"resourceHref":"ch1.xhtml","chapterIndex":2,"charOffset":40}"""

        val restored = backupJson.decodeFromString<LocatorBackup>(legacy).toDomain()

        assertEquals(40, restored.charOffset)
        assertNull(restored.text)
    }

    @Test
    fun `les citations de note conservent le Locator complet dans la sauvegarde`() {
        val locator = Locator(
            resourceHref = "page-7",
            chapterIndex = 7,
            paragraphIndex = 2,
            charOffset = 42,
            pageOffsetY = 0.4f,
            text = LocatorText("avant", "après"),
        )
        val note = FreeNote(
            id = "note-1",
            content = "> « Passage »",
            citations = listOf(
                FreeNoteCitation("citation-1", "annotation-1", "book-1", "Livre", "Passage", locator),
            ),
            createdAt = 1L,
            updatedAt = 2L,
        )

        val restored = backupJson.decodeFromString<FreeNoteBackup>(
            backupJson.encodeToString(note.toBackup()),
        ).toDomain()

        assertEquals(note, restored)
        assertEquals(locator.text, restored.citations.single().locator.text)
        assertEquals(locator.pageOffsetY, restored.citations.single().locator.pageOffsetY)
    }

    @Test
    fun `une ancienne sauvegarde de note sans citations reste lisible`() {
        val legacy = """{"id":"note-1","content":"Texte","createdAt":1,"updatedAt":2}"""

        assertEquals(emptyList<FreeNoteCitation>(), backupJson.decodeFromString<FreeNoteBackup>(legacy).toDomain().citations)
    }

    @Test
    fun `la cle de publication porte les metadonnees editables`() {
        val key = PublicationKeyBackup("book-1", "hash", title = "Titre", authors = listOf("Auteur"), metadataUpdatedAt = 42L)

        val restored = backupJson.decodeFromString<PublicationKeyBackup>(backupJson.encodeToString(key))

        assertEquals("Titre", restored.title)
        assertEquals(listOf("Auteur"), restored.authors)
        assertEquals(42L, restored.metadataUpdatedAt)
    }

    @Test
    fun `une ancienne cle de publication sans metadonnees reste lisible`() {
        val legacy = """{"id":"book-1","fileHash":"hash"}"""

        val restored = backupJson.decodeFromString<PublicationKeyBackup>(legacy)

        assertNull(restored.title)
        assertEquals(emptyList<String>(), restored.authors)
        assertNull(restored.metadataUpdatedAt)
    }
}
