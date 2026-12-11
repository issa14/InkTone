package com.inktone.feature.sync

import android.text.format.DateUtils
import androidx.compose.foundation.layout.PaddingValues
import com.inktone.core.designsystem.withBottomBarInset
import com.inktone.core.designsystem.LocalBottomBarInset
import com.inktone.core.designsystem.InkToneCard
import com.inktone.core.designsystem.inkToneTopAppBarColors
import com.inktone.core.designsystem.InkToneSpacing

import com.inktone.core.designsystem.InkToneSectionHeader

import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneTextField
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.inktone.core.designsystem.R as DesignR
import com.inktone.core.ui.UiText
import com.inktone.core.ui.relativeTimeText
import com.inktone.core.ui.resolve
import com.inktone.domain.model.DeviceFleetEntry
import com.inktone.domain.model.SyncAccount
import com.inktone.domain.model.SyncActivityEvent
import com.inktone.domain.model.SyncActivityEventType
import com.inktone.domain.model.SyncProviderId
import com.inktone.domain.model.SyncUiState
import com.inktone.domain.service.SyncFailureReason

/**
 * Écran Synchronisation (drawer, b5 ; tâches 11.6/11.8) — module piloté
 * par [SyncUiState], basculant entre trois vues : chargement
 * (`Authenticating`), Configuration (`Unconfigured`/pas de compte) et
 * Opérationnel/Dashboard (`Configured`/`Syncing`). `manualShowConfig`
 * force temporairement la vue Configuration même compte lié — c'est ce
 * que fait le bouton « Gérer » du Dashboard, sans navigation réelle
 * (même route, même écran).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncConfigurationScreen(
    viewModel: SyncViewModel = hiltViewModel(),
    // Lot 18 — la flèche de retour cède la place au hamburger du drawer
    // partagé.
    onBack: () -> Unit = {},
    onOpenLocalBackup: () -> Unit = {},
    isGoogleAuthenticating: Boolean = false,
    isGoogleConfigured: Boolean = true,
    onConnectGoogle: () -> Unit = {},
    onDisconnectGoogle: () -> Unit = {},
    // Lot 19 — carte WebDAV fonctionnelle
    isWebDavConnecting: Boolean = false,
    onConnectWebDav: (url: String, username: String, password: String) -> Unit = { _, _, _ -> },
    onDisconnectWebDav: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var manualShowConfig by remember { mutableStateOf(false) }

    val isConfigured = state.syncUiState is SyncUiState.Configured || state.syncUiState is SyncUiState.Syncing
    val showOperational = isConfigured && !manualShowConfig

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.sync_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        AppIcon(AppSymbol.Back, contentDescription = stringResource(DesignR.string.common_back))
                    }
                },
                actions = {
                    // Rien n'est à enregistrer ici : une connexion prend effet
                    // dès qu'elle réussit. L'ancien « Enregistrer » renvoyait à
                    // la Bibliothèque, et s'affichait grisé avant toute
                    // configuration. « Terminé » ramène au tableau de bord,
                    // seulement quand on y est venu par « Gérer ».
                    if (showOperational) {
                        TextButton(onClick = { manualShowConfig = true }) { Text(stringResource(R.string.sync_manage)) }
                    } else if (isConfigured) {
                        TextButton(onClick = { manualShowConfig = false }) { Text(stringResource(R.string.sync_done)) }
                    }
                },
                colors = inkToneTopAppBarColors(),
            )
        },
    ) { innerPadding ->
        // Le chargement est une étape de la transition : sinon le contenu sortant, recomposé avec
        // l'état chargé, montrait la configuration un instant à un compte déjà lié (audit UX 22).
        AnimatedContent(
            targetState = when {
                !state.isLoaded -> SyncPane.LOADING
                showOperational -> SyncPane.OPERATIONAL
                else -> SyncPane.CONFIGURATION
            },
            transitionSpec = {
                if (state.reduceMotion) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    fadeIn() togetherWith fadeOut()
                }
            },
            label = "sync-configuration-operational",
            modifier = Modifier.padding(innerPadding),
        ) { pane ->
            when {
                pane == SyncPane.LOADING -> Box(Modifier.fillMaxSize())
                state.syncUiState is SyncUiState.Authenticating -> AuthenticatingContent()
                pane == SyncPane.OPERATIONAL -> SyncOperationalContent(
                    state = state,
                    onIntent = viewModel::onIntent,
                    onReconnectGoogle = onConnectGoogle,
                    onManage = { manualShowConfig = true },
                )
                else -> SyncConfigurationContent(
                    state = state,
                    isGoogleAuthenticating = isGoogleAuthenticating,
                    isGoogleConfigured = isGoogleConfigured,
                    onConnectGoogle = onConnectGoogle,
                    onDisconnectGoogle = { manualShowConfig = false; onDisconnectGoogle() },
                    onOpenLocalBackup = onOpenLocalBackup,
                    isWebDavConnecting = isWebDavConnecting,
                    onConnectWebDav = onConnectWebDav,
                    onDisconnectWebDav = onDisconnectWebDav,
                )
            }
        }
    }
}

@Composable
private fun AuthenticatingContent() {
    Column(
        modifier = Modifier.fillMaxSize().padding(InkToneSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(InkToneSpacing.lg))
        Text(stringResource(R.string.sync_connecting))
    }
}

@Composable
private fun SyncConfigurationContent(
    state: SyncScreenState,
    isGoogleAuthenticating: Boolean,
    isGoogleConfigured: Boolean,
    onConnectGoogle: () -> Unit,
    onDisconnectGoogle: () -> Unit,
    onOpenLocalBackup: () -> Unit,
    isWebDavConnecting: Boolean,
    onConnectWebDav: (url: String, username: String, password: String) -> Unit,
    onDisconnectWebDav: () -> Unit,
) {
    val account = (state.syncUiState as? SyncUiState.Configured)?.account
        ?: (state.syncUiState as? SyncUiState.Syncing)?.account
    val isWebDavActive = account?.provider == SyncProviderId.WEBDAV
    val isGoogleActive = account?.provider == SyncProviderId.GOOGLE_DRIVE

    // Défilement et marge du clavier : la saisie WebDAV ouvre le clavier, qui
    // masquait sinon « Tester et connecter » et la carte suivante.
    Column(
        modifier = Modifier
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(start = InkToneSpacing.lg, end = InkToneSpacing.lg, bottom = InkToneSpacing.md)
            .padding(bottom = LocalBottomBarInset.current),
    ) {
        // Ce que la synchronisation transporte réellement (BackupPayload), dit avant de
        // demander un compte : les livres eux-mêmes n'en font pas partie (audit UX 22).
        Text(
            stringResource(R.string.sync_what_is_synced),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = InkToneSpacing.sm),
        )
        // Sans OAuth dans ce build, Google Drive est une fonction absente, pas
        // un message à montrer à chaque visite : la carte n'est pas composée
        // (audit UI P2-14). Un compte déjà connecté reste visible.
        if (isGoogleConfigured || isGoogleActive) {
            InkToneSectionHeader(GOOGLE_DRIVE)
            GoogleDriveCard(
                syncUiState = state.syncUiState,
                isAuthenticating = isGoogleAuthenticating,
                isOtherProviderActive = isWebDavActive,
                onConnect = onConnectGoogle,
                onDisconnect = onDisconnectGoogle,
            )
        }
        InkToneSectionHeader(stringResource(R.string.sync_personal_server))
        WebDavCard(
            isActive = isWebDavActive,
            isOtherProviderActive = isGoogleActive,
            isConnecting = isWebDavConnecting,
            host = account?.takeIf { isWebDavActive }?.accountLabel,
            onConnect = onConnectWebDav,
            onDisconnect = onDisconnectWebDav,
        )
        InkToneSectionHeader(stringResource(R.string.sync_local_file))
        LocalBackupCard(onOpenLocalBackup)
    }
}

@Composable
private fun GoogleDriveCard(
    syncUiState: SyncUiState,
    isAuthenticating: Boolean,
    isOtherProviderActive: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    val account = when (syncUiState) {
        is SyncUiState.Configured -> syncUiState.account
        is SyncUiState.Syncing -> syncUiState.account
        else -> null
    }
    val isActive = account != null
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    InkToneCard(
        containerColor = when {
            isOtherProviderActive -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else -> Color.Unspecified
        },
        border = if (isActive && !isOtherProviderActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(Modifier.padding(InkToneSpacing.lg)) {
            if (isActive && account != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        AppIcon(AppSymbol.CloudConnected, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.width(InkToneSpacing.sm))
                    Column {
                        // Portée volontairement limitée à drive.appdata (décision
                        // actée) : aucune adresse e-mail réelle n'est disponible
                        // sans étendre la portée OAuth — écart déclaré plutôt
                        // qu'un e-mail inventé ou une portée élargie en douce.
                        Text(stringResource(R.string.sync_google_account), style = MaterialTheme.typography.bodyMedium)
                        Text(
                            stringResource(R.string.sync_connected),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Spacer(Modifier.height(InkToneSpacing.md))
                OutlinedButton(onClick = { showDisconnectConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.sync_disconnect))
                }
            } else {
                if (isOtherProviderActive) {
                    // Lot 19 — exclusivité mutuelle WebDAV/Google Drive
                    // (décision actée) : la carte est grisée, pas un
                    // contrôle décoratif — le message explique pourquoi.
                    Text(
                        stringResource(R.string.sync_disable_webdav_first),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(InkToneSpacing.sm))
                }
                Button(
                    onClick = onConnect,
                    enabled = !isAuthenticating && !isOtherProviderActive,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isAuthenticating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(InkToneSpacing.xs))
                    }
                    Text(stringResource(R.string.sync_sign_in_google))
                }
            }
        }
    }

    if (showDisconnectConfirm) {
        // Retour Issa (vérification device) : la déconnexion agissait
        // sans confirmation, un seul appui malheureux suffisait à
        // rompre le lien. Même patron que ConfirmDialog (feature/settings).
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = { Text(stringResource(R.string.sync_disconnect_drive_title)) },
            text = { Text(stringResource(R.string.sync_disconnect_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDisconnectConfirm = false
                        onDisconnect()
                    },
                ) { Text(stringResource(R.string.sync_disconnect), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDisconnectConfirm = false }) { Text(stringResource(DesignR.string.common_cancel)) } },
        )
    }
}

@Composable
private fun WebDavCard(
    isActive: Boolean,
    isOtherProviderActive: Boolean,
    isConnecting: Boolean,
    host: String?,
    onConnect: (url: String, username: String, password: String) -> Unit,
    onDisconnect: () -> Unit,
) {
    var url by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showDisconnectConfirm by remember { mutableStateOf(false) }

    InkToneCard(
        containerColor = when {
            isOtherProviderActive -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
            else -> Color.Unspecified
        },
        border = if (isActive && !isOtherProviderActive) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(Modifier.padding(InkToneSpacing.lg)) {
            if (isActive) {
                // Le mot de passe persisté n'est jamais ré-affiché (secret,
                // même discipline que le jeton OAuth) : l'état actif montre
                // l'hôte lié + « Connecté », pas les champs d'édition.
                Spacer(Modifier.height(InkToneSpacing.sm))
                Text(stringResource(R.string.sync_connected), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                host?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(InkToneSpacing.md))
                OutlinedButton(onClick = { showDisconnectConfirm = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.sync_disconnect))
                }
            } else {
                Text(
                    stringResource(R.string.sync_personal_server_help),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(InkToneSpacing.md))
                if (isOtherProviderActive) {
                    Text(
                        stringResource(R.string.sync_disable_drive_first),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(InkToneSpacing.sm))
                }
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.sync_server_address)) },
                    placeholder = { Text(stringResource(R.string.sync_server_placeholder)) },
                    singleLine = true,
                    // Clavier d'adresse, sans correction : le clavier texte glissait espaces et
                    // majuscules après chaque point, l'adresse du serveur devenait fausse.
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    enabled = !isOtherProviderActive,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(InkToneSpacing.sm))
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.sync_username)) },
                    singleLine = true,
                    // Clavier d'e-mail : sans lui, le clavier glisse une espace après chaque point (« issa. test »).
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                    enabled = !isOtherProviderActive,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(InkToneSpacing.sm))
                OutlinedTextField(
                    shape = InkToneTextField.shape,
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.sync_password)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    enabled = !isOtherProviderActive,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(InkToneSpacing.md))
                Button(
                    onClick = { onConnect(url.trim(), username, password) },
                    enabled = !isConnecting && !isOtherProviderActive && url.isNotBlank() && username.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isConnecting) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(InkToneSpacing.xs))
                    }
                    Text(stringResource(R.string.sync_test_and_connect))
                }
            }
        }
    }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = { Text(stringResource(R.string.sync_disconnect_webdav_title)) },
            text = { Text(stringResource(R.string.sync_disconnect_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDisconnectConfirm = false
                        onDisconnect()
                    },
                ) { Text(stringResource(R.string.sync_disconnect), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showDisconnectConfirm = false }) { Text(stringResource(DesignR.string.common_cancel)) } },
        )
    }
}

@Composable
private fun LocalBackupCard(onOpenLocalBackup: () -> Unit) {
    InkToneCard {
        Column(Modifier.padding(InkToneSpacing.lg)) {
            Text(
                stringResource(R.string.sync_local_backup_detail),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(InkToneSpacing.md))
            OutlinedButton(onClick = onOpenLocalBackup, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sync_open_in_settings)) }
        }
    }
}

/**
 * Écran Opérationnel / Dashboard (tâche 11.8) : header profil, action
 * rapide, flotte d'appareils, deux interrupteurs, journal d'activité.
 * Bannière persistante en tête si la dernière synchronisation a échoué,
 * automatique ou manuelle : elle en dit la cause et l'action utile.
 */
