package com.inktone.domain.model

/**
 * Dictionnaire bilingue proposé au téléchargement. Les langues sont des étiquettes BCP 47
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

    /** FreeDict termine le nom de chaque dictionnaire par ses deux langues : `(fr-es)`. */
    fun isInstalledIn(installed: List<InstalledDictionary>): Boolean =
        installed.any { "FreeDict" in it.name && it.name.trimEnd().endsWith("($sourceLanguage-$targetLanguage)") }
}

/** Issue d'une installation demandée depuis le catalogue. */
sealed interface DictionaryInstallOutcome {
    data object Installed : DictionaryInstallOutcome

    /** Pas de réseau, ou service en erreur. */
    data object Unreachable : DictionaryInstallOutcome

    /** Fichier abîmé, ou plus de place sur le téléphone. */
    data object Failed : DictionaryInstallOutcome
}
