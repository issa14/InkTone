package com.inktone.feature.settings

import androidx.lifecycle.ViewModel
import com.inktone.domain.service.AppUpdateState
import com.inktone.domain.service.AppUpdater
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/** Vide dans la variante `play`, qui n'embarque pas `infrastructure/app-update` (ADR-037). */
@Module
@InstallIn(SingletonComponent::class)
internal interface AppUpdateMultibindings {
    @Multibinds
    fun appUpdaters(): Set<AppUpdater>
}

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    updaters: Set<@JvmSuppressWildcards AppUpdater>,
) : ViewModel() {
    private val updater = updaters.firstOrNull()

    /** `null` quand l'app ne sait pas se mettre à jour elle-même. */
    val installedVersion: String? = updater?.installedVersion

    val state: StateFlow<AppUpdateState> = updater?.state ?: MutableStateFlow(AppUpdateState.Idle)

    fun onAction(action: AppUpdateAction) {
        when (action) {
            AppUpdateAction.CHECK -> updater?.check()
            AppUpdateAction.DOWNLOAD -> updater?.download()
            AppUpdateAction.CANCEL -> updater?.cancelDownload()
            AppUpdateAction.INSTALL -> updater?.install()
        }
    }
}

enum class AppUpdateAction { CHECK, DOWNLOAD, CANCEL, INSTALL }

/** Ce que la section « Application » des réglages affiche. */
data class AppUpdateUi(val installedVersion: String, val state: AppUpdateState)
