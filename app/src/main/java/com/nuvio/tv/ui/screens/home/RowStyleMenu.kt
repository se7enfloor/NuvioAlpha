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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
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
    val hasSize: Boolean get() = RowStyleSetting.SIZE in settings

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
    val selector: RowSelector = RowSelector.MOVING
) {
    val style: HomeRowStyle? get() = kind.style(isLandscape)?.withRankFormat(rankFormat)

    /** This draft with [setting] moved by [step]; the same draft at the end of its range. */
    fun stepped(setting: RowStyleSetting, step: Int): RowStyleDraft = when (setting) {
        RowStyleSetting.ORIENTATION -> copy(isLandscape = Orientations.moved(isLandscape, step))
        RowStyleSetting.SIZE -> copy(size = Sizes.moved(size, step))
        RowStyleSetting.RANK_FORMAT -> copy(rankFormat = RankFormat.entries.moved(rankFormat, step))
        RowStyleSetting.SELECTOR -> copy(selector = RowSelector.entries.moved(selector, step))
    }

    /**
     * The card size to go with the style, or null to leave the row's size alone: a titled strip and
     * "Default" start at the usual size, and expanding and spotlight cards follow the screen height.
     */
    fun rowSize(saved: RowStyleKind): RowSize? = when {
        kind.hasSize -> size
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
        private val Orientations = listOf(false, true)

        /** Small is only for collection cards, in their own menu. */
        private val Sizes = listOf(RowSize.MEDIUM, RowSize.LARGE)

        private fun <T> List<T>.moved(value: T, step: Int): T =
            getOrNull(indexOf(value).coerceAtLeast(0) + step) ?: value

        /**
         * What [kind] starts with on a row whose saved style is [current]: the row's own settings when
         * it has that style, else its orientation and number format, with the size and selector the
         * row last had in [kind].
         */
        fun startingAt(kind: RowStyleKind, current: HomeRowStyle?, rowKey: String): RowStyleDraft {
            val currentKind = RowStyleKind.of(current)
            val isLandscape = kind.hasOrientation && currentKind.hasOrientation && current?.isLandscape == true
            val style = kind.style(isLandscape) ?: return RowStyleDraft(kind)
            val size = if (kind == currentKind) RowSizes.of(rowKey) else RowSizes.ofStyle(rowKey, style.name)
            return RowStyleDraft(
                kind = kind,
                isLandscape = isLandscape,
                size = size.takeIf { kind.hasSize && it in Sizes } ?: RowSize.MEDIUM,
                rankFormat = if (kind == RowStyleKind.RANKING) current?.rankFormat ?: RankFormat.CLASSIC else RankFormat.CLASSIC,
                selector = RowSelectors.of(rowKey, style.decoration)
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
        if (old != null && old.listed != style?.listed) {
            RowSizes.saveForStyle(rowKey, old.listed.name, RowSizes.of(rowKey))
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
 * The row style menu, at the top end of the screen: the styles, and next to them the settings of the
 * one that was opened, level with it. The list moves over and dims meanwhile. The row behind it takes on whatever has focus ([RowStylePreview]); only OK on a
 * style without settings, or on a setting, picks it. Right opens a style's
 * settings too. Back leaves the settings, then the menu.
 */
@Composable
fun RowStylePicker(
    current: HomeRowStyle?,
    /** The row's key in [RowSizes]. */
    sizeKey: String,
    onSelect: (RowStyleDraft) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = NuvioTheme.colors.Secondary
    val kinds = RowStyleKind.entries
    val saved = remember(sizeKey) { RowStyleDraft.startingAt(RowStyleKind.of(current), current, sizeKey) }
    var draft by remember(sizeKey) { mutableStateOf(saved) }
    var settingsOpen by remember(sizeKey) { mutableStateOf(false) }
    var focusedSetting by remember(sizeKey) { mutableStateOf<RowStyleSetting?>(null) }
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
    // 0 with the list alone, 1 with the settings open next to it.
    val open = remember { Animatable(0f) }
    // The settings stay for their way out, unless the list has already moved on to another style.
    val closing by remember { derivedStateOf { open.value > 0f } }
    val settingsShown = settingsOpen || (closing && draft.kind == listFocus[0])

    com.nuvio.tv.ui.components.OpenWindows.Track()
    Popup(
        popupPositionProvider = FullWindowPosition,
        onDismissRequest = {
            if (settingsOpen) {
                // What was tried is let go; the list shows the style as it was.
                draft = RowStyleDraft.startingAt(draft.kind, current, sizeKey)
                settingsOpen = false
            } else {
                onDismiss()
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
            Column(
                modifier = Modifier
                    .graphicsLayer {
                        alpha = appear.value
                        translationX = -open.value * (SETTINGS_WIDTH + PANEL_GAP).toPx()
                    }
                    .width(LIST_WIDTH)
                    .overlayGlass(RoundedCornerShape(20.dp), accent)
                    .padding(PANEL_PADDING),
                verticalArrangement = Arrangement.spacedBy(ROW_GAP)
            ) {
                kinds.forEachIndexed { index, kind ->
                    val selected = kind == saved.kind
                    val opened = settingsOpen && kind == draft.kind
                    QuickRow(
                        label = stringResource(kind.label),
                        selected = selected,
                        onClick = {
                            // The row's focus callback comes first, so the draft is this style's.
                            if (kind.settings.isEmpty()) {
                                pick()
                            } else {
                                listFocus[0] = kind
                                settingsOpen = true
                            }
                        },
                        accent = accent,
                        trailing = if (kind.settings.isEmpty()) {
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
                                if (step > 0 && kind.settings.isNotEmpty()) {
                                    listFocus[0] = kind
                                    settingsOpen = true
                                }
                            }
                            .staysInPanel(first = index == 0, last = index == kinds.lastIndex)
                            .focusRequester(kindRequesters[index])
                            .onFocusChanged {
                                if (it.isFocused && draft.kind != kind) {
                                    draft = RowStyleDraft.startingAt(kind, current, sizeKey)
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
            if (settingsShown) {
                val settings = draft.kind.settings
                val line = draft.kind.ordinal
                Column(
                    modifier = Modifier
                        // Level with the style they belong to, as far as the screen allows.
                        .layout { measurable, constraints ->
                            val panel = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                            val top = ((ROW_HEIGHT + ROW_GAP) * line).roundToPx()
                                .coerceAtMost(constraints.maxHeight - panel.height)
                                .coerceAtLeast(0)
                            layout(panel.width, top + panel.height) { panel.place(0, top) }
                        }
                        .graphicsLayer {
                            alpha = open.value
                            translationX = (1f - open.value) * 26.dp.toPx()
                        }
                        .width(SETTINGS_WIDTH)
                        .overlayGlass(RoundedCornerShape(20.dp), accent)
                        .padding(PANEL_PADDING),
                    verticalArrangement = Arrangement.spacedBy(ROW_GAP)
                ) {
                    Text(
                        text = stringResource(draft.kind.label),
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp)
                    )
                    settings.forEachIndexed { index, setting ->
                        QuickRow(
                            label = stringResource(setting.label),
                            onClick = pick,
                            accent = accent,
                            trailing = { color, focused ->
                                OptionStepper(
                                    label = stringResource(draft.valueLabel(setting)),
                                    atStart = draft.stepped(setting, -1) == draft,
                                    atEnd = draft.stepped(setting, 1) == draft,
                                    color = color,
                                    focused = focused
                                )
                            },
                            modifier = Modifier
                                .heightIn(max = ROW_HEIGHT)
                                .stepSideways { step -> draft = draft.stepped(setting, step) }
                                .staysInPanel(first = index == 0, last = index == settings.lastIndex)
                                .then(if (index == 0) Modifier.focusRequester(firstSetting) else Modifier)
                                .onFocusChanged { if (it.isFocused) focusedSetting = setting }
                        )
                    }
                    Text(
                        text = stringResource(R.string.row_style_keys_hint),
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        modifier = Modifier.padding(start = 12.dp, top = 6.dp, bottom = 4.dp)
                    )
                }
            }
        }
    }
}

@StringRes
private fun RowStyleDraft.valueLabel(setting: RowStyleSetting): Int = when (setting) {
    RowStyleSetting.ORIENTATION ->
        if (isLandscape) R.string.home_row_style_landscape else R.string.home_row_style_portrait
    RowStyleSetting.SIZE -> when (size) {
        RowSize.SMALL -> R.string.row_size_small
        RowSize.MEDIUM -> R.string.row_size_medium
        RowSize.LARGE -> R.string.row_size_large
    }
    RowStyleSetting.RANK_FORMAT -> when (rankFormat) {
        RankFormat.CLASSIC -> R.string.rank_format_classic
        RankFormat.WIDE -> R.string.rank_format_wide
        RankFormat.OUTLINE -> R.string.rank_format_outline
        RankFormat.CORNER -> R.string.rank_format_corner
    }
    RowStyleSetting.SELECTOR -> when (selector) {
        RowSelector.MOVING -> R.string.row_selector_moving
        RowSelector.PINNED -> R.string.row_selector_pinned
    }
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

/** "‹ Medium ›". The arrows show with focus; one fades at its end of the range. */
@Composable
private fun OptionStepper(label: String, atStart: Boolean, atEnd: Boolean, color: Color, focused: Boolean) {
    val textAlpha = if (focused) 1f else 0.55f
    @Composable
    fun arrow(text: String, active: Boolean) = Text(
        text = text,
        color = color.copy(alpha = if (!focused) 0f else if (active) 1f else 0.25f),
        fontSize = 16.sp,
        maxLines = 1
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        arrow("‹", active = !atStart)
        // A fixed width, so the arrows stay put while the name changes.
        Text(
            text = label,
            color = color.copy(alpha = textAlpha),
            fontSize = 12.sp,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(66.dp)
        )
        arrow("›", active = !atEnd)
    }
}

/** Up and down end at the panel's first and last row instead of going over to the other panel. */
private fun Modifier.staysInPanel(first: Boolean, last: Boolean): Modifier = focusProperties {
    if (first) up = FocusRequester.Cancel
    if (last) down = FocusRequester.Cancel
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

private val LIST_WIDTH = 240.dp
private val SETTINGS_WIDTH = 264.dp
private val PANEL_GAP = 8.dp
private val PANEL_PADDING = 8.dp
private val ROW_HEIGHT = 36.dp
private val ROW_GAP = 2.dp

/** How far the other styles fade while one has its settings open. */
private const val LIST_DIM = 0.55f
private const val SAVED_STYLE_TIMEOUT_MS = 3_000L
