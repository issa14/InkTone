package com.inktone.domain.valueobject

/**
 * Langue principale d'un texte, réduite à son code ISO 639-1 en minuscules
 * (`fr`, `en`) : seule la langue principale change le découpage en phrases,
 * la voix et la césure, pas la variante régionale (`fr-CA` vaut `fr`).
 */
data class ContentLanguage(val code: String) {

    init {
        require(code.length == 2 && code.all { it in 'a'..'z' }) {
            "code doit être un code ISO 639-1 en minuscules : « $code »"
        }
    }

    val isSupported: Boolean get() = this in SUPPORTED

    companion object {
        val FRENCH = ContentLanguage("fr")
        val ENGLISH = ContentLanguage("en")

        /** Langues dont le texte est découpé, lu et césuré correctement (Lot Lecture anglaise). */
        val SUPPORTED: List<ContentLanguage> = listOf(FRENCH, ENGLISH)

        // dc:language accepte aussi les codes ISO 639-2 ; ceux des langues prises en charge.
        private val THREE_LETTER_CODES = mapOf("fra" to "fr", "fre" to "fr", "eng" to "en")

        /**
         * Langue d'une étiquette BCP 47 (`en-US`, `FR_ca`, `eng`), ou `null` si elle
         * est vide, indéterminée (`und`) ou illisible.
         */
        fun parse(tag: String?): ContentLanguage? {
            val primary = tag?.trim()?.lowercase()?.split('-', '_')?.first().orEmpty()
            val code = THREE_LETTER_CODES[primary] ?: primary
            return if (code.length == 2 && code.all { it in 'a'..'z' }) ContentLanguage(code) else null
        }

        /**
         * Langue dans laquelle traiter un livre : sa langue déclarée si elle est prise en
         * charge, sinon le français, comportement de l'app avant le Lot Lecture anglaise.
         */
        fun ofBook(tag: String?): ContentLanguage = parse(tag)?.takeIf { it.isSupported } ?: FRENCH
    }
}
