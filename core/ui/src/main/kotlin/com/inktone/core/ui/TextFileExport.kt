package com.inktone.core.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Fichier texte produit par l'app, à partager ou à enregistrer. */
data class TextFile(val name: String, val mimeType: String, val content: String)

/** Sort un [TextFile] de l'app : feuille de partage d'Android, ou dossier choisi par le Storage Access Framework (K5). */
class TextFileExporter internal constructor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val requestSave: (TextFile) -> Unit,
) {
    /** Écrit le fichier dans le cache des exports, puis ouvre la feuille de partage avec le fichier joint. */
    fun share(file: TextFile) {
        scope.launch {
            val uri = try {
                withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, EXPORTS_DIR).apply { mkdirs() }
                    val target = File(dir, file.name).apply { writeText(file.content) }
                    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
                }
            } catch (e: IOException) {
                Toast.makeText(context, R.string.export_failed, Toast.LENGTH_LONG).show()
                return@launch
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = file.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                context.startActivity(Intent.createChooser(send, null))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, R.string.export_no_app, Toast.LENGTH_LONG).show()
            }
        }
    }

    /** Propose un emplacement au lecteur, puis y écrit le fichier. */
    fun save(file: TextFile) = requestSave(file)

    private companion object {
        // Dossier déclaré au FileProvider de l'app (`file_paths.xml`, cache-path « exports »).
        const val EXPORTS_DIR = "exports"
    }
}

@Composable
fun rememberTextFileExporter(): TextFileExporter {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Le fichier attend le choix de l'emplacement ; perdu si le processus meurt entre-temps, sans dommage.
    var pending by remember { mutableStateOf<TextFile?>(null) }
    val launcher = rememberLauncherForActivityResult(CreateTextDocument()) { uri ->
        val file = pending
        pending = null
        if (uri != null && file != null) scope.launch { writeTextFile(context, uri, file) }
    }
    return remember(context, scope, launcher) {
        TextFileExporter(context, scope) { file ->
            pending = file
            try {
                launcher.launch(file)
            } catch (e: ActivityNotFoundException) {
                pending = null
                Toast.makeText(context, R.string.export_no_app, Toast.LENGTH_LONG).show()
            }
        }
    }
}

private suspend fun writeTextFile(context: Context, uri: Uri, file: TextFile) {
    val written = try {
        withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(file.content.toByteArray()) } != null
        }
    } catch (e: IOException) {
        false
    } catch (e: SecurityException) {
        false
    }
    Toast.makeText(context, if (written) R.string.export_saved else R.string.export_failed, Toast.LENGTH_SHORT).show()
}

/** `CreateDocument` dont le type MIME suit le fichier, au lieu d'être fixé à la construction. */
private class CreateTextDocument : ActivityResultContract<TextFile, Uri?>() {
    override fun createIntent(context: Context, input: TextFile): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(input.mimeType)
            .putExtra(Intent.EXTRA_TITLE, input.name)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        intent?.data?.takeIf { resultCode == Activity.RESULT_OK }
}