@Composable
private fun SyncOperationalContent(
    state: SyncScreenState,
    onIntent: (SyncIntent) -> Unit,
    onReconnectGoogle: () -> Unit,
    onManage: () -> Unit,
) {
    val account = when (val syncUiState = state.syncUiState) {
        is SyncUiState.Configured -> syncUiState.account
        is SyncUiState.Syncing -> syncUiState.account
        else -> null
    } ?: return
    val isSyncing = state.syncUiState is SyncUiState.Syncing

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = InkToneSpacing.lg),
        contentPadding = PaddingValues(vertical = InkToneSpacing.md).withBottomBarInset(),
        verticalArrangement = Arrangement.spacedBy(InkToneSpacing.lg),
    ) {
        if (account.lastAutoSyncFailed) {
            item {
                SyncFailedBanner(
                    account = account,
                    onRetry = { onIntent(SyncIntent.SynchronizeNow) },
                    onReconnectGoogle = onReconnectGoogle,
                    onManage = onManage,
                )
            }
        }
        item { ProfileHeader(account) }
        item {
            QuickSyncAction(
                lastSyncAt = account.lastSyncAt,
                isSyncing = isSyncing,
                onSynchronizeNow = { onIntent(SyncIntent.SynchronizeNow) },
            )
        }
        item {
            DeviceFleetCard(
                fleet = state.fleet,
                currentDeviceId = state.currentDeviceId,
                onRemoveDevice = { onIntent(SyncIntent.RemoveDevice(it)) },
            )
        }
        item {
            SyncTogglesCard(
                autoEnabled = state.syncAutoEnabled,
                wifiOnly = state.syncWifiOnly,
                onSetAutoEnabled = { onIntent(SyncIntent.SetAutoSyncEnabled(it)) },
                onSetWifiOnly = { onIntent(SyncIntent.SetWifiOnly(it)) },
            )
        }
        item { ActivityLogCard(state.activityLog) }
    }
}

