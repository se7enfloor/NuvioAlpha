package com.nuvio.tv.ui.screens.home

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.layout.RowSelector
import com.nuvio.tv.core.layout.RowSelectors
import com.nuvio.tv.core.layout.RowSize
import com.nuvio.tv.core.layout.RowSizes
import com.nuvio.tv.core.layout.RowStylePreview
import com.nuvio.tv.domain.model.HomeRowDecoration
import com.nuvio.tv.domain.model.HomeRowStyle
import com.nuvio.tv.domain.model.RankFormat
import com.nuvio.tv.ui.components.PillRowEnd
import com.nuvio.tv.ui.components.SlidingPill
import com.nuvio.tv.ui.components.glass.QuickRow
import com.nuvio.tv.ui.components.glass.overlayGlass
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** A setting in the panel next to the row style menu. */
enum class RowStyleSetting(@StringRes val label: Int) {
    ORIENTATION(R.string.row_orientation_title),
    SIZE(R.string.row_style_size),
    RANK_FORMAT(R.string.rank_format_title),
    SELECTOR(R.string.row_selector_title)
}

/** A line of the row style menu: styles that differ only in their settings are one line. */
enum class RowStyleKind(
    @StringRes val label: Int,
    private val portrait: HomeRowStyle?,
    private val landscape: HomeRowStyle?,
    val settings: List<RowStyleSetting>
) {
    DEFAULT(R.string.home_row_style_default, null, null, emptyList()),
    POSTER(
        R.string.home_row_style_poster, HomeRowStyle.PORTRAIT, HomeRowStyle.LANDSCAPE,
        listOf(RowStyleSetting.ORIENTATION, RowStyleSetting.SIZE, RowStyleSetting.SELECTOR)
    ),
    RANKING(
        R.string.home_row_style_ranking, HomeRowStyle.TOP10_PORTRAIT, HomeRowStyle.TOP10_LANDSCAPE,
        listOf(RowStyleSetting.ORIENTATION, RowStyleSetting.SIZE, RowStyleSetting.RANK_FORMAT, RowStyleSetting.SELECTOR)
    ),
    TIMELINE(
        R.string.home_row_style_timeline_name, HomeRowStyle.TIMELINE, HomeRowStyle.TIMELINE_LANDSCAPE,
        listOf(RowStyleSetting.ORIENTATION, RowStyleSetting.SIZE, RowStyleSetting.SELECTOR)
    ),
    TITLED_STRIP(
        R.string.home_row_style_titled_strip, HomeRowStyle.TITLED_STRIP, HomeRowStyle.TITLED_STRIP,
        listOf(RowStyleSetting.SELECTOR)
    ),
    EXPANDING_POSTER(
        R.string.home_row_style_expanding_poster, HomeRowStyle.EXPANDING_POSTER, HomeRowStyle.EXPANDING_POSTER,
        listOf(RowStyleSetting.SELECTOR)
    ),
    SPOTLIGHT_POSTER(
        R.string.home_row_style_spotlight_poster, HomeRowStyle.SPOTLIGHT_POSTER, HomeRowStyle.SPOTLIGHT_POSTER,
        listOf(RowStyleSetting.SELECTOR)
    );

    val hasOrientation: Boolean get() = RowStyleSetting.ORIENTATION in settings

    /**
     * What the card next to this style offers. A collection's row has a size in its general look and
     * as a titled strip too; expanding and spotlight cards follow the screen height everywhere.
     */
    fun settingsFor(isCollection: Boolean): List<RowStyleSetting> =
        if (isCollection && (this == DEFAULT || this == TITLED_STRIP)) {
            listOf(RowStyleSetting.SIZE) + settings
        } else {
            settings
        }

    fun style(isLandscape: Boolean): HomeRowStyle? = if (isLandscape) landscape else portrait

    companion object {
        fun of(style: HomeRowStyle?): RowStyleKind {
            val listed = style?.listed ?: return DEFAULT
            return entries.first { it.portrait == listed || it.landscape == listed }
        }
    }
}

