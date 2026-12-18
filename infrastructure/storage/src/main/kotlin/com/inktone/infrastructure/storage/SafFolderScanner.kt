package com.inktone.infrastructure.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.inktone.domain.model.FolderDocument
import com.inktone.domain.model.isImportableFileName
import com.inktone.domain.service.FolderScanner
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Parcourt l'arbre choisi par `ACTION_OPEN_DOCUMENT_TREE`, sans accès large au stockage (K5). */
class SafFolderScanner @Inject constructor(
    @ApplicationContext private val context: Context,
) : FolderScanner {

    private val resolver get() = context.contentResolver

    override suspend fun takePermission(treeUri: String): Boolean = withContext(Dispatchers.IO) {
        runCatching { resolver.takePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .isSuccess
    }

    override suspend fun releasePermission(treeUri: String) = withContext(Dispatchers.IO) {
        runCatching { resolver.releasePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        Unit
    }

    override suspend fun displayName(treeUri: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val tree = Uri.parse(treeUri)
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            resolver.query(root, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    override suspend fun listBooks(treeUri: String): List<FolderDocument>? = withContext(Dispatchers.IO) {
        val tree = Uri.parse(treeUri)
        val granted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        if (!granted) return@withContext null
        runCatching {
            val books = mutableListOf<FolderDocument>()
            // Parcours en largeur, itératif : une arborescence profonde ne fait pas déborder la pile.
            val pending = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree)))
            val visited = mutableSetOf<String>()
            while (pending.isNotEmpty()) {
                val parentId = pending.removeFirst()
                if (!visited.add(parentId)) continue
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId)
                // Un dossier illisible (supprimé, fournisseur hors ligne) rend le dossier inaccessible :
                // le compter vide ferait oublier ses fichiers vus et les réimporter à son retour.
                val cursor = resolver.query(children, COLUMNS, null, null, null) ?: error("Dossier illisible : $parentId")
                cursor.use {
                    while (it.moveToNext()) {
                        val id = it.getString(0)
                        val name = it.getString(1) ?: continue
                        val mime = it.getString(2)
                        when {
                            mime == Document.MIME_TYPE_DIR -> pending.addLast(id)
                            isImportableFileName(name) -> books += FolderDocument(
                                uri = DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(),
                                size = if (it.isNull(3)) 0L else it.getLong(3),
                                lastModified = if (it.isNull(4)) 0L else it.getLong(4),
                            )
                        }
                    }
                }
            }
            books
        }.getOrNull()
    }

    private companion object {
        val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    }
}
