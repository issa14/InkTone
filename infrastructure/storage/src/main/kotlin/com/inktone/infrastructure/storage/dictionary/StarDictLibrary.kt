package com.inktone.infrastructure.storage.dictionary

import com.inktone.domain.model.DictionaryEntry
import com.inktone.domain.model.InstalledDictionary
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/** Fichier choisi par le lecteur : son nom, et de quoi l'ouvrir. */
internal class DictionarySource(val name: String, val open: () -> InputStream)

/**
 * Dictionnaires StarDict installés sous [root], un dossier chacun. Sans dépendance Android. Les appels
 * se font l'un après l'autre : l'appelant les sérialise.
 *
 * @param freeSpace place encore disponible, relue pendant l'extraction : une archive ne remplit pas le téléphone.
 */
internal class StarDictLibrary(
    private val root: File,
    private val freeSpace: () -> Long = { root.usableSpace },
) {
    private val opened = LinkedHashMap<String, StarDictDictionary>()

    fun installed(): List<InstalledDictionary> = dictionaries().map { it.installed }.sortedBy { it.name.lowercase() }

    fun lookup(forms: List<String>, language: String? = null): List<DictionaryEntry> = dictionaries()
        .filter { it.installed.covers(language) }
        .sortedWith(compareBy({ it.installed.languages?.isTranslation == true }, { it.installed.name.lowercase() }))
        // Un dictionnaire abîmé ne prive pas le lecteur des autres.
        .flatMap { runCatching { it.lookup(forms) }.getOrDefault(emptyList()) }

    fun delete(id: String) {
        opened.remove(id)?.close()
        root.listFiles()?.firstOrNull { it.isDirectory && it.name == id }?.deleteRecursively()
    }

    fun import(sources: List<DictionarySource>): List<InstalledDictionary> {
        root.mkdirs()
        // Restes d'un import interrompu par la mort du processus.
        root.listFiles { file -> file.name.startsWith(STAGING_PREFIX) }?.forEach { it.deleteRecursively() }
        val staging = File(root, STAGING_PREFIX + UUID.randomUUID())
        val installedIds = mutableListOf<String>()
        try {
            val collected = LinkedHashMap<String, MutableMap<String, File>>()
            sources.forEach { source -> collect(source, staging, collected) }
            val complete = collected.filterValues { "ifo" in it }
            require(complete.isNotEmpty()) { "aucun dictionnaire StarDict dans ces fichiers" }
            for ((path, files) in complete) {
                val id = UUID.randomUUID().toString()
                val prepared = File(staging, "ready-$id")
                StarDictDictionary.install(files, fallbackName = path.substringAfterLast('/'), target = prepared)
                if (!prepared.renameTo(File(root, id))) throw IOException("installation du dictionnaire impossible")
                installedIds += id
            }
        } catch (t: Throwable) {
            installedIds.forEach(::delete)
            throw t
        } finally {
            staging.deleteRecursively()
        }
        return installed().filter { it.id in installedIds }
    }

    private fun dictionaries(): List<StarDictDictionary> {
        root.listFiles { file -> file.isDirectory && !file.name.startsWith(STAGING_PREFIX) }?.forEach { directory ->
            if (directory.name !in opened) {
                runCatching { StarDictDictionary.open(directory) }.onSuccess { opened[directory.name] = it }
            }
        }
        return opened.values.toList()
    }

    private fun collect(source: DictionarySource, staging: File, into: MutableMap<String, MutableMap<String, File>>) {
        BufferedInputStream(source.open(), 1 shl 16).use { input ->
            if (splitName(source.name) != null) {
                store(source.name, input, staging, into)
                return
            }
            input.mark(4)
            val header = ByteArray(4).also { bytes -> repeat(bytes.size) { bytes[it] = input.read().toByte() } }
            input.reset()
            when {
                header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte() -> ZipInputStream(input).let { zip ->
                    generateSequence { zip.nextEntry }.filterNot { it.isDirectory }.forEach { store(it.name, zip, staging, into) }
                }
                header[0] == 'B'.code.toByte() && header[1] == 'Z'.code.toByte() -> collectTar(BZip2CompressorInputStream(input), staging, into)
                header[0] == 0x1f.toByte() && header[1] == 0x8b.toByte() -> collectTar(GZIPInputStream(input), staging, into)
                header[0] == 0xfd.toByte() && header[1] == '7'.code.toByte() ->
                    collectTar(XZInputStream(input, XZ_MEMORY_KIB), staging, into)
                else -> throw IllegalArgumentException("format de dictionnaire inconnu : ${source.name}")
            }
        }
    }

    private fun collectTar(input: InputStream, staging: File, into: MutableMap<String, MutableMap<String, File>>) {
        val tar = TarArchiveInputStream(BufferedInputStream(input))
        generateSequence { tar.nextEntry }.filter { it.isFile }.forEach { store(it.name, tar, staging, into) }
    }

    /** Range un fichier de dictionnaire sous un nom à nous : celui de l'archive ne choisit jamais le chemin. */
    private fun store(name: String, input: InputStream, staging: File, into: MutableMap<String, MutableMap<String, File>>) {
        val (path, extension) = splitName(name) ?: return
        staging.mkdirs()
        val target = File(staging, UUID.randomUUID().toString())
        target.outputStream().use { output ->
            val buffer = ByteArray(1 shl 16)
            var sinceCheck = Long.MAX_VALUE / 2
            while (true) {
                if (sinceCheck >= SPACE_CHECK_BYTES) {
                    if (freeSpace() < RESERVED_BYTES) throw IOException("espace insuffisant pour ce dictionnaire")
                    sinceCheck = 0
                }
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                sinceCheck += count
            }
        }
        into.getOrPut(path) { mutableMapOf() }[extension] = target
    }

    private companion object {
        const val STAGING_PREFIX = "staging-"
        const val SPACE_CHECK_BYTES = 8L shl 20

        /** Place laissée au téléphone. */
        const val RESERVED_BYTES = 200L shl 20

        /** Un fichier peut réclamer jusqu'à 1,5 Go de tampon : au-delà de ce plafond, il est refusé. */
        const val XZ_MEMORY_KIB = 70 * 1024

        /** Les plus longues d'abord : `mots.dict.dz` n'est pas un `dz`. */
        val EXTENSIONS = listOf("idx.gz", "idx.dz", "dict.dz", "dict.gz", "syn.dz", "syn.gz", "ifo", "idx", "dict", "syn")

        fun splitName(name: String): Pair<String, String>? {
            val extension = EXTENSIONS.firstOrNull { name.endsWith(".$it", ignoreCase = true) } ?: return null
            return name.dropLast(extension.length + 1) to extension
        }
    }
}