/** Everything the row style menu picks for a row. */
data class RowStyleDraft(
    val kind: RowStyleKind,
    val isLandscape: Boolean = false,
    val size: RowSize = RowSize.MEDIUM,
    val rankFormat: RankFormat = RankFormat.CLASSIC,
    val selector: RowSelector = RowSelector.MOVING,
    /** The row holds collection cards, which also come small. */
    val isCollection: Boolean = false
) {
    val settings: List<RowStyleSetting> get() = kind.settingsFor(isCollection)

    val sizes: List<RowSize> get() = sizesFor(isCollection)

    val style: HomeRowStyle? get() = kind.style(isLandscape)?.withRankFormat(rankFormat)

    /** This draft with [setting] moved by [step]; the same draft at the end of its range. */
    fun stepped(setting: RowStyleSetting, step: Int): RowStyleDraft = when (setting) {
        RowStyleSetting.ORIENTATION -> copy(isLandscape = Orientations.moved(isLandscape, step))
        RowStyleSetting.SIZE -> copy(size = sizes.moved(size, step))
        RowStyleSetting.RANK_FORMAT -> copy(rankFormat = RankFormat.entries.moved(rankFormat, step))
        RowStyleSetting.SELECTOR -> copy(selector = RowSelector.entries.moved(selector, step))
    }

    /**
     * The card size to go with the style, or null to leave the row's size alone: a titled strip and
     * "Default" start at the usual size, and expanding and spotlight cards follow the screen height.
     */
    fun rowSize(saved: RowStyleKind): RowSize? = when {
        RowStyleSetting.SIZE in settings -> size
        (kind == RowStyleKind.DEFAULT || kind == RowStyleKind.TITLED_STRIP) && kind != saved -> RowSize.MEDIUM
        else -> null
    }

    fun look(rowKey: String, saved: RowStyleKind) = RowStylePreview.Look(
        rowKey = rowKey,
        style = style,
        size = rowSize(saved),
        selector = selector.takeIf { kind != RowStyleKind.DEFAULT }
    )

    companion object {
        internal val Orientations = listOf(false, true)

        /** What the size of a row in its general look is remembered under. */
        internal const val DEFAULT_STYLE = "DEFAULT"

        private val PosterSizes = listOf(RowSize.MEDIUM, RowSize.LARGE)

        private fun sizesFor(isCollection: Boolean): List<RowSize> =
            if (isCollection) RowSize.entries else PosterSizes

        private fun <T> List<T>.moved(value: T, step: Int): T =
            getOrNull(indexOf(value).coerceAtLeast(0) + step) ?: value

        /**
         * What [kind] starts with on a row whose saved style is [current]: the row's own settings when
         * it has that style, else its orientation and number format, with the size and selector the
         * row last had in [kind].
         */
        fun startingAt(
            kind: RowStyleKind,
            current: HomeRowStyle?,
            rowKey: String,
            isCollection: Boolean = false
        ): RowStyleDraft {
            val currentKind = RowStyleKind.of(current)
            val isLandscape = kind.hasOrientation && currentKind.hasOrientation && current?.isLandscape == true
            val style = kind.style(isLandscape)
            val size = if (kind == currentKind) {
                RowSizes.of(rowKey)
            } else {
                RowSizes.ofStyle(rowKey, style?.name ?: DEFAULT_STYLE)
            }
            val hasSize = RowStyleSetting.SIZE in kind.settingsFor(isCollection)
            return RowStyleDraft(
                kind = kind,
                isLandscape = isLandscape,
                size = size.takeIf { hasSize && it in sizesFor(isCollection) } ?: RowSize.MEDIUM,
                rankFormat = if (kind == RowStyleKind.RANKING) current?.rankFormat ?: RankFormat.CLASSIC else RankFormat.CLASSIC,
                selector = if (style == null) RowSelector.MOVING else RowSelectors.of(rowKey, style.decoration),
                isCollection = isCollection
            )
        }
    }
}

/**
 * Saves what the menu picked. The row keeps the menu's preview until [savedStyle] has caught up, so
 * it does not fall back to its old look for a moment.
 */
internal suspend fun saveRowStyle(
    /** The row's key in [RowSizes]. */
    rowKey: String,
    old: HomeRowStyle?,
    draft: RowStyleDraft,
    savedStyle: Flow<HomeRowStyle?>,
    saveStyle: (HomeRowStyle?) -> Unit
) {
    try {
        val style = draft.style
        saveStyle(style)
        // The style being left keeps its size for the next time it is picked.
        if (old?.listed != style?.listed && (old != null || draft.isCollection)) {
            RowSizes.saveForStyle(rowKey, old?.listed?.name ?: RowStyleDraft.DEFAULT_STYLE, RowSizes.of(rowKey))
        }
        draft.rowSize(saved = RowStyleKind.of(old))?.let { size ->
            RowSizes.save(rowKey, size)
            if (style != null) RowSizes.saveForStyle(rowKey, style.listed.name, size)
        }
        if (style != null) RowSelectors.save(rowKey, style.decoration, draft.selector)
        withTimeoutOrNull(SAVED_STYLE_TIMEOUT_MS) { savedStyle.first { it == style } }
    } finally {
        RowStylePreview.clear()
    }
}

