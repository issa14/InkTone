package com.inktone.domain.service

/** Motifs partagés par la normalisation du nom de série et la lecture des titres. */
internal object SeriesPatterns {

    /** Nombres écrits en français, de un à vingt (« Tome Deux », « Numéro Quatre »). */
    const val NUMBER_WORDS: String =
        "un|premier|premi[eè]re|deux|deuxi[eè]me|second|seconde|trois|quatre|cinq|six|sept|huit|neuf|" +
            "dix|onze|douze|treize|quatorze|quinze|seize|dix[-\\s]sept|dix[-\\s]huit|dix[-\\s]neuf|vingt"

    /** Chiffres, romains ou nombres écrits. L'ordre compte : « dix » n'est pas le romain DIX. */
    const val TOKEN = "(?:$NUMBER_WORDS|[ivxlcdm]+|\\d{1,3}(?:[.,]\\d+)?)"

    /**
     * Marqueur de tome. `t` n'est accepté que collé à un chiffre (« T01 »), jamais comme
     * dernière lettre d'un mot (« Le chat 3 » ne doit pas donner « Le cha »).
     */
    const val MARKER =
        "(?:tome\\b|vol(?:ume)?\\b|livre\\b|book\\b|#|n[°º]|\\bt(?=\\s*\\.?\\s*\\d))"
}