/**
 * Échec de la dernière synchronisation, avec ce qu'il faut faire : une autorisation Google
 * expirée se renouvelle d'un appui, des identifiants WebDAV refusés se corrigent dans « Gérer ».
 * « Réessayer » n'aurait rien changé à ces deux cas.
 */
@Composable
private fun SyncFailedBanner(
    account: SyncAccount,
    onRetry: () -> Unit,
    onReconnectGoogle: () -> Unit,
    onManage: () -> Unit,
) {
    val expired = account.lastFailureReason == SyncFailureReason.INVALID_TOKEN
    val message = when (account.lastFailureReason) {
        SyncFailureReason.INVALID_TOKEN -> if (account.provider == SyncProviderId.GOOGLE_DRIVE) R.string.sync_failed_google_expired else R.string.sync_failed_webdav_refused
        SyncFailureReason.NETWORK -> R.string.sync_failed_network
        SyncFailureReason.INSECURE_CONNECTION -> R.string.sync_failed_webdav_https
        SyncFailureReason.QUOTA_EXCEEDED -> R.string.sync_failed_quota
        SyncFailureReason.NOT_FOUND, SyncFailureReason.UNKNOWN, null -> R.string.sync_failed
    }
    val (actionLabel, action) = when {
        expired && account.provider == SyncProviderId.GOOGLE_DRIVE -> R.string.sync_reconnect to onReconnectGoogle
        expired -> R.string.sync_manage to onManage
        else -> R.string.sync_retry to onRetry
    }
    InkToneCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
        Row(Modifier.padding(start = InkToneSpacing.lg, top = InkToneSpacing.sm, end = InkToneSpacing.sm, bottom = InkToneSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(AppSymbol.Error, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(InkToneSpacing.md))
            Text(
                stringResource(message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            // L'action dans le bandeau même, plutôt qu'un renvoi « ci-dessous » (audit UI P2-12).
            TextButton(onClick = action) {
                Text(stringResource(actionLabel), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
    }
}

@Composable
private fun ProfileHeader(account: SyncAccount) {
    // Le libellé Google est une phrase fixe (portée drive.appdata, pas d'e-mail) :
    // on nomme le fournisseur, et l'hôte seulement pour WebDAV.
    val (providerName, detail) = when (account.provider) {
        SyncProviderId.GOOGLE_DRIVE -> GOOGLE_DRIVE to stringResource(R.string.sync_connected)
        SyncProviderId.WEBDAV -> stringResource(R.string.sync_personal_server) to stringResource(R.string.sync_connected_to, account.accountLabel)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            AppIcon(AppSymbol.CloudConnected, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.width(InkToneSpacing.md))
        Column {
            Text(providerName, style = MaterialTheme.typography.titleMedium)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QuickSyncAction(lastSyncAt: Long?, isSyncing: Boolean, onSynchronizeNow: () -> Unit) {
    Column {
        Text(
            lastSyncAt?.let { stringResource(R.string.sync_last_sync, relativeTimeText(it).resolve()) } ?: stringResource(R.string.sync_never),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(InkToneSpacing.sm))
        // Tâche 11.9, point 6 — le bouton se désactive dès que l'état
        // reflète une synchro en cours (SyncUiState.Syncing), qu'elle ait
        // été déclenchée ici ou par le Worker automatique.
        Button(onClick = onSynchronizeNow, enabled = !isSyncing, modifier = Modifier.fillMaxWidth()) {
            if (isSyncing) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(InkToneSpacing.sm))
                Text(stringResource(R.string.sync_syncing))
            } else {
                Text(stringResource(R.string.sync_now))
            }
        }
    }
}

@Composable
private fun DeviceFleetCard(fleet: List<DeviceFleetEntry>, currentDeviceId: String?, onRemoveDevice: (String) -> Unit) {
    // En-tête et carte empilés : un item de LazyColumn superposerait ses enfants.
    Column {
        InkToneSectionHeader(stringResource(R.string.sync_devices, fleet.size))
        InkToneCard {
            Column(Modifier.padding(InkToneSpacing.lg)) {
                if (fleet.isEmpty()) {
                    Text(
                        stringResource(R.string.sync_no_device),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                fleet.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider()
                    DeviceRow(entry, isCurrent = entry.deviceId == currentDeviceId, onRemove = { onRemoveDevice(entry.deviceId) })
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(entry: DeviceFleetEntry, isCurrent: Boolean, onRemove: () -> Unit) {
    var showRemoveConfirm by remember { mutableStateOf(false) }
    // Fraîcheur arbitraire à 24h — un point vert signifie "vu récemment",
    // jamais "en ligne maintenant" (aucun signal de présence, tâche 11.8).
    val isFresh = System.currentTimeMillis() - entry.lastActiveAt < DateUtils.DAY_IN_MILLIS

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(AppSymbol.Device, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(InkToneSpacing.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(entry.displayName, style = MaterialTheme.typography.bodyMedium)
                if (isCurrent) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(R.string.sync_this_device),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                stringResource(R.string.sync_seen, relativeTimeText(entry.lastActiveAt).resolve()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Box(
            Modifier.size(8.dp).clip(CircleShape)
                .background(if (isFresh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        )
        // Retirer l'appareil courant n'aurait aucun sens : il réapparaîtrait
        // à la prochaine synchronisation.
        if (!isCurrent) {
            Spacer(Modifier.width(InkToneSpacing.sm))
            IconButton(onClick = { showRemoveConfirm = true }) {
                AppIcon(AppSymbol.Delete, contentDescription = stringResource(R.string.sync_remove_device, entry.displayName))
            }
        } else {
            // Garde les points de fraîcheur alignés d'une ligne à l'autre.
            Spacer(Modifier.width(56.dp))
        }
    }

    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text(stringResource(R.string.sync_remove_title)) },
            // Libellé volontairement pas "Révoquer" (tâche 11.8) : sans
            // serveur, ce n'est qu'un nettoyage de liste, aucune sécurité
            // n'est retirée — l'appareil réapparaît s'il se synchronise à nouveau.
            text = { Text(stringResource(R.string.sync_remove_message, entry.displayName)) },
            confirmButton = {
                TextButton(onClick = { showRemoveConfirm = false; onRemove() }) {
                    Text(stringResource(R.string.sync_remove), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showRemoveConfirm = false }) { Text(stringResource(DesignR.string.common_cancel)) } },
        )
    }
}

@Composable
private fun SyncTogglesCard(autoEnabled: Boolean, wifiOnly: Boolean, onSetAutoEnabled: (Boolean) -> Unit, onSetWifiOnly: (Boolean) -> Unit) {
    InkToneCard {
        Column(Modifier.padding(vertical = InkToneSpacing.sm)) {
            ToggleRow(
                label = stringResource(R.string.sync_auto),
                checked = autoEnabled,
                enabled = true,
                onCheckedChange = onSetAutoEnabled,
            )
            // Grisé quand l'auto-sync est éteinte — même patron que
            // l'intervalle de repos oculaire (feature/settings, lot 6) :
            // rien à restreindre s'il n'y a pas de synchro automatique.
            ToggleRow(
                label = stringResource(R.string.sync_wifi_only),
                checked = wifiOnly,
                enabled = autoEnabled,
                onCheckedChange = onSetWifiOnly,
            )
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val contentColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, onValueChange = onCheckedChange, role = Role.Switch)
            .padding(horizontal = InkToneSpacing.lg, vertical = InkToneSpacing.md),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = contentColor, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun ActivityLogCard(events: List<SyncActivityEvent>) {
    // En-tête et carte empilés : un item de LazyColumn superposerait ses enfants.
    Column {
        InkToneSectionHeader(stringResource(R.string.sync_activity_log))
        InkToneCard {
            Column(Modifier.padding(InkToneSpacing.lg)) {
                if (events.isEmpty()) {
                    Text(
                        stringResource(R.string.sync_no_event),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                events.forEachIndexed { index, event ->
                    if (index > 0) HorizontalDivider()
                    ActivityRow(event)
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(event: SyncActivityEvent) {
    // Icône de forme distincte par type (tâche 11.8/11.9, point 9) — la
    // couleur vient en renfort, jamais seule (daltonisme/TalkBack).
    val (icon, tint) = when (event.type) {
        SyncActivityEventType.SUCCESS -> AppSymbol.Success to MaterialTheme.colorScheme.primary
        SyncActivityEventType.NETWORK_FAILURE -> AppSymbol.Error to MaterialTheme.colorScheme.error
        SyncActivityEventType.MANUAL_SYNC -> AppSymbol.Refresh to MaterialTheme.colorScheme.onSurfaceVariant
        SyncActivityEventType.SESSIONS_SKIPPED -> AppSymbol.Warning to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = InkToneSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(InkToneSpacing.md))
        Text(activityText(event).resolve(), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(relativeTimeText(event.occurredAt).resolve(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Texte d'un événement du journal, dans la langue de cet appareil. */
internal fun activityText(event: SyncActivityEvent): UiText = when (event.type) {
    SyncActivityEventType.SUCCESS -> UiText(R.string.sync_event_success)
    SyncActivityEventType.MANUAL_SYNC -> UiText(R.string.sync_event_manual)
    SyncActivityEventType.SESSIONS_SKIPPED -> UiText.Plural(R.plurals.sync_event_sessions_skipped, event.count)
    SyncActivityEventType.NETWORK_FAILURE -> UiText(
        when (event.failureReason) {
            SyncFailureReason.INVALID_TOKEN -> R.string.sync_event_failed_token
            SyncFailureReason.QUOTA_EXCEEDED -> R.string.sync_event_failed_quota
            SyncFailureReason.NETWORK -> R.string.sync_event_failed_network
            SyncFailureReason.INSECURE_CONNECTION -> R.string.sync_event_failed_https
            SyncFailureReason.NOT_FOUND -> R.string.sync_event_failed_not_found
            SyncFailureReason.UNKNOWN, null -> R.string.sync_event_failed
        },
    )
}

// Noms propres des fournisseurs, identiques dans toutes les langues.
private const val GOOGLE_DRIVE = "Google Drive"

private enum class SyncPane { LOADING, CONFIGURATION, OPERATIONAL }
