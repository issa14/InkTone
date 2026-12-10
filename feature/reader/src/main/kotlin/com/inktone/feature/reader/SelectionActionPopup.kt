package com.inktone.feature.reader

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalConfiguration
import com.inktone.core.designsystem.InkToneSpacing

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.inktone.core.designsystem.AppIcon
import com.inktone.core.designsystem.AppSymbol
import com.inktone.core.designsystem.InkToneTextField
import com.inktone.core.designsystem.R as DesignR
import com.inktone.domain.model.AnnotationColor
import com.inktone.domain.model.AnnotationKind
import com.inktone.feature.reader.selection.TextApp
import com.inktone.feature.reader.selection.isDefinable
import com.inktone.feature.reader.selection.launchAssistant
import com.inktone.feature.reader.selection.launchDictionary
import com.inktone.feature.reader.selection.queryAssistantApps
import com.inktone.feature.reader.selection.queryDictionaryApps

/**
 * Tâche 3c.4 — remplace `AnnotationColorPicker` en position fixe basse
 * d'écran par un bloc positionné **près de la sélection**. Quatre options
 * de premier niveau (Copier · Surligner · Note · un overflow « Plus
 * d'actions » menant à Partager, Lot 21 tâche 7), plus « Définir » sur un
 * mot ou une courte locution, « Demander à l'IA » dans l'overflow. La couleur reste un
 * second temps (`Surligner` seulement) — cible confirmée
 * (`UX_FLOW_DESIGN.md` § popup de sélection de texte, Signet
 * volontairement absent : un signet marque une position, pas une plage).
 *
 * S'applique à la sélection libre au mot (voir `ReaderUiState.freeSelectionRange`,
 * `PagedChapterContent.PageBlock`/`ReaderScreen.ParagraphText`) — seul
 * modèle de sélection de texte du lecteur.
 *
 * **Cycle de vie (Phase 2 de la refonte de la sélection)** : ce popup
 * n'est monté que lorsque l'unité adressable a remonté des bornes fenêtre
 * depuis `TextToolbar.showMenu()`, c'est-à-dire quand le geste de
 * sélection est TERMINÉ (doigt levé). `selectionBoundsInWindow == null`
 * signifie « glissement de poignée en cours » : rien ne doit s'afficher,
 * la loupe native doit rester dégagée — d'où le retour anticipé
 * ci-dessous, qui rend aussi le popup apatride entre deux gestes (mode
 * ACTIONS, texte de note vide à chaque réapparition).
 *
 * **Disposition (Lot 23, tâche 7, ancrage en bas essayé puis abandonné
 * après vérification device)** : un ancrage en bas d'écran pleine largeur,
 * inspiré de Moon+ Reader, a été tenté puis écarté — retour direct d'Issa
 * après usage réel : la distance main-œil pour un texte en haut d'écran et
 * la rupture du lien spatial avec la sélection l'emportaient sur l'intérêt
 * du panneau plus large. Ancrage près de la sélection restauré, disposition
 * d'origine de la Tâche 3c.4 ; les ajouts de ce Lot
 * (type d'annotation, pastilles, éditeur personnalisé) vivent dans
 * `AnnotationColorPicker`, indépendant du conteneur qui le positionne —
 * aucun autre changement nécessaire.
 */
private enum class SelectionPopupMode { ACTIONS, COLOR_PICKER, NOTE_INPUT, MORE, DICTIONARY_PICKER, ASSISTANT_PICKER }

