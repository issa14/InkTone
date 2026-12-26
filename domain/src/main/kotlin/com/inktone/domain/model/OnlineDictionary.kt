package com.inktone.domain.model

/**
 * Dictionnaire proposé au téléchargement, de définitions si ses deux langues sont la même. Les langues sont des étiquettes BCP 47
 * (`fr`, ou `ast` sans code à deux lettres) ; [checksum] est l'empreinte SHA-512 du fichier.
 */
data class OnlineDictionary(
    val id: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val wordCount: Int,
    val sizeBytes: Long,
    val url: String,
    val checksum: String,
) {
    init {
        require(id.isNotBlank()) { "id ne peut pas être vide" }
        require(sourceLanguage.isNotBlank() && targetLanguage.isNotBlank()) { "les deux langues sont requises" }
        require(wordCount >= 0) { "wordCount doit être positif ou nul" }
        require(sizeBytes > 0) { "sizeBytes doit être positif" }
        require(url.startsWith("https://")) { "un dictionnaire ne se télécharge qu'en HTTPS" }
    }

    val languages: DictionaryLanguages get() = DictionaryLanguages(sourceLanguage, targetLanguage)

    fun isInstalledIn(installed: List<InstalledDictionary>): Boolean = installed.any { it.languages == languages }
}

/** Issue d'une installation demandée depuis le catalogue. */
sealed interface DictionaryInstallOutcome {
    data object Installed : DictionaryInstallOutcome

    /** Pas de réseau, ou service en erreur. */
    data object Unreachable : DictionaryInstallOutcome

    /** Fichier abîmé, ou plus de place sur le téléphone. */
    data object Failed : DictionaryInstallOutcome
}
