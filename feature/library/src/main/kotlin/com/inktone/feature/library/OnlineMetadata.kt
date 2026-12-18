package com.inktone.feature.library

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import com.inktone.core.designsystem.InkToneSpacing
import com.inktone.core.designsystem.R as DesignR
import com.inktone.domain.model.OnlineMetadata
import com.inktone.domain.model.OnlineMetadataLookup
import com.inktone.domain.model.OnlineMetadataSelection
import com.inktone.domain.model.Publication
import com.inktone.domain.model.genres
import com.inktone.domain.repository.PreferencesRepository
import com.inktone.domain.usecase.ApplyOnlineMetadataUseCase
import com.inktone.domain.usecase.FindOnlineMetadataUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface OnlineMetadataUiState {
    data object Idle : OnlineMetadataUiState
    data object Searching : OnlineMetadataUiState
    data class Found(val metadata: OnlineMetadata) : OnlineMetadataUiState
    data object NotFound : OnlineMetadataUiState
    data object Unreachable : OnlineMetadataUiState
    data object Applying : OnlineMetadataUiState
}

sealed interface OnlineMetadataIntent {
    data class Search(val publicationId: String) : OnlineMetadataIntent
    data class Apply(val publicationId: String, val selection: OnlineMetadataSelection) : OnlineMetadataIntent
    data object Dismiss : OnlineMetadataIntent
}

enum class OnlineMetadataEffect { APPLIED, COVER_FAILED }

/** Fiche cherchée sur Open Library depuis les Détails d'un livre, puis appliquée champ par champ. */
@HiltViewModel
class OnlineMetadataViewModel @Inject constructor(
    preferencesRepository: PreferencesRepository,
    private val findOnlineMetadata: FindOnlineMetadataUseCase,
    private val applyOnlineMetadata: ApplyOnlineMetadataUseCase,
) : ViewModel() {

    val enabled: StateFlow<Boolean> = preferencesRepository.observe()
        .map { it.onlineMetadataEnabled }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _state = MutableStateFlow<OnlineMetadataUiState>(OnlineMetadataUiState.Idle)
    val state: StateFlow<OnlineMetadataUiState> = _state.asStateFlow()

    private val _effects = Channel<OnlineMetadataEffect>(Channel.BUFFERED)
    val effects: Flow<OnlineMetadataEffect> = _effects.receiveAsFlow()

    fun onIntent(intent: OnlineMetadataIntent) {
        when (intent) {
            is OnlineMetadataIntent.Search -> viewModelScope.launch {
                _state.value = OnlineMetadataUiState.Searching
                _state.value = when (val lookup = findOnlineMetadata(intent.publicationId)) {
                    is OnlineMetadataLookup.Found -> OnlineMetadataUiState.Found(lookup.metadata)
                    OnlineMetadataLookup.NotFound -> OnlineMetadataUiState.NotFound
                    OnlineMetadataLookup.Unreachable -> OnlineMetadataUiState.Unreachable
                    OnlineMetadataLookup.Disabled -> OnlineMetadataUiState.Idle
                }
            }
            is OnlineMetadataIntent.Apply -> viewModelScope.launch {
                _state.value = OnlineMetadataUiState.Applying
                val coverApplied = applyOnlineMetadata(intent.publicationId, intent.selection)
                _state.value = OnlineMetadataUiState.Idle
                _effects.send(if (coverApplied) OnlineMetadataEffect.APPLIED else OnlineMetadataEffect.COVER_FAILED)
            }
            OnlineMetadataIntent.Dismiss -> _state.value = OnlineMetadataUiState.Idle
        }
    }
}