/**
 * The row style menu, at the top end of the screen: the styles, and in a card next to them the
 * settings of the one in focus. OK or Right on a style goes into its card, which lights up while the
 * list dims. There up and down go through the settings and OK takes one up: left and right then
 * change it until OK or Back lets it go. Left or Back returns to the list, and Back there closes the
 * menu. The row behind the menu takes on whatever is tried ([RowStylePreview]); only the card's Save
 * line, or OK on a style without settings, keeps it.
 */
@Composable
fun RowStylePicker(
    current: HomeRowStyle?,
    /** The row's key in [RowSizes]. */
    sizeKey: String,
    onSelect: (RowStyleDraft) -> Unit,
    onDismiss: () -> Unit,
    /** The row holds collection cards. */
    isCollection: Boolean = false
) {
    val accent = NuvioTheme.colors.Secondary
    val kinds = RowStyleKind.entries
    val saved = remember(sizeKey) {
        RowStyleDraft.startingAt(RowStyleKind.of(current), current, sizeKey, isCollection)
    }
    var draft by remember(sizeKey) { mutableStateOf(saved) }
    var settingsOpen by remember(sizeKey) { mutableStateOf(false) }
    var focusedSetting by remember(sizeKey) { mutableStateOf<RowStyleSetting?>(null) }
    // The setting left and right change; null while up and down go through the card.
    var editedSetting by remember(sizeKey) { mutableStateOf<RowStyleSetting?>(null) }
    // What was tried in each style, for as long as the menu is open.
    val tried = remember(sizeKey) { mutableMapOf<RowStyleKind, RowStyleDraft>() }
    val picked = remember(sizeKey) { booleanArrayOf(false) }
    // The style whose settings were opened last: where the list takes focus.
    val listFocus = remember(sizeKey) { arrayOf(saved.kind) }

    val pick = {
        picked[0] = true
        RowStylePreview.demonstrate(null)
        // The look it already has: the same as leaving.
        if (draft != saved) RowStylePreview.menuPicked(sizeKey) else RowStylePreview.leaveMenu()
        // Pressed before the preview caught up: everything still changes at once.
        if (draft != saved) RowStylePreview.show(draft.look(sizeKey, saved.kind))
        onSelect(draft)
    }
    LaunchedEffect(sizeKey, draft) {
        delay(PREVIEW_DELAY_MS)
        RowStylePreview.show(if (draft == saved) null else draft.look(sizeKey, saved.kind))
    }
    val onSelector = settingsOpen && focusedSetting == RowStyleSetting.SELECTOR
    LaunchedEffect(sizeKey, onSelector, draft.selector) {
        RowStylePreview.demonstrate(if (onSelector) RowStylePreview.Demo(sizeKey, draft.selector) else null)
    }
    DisposableEffect(sizeKey) {
        RowStylePreview.openMenu(sizeKey)
        // Once picked, the preview stays until the choice is saved.
        onDispose {
            if (!picked[0]) {
                RowStylePreview.clear()
                RowStylePreview.leaveMenu()
            }
        }
    }

    val kindRequesters = remember { kinds.map { FocusRequester() } }
    val firstSetting = remember { FocusRequester() }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(180)) }
    // 0 while the list has focus, 1 while the settings do.
    val open = remember { Animatable(0f) }

    val openSettings = { kind: RowStyleKind ->
        listFocus[0] = kind
        settingsOpen = true
    }
    val closeSettings = {
        // Before the settings stop taking focus, so that it is never lost in between.
        runCatching { kindRequesters[listFocus[0].ordinal].requestFocus() }
        settingsOpen = false
    }

    com.nuvio.tv.ui.components.OpenWindows.Track()
    Popup(
        popupPositionProvider = FullWindowPosition,
        onDismissRequest = {
            when {
                editedSetting != null -> editedSetting = null
                settingsOpen -> closeSettings()
                else -> onDismiss()
            }
        },
        properties = PopupProperties(focusable = true)
    ) {
        val selectReady = remember { arrayOf(false) }
        LaunchedEffect(settingsOpen) {
            runCatching {
                if (settingsOpen) firstSetting.requestFocus() else kindRequesters[listFocus[0].ordinal].requestFocus()
            }
            open.animateTo(if (settingsOpen) 1f else 0f, tween(PAGE_SLIDE_MS))
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .swallowHeldSelect(selectReady)
                .padding(24.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            Row(
                modifier = Modifier
                    .graphicsLayer { alpha = appear.value }
                    .width(PANEL_WIDTH)
                    .overlayGlass(RoundedCornerShape(20.dp), accent)
                    .padding(PANEL_PADDING)
                    // As tall as the list; the settings always fit.
                    .height((ROW_HEIGHT + ROW_GAP) * kinds.size - ROW_GAP),
                horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)
            ) {
                Column(
                    modifier = Modifier.width(LIST_WIDTH),
                    verticalArrangement = Arrangement.spacedBy(ROW_GAP)
                ) {
                    kinds.forEachIndexed { index, kind ->
                        val selected = kind == saved.kind
                        val opened = settingsOpen && kind == draft.kind
                        val hasSettings = kind.settingsFor(isCollection).isNotEmpty()
                        QuickRow(
                            label = stringResource(kind.label),
                            selected = selected,
                            onClick = {
                                // The row's focus callback comes first, so the draft is this style's.
                                if (hasSettings) openSettings(kind) else pick()
                            },
                            accent = accent,
                            trailing = if (!hasSettings) {
                                null
                            } else {
                                { color, _ -> Text(text = "›", color = color, fontSize = 16.sp, maxLines = 1) }
                            },
                            modifier = Modifier
                                .graphicsLayer { alpha = if (kind == draft.kind) 1f else 1f - LIST_DIM * open.value }
                                .heightIn(max = ROW_HEIGHT)
                                .then(
                                    if (opened && !selected) {
                                        Modifier.border(1.5.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(50))
                                    } else {
                                        Modifier
                                    }
                                )
                                // Right opens the settings as OK does.
                                .stepSideways { step ->
                                    if (step > 0 && hasSettings) openSettings(kind)
                                }
                                .staysInPanel(first = index == 0, last = index == kinds.lastIndex)
                                .focusRequester(kindRequesters[index])
                                .onFocusChanged {
                                    if (it.isFocused && draft.kind != kind) {
                                        tried[draft.kind] = draft
                                        draft = tried[kind]
                                            ?: RowStyleDraft.startingAt(kind, current, sizeKey, isCollection)
                                    }
                                },
                            leading = {
                                RowStyleGlyph(
                                    kind,
                                    if (selected) NuvioTheme.colors.OnSecondary else Color.White.copy(alpha = 0.85f)
                                )
                            }
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .settingsCard { open.value }
                ) {
                    // Another style's settings are new pills, not the last ones sliding over.
                    key(draft.kind) {
                        StyleSettings(
                            draft = draft,
                            edited = editedSetting,
                            isOpen = { settingsOpen },
                            firstSetting = firstSetting,
                            onFocused = { focusedSetting = it },
                            onEdit = { editedSetting = it },
                            onStep = { setting, step -> draft = draft.stepped(setting, step) },
                            onLeave = closeSettings,
                            onSave = pick
                        )
                    }
                }
            }
        }
    }
}

/**
 * The settings of [draft]'s style, with its name above them and the line that saves below. They take
 * focus only while [isOpen]; [edited] is the one left and right change.
 */
@Composable
private fun StyleSettings(
    draft: RowStyleDraft,
    edited: RowStyleSetting?,
    isOpen: () -> Boolean,
    firstSetting: FocusRequester,
    /** Null: the line that saves. */
    onFocused: (RowStyleSetting?) -> Unit,
    onEdit: (RowStyleSetting?) -> Unit,
    onStep: (RowStyleSetting, Int) -> Unit,
    onLeave: () -> Unit,
    onSave: () -> Unit
) {
    val settings = draft.settings
    Column(verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
        CardTitle(stringResource(draft.kind.label))
        settings.forEachIndexed { index, setting ->
            val editing = setting == edited
            QuickRow(
                label = stringResource(setting.label),
                onClick = { onEdit(if (editing) null else setting) },
                accent = NuvioTheme.colors.Secondary,
                endPadding = PillRowEnd,
                showsFocus = !editing,
                trailing = { _, _ -> SettingPill(draft, setting, editing) },
                modifier = Modifier
                    .heightIn(max = ROW_HEIGHT)
                    .staysOnRow(editing)
                    .stepSideways { step ->
                        if (editing) onStep(setting, step) else if (step < 0) onLeave()
                    }
                    .focusProperties { canFocus = isOpen() }
                    .staysInPanel(first = index == 0, last = false)
                    .then(if (index == 0) Modifier.focusRequester(firstSetting) else Modifier)
                    .onFocusChanged { if (it.isFocused) onFocused(setting) }
            )
        }
        if (settings.isEmpty()) {
            Text(
                text = stringResource(R.string.row_style_no_settings),
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp)
            )
        } else {
            SaveRow(
                onClick = onSave,
                modifier = Modifier
                    .padding(top = 6.dp)
                    .stepSideways { step -> if (step < 0) onLeave() }
                    .focusProperties { canFocus = isOpen() }
                    .staysInPanel(first = false, last = true)
                    .onFocusChanged { if (it.isFocused) onFocused(null) }
            )
        }
    }
}

