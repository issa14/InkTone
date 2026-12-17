package com.inktone.feature.reader.rendering

import android.graphics.Typeface
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.inktone.domain.model.EmbeddedFont
import com.inktone.domain.service.EpubResourceResolver
import java.io.File
import java.security.MessageDigest

/**
 * Polices intégrées au livre, chargées, par nom de famille (`Span.fontFamily`). Une famille absente
 * (fichier manquant ou illisible) laisse son texte dans la police du lecteur.
 *
 * Deux instances aux mêmes familles sont égales : pour un même livre, ce sont les mêmes fichiers,
 * et la pagination n'a pas à refaire sa mesure quand elles sont rechargées.
 */
@Immutable
class BookFonts(private val families: Map<String, FontFamily>) {

    /** Familles chargées, pour la clé de pagination. */
    val key: String = families.keys.sorted().joinToString(",")

    operator fun get(family: String): FontFamily? = families[family]

    override fun equals(other: Any?) = other is BookFonts && other.key == key

    override fun hashCode() = key.hashCode()

    companion object {
        val NONE = BookFonts(emptyMap())

        /**
         * Extrait les [fonts] du livre [publicationId] dans [directory] (une fois par fichier) et
         * les charge. À appeler hors du fil principal.
         */
        suspend fun load(
            publicationId: String,
            fonts: List<EmbeddedFont>,
            resolver: EpubResourceResolver,
            directory: File,
        ): BookFonts {
            if (fonts.isEmpty()) return NONE
            val bookDirectory = File(directory, sha1(publicationId))
            val faces = fonts.mapNotNull { font ->
                // Un WOFF est rendu à sa forme TrueType ou OpenType : le fichier extrait est toujours lisible par Typeface.
                val file = File(bookDirectory, sha1(font.href) + ".font")
                if (!file.exists()) {
                    val raw = resolver.openStream(publicationId, font.href)?.use { it.readBytes() } ?: return@mapNotNull null
                    val bytes = sfntOf(raw) ?: return@mapNotNull null
                    bookDirectory.mkdirs()
                    val partial = File(bookDirectory, file.name + ".part")
                    partial.writeBytes(bytes)
                    if (!partial.renameTo(file)) return@mapNotNull null
                }
                // Un fichier que Typeface ne lit pas ferait échouer le rendu : il est écarté ici.
                if (Typeface.Builder(file).build() == null) return@mapNotNull null
                font.family to Font(file, FontWeight(font.weight), if (font.italic) FontStyle.Italic else FontStyle.Normal)
            }
            if (faces.isEmpty()) return NONE
            return BookFonts(faces.groupBy({ it.first }, { it.second }).mapValues { (_, list) -> FontFamily(list) })
        }

        /** Police lisible par Typeface : un WOFF, reconnu à sa signature, est décompressé. */
        private fun sfntOf(raw: ByteArray): ByteArray? = when (raw.take(4).map { it.toInt().toChar() }.joinToString("")) {
            "wOFF" -> woffToSfnt(raw)
            "wOF2" -> woff2ToSfnt(raw)
            else -> raw
        }

        private fun sha1(text: String): String =
            MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

/** Polices du livre que le rendu en défilement applique ; aucune hors du réglage « Police du livre ». */
val LocalBookFonts = staticCompositionLocalOf { BookFonts.NONE }
