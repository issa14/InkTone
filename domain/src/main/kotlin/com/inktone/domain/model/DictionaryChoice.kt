package com.inktone.domain.model

/**
 * Ce que « Définir » ouvre pour les livres d'une langue. [app] est un composant Android aplati
 * (`paquet/classe`) ; il reste connu quand le lecteur choisit InkTone ([inBook]), pour y mener d'un appui.
 */
data class DictionaryChoice(val app: String?, val inBook: Boolean) {
    init {
        require(inBook || app != null) { "un choix désigne InkTone ou une application" }
        require(app == null || app.isNotBlank()) { "app ne peut pas être vide" }
    }
}