/** The name at the top of a settings card. */
@Composable
private fun CardTitle(text: String) {
    Text(
        text = text,
        color = Color.White,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp)
    )
}

/** The last line of the card: faintly filled, in the theme's colour while it has focus. */
@Composable
private fun SaveRow(onClick: () -> Unit, modifier: Modifier) {
    val accent = NuvioTheme.colors.Secondary
    val onAccent = NuvioTheme.colors.OnSecondary
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(ROW_HEIGHT),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(50)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f),
            focusedContainerColor = accent,
            pressedContainerColor = accent,
            contentColor = Color.White,
            focusedContentColor = onAccent,
            pressedContentColor = onAccent
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(R.string.action_save),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

/** Every option of [setting], in the order left and right step through them. */
private fun RowStyleDraft.optionsOf(setting: RowStyleSetting): List<Any> = when (setting) {
    RowStyleSetting.ORIENTATION -> RowStyleDraft.Orientations
    RowStyleSetting.SIZE -> sizes
    RowStyleSetting.RANK_FORMAT -> RankFormat.entries
    RowStyleSetting.SELECTOR -> RowSelector.entries
}

private fun RowStyleDraft.valueOf(setting: RowStyleSetting): Any = when (setting) {
    RowStyleSetting.ORIENTATION -> isLandscape
    RowStyleSetting.SIZE -> size
    RowStyleSetting.RANK_FORMAT -> rankFormat
    RowStyleSetting.SELECTOR -> selector
}