@Composable
fun SelectionActionPopup(
    selectedText: String,
    selectionBoundsInWindow: Rect?,
    onHighlight: (AnnotationColor, AnnotationKind) -> Unit,
    onSaveNote: (String, AnnotationColor, AnnotationKind) -> Unit,
    onDismiss: () -> Unit,
    // Lot 21, tâche 7 — contexte du partage (« Titre — Auteur — Chapitre
    // X », construit par l'appelant). `null`/vide → on partage le texte
    // seul. Paramètre à défaut : aucun changement pour les appelants
    // existants ni pour les tests.
    shareContext: String? = null,
    // Lot 22, tâche 12 — couleurs récemment utilisées, transmises telles
    // quelles à AnnotationColorPicker.
    recentColors: List<AnnotationColor> = emptyList(),
    // Audit UX D50 (partie page) : non nul quand une sélection laissée sur une
    // autre page peut être étendue jusqu'au mot qui vient d'être choisi.
    onExtend: (() -> Unit)? = null,
    // Applications retenues (composant `paquet/classe`) pour « Définir », selon la langue du
    // livre, et pour « Demander à l'IA » ; `null` : la première utilisation les fait choisir.
    dictionaryApp: String? = null,
    assistantApp: String? = null,
    onDictionaryAppChosen: (String) -> Unit = {},
    onAssistantAppChosen: (String) -> Unit = {},
) {
    if (selectionBoundsInWindow == null) return

    var mode by remember { mutableStateOf(SelectionPopupMode.ACTIONS) }
    var pendingColor by remember { mutableStateOf(AnnotationColor.YELLOW) }
    // Lot 23, tâche 6 — type par défaut HIGHLIGHT (comportement identique
    // à avant ce Lot tant que l'utilisateur ne choisit pas autre chose).
    var pendingKind by remember { mutableStateOf(AnnotationKind.HIGHLIGHT) }
    var noteText by remember { mutableStateOf("") }
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val noteFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    // Bug réel trouvé sur appareil pendant la vérification du lot 3c :
    // cliquer sur le champ « Note » ne faisait pas apparaître le clavier.
    // `Popup` est NON focusable par défaut (PopupProperties(focusable =
    // false), pensé pour les tooltips/menus qui ne doivent pas voler le
    // focus) — un OutlinedTextField à l'intérieur ne peut alors jamais
    // recevoir le focus, donc jamais déclencher l'IME. `focusable = true`
    // uniquement en mode NOTE_INPUT (voir plus bas), plus une demande de
    // focus explicite au passage dans ce mode (un TextField ne se focus
    // jamais tout seul à sa composition).
    //
    // Bug réel trouvé sur appareil (palier 3f.2, diagnostic dédié) :
    // `focusable = true` posé sans condition sur TOUT le Popup (donc dès
    // le mode ACTIONS, avant même que l'utilisateur touche « Note »)
    // volait le focus de FENÊTRE Android à la zone de lecture dès qu'une
    // sélection existait — `BasicTextField` masque alors ses poignées et
    // sa loupe natives dès que sa fenêtre hôte n'est plus focus (même
    // logique que le natif `EditText` : ce n'est pas un bug de Compose,
    // c'est notre propre popup qui volait le focus trop tôt). Restreint
    // désormais au SEUL mode qui a réellement besoin du clavier.
    LaunchedEffect(mode) {
        if (mode == SelectionPopupMode.NOTE_INPUT) {
            noteFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val term = selectedText.trim()
    val assistantPrompt = if (shareContext.isNullOrBlank()) {
        stringResource(R.string.selection_assistant_prompt_plain, term)
    } else {
        stringResource(R.string.selection_assistant_prompt, shareContext, term)
    }
    // Une application retenue puis désinstallée ne se lance plus : on la fait choisir à nouveau.
    val define: () -> Unit = {
        if (dictionaryApp != null && launchDictionary(context, dictionaryApp, term)) {
            onDismiss()
        } else {
            mode = SelectionPopupMode.DICTIONARY_PICKER
        }
    }
    val askAssistant: () -> Unit = {
        if (assistantApp != null && launchAssistant(context, assistantApp, assistantPrompt)) {
            onDismiss()
        } else {
            mode = SelectionPopupMode.ASSISTANT_PICKER
        }
    }

    val density = LocalDensity.current
    val positionProvider = remember(selectionBoundsInWindow, density) {
        SelectionPopupPositionProvider(selectionBoundsInWindow, with(density) { 8.dp.roundToPx() })
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        // Bug réel trouvé sur appareil, pile d'appels à l'appui
        // (`PopupLayout.onTouchEvent` → `onDismissRequest` →
        // `clearSelectionAndPopup`) : tout toucher HORS de la surface du
        // popup déclenchait `onDismissRequest`, donc la purge complète de la
        // sélection. Or les poignées de sélection natives sont, par
        // construction, hors de cette surface — saisir une poignée pour
        // ajuster la sélection la détruisait avant même le moindre
        // mouvement. Ce popup ne doit PAS se fermer sur un toucher
        // extérieur : l'annulation passe par le tap sur le texte
        // (`onValueChange`, seule source de vérité du tap) ou par une action
        // du popup lui-même.
        properties = PopupProperties(
            focusable = mode == SelectionPopupMode.NOTE_INPUT,
            dismissOnClickOutside = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
        ) {
            when (mode) {
                SelectionPopupMode.ACTIONS -> Column {
                    if (onExtend != null) {
                        PopupActionButton(icon = AppSymbol.Highlight, label = stringResource(R.string.selection_extend), onClick = onExtend)
                    }
                    // Icône au-dessus du libellé : cinq actions tiennent sur un écran de 360 dp,
                    // là où les boutons à libellé latéral en logeaient trois et l'overflow.
                    // Un appui surligne et ferme : la couleur n'attend plus un second écran (audit UX 10).
                    QuickHighlightRow(
                        recentColors = recentColors,
                        onHighlight = { color ->
                            onHighlight(color, AnnotationKind.HIGHLIGHT)
                            onDismiss()
                        },
                        onMore = { mode = SelectionPopupMode.COLOR_PICKER },
                        modifier = Modifier.padding(horizontal = InkToneSpacing.xs).padding(top = InkToneSpacing.xs),
                    )
                    Row(modifier = Modifier.padding(InkToneSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        CompactActionButton(icon = AppSymbol.Copy, label = stringResource(R.string.selection_copy)) {
                            clipboardManager.setText(AnnotatedString(selectedText))
                            Toast.makeText(context, context.getString(R.string.selection_copied), Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                        CompactActionButton(icon = AppSymbol.Note, label = stringResource(R.string.selection_note)) {
                            mode = SelectionPopupMode.NOTE_INPUT
                        }
                        // Un passage trop long pour un dictionnaire laisse sa place à l'IA,
                        // qui sait l'expliquer : la barre ne garde pas de trou (retour d'Issa, audit UX).
                        if (isDefinable(selectedText)) {
                            CompactActionButton(icon = AppSymbol.Dictionary, label = stringResource(R.string.selection_define), onClick = define)
                        } else {
                            CompactActionButton(icon = AppSymbol.Assistant, label = stringResource(R.string.selection_ask_ai), onClick = askAssistant)
                        }
                        // Lot 21, tâche 7 — « Partager » derrière un overflow
                        // « ⋮ » : quatre actions en premier niveau élargiraient
                        // la barre au-delà du raisonnable. L'action secondaire
                        // reste à un geste (un tap), jamais « Tout sélectionner ».
                        TextButton(onClick = { mode = SelectionPopupMode.MORE }) {
                            AppIcon(AppSymbol.MoreActions, contentDescription = stringResource(R.string.selection_more))
                        }
                    }
                }

                // Lot 24, décision 1 — chaque tap couleur/type applique
                // tout de suite (`onHighlight`), le popup reste en
                // COLOR_PICKER : aucun retour à ACTIONS ni fermeture ici,
                // seule une fermeture externe (tap hors sélection) y met
                // fin (voir KDoc de tête).
                SelectionPopupMode.COLOR_PICKER -> Column {
                    AnnotationColorPicker(
                        selected = pendingColor,
                        onApply = { color ->
                            pendingColor = color
                            onHighlight(color, pendingKind)
                        },
                        recentColors = recentColors,
                        selectedKind = pendingKind,
                        onSelectKind = { kind ->
                            pendingKind = kind
                            onHighlight(pendingColor, kind)
                        },
                    )
                    // Le sélecteur ne se fermait qu'en touchant ailleurs et ne
                    // permettait pas de revenir à « Note » (audit UX D52).
                    Row(modifier = Modifier.padding(horizontal = InkToneSpacing.xs)) {
                        TextButton(onClick = { mode = SelectionPopupMode.ACTIONS }) {
                            AppIcon(AppSymbol.Back, contentDescription = null, modifier = Modifier.padding(end = InkToneSpacing.xs))
                            Text(stringResource(DesignR.string.common_back))
                        }
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.selection_done)) }
                    }
                }

                // Lot 21, tâche 7 — « Partager » (ACTION_SEND) : texte
                // sélectionné + contexte titre/auteur/chapitre. Le popup
                // reste non-focusable ici (mode sans clavier) — la gestion
                // conditionnelle de `focusable` est INCHANGÉE (bug device
                // documenté : ne pas voler le focus à la zone de lecture).
                SelectionPopupMode.MORE -> Column(modifier = Modifier.padding(InkToneSpacing.xs)) {
                    if (isDefinable(selectedText)) {
                        PopupActionButton(icon = AppSymbol.Assistant, label = stringResource(R.string.selection_ask_ai), onClick = askAssistant)
                    }
                    PopupActionButton(icon = AppSymbol.Share, label = stringResource(R.string.selection_share)) {
                        shareSelection(context, selectedText, shareContext)
                        onDismiss()
                    }
                    // Le choix fait à la première utilisation se change ici, sans détour par les Réglages.
                    if (dictionaryApp != null && isDefinable(selectedText)) {
                        TextButton(onClick = { mode = SelectionPopupMode.DICTIONARY_PICKER }) {
                            Text(stringResource(R.string.selection_change_dictionary))
                        }
                    }
                    if (assistantApp != null) {
                        TextButton(onClick = { mode = SelectionPopupMode.ASSISTANT_PICKER }) {
                            Text(stringResource(R.string.selection_change_assistant))
                        }
                    }
                    TextButton(onClick = { mode = SelectionPopupMode.ACTIONS }) {
                        AppIcon(AppSymbol.Back, contentDescription = null, modifier = Modifier.padding(end = InkToneSpacing.xs))
                        Text(stringResource(DesignR.string.common_back))
                    }
                }

                SelectionPopupMode.DICTIONARY_PICKER -> TextAppPicker(
                    title = stringResource(R.string.selection_pick_dictionary),
                    emptyMessage = stringResource(R.string.selection_no_dictionary),
                    apps = remember { queryDictionaryApps(context) },
                    selected = dictionaryApp,
                    onPick = { app ->
                        onDictionaryAppChosen(app.component)
                        if (launchDictionary(context, app.component, term)) onDismiss()
                    },
                    onBack = { mode = SelectionPopupMode.ACTIONS },
                )

                SelectionPopupMode.ASSISTANT_PICKER -> TextAppPicker(
                    title = stringResource(R.string.selection_pick_assistant),
                    emptyMessage = stringResource(R.string.selection_no_assistant),
                    apps = remember { queryAssistantApps(context) },
                    selected = assistantApp,
                    onPick = { app ->
                        onAssistantAppChosen(app.component)
                        if (launchAssistant(context, app.component, assistantPrompt)) onDismiss()
                    },
                    onBack = { mode = SelectionPopupMode.ACTIONS },
                )

                SelectionPopupMode.NOTE_INPUT -> Column(modifier = Modifier.padding(InkToneSpacing.md).width(popupContentWidth(InkToneSpacing.md))) {
                    // Couleur et type de la note choisis ici, sans rien créer avant
                    // « Enregistrer » ; seul « Surligner » applique à chaque tap (audit UX D52).
                    AnnotationColorPicker(
                        selected = pendingColor,
                        onApply = { color -> pendingColor = color },
                        recentColors = recentColors,
                        selectedKind = pendingKind,
                        onSelectKind = { kind -> pendingKind = kind },
                    )
                    OutlinedTextField(
                        shape = InkToneTextField.shape,
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text(stringResource(R.string.selection_note)) },
                        modifier = Modifier.fillMaxWidth().focusRequester(noteFocusRequester),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = {
                            if (noteText.isNotBlank()) onSaveNote(noteText, pendingColor, pendingKind)
                        }),
                    )
                    Row(modifier = Modifier.padding(top = InkToneSpacing.sm)) {
                        TextButton(onClick = onDismiss) { Text(stringResource(DesignR.string.common_cancel)) }
                        Button(
                            onClick = { if (noteText.isNotBlank()) onSaveNote(noteText, pendingColor, pendingKind) },
                            enabled = noteText.isNotBlank(),
                        ) { Text(stringResource(R.string.selection_save)) }
                    }
                }
            }
        }
    }
}


