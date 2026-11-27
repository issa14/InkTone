package com.inktone.domain.model

import com.inktone.domain.valueobject.Locator

/**
 * Titre du sommaire posé à une position du livre : le début d'un chapitre
 * ([charOffset] 0), ou une ancre à l'intérieur quand un fichier en regroupe
 * plusieurs.
 */
data class ChapterHeading(val chapterIndex: Int, val charOffset: Int, val title: String) {
    init {
        require(chapterIndex >= 0) { "chapterIndex doit être positif ou nul" }
        require(charOffset >= 0) { "charOffset doit être positif ou nul" }
        require(title.isNotBlank()) { "title ne peut pas être vide" }
    }
}

/**
 * Sommaire d'un livre aplati et rangé par position, persisté avec la
 * publication : il nomme une position (« Chapitre 3 — Le phare ») sans
 * rouvrir le livre, là où l'index du fichier ne dit rien (onglet Notes).
 */
data class ChapterHeadings(val entries: List<ChapterHeading>) {

    init {
        require(entries.zipWithNext().all { (a, b) -> a.position() <= b.position() }) {
            "les entrées doivent être rangées par position"
        }
    }

    /**
     * Titre de la dernière entrée placée au plus tard à [locator], ou `null`
     * avant la première (couverture, pages liminaires hors sommaire).
     */
    fun titleAt(locator: Locator): String? {
        val target = locator.chapterIndex.toLong() shl 32 or locator.charOffset.toLong()
        return entries.lastOrNull { it.position() <= target }?.title
    }

    companion object {
        /**
         * Construit les repères depuis le sommaire et les chapitres dans l'ordre de lecture
         * (le rang dans [chapters] est l'index visé par le sommaire), dont les ancres
         * ([Chapter.anchors]) situent les entrées qui visent un fragment. Une
         * ancre introuvable ramène l'entrée au début de son chapitre. À position égale,
         * l'entrée la plus profonde l'emporte (« Chapitre 1 » plutôt que « Première partie »).
         */
        fun of(tableOfContents: List<TableOfContentsEntry>, chapters: List<Chapter>): ChapterHeadings {
            val anchorsByIndex = chapters.map { it.anchors }
            val flat = mutableListOf<ChapterHeading>()
            fun visit(entry: TableOfContentsEntry) {
                val title = entry.title.cleanedForDisplay()
                if (title.isNotBlank() && entry.chapterIndex >= 0) {
                    val offset = entry.fragment?.let { anchorsByIndex.getOrNull(entry.chapterIndex)?.get(it) } ?: 0
                    flat += ChapterHeading(entry.chapterIndex, offset, title)
                }
                entry.children.forEach(::visit)
            }
            tableOfContents.forEach(::visit)
            // Tri stable : le parcours en profondeur place l'enfant après son parent.
            return ChapterHeadings(flat.sortedBy { it.position() })
        }
    }
}

private fun ChapterHeading.position(): Long = chapterIndex.toLong() shl 32 or charOffset.toLong()