@StringRes
private fun optionLabel(option: Any): Int = when (option) {
    true -> R.string.home_row_style_landscape
    RowSize.SMALL -> R.string.row_size_small
    RowSize.MEDIUM -> R.string.row_size_medium
    RowSize.LARGE -> R.string.row_size_large
    RankFormat.CLASSIC -> R.string.rank_format_classic
    RankFormat.WIDE -> R.string.rank_format_wide
    RankFormat.OUTLINE -> R.string.rank_format_outline
    RankFormat.CORNER -> R.string.rank_format_corner
    RowSelector.MOVING -> R.string.row_selector_moving
    RowSelector.PINNED -> R.string.row_selector_pinned
    else -> R.string.home_row_style_portrait
}

/**
 * The options of [setting] side by side; number formats are drawn as a "1" of that format. It lights
 * up while it is [editing].
 */
@Composable
private fun SettingPill(draft: RowStyleDraft, setting: RowStyleSetting, editing: Boolean) {
    val options = draft.optionsOf(setting)
    val value = stringResource(optionLabel(draft.valueOf(setting)))
    SlidingPill(
        count = options.size,
        selected = options.indexOf(draft.valueOf(setting)).coerceAtLeast(0),
        focused = editing,
        ringed = editing,
        width = when {
            setting == RowStyleSetting.ORIENTATION -> WIDE_PILL_WIDTH
            setting == RowStyleSetting.SIZE && options.size > 2 -> WIDE_PILL_WIDTH
            else -> PILL_WIDTH
        },
        modifier = Modifier.clearAndSetSemantics { contentDescription = value }
    ) { index, color, chosen ->
        val option = options[index]
        if (option is RankFormat) {
            RankFormatGlyph(option, color)
        } else {
            Text(
                text = stringResource(optionLabel(option)),
                color = color,
                fontSize = 12.sp,
                fontWeight = if (chosen && editing) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun RankFormatGlyph(format: RankFormat, color: Color) {
    if (format == RankFormat.CORNER) {
        Box(
            modifier = Modifier
                .size(width = 15.dp, height = 19.dp)
                .border(1.5.dp, color, RoundedCornerShape(3.dp))
                .padding(start = 4.dp, top = 3.dp)
        ) {
            Text(text = "1", color = color, fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Black)
        }
        return
    }
    val outline = with(LocalDensity.current) { 1.5.dp.toPx() }
    Text(
        text = "1",
        color = color,
        fontSize = 17.sp,
        fontWeight = FontWeight.Black,
        maxLines = 1,
        style = if (format == RankFormat.OUTLINE) TextStyle(drawStyle = Stroke(outline)) else TextStyle.Default,
        modifier = if (format == RankFormat.WIDE) Modifier.graphicsLayer { scaleX = 1.5f } else Modifier
    )
}

/** The small card silhouette in front of each style name. */
@Composable
private fun RowStyleGlyph(kind: RowStyleKind, color: Color) {
    if (kind == RowStyleKind.RANKING) {
        Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
            Text(text = "1", color = color, fontSize = 14.sp, fontWeight = FontWeight.Black)
        }
        return
    }
    val (w, h) = when (kind) {
        RowStyleKind.DEFAULT -> 11.dp to 11.dp
        RowStyleKind.TITLED_STRIP -> 14.dp to 7.dp
        RowStyleKind.SPOTLIGHT_POSTER -> 9.dp to 11.dp
        RowStyleKind.EXPANDING_POSTER -> 16.dp to 9.dp
        RowStyleKind.TIMELINE -> 9.dp to 9.dp
        else -> 9.dp to 13.dp
    }
    Box(modifier = Modifier.size(18.dp), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(width = w, height = h)
                .clip(RoundedCornerShape(if (kind == RowStyleKind.TIMELINE) 50 else 15))
                .background(color)
        )
    }
}

/** The card the settings stand in; it lights up as [open] goes from 0 to 1. */
private fun Modifier.settingsCard(open: () -> Float): Modifier = this
    .drawBehind {
        drawRoundRect(
            color = Color.White.copy(alpha = 0.04f + 0.05f * open()),
            cornerRadius = CornerRadius(14.dp.toPx())
        )
    }
    .padding(horizontal = 6.dp, vertical = 4.dp)
    .graphicsLayer { alpha = CARD_IDLE + (1f - CARD_IDLE) * open() }

/** Up and down end at the panel's first and last row instead of going over to the other panel. */
private fun Modifier.staysInPanel(first: Boolean, last: Boolean): Modifier = focusProperties {
    if (first) up = FocusRequester.Cancel
    if (last) down = FocusRequester.Cancel
}

/** Up and down do nothing while [held]. */
private fun Modifier.staysOnRow(held: Boolean): Modifier = this.onPreviewKeyEvent { event ->
    val key = event.nativeKeyEvent.keyCode
    held && (key == android.view.KeyEvent.KEYCODE_DPAD_UP || key == android.view.KeyEvent.KEYCODE_DPAD_DOWN)
}

/** Left (-1) and right (1) go to [onStep]; neither moves focus. */
private fun Modifier.stepSideways(onStep: (Int) -> Unit): Modifier =
    this.onPreviewKeyEvent { event ->
        val native = event.nativeKeyEvent
        val step = when (native.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -1
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            else -> return@onPreviewKeyEvent false
        }
        // One step a press: a held Right that opened the settings would go on to change the first one.
        if (native.action == android.view.KeyEvent.ACTION_DOWN && native.repeatCount == 0) onStep(step)
        true
    }

/** With the 80 ms the page waits before rebuilding its rows, about 250 ms after the last key. */
private const val PREVIEW_DELAY_MS = 170L
private const val PAGE_SLIDE_MS = 220

private val PANEL_WIDTH = 552.dp
private val LIST_WIDTH = 236.dp
private val PILL_WIDTH = 136.dp

/** For the three sizes of a collection's row, and for "Landscape", which is cut short in [PILL_WIDTH]. */
private val WIDE_PILL_WIDTH = 170.dp
private val COLUMN_GAP = 10.dp
private val PANEL_PADDING = 8.dp
private val ROW_HEIGHT = 36.dp
private val ROW_GAP = 2.dp

/** How far the other styles fade while one has its settings open. */
private const val LIST_DIM = 0.55f

/** How bright the settings are while the list has focus. */
private const val CARD_IDLE = 0.55f
private const val SAVED_STYLE_TIMEOUT_MS = 3_000L