/** Bouton de l'écran de correction, visible seulement quand le lecteur a activé les fiches en ligne, et sa feuille. */
@Composable
internal fun OnlineMetadataAction(publication: Publication) {
    val viewModel: OnlineMetadataViewModel = hiltViewModel(key = "online-metadata-${publication.id}")
    val enabled by viewModel.enabled.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            val message = when (effect) {
                OnlineMetadataEffect.APPLIED -> R.string.online_metadata_applied
                OnlineMetadataEffect.COVER_FAILED -> R.string.online_metadata_cover_failed
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    if (!enabled) return
    TextButton(onClick = { viewModel.onIntent(OnlineMetadataIntent.Search(publication.id)) }) {
        Text(stringResource(R.string.online_metadata_search))
    }
    if (state != OnlineMetadataUiState.Idle) {
        OnlineMetadataSheet(publication, state, viewModel::onIntent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OnlineMetadataSheet(
    publication: Publication,
    state: OnlineMetadataUiState,
    onIntent: (OnlineMetadataIntent) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = { onIntent(OnlineMetadataIntent.Dismiss) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier
                .padding(horizontal = InkToneSpacing.xl)
                .padding(bottom = InkToneSpacing.xxl)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                stringResource(R.string.online_metadata_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(InkToneSpacing.md))
            when (state) {
                OnlineMetadataUiState.Searching, OnlineMetadataUiState.Applying, OnlineMetadataUiState.Idle ->
                    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                OnlineMetadataUiState.NotFound -> Message(stringResource(R.string.online_metadata_not_found), onIntent)
                OnlineMetadataUiState.Unreachable -> Message(stringResource(R.string.online_metadata_unreachable), onIntent)
                is OnlineMetadataUiState.Found -> FoundMetadata(publication, state.metadata, onIntent)
            }
        }
    }
}

@Composable
private fun Message(text: String, onIntent: (OnlineMetadataIntent) -> Unit) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(InkToneSpacing.md))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { onIntent(OnlineMetadataIntent.Dismiss) }) { Text(stringResource(DesignR.string.common_ok)) }
    }
}

/** Champs trouvés, chacun à cocher ; coché d'avance quand le livre n'en a pas. */
@Composable
private fun FoundMetadata(publication: Publication, metadata: OnlineMetadata, onIntent: (OnlineMetadataIntent) -> Unit) {
    val description = metadata.description?.takeIf { it != publication.description }
    // Des genres choisis par le lecteur l'emportent sur les sujets : les changer n'y ferait rien.
    val genres = metadata.genres.takeIf { it.isNotEmpty() && publication.chosenGenres == null && it != publication.genres }
    val coverUrl = metadata.coverUrl
    var keepDescription by rememberSaveable { mutableStateOf(description != null && publication.description.isNullOrBlank()) }
    var keepGenres by rememberSaveable { mutableStateOf(genres != null && publication.genres.isEmpty()) }
    var keepCover by rememberSaveable { mutableStateOf(coverUrl != null && publication.coverUri == null) }

    Text(
        stringResource(R.string.online_metadata_match, metadata.title, metadata.authors.joinToString()),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (description == null && genres == null && coverUrl == null) {
        Spacer(Modifier.height(InkToneSpacing.md))
        Message(stringResource(R.string.online_metadata_nothing_new), onIntent)
        return
    }
    Spacer(Modifier.height(InkToneSpacing.sm))
    if (coverUrl != null) {
        FieldChoice(stringResource(R.string.online_metadata_cover), keepCover, { keepCover = it }) {
            AsyncImage(
                model = coverUrl,
                contentDescription = null,
                modifier = Modifier.width(96.dp).padding(top = InkToneSpacing.xs),
            )
        }
    }
    if (description != null) {
        FieldChoice(stringResource(R.string.online_metadata_description), keepDescription, { keepDescription = it }) {
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (genres != null) {
        FieldChoice(stringResource(R.string.genres_title), keepGenres, { keepGenres = it }) {
            Text(
                genres.map { stringResource(it.labelRes) }.joinToString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Spacer(Modifier.height(InkToneSpacing.md))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { onIntent(OnlineMetadataIntent.Dismiss) }) { Text(stringResource(DesignR.string.common_cancel)) }
        TextButton(
            enabled = keepDescription || keepGenres || keepCover,
            onClick = {
                onIntent(
                    OnlineMetadataIntent.Apply(
                        publication.id,
                        OnlineMetadataSelection(
                            description = description.takeIf { keepDescription },
                            subjects = metadata.subjects.takeIf { keepGenres },
                            coverUrl = coverUrl.takeIf { keepCover },
                        ),
                    ),
                )
            },
        ) { Text(stringResource(R.string.online_metadata_apply)) }
    }
}

@Composable
private fun FieldChoice(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, content: @Composable () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) }
            .padding(vertical = InkToneSpacing.sm),
        verticalAlignment = Alignment.Top,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(end = InkToneSpacing.md))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}
