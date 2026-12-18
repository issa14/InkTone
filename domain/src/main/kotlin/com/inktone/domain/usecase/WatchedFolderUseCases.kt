package com.inktone.domain.usecase

import com.inktone.domain.model.FolderDocument
import com.inktone.domain.repository.WatchedFolderRepository
import com.inktone.domain.service.FolderScanner
import com.inktone.domain.service.ImportScheduler
import com.inktone.domain.service.WatchedFolderScheduler
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Issue d'une vérification du dossier surveillé. */
sealed interface WatchedFolderScan {
    data object NotWatched : WatchedFolderScan

    /** Dossier supprimé, carte retirée ou accès révoqué : à choisir de nouveau. */
    data object Unavailable : WatchedFolderScan

    /** [newBooks] fichiers nouveaux ou modifiés confiés à l'import. */
    data class Done(val newBooks: Int) : WatchedFolderScan
}

/**
 * Confie à l'import les livres apparus ou modifiés dans le dossier surveillé depuis la dernière
 * vérification. Un fichier vu n'est plus proposé : l'import reconnaît de toute façon un doublon
 * par empreinte, mais lire chaque fichier du dossier à chaque passage coûterait cher.
 *
 * Une instance partagée : la tâche de fond et « Vérifier maintenant » ne lisent jamais les
 * fichiers vus en même temps, sans quoi les nouveaux livres seraient confiés deux fois à l'import.
 */
class ScanWatchedFolderUseCase(
    private val repository: WatchedFolderRepository,
    private val scanner: FolderScanner,
    private val importScheduler: ImportScheduler,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    suspend operator fun invoke(): WatchedFolderScan = mutex.withLock { scan() }

    private suspend fun scan(): WatchedFolderScan {
        val folder = repository.get() ?: return WatchedFolderScan.NotWatched
        val documents = scanner.listBooks(folder.treeUri) ?: return WatchedFolderScan.Unavailable
        val seen = repository.seenDocuments().associateBy { it.uri }
        val fresh = documents.filter { it != seen[it.uri] }
        if (fresh.isNotEmpty()) importScheduler.enqueue(fresh.map(FolderDocument::uri))
        repository.recordScan(documents, now())
        return WatchedFolderScan.Done(fresh.size)
    }
}

/** Surveille [treeUri] : ses livres actuels s'importent tout de suite, les suivants à leur arrivée. */
class WatchFolderUseCase(
    private val repository: WatchedFolderRepository,
    private val scanner: FolderScanner,
    private val scheduler: WatchedFolderScheduler,
) {
    /** Faux si l'accès au dossier ne peut pas être gardé : rien n'est alors surveillé. */
    suspend operator fun invoke(treeUri: String): Boolean {
        if (!scanner.takePermission(treeUri)) return false
        repository.get()?.treeUri?.takeIf { it != treeUri }?.let { scanner.releasePermission(it) }
        repository.set(treeUri, scanner.displayName(treeUri))
        scheduler.schedule()
        return true
    }
}

/** Arrête la surveillance ; les livres déjà importés restent dans la bibliothèque. */
class StopWatchingFolderUseCase(
    private val repository: WatchedFolderRepository,
    private val scanner: FolderScanner,
    private val scheduler: WatchedFolderScheduler,
) {
    suspend operator fun invoke() {
        val folder = repository.get() ?: return
        scheduler.cancel()
        scanner.releasePermission(folder.treeUri)
        repository.clear()
    }
}