@Composable
private fun CompactActionButton(icon: AppSymbol, label: String, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .widthIn(min = 64.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = InkToneSpacing.xs, vertical = InkToneSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(icon, contentDescription = null, tint = color)
        Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

/** Applications qui peuvent recevoir la sélection ; un tap retient l'application et l'ouvre. */
@Composable
private fun TextAppPicker(
    title: String,
    emptyMessage: String,
    apps: List<TextApp>,
    selected: String?,
    onPick: (TextApp) -> Unit,
    onBack: () -> Unit,
) {
    Column(modifier = Modifier.padding(InkToneSpacing.sm).width(popupContentWidth(InkToneSpacing.sm))) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(horizontal = InkToneSpacing.sm, vertical = InkToneSpacing.xs),
        )
        if (apps.isEmpty()) {
            Text(
                emptyMessage,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(InkToneSpacing.sm),
            )
        }
        Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
            apps.forEach { app ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { onPick(app) }
                        .padding(InkToneSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (app.icon != null) {
                        Image(app.icon, contentDescription = null, modifier = Modifier.size(32.dp))
                    } else {
                        Spacer(Modifier.size(32.dp))
                    }
                    Text(
                        app.label,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = InkToneSpacing.md).weight(1f),
                    )
                    if (app.component == selected) {
                        AppIcon(AppSymbol.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        TextButton(onClick = onBack) {
            AppIcon(AppSymbol.Back, contentDescription = null, modifier = Modifier.padding(end = InkToneSpacing.xs))
            Text(stringResource(DesignR.string.common_back))
        }
    }
}

@Composable
private fun PopupActionButton(icon: AppSymbol, label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        AppIcon(icon, contentDescription = null, modifier = Modifier.padding(end = InkToneSpacing.xs))
        Text(label)
    }
}

/**
 * Tâche 3c.4 — contrainte d'implémentation : positionnement alimenté par
 * les `LayoutCoordinates` réelles de la zone sélectionnée
 * (`selectionBoundsInWindow`, calculées par l'appelant à partir de
 * `onGloballyPositioned`/`TextLayoutResult.getPathForRange`), jamais des
 * coordonnées d'écran calculées à la main. Ignore délibérément
 * `anchorBounds` fourni par `Popup` (bounds du site d'appel du composable,
 * pas de la sélection) — c'est `selectionBoundsInWindow`, recalculé à
 * chaque recomposition par l'appelant pendant un défilement ou une
 * rotation, qui pilote la position, pas l'ancre par défaut de `Popup`.
 *
 * Restauré au Lot 23 (tâche 7 abandonnée après vérification device, voir
 * KDoc de tête) après un essai d'ancrage en bas d'écran.
 */
private class SelectionPopupPositionProvider(
    private val selectionBoundsInWindow: Rect,
    private val marginPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect,
        windowSize: IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val centerX = (selectionBoundsInWindow.left + selectionBoundsInWindow.right) / 2f
        val x = (centerX - popupContentSize.width / 2f).toInt()
            .coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))

        val spaceAbove = selectionBoundsInWindow.top
        val y = if (spaceAbove >= popupContentSize.height + marginPx) {
            (selectionBoundsInWindow.top - popupContentSize.height - marginPx).toInt()
        } else {
            (selectionBoundsInWindow.bottom + marginPx).toInt()
        }
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

/**
 * Lot 21, tâche 7 — message partagé (ACTION_SEND) : texte sélectionné
 * entre guillemets français, suivi du contexte (titre — auteur — chapitre)
 * sur une ligne dédiée s'il est fourni. Pure, testable en JVM.
 */
internal fun buildShareMessage(selectedText: String, shareContext: String?): String {
    val contextLine = shareContext?.takeIf { it.isNotBlank() }
    return buildString {
        // Correctif Lot 21 — espace insécable entre le guillemet et le
        // texte (typographie française), même convention que
        // XmlOpdsFeedParser (entité `&nbsp;` → `\u00A0`).
        append('«').append('\u00A0').append(selectedText).append('\u00A0').append('»')
        if (contextLine != null) append("\n\n— ").append(contextLine)
    }
}

/** Lance le partage Android (chooser) avec le message construit. */
private fun shareSelection(context: Context, selectedText: String, shareContext: String?) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, buildShareMessage(selectedText, shareContext))
    }
    context.startActivity(Intent.createChooser(sendIntent, null))
}

/**
 * Largeur du contenu de la fenêtre : celle de l'écran moins ses marges et le [padding]
 * intérieur, entre 260 et 336 dp. 260 dp fixes coupaient la pastille « + » de la
 * palette, six cibles de 48 dp (audit UX 19).
 */
@Composable
private fun popupContentWidth(padding: Dp): Dp {
    val available = LocalConfiguration.current.screenWidthDp.dp - InkToneSpacing.md * 2 - padding * 2
    return available.coerceIn(260.dp, 336.dp)
}
