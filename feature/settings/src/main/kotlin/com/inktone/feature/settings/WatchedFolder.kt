package com.inktone.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.ui.UiText
import com.inktone.core.ui.relativeTimeText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.WatchedFolder
import com.inktone.domain.repository.WatchedFolderRepository
import com.inktone.domain.usecase.ScanWatchedFolderUseCase
import com.inktone.domain.usecase.StopWatchingFolderUseCase
import com.inktone.domain.usecase.WatchFolderUseCase
import com.inktone.domain.usecase.WatchedFolderScan
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class WatchedFolderUiState(
    val folder: WatchedFolder? = null,
    val isScanning: Boolean = false,
    /** Issue de la dernière action du lecteur ; remplace la date de vérification tant qu'elle est là. */
    val status: UiText? = null,
)

sealed interface WatchedFolderIntent {
    data class Watch(val treeUri: String) : WatchedFolderIntent
    data object ScanNow : WatchedFolderIntent
    data object Stop : WatchedFolderIntent
}

@HiltViewModel
class WatchedFolderViewModel @Inject constructor(
    repository: WatchedFolderRepository,
    private val watchFolder: WatchFolderUseCase,
    private val stopWatching: StopWatchingFolderUseCase,
    private val scanWatchedFolder: ScanWatchedFolderUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(WatchedFolderUiState())
    val state: StateFlow<WatchedFolderUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            repository.observe().collect { folder -> _state.update { it.copy(folder = folder) } }
        }
    }

    fun onIntent(intent: WatchedFolderIntent) {
        viewModelScope.launch {
            when (intent) {
                is WatchedFolderIntent.Watch -> {
                    val watched = watchFolder(intent.treeUri)
                    _state.update { it.copy(status = if (watched) null else UiText(R.string.settings_watched_folder_refused)) }
                }
                WatchedFolderIntent.ScanNow -> {
                    _state.update { it.copy(isScanning = true, status = null) }
                    val status = when (val scan = scanWatchedFolder()) {
                        WatchedFolderScan.NotWatched -> null
                        WatchedFolderScan.Unavailable -> UiText(R.string.settings_watched_folder_unavailable)
                        is WatchedFolderScan.Done ->
                            if (scan.newBooks == 0) UiText(R.string.settings_watched_folder_nothing_new)
                            else UiText.Plural(R.plurals.settings_watched_folder_new_books, scan.newBooks)
                    }
                    _state.update { it.copy(isScanning = false, status = status) }
                }
                WatchedFolderIntent.Stop -> {
                    stopWatching()
                    _state.update { it.copy(status = null) }
                }
            }
        }
    }
}

/** Ligne « Dossier surveillé » : choisir un dossier, puis le vérifier, le changer ou l'arrêter. */
@Composable
internal fun WatchedFolderRow(state: WatchedFolderUiState, onIntent: (WatchedFolderIntent) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) onIntent(WatchedFolderIntent.Watch(uri.toString()))
    }
    var showMenu by remember { mutableStateOf(false) }
    val folder = state.folder
    val subtitle = when {
        state.isScanning -> stringResource(R.string.settings_watched_folder_scanning)
        state.status != null -> state.status.resolve()
        folder == null -> stringResource(R.string.settings_watched_folder_detail)
        else -> {
            val name = folder.name ?: stringResource(R.string.settings_watched_folder_unnamed)
            folder.lastScanAt?.let { stringResource(R.string.settings_watched_folder_checked, name, relativeTimeText(it).resolve()) }
                ?: name
        }
    }
    Box {
        ActionRow(
            icon = AppSymbol.Folder,
            title = stringResource(R.string.settings_watched_folder),
            subtitle = subtitle,
            onClick = { if (folder == null) picker.launch(null) else showMenu = true },
        )
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings_watched_folder_scan_now)) },
                enabled = !state.isScanning,
                onClick = { showMenu = false; onIntent(WatchedFolderIntent.ScanNow) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings_watched_folder_change)) },
                onClick = { showMenu = false; picker.launch(null) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings_watched_folder_stop)) },
                onClick = { showMenu = false; onIntent(WatchedFolderIntent.Stop) },
            )
        }
    }
}
