package com.inktone.core.designsystem

import androidx.annotation.DrawableRes
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource

/**
 * Lot 2c — icône Material Symbols Rounded pilotée par l'état.
 *
 * Chaque valeur référence un ou deux VectorDrawables (24dp, grille
 * Material Symbols Rounded, `wght 400`, `GRAD 0`, `opsz 24`).
 * - `default` : glyphe de repos (contour, ou plein pour un statut).
 * - `activeFill` : override quand `selected = true` (icônes à état).
 *   `null` pour les icônes mono (pas de variant sélectionné).
 *
 * Les paires legacy (`Favorite`/`FavoriteBorder`, `Pin`/`PinOutlined`,
 * `Success`/`SuccessOutlined`, etc.) sont fusionnées en un seul symbole
 * + `selected`. Les anciens noms `*Border`/`*Outlined`/`*Filled` sont
 * supprimés.
 */
enum class AppSymbol(
    @DrawableRes val default: Int,
    @DrawableRes val activeFill: Int? = null,
) {
    // --- Navigation — à état ---
    Reading(R.drawable.ic_symbol_reading_outlined, R.drawable.ic_symbol_reading_filled),
    // Onglets : quatre silhouettes distinctes (livre qu'on feuillette, pile de livres, rubans,
    // grille), dont la variante pleine se lit nettement — celle de l'étagère précédente ne
    // changeait presque pas, l'onglet actif se repérait mal.
    // Onglet Lecture : livre en train d'être lu (auto_stories), distinct de [Reading].
    ReadingNow(R.drawable.ic_symbol_reading_now_outlined, R.drawable.ic_symbol_reading_now_filled),
    // Onglet Livres et ses écrans vides : étagère InkTone, dessin de BookShelfIllustration en 24 dp.
    Books(R.drawable.ic_symbol_books_outlined, R.drawable.ic_symbol_books_filled),
    // Signets et notes (bookmarks, onglet Notes et bouton du Lecteur) : distinct de [Bookmark],
    // qui en pose un.
    Bookmarks(R.drawable.ic_symbol_bookmarks_outlined, R.drawable.ic_symbol_bookmarks_filled),
    Stats(R.drawable.ic_symbol_stats_outlined, R.drawable.ic_symbol_stats_filled),
    // Onglet Plus : grille de ses cartes (grid_view), distincte du menu ⋮ [MoreActions].
    More(R.drawable.ic_symbol_more_outlined, R.drawable.ic_symbol_more_filled),
    Sync(R.drawable.ic_symbol_sync_outlined, R.drawable.ic_symbol_sync_filled),
    Theme(R.drawable.ic_symbol_theme_outlined, R.drawable.ic_symbol_theme_filled),
    Settings(R.drawable.ic_symbol_settings_outlined, R.drawable.ic_symbol_settings_filled),

    // --- Bascules — à état ---
    Bookmark(R.drawable.ic_symbol_bookmark_outlined, R.drawable.ic_symbol_bookmark_filled),
    Favorite(R.drawable.ic_symbol_favorite_outlined, R.drawable.ic_symbol_favorite_filled),
    Pin(R.drawable.ic_symbol_pin_outlined, R.drawable.ic_symbol_pin_filled),
    // Étiquettes du lecteur : pleine quand le livre en porte au moins une.
    Label(R.drawable.ic_symbol_label_outlined, R.drawable.ic_symbol_label_filled),
    // Genres choisis d'un livre.
    Category(R.drawable.ic_symbol_category),

    // --- TTS — à état ---
    Speaking(R.drawable.ic_symbol_speaking_outlined, R.drawable.ic_symbol_speaking_filled),

    // --- Modes segmentés — à état ---
    ReadingModePaged(R.drawable.ic_symbol_reading_mode_paged_outlined, R.drawable.ic_symbol_reading_mode_paged_filled),
    ReadingModeScroll(R.drawable.ic_symbol_reading_mode_scroll_outlined, R.drawable.ic_symbol_reading_mode_scroll_filled),
    ViewGrid(R.drawable.ic_symbol_view_grid_outlined, R.drawable.ic_symbol_view_grid_filled),
    ViewList(R.drawable.ic_symbol_view_list_outlined, R.drawable.ic_symbol_view_list_filled),
    CoverOnly(R.drawable.ic_symbol_cover_only_outlined, R.drawable.ic_symbol_cover_only_filled),

    // --- Statuts — mono, glyphe plein au repos ---
    Error(R.drawable.ic_symbol_error),
    Warning(R.drawable.ic_symbol_warning),
    Success(R.drawable.ic_symbol_success),
    // Coche seule, sans cercle : à poser dans un anneau qui en tient déjà lieu.
    Check(R.drawable.ic_symbol_check),
    DoneAll(R.drawable.ic_symbol_done_all),
    SelectAll(R.drawable.ic_symbol_select_all),
    // Jour de lecture du calendrier des statistiques (local_fire_department, plein).
    Flame(R.drawable.ic_symbol_flame),

    // --- Mono — contour au repos ---
    Info(R.drawable.ic_symbol_info),
    Search(R.drawable.ic_symbol_search),
    FindInPage(R.drawable.ic_symbol_find_in_page),
    Delete(R.drawable.ic_symbol_delete),
    Edit(R.drawable.ic_symbol_edit),
    Add(R.drawable.ic_symbol_add),
    // Créer une étiquette (new_label).
    NewLabel(R.drawable.ic_symbol_new_label),
    Remove(R.drawable.ic_symbol_remove),
    Play(R.drawable.ic_symbol_play, R.drawable.ic_symbol_play_filled),
    Pause(R.drawable.ic_symbol_pause),
    Back(R.drawable.ic_symbol_back),
    Toc(R.drawable.ic_symbol_toc),
    ChapterPrevious(R.drawable.ic_symbol_chapter_previous),
    ChapterNext(R.drawable.ic_symbol_chapter_next),
    SentencePrevious(R.drawable.ic_symbol_sentence_previous),
    SentenceNext(R.drawable.ic_symbol_sentence_next),
    Refresh(R.drawable.ic_symbol_refresh),
    Filter(R.drawable.ic_symbol_filter),

    /**
     * Le LIEU qui contient les ouvrages — un livre debout et un livre penché.
     * Symbole de la destination « Bibliothèque » du tiroir.
     *
     * À distinguer de [Reading], le livre ouvert, qui désigne l'acte de lire :
     * les deux coexistent volontairement, et les confondre est ce qui rendait
     * l'entrée du tiroir muette, [Reading] servant déjà à quatre autres
     * usages ailleurs.
     *
     * Assez de masse pour tenir la ligne au milieu des glyphes Material
     * pleins du tiroir, là où un glyphe au trait fin se lirait comme une
     * entrée désactivée.
     */
    Library(R.drawable.ic_symbol_library_big),
    LibraryAdd(R.drawable.ic_symbol_library_add),

    ChevronDown(R.drawable.ic_symbol_chevron_down),
    /**
     * Triangle PLEIN d'ouverture de menu — affordance conventionnelle d'un
     * déroulant. À préférer à [ChevronDown] quand l'indice doit tenir à côté
     * d'un texte gras : un chevron `wght 400` réduit se lit comme un filet,
     * là où une forme pleine garde sa masse à n'importe quelle taille.
     */
    ArrowDropDown(R.drawable.ic_symbol_arrow_drop_down),
    MoreActions(R.drawable.ic_symbol_more_actions),
    Menu(R.drawable.ic_symbol_menu),
    Sort(R.drawable.ic_symbol_sort),
    Copy(R.drawable.ic_symbol_copy),
    Highlight(R.drawable.ic_symbol_highlight),
    // Lot 23, tâche 5 — rangée de type d'annotation (Souligné/Barré).
    Underline(R.drawable.ic_symbol_underline),
    Strikethrough(R.drawable.ic_symbol_strikethrough),
    Brightness(R.drawable.ic_symbol_brightness),
    FormatSize(R.drawable.ic_symbol_format_size),
    SleepTimer(R.drawable.ic_symbol_sleep_timer),
    Device(R.drawable.ic_symbol_device),
    CloudConnected(R.drawable.ic_symbol_cloud_connected),
    CloudDisconnected(R.drawable.ic_symbol_cloud_disconnected),
    VisualReading(R.drawable.ic_symbol_visual_reading),
    TtsListening(R.drawable.ic_symbol_tts_listening),
    Streak(R.drawable.ic_symbol_streak),
    Mic(R.drawable.ic_symbol_mic),
    Data(R.drawable.ic_symbol_data),
    Presets(R.drawable.ic_symbol_presets),
    Note(R.drawable.ic_symbol_note),
    // Lot 21, tâche 7 — partage du texte sélectionné (ACTION_SEND).
    Share(R.drawable.ic_symbol_share),
    // Définir et Demander à l'IA, menu de sélection du Lecteur.
    Dictionary(R.drawable.ic_symbol_dictionary),
    Assistant(R.drawable.ic_symbol_assistant),
    Accessibility(R.drawable.ic_symbol_accessibility),
    Pronunciation(R.drawable.ic_symbol_pronunciation),
    AddCircle(R.drawable.ic_symbol_add_circle),

    // --- Lot 2c.2 — icônes ajoutées pour le rollout modules ---
    DarkMode(R.drawable.ic_symbol_dark_mode),
    Close(R.drawable.ic_symbol_close),
    Download(R.drawable.ic_symbol_download),
    ChevronRight(R.drawable.ic_symbol_chevron_right),
    ChevronLeft(R.drawable.ic_symbol_chevron_left),
    Calendar(R.drawable.ic_symbol_calendar),
    Article(R.drawable.ic_symbol_article),
    // Catalogue en ligne qui est un site web, non un flux OPDS (globe « language »).
    Web(R.drawable.ic_symbol_web),
    TravelExplore(R.drawable.ic_symbol_travel_explore),
    // Ouvre la page courante hors de l'app, dans le navigateur.
    OpenInBrowser(R.drawable.ic_symbol_open_in_new),
    // Barre de mise en forme des notes libres.
    Heading(R.drawable.ic_symbol_title),
    BulletList(R.drawable.ic_symbol_list_bulleted),
    Checklist(R.drawable.ic_symbol_checklist),
    Folder(R.drawable.ic_symbol_folder),
    Speed(R.drawable.ic_symbol_speed),
    ArrowForward(R.drawable.ic_symbol_arrow_forward),
    VolumeDown(R.drawable.ic_symbol_volume_down),
    DeleteSweep(R.drawable.ic_symbol_delete_sweep),

    // --- Lot 2c.2 settings — icônes ajoutées pour le rollout ---
    SlowMotionVideo(R.drawable.ic_symbol_slow_motion_video),
    FastForward(R.drawable.ic_symbol_fast_forward),
    KeyboardArrowDown(R.drawable.ic_symbol_keyboard_arrow_down),
    KeyboardArrowUp(R.drawable.ic_symbol_keyboard_arrow_up),
    Lock(R.drawable.ic_symbol_lock),
    Upload(R.drawable.ic_symbol_upload),
    WarningAmber(R.drawable.ic_symbol_warning_amber),
    SearchOff(R.drawable.ic_symbol_search_off),
    Timer(R.drawable.ic_symbol_timer),
    TrendingUp(R.drawable.ic_symbol_trending_up),
    Visibility(R.drawable.ic_symbol_visibility),
    VisibilityOff(R.drawable.ic_symbol_visibility_off),
}

/**
 * Composable d'icône Material Symbols Rounded (Lot 2c).
 *
 * Remplace `Icon(Icons.*, ...)` par un rendu VectorDrawable tintable
 * avec gestion native de l'état sélectionné (contour → plein).
 *
 * @param symbol le symbole à afficher.
 * @param contentDescription description d'accessibilité (null si décoratif).
 * @param selected passe au glyphe plein si le symbole le supporte.
 * @param tint couleur de teinte (défaut : `LocalContentColor.current`).
 */
@Composable
fun AppIcon(
    symbol: AppSymbol,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    tint: Color = LocalContentColor.current,
) {
    val res = if (selected && symbol.activeFill != null) symbol.activeFill else symbol.default
    Icon(
        painter = painterResource(id = res),
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}
