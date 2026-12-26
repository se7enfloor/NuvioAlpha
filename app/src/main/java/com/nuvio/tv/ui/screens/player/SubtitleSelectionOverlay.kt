@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.components.glass.GlassPanelInset
import com.nuvio.tv.ui.components.glass.GlassShape
import com.nuvio.tv.ui.components.glass.overlayGlass
import com.nuvio.tv.core.util.uppercaseLabel
import com.nuvio.tv.ui.util.isRtlLayout
import com.nuvio.tv.ui.theme.NuvioTheme

import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import com.nuvio.tv.ui.util.keepLtr
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource
import kotlin.math.roundToInt
import androidx.tv.material3.Card
import androidx.tv.material3.Border
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.local.SUBTITLE_LANGUAGE_FORCED
import com.nuvio.tv.data.local.SubtitleStyleSettings
import com.nuvio.tv.domain.model.Subtitle
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.screens.player.autosync.AutoSyncPreferences
import com.nuvio.tv.ui.screens.player.autosync.AutoSyncStatusIndicator
import com.nuvio.tv.ui.screens.player.autosync.AutoSyncedChip

internal const val SubtitleOffLanguageKey = "__off__"
private const val SubtitleUnknownLanguageKey = "__unknown__"
private const val SubtitleFocusTag = "SubtitleFocus"

private const val RailFadeDurationMs = 120

@Composable
internal fun SubtitleSelectionOverlay(
    visible: Boolean,
    internalTracks: List<TrackInfo>,
    selectedInternalIndex: Int,
    addonSubtitles: List<Subtitle>,
    selectedAddonSubtitle: Subtitle?,
    subtitleStyle: SubtitleStyleSettings,
    isEditingHdrStyle: Boolean = false,
    subtitleDelayMs: Int,
    installedSubtitleAddonOrder: List<String>,
    isLoadingAddons: Boolean,
    useLibass: Boolean = false,
    isUsingMpv: Boolean = false,
    onInternalTrackSelected: (Int) -> Unit,
    onAddonSubtitleSelected: (Subtitle) -> Unit,
    onDisableSubtitles: () -> Unit,
    isSyncPanelOpen: Boolean = false,
    onOpenSyncPanel: () -> Unit = {},
    onEvent: (PlayerEvent) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val autoSyncEnabled by AutoSyncPreferences.enabled.collectAsState()
    val noneLabel = stringResource(R.string.subtitle_none)
    val unknownLabel = stringResource(R.string.subtitle_language_unknown)
    val builtInLabel = stringResource(R.string.subtitle_built_in)
    val forcedLabel = stringResource(R.string.sub_forced_lang)
    var persistedStyleFocusKey by rememberSaveable { mutableStateOf<String?>(null) }
    val sessionPreferredLanguage = remember(visible) { subtitleStyle.preferredLanguage }
    val sessionSecondaryPreferredLanguage = remember(visible) { subtitleStyle.secondaryPreferredLanguage }
    // The side panel lists only the preferred subtitle languages from the settings (when one is set).
    val sessionShowOnlyPreferredLanguages = remember(visible) { subtitleStyle.hasPreferredSubtitleLanguage }
    val sessionSelectedInternalIndex = remember(visible) { selectedInternalIndex }
    val sessionInternalTracks = remember(visible) { internalTracks.map(TrackInfo::copy) }
    val sessionSelectedAddonSubtitle = remember(visible) { selectedAddonSubtitle?.copy() }
    val sessionInstalledSubtitleAddonOrder = remember(visible) { installedSubtitleAddonOrder.toList() }
    val sessionAddonSubtitles = remember(visible, addonSubtitles) {
        dedupeSameSourceSubtitles(
            subtitles = addonSubtitles.map(Subtitle::copy),
            addonOrder = sessionInstalledSubtitleAddonOrder
        )
    }
    // When the playing subtitle's row was folded into a same-file row, the check mark moves there.
    val panelSelectedAddonSubtitle = remember(sessionSelectedAddonSubtitle, sessionAddonSubtitles) {
        val selected = sessionSelectedAddonSubtitle ?: return@remember null
        val selectedId = addonSubtitleOptionId(selected)
        if (selected.isStreamProvided || sessionAddonSubtitles.any { addonSubtitleOptionId(it) == selectedId }) {
            selected
        } else {
            val source = subtitleSourceKey(selected)
            sessionAddonSubtitles.firstOrNull { !it.isStreamProvided && subtitleSourceKey(it) == source } ?: selected
        }
    }
    val sessionIsLoadingAddons = isLoadingAddons
    val sessionSelectedSubtitleLanguageKey = remember(visible) {
        selectedSubtitleLanguageKey(
            internalTracks = sessionInternalTracks,
            selectedInternalIndex = sessionSelectedInternalIndex,
            selectedAddonSubtitle = panelSelectedAddonSubtitle
        )
    }
    val languageItems = remember(visible, sessionAddonSubtitles) {
        buildSubtitleLanguageRailItems(
            internalTracks = sessionInternalTracks,
            addonSubtitles = sessionAddonSubtitles,
            preferredLanguage = sessionPreferredLanguage,
            secondaryPreferredLanguage = sessionSecondaryPreferredLanguage,
            showOnlyPreferredLanguages = sessionShowOnlyPreferredLanguages,
            currentLanguageKey = sessionSelectedSubtitleLanguageKey,
            noneLabel = noneLabel,
            unknownLabel = unknownLabel
        )
    }
    val sessionInitialLanguageKey = remember(visible, languageItems, sessionSelectedSubtitleLanguageKey) {
        sessionSelectedSubtitleLanguageKey.takeIf { key -> languageItems.any { it.key == key } }
            ?: languageItems.firstOrNull { it.key != SubtitleOffLanguageKey }?.key
            ?: SubtitleOffLanguageKey
    }
    val sessionInitialSelectedOptionId = remember(
        visible,
        sessionInitialLanguageKey,
        sessionSelectedSubtitleLanguageKey
    ) {
        val optionId = selectedSubtitleOptionId(
            internalTracks = sessionInternalTracks,
            selectedInternalIndex = sessionSelectedInternalIndex,
            selectedAddonSubtitle = panelSelectedAddonSubtitle
        )
        optionId.takeIf { sessionInitialLanguageKey == sessionSelectedSubtitleLanguageKey }
    }
    fun buildSessionOptions(languageKey: String, activeSelectedOptionId: String?): List<SubtitleOptionRailItem> {
        return buildSubtitleOptionRailItems(
            selectedLanguageKey = languageKey,
            internalTracks = sessionInternalTracks,
            addonSubtitles = sessionAddonSubtitles,
            installedAddonOrder = sessionInstalledSubtitleAddonOrder,
            selectedOptionId = activeSelectedOptionId,
            builtInLabel = builtInLabel,
            forcedLabel = forcedLabel,
            unknownLabel = unknownLabel
        )
    }

    val sessionInitialSubtitleOptions = remember(
        visible,
        sessionInitialLanguageKey,
        sessionInitialSelectedOptionId,
        sessionInternalTracks,
        sessionAddonSubtitles,
        sessionInstalledSubtitleAddonOrder
    ) {
        buildSessionOptions(sessionInitialLanguageKey, sessionInitialSelectedOptionId)
    }
    val sessionInitialOptionTargetId = remember(visible) {
        sessionInitialSelectedOptionId
            ?.takeIf { id -> sessionInitialSubtitleOptions.any { it.id == id } }
            ?: sessionInitialSubtitleOptions.firstOrNull()?.id
    }
    var selectedLanguageKey by remember(visible) {
        mutableStateOf(sessionInitialLanguageKey)
    }
    var selectedOptionId by remember(visible) {
        mutableStateOf(sessionInitialSelectedOptionId)
    }
    val subtitleOptions = remember(
        selectedLanguageKey,
        selectedOptionId,
        sessionInternalTracks,
        sessionAddonSubtitles,
        sessionInstalledSubtitleAddonOrder
    ) {
        if (selectedLanguageKey == sessionInitialLanguageKey && selectedOptionId == sessionInitialSelectedOptionId) {
            sessionInitialSubtitleOptions
        } else {
            buildSessionOptions(selectedLanguageKey, selectedOptionId)
        }
    }
    var lastFocusedLanguageKey by remember(visible) {
        mutableStateOf(sessionInitialLanguageKey.takeIf { key -> languageItems.any { it.key == key } })
    }
    var optionFocusMemory by remember(visible) {
        mutableStateOf<Map<String, String>>(
            sessionInitialOptionTargetId
                ?.let { mapOf(sessionInitialLanguageKey to it) }
                ?: emptyMap()
        )
    }
    var optionEntryLanguageKey by remember(visible) { mutableStateOf(sessionInitialLanguageKey) }
    var styleEntryOptionId by remember(visible) { mutableStateOf(sessionInitialOptionTargetId) }
    var activeRail by remember(visible) { mutableStateOf<OverlayFocusRail?>(null) }
    var activeOptionFocusId by remember(visible) { mutableStateOf<String?>(sessionInitialOptionTargetId) }
    var activeStyleFocusKey by remember(visible) { mutableStateOf<String?>(null) }
    var lastStyleFocusKey by remember(visible) { mutableStateOf(persistedStyleFocusKey) }
    var revealStyleRail by remember(visible) {
        mutableStateOf(sessionInitialSelectedOptionId != null)
    }
    // Side panel pages: languages (with the settings entry under them), one language's
    // subtitles, or the subtitle style settings. Back and Left return to the languages.
    var page by remember(visible) { mutableStateOf(SubtitlePanelPage.LANGUAGES) }
    val settingsEntryRequester = remember { FocusRequester() }
    val backHeaderRequester = remember { FocusRequester() }
    var settingsFocusToken by remember(visible) { mutableStateOf(0) }
    var backHeaderFocusToken by remember(visible) { mutableStateOf(0) }
    var languageFocusToken by remember(visible) { mutableStateOf(0) }
    var optionFocusToken by remember(visible) { mutableStateOf(0) }
    var styleFocusToken by remember(visible) { mutableStateOf(0) }
    var pendingLanguageFocusKey by remember(visible) { mutableStateOf<String?>(null) }
    var pendingOptionFocusId by remember(visible) { mutableStateOf<String?>(null) }
    var pendingOptionFocusLanguageKey by remember(visible) { mutableStateOf<String?>(null) }
    var pendingStyleFocusKey by remember(visible) { mutableStateOf<String?>(null) }
    val overlaySessionKey = remember(visible) { Any() }
    val languageInitialVisibleIndex = remember(visible, languageItems, sessionInitialLanguageKey) {
        preferredVisibleStartIndex(languageItems.indexOfFirst { it.key == sessionInitialLanguageKey })
    }
    val optionInitialVisibleIndex = remember(visible, sessionInitialSubtitleOptions, sessionInitialSelectedOptionId) {
        preferredVisibleStartIndex(sessionInitialSubtitleOptions.indexOfFirst { it.id == sessionInitialSelectedOptionId })
    }
    val languageListState = remember(overlaySessionKey) {
        LazyListState(firstVisibleItemIndex = languageInitialVisibleIndex)
    }
    val optionListState = remember(overlaySessionKey) {
        LazyListState(firstVisibleItemIndex = optionInitialVisibleIndex)
    }
    val styleListState = remember(overlaySessionKey) {
        LazyListState(firstVisibleItemIndex = 0)
    }
    val languageItemRequesters = rememberFocusRequesterMap(languageItems.map { it.key })
    val optionItemRequesters = rememberFocusRequesterMap(subtitleOptions.map { it.id })
    var syncPanelWasOpen by remember(visible) { mutableStateOf(false) }
    LaunchedEffect(isSyncPanelOpen) {
        if (isSyncPanelOpen) {
            syncPanelWasOpen = true
        } else if (syncPanelWasOpen) {
            syncPanelWasOpen = false
            withFrameNanos { }
            val targetId = activeOptionFocusId ?: selectedOptionId
            runCatching { targetId?.let { optionItemRequesters[it]?.requestFocus() } }
        }
    }
    val styleRequesters = rememberStyleFocusRequesters()
    val optionRailVisible = selectedLanguageKey != SubtitleOffLanguageKey
    val styleRailVisible = page == SubtitlePanelPage.STYLE
    val languageTargetKey: String? = remember(languageItems, lastFocusedLanguageKey, selectedLanguageKey) {
        lastFocusedLanguageKey?.takeIf { key -> languageItems.any { it.key == key } }
            ?: selectedLanguageKey.takeIf { key -> languageItems.any { it.key == key } }
            ?: languageItems.firstOrNull()?.key
    }
    val optionTargetId: String? = remember(subtitleOptions, optionFocusMemory, selectedLanguageKey, selectedOptionId) {
        selectedOptionId?.takeIf { id -> subtitleOptions.any { it.id == id } }
            ?: optionFocusMemory[selectedLanguageKey]?.takeIf { id -> subtitleOptions.any { it.id == id } }
            ?: subtitleOptions.firstOrNull()?.id
    }
    val styleTargetKey = remember(lastStyleFocusKey) {
        lastStyleFocusKey ?: StyleFocusKey.DelaySet
    }
    val isAssTrackActive = remember(
        useLibass,
        isUsingMpv,
        subtitleOptions,
        selectedOptionId,
        sessionInternalTracks,
        sessionSelectedInternalIndex,
        sessionSelectedAddonSubtitle
    ) {
        if (!useLibass && !isUsingMpv) return@remember false
        val selectedOption = subtitleOptions.firstOrNull { it.id == selectedOptionId }
        val isAss = when (selectedOption?.kind) {
            SubtitleOptionKind.INTERNAL, SubtitleOptionKind.ADDON -> selectedOption.formatBadge == "ASS"
            null -> sessionSelectedAddonSubtitle?.subtitleFormatBadge()?.let { it == "ASS" }
                ?: (sessionInternalTracks.getOrNull(sessionSelectedInternalIndex)?.subtitleFormatBadge() == "ASS")
        }
        isAss && (isUsingMpv || useLibass)
    }
    val supportsAssStyleCustomization = isAssTrackActive && isUsingMpv
    val isStyleDisabledByLibass = isAssTrackActive && !(supportsAssStyleCustomization && subtitleStyle.customizeAss)

    fun requestLanguageFocus(targetKey: String?) {
        val resolvedKey = targetKey
            ?.takeIf { key -> languageItems.any { it.key == key } }
            ?: languageItems.firstOrNull()?.key
            ?: return
        pendingLanguageFocusKey = resolvedKey
        languageFocusToken += 1
    }

    fun requestOptionFocus(
        targetId: String?,
        languageKey: String = selectedLanguageKey,
        reason: String
    ) {
        val resolvedId = targetId ?: subtitleOptions.firstOrNull()?.id
            ?: return
        if (pendingOptionFocusId == resolvedId && pendingOptionFocusLanguageKey == languageKey) {
            Log.d(
                SubtitleFocusTag,
                "option_restore_skip reason=duplicate_pending source=$reason language=$languageKey id=$resolvedId"
            )
            return
        }
        if (
            activeRail == OverlayFocusRail.OPTION &&
            languageKey == selectedLanguageKey &&
            activeOptionFocusId == resolvedId
        ) {
            Log.d(
                SubtitleFocusTag,
                "option_restore_skip reason=already_focused source=$reason language=$languageKey id=$resolvedId"
            )
            return
        }
        pendingOptionFocusId = resolvedId
        pendingOptionFocusLanguageKey = languageKey
        Log.d(
            SubtitleFocusTag,
            "option_restore_schedule source=$reason language=$languageKey id=$resolvedId"
        )
        optionFocusToken += 1
    }

    fun requestStyleFocus(targetKey: String?, reason: String) {
        val requestedKey = targetKey ?: StyleFocusKey.DelaySet
        val resolvedKey = when {
            requestedKey == StyleFocusKey.CustomizeAss && !supportsAssStyleCustomization -> {
                StyleFocusKey.FontSizeDecrease
            }
            isStyleDisabledByLibass && !requestedKey.isAssAlwaysEnabledFocusKey(supportsAssStyleCustomization) -> {
                if (supportsAssStyleCustomization) StyleFocusKey.CustomizeAss else StyleFocusKey.FontSizeDecrease
            }
            requestedKey.startsWith("${StyleFocusKey.OutlineColorPrefix}:") && !subtitleStyle.outlineEnabled -> {
                StyleFocusKey.OutlineToggle
            }
            requestedKey.isHdrBrightnessFocusKey() && !isEditingHdrStyle -> StyleFocusKey.OpacityDecrease
            else -> requestedKey
        }.takeIf { key -> styleRequesters.containsKey(key) } ?: StyleFocusKey.DelaySet
        if (
            pendingStyleFocusKey == resolvedKey &&
            activeRail == OverlayFocusRail.STYLE &&
            activeStyleFocusKey == resolvedKey
        ) {
            Log.d(
                SubtitleFocusTag,
                "style_focus_skip reason=already_focused source=$reason key=$resolvedKey"
            )
            return
        }
        pendingStyleFocusKey = resolvedKey
        Log.d(
            SubtitleFocusTag,
            "style_focus_schedule source=$reason key=$resolvedKey"
        )
        styleFocusToken += 1
    }

    fun moveFocusToLanguageRail() {
        requestLanguageFocus(optionEntryLanguageKey)
    }

    fun moveFocusToOptionRail() {
        optionEntryLanguageKey = lastFocusedLanguageKey ?: selectedLanguageKey
        requestOptionFocus(
            targetId = optionTargetId,
            languageKey = selectedLanguageKey,
            reason = "language_to_option"
        )
    }

    fun moveFocusBackToOptionRail() {
        val targetId = styleEntryOptionId?.takeIf { id -> subtitleOptions.any { it.id == id } }
            ?: optionTargetId
        requestOptionFocus(
            targetId = targetId,
            languageKey = selectedLanguageKey,
            reason = "style_to_option"
        )
    }

    fun openLanguagesPage(focusSettings: Boolean) {
        page = SubtitlePanelPage.LANGUAGES
        activeRail = OverlayFocusRail.LANGUAGE
        if (focusSettings) settingsFocusToken += 1 else requestLanguageFocus(selectedLanguageKey)
    }

    fun openStylePage() {
        page = SubtitlePanelPage.STYLE
        revealStyleRail = true
        requestStyleFocus(targetKey = styleTargetKey, reason = "settings_open")
    }

    fun moveFocusToStyleRail() {
        styleEntryOptionId = optionFocusMemory[selectedLanguageKey]?.takeIf { id ->
            subtitleOptions.any { it.id == id }
        } ?: selectedOptionId?.takeIf { id ->
            subtitleOptions.any { it.id == id }
        } ?: subtitleOptions.firstOrNull()?.id
        revealStyleRail = true
        requestStyleFocus(targetKey = styleTargetKey, reason = "option_to_style")
    }

    PlayerOverlayScaffold(
        visible = visible,
        onDismiss = onDismiss,
        modifier = modifier,
        captureKeys = false,
        // A side panel: the video stays visible, no full-screen scrim.
        scrim = false,
        // The player bar hides while a panel is open, so the panel sits bottom-right.
        contentPadding = PaddingValues(start = 52.dp, top = GlassPanelInset, end = GlassPanelInset, bottom = GlassPanelInset)
    ) {
        LaunchedEffect(settingsFocusToken) {
            if (settingsFocusToken > 0) settingsEntryRequester.requestFocusAfterFrames()
        }
        LaunchedEffect(backHeaderFocusToken) {
            if (backHeaderFocusToken > 0) backHeaderRequester.requestFocusAfterFrames()
        }
        LaunchedEffect(visible) {
            if (!visible) return@LaunchedEffect
            // The panel always opens on its languages page, on the current language.
            requestLanguageFocus(sessionInitialLanguageKey)
        }

        LaunchedEffect(visible, sessionInitialLanguageKey, languageItems) {
            if (!visible) return@LaunchedEffect
            val targetIndex = languageItems.indexOfFirst { it.key == sessionInitialLanguageKey }
            if (targetIndex >= 0) {
                languageListState.scrollItemIntoView(targetIndex)
            }
        }

        LaunchedEffect(visible, selectedOptionId) {
            if (visible && selectedOptionId != null) {
                revealStyleRail = true
            }
        }

        LaunchedEffect(visible, styleRailVisible, styleFocusToken) {
            if (!visible || !styleRailVisible || styleFocusToken <= 0) return@LaunchedEffect
            val targetKey = pendingStyleFocusKey ?: return@LaunchedEffect
            val requester = styleRequesters[targetKey] ?: run {
                pendingStyleFocusKey = null
                return@LaunchedEffect
            }
            val targetIndex = styleListIndexForFocusKey(
                focusKey = targetKey,
                hasHdrBrightnessItem = isEditingHdrStyle,
                hasCustomizeAssItem = supportsAssStyleCustomization
            )
            repeat(8) { attempt ->
                styleListState.scrollItemIntoView(targetIndex)
                Log.d(
                    SubtitleFocusTag,
                    "style_focus_request attempt=$attempt key=$targetKey activeRail=$activeRail activeStyleKey=$activeStyleFocusKey"
                )
                requester.requestFocusAfterFrames(frames = if (attempt == 0) 2 else 1)
                if (activeRail == OverlayFocusRail.STYLE && activeStyleFocusKey == targetKey) {
                    Log.d(
                        SubtitleFocusTag,
                        "style_focus_complete attempt=$attempt key=$targetKey"
                    )
                    pendingStyleFocusKey = null
                    return@LaunchedEffect
                }
            }
            Log.d(
                SubtitleFocusTag,
                "style_focus_timeout key=$targetKey activeStyleKey=$activeStyleFocusKey"
            )
            pendingStyleFocusKey = null
        }

        PlayerPanelBackHandler(active = visible) {
            // Back on a sub-page returns to the languages instead of closing the panel.
            // The sync panel over it closes first (the player handles that).
            if (page == SubtitlePanelPage.LANGUAGES || isSyncPanelOpen) {
                false
            } else {
                openLanguagesPage(focusSettings = page == SubtitlePanelPage.STYLE)
                true
            }
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .width(SubtitlePanelWidth)
                .overlayGlass(GlassShape, NuvioTheme.colors.Secondary)
                .padding(14.dp)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
        ) {
            when (page) {
                SubtitlePanelPage.LANGUAGES -> {
                    Text(
                        text = stringResource(R.string.subtitle_dialog_title).uppercaseLabel(),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier.padding(start = 6.dp, bottom = NuvioTheme.spacing.xs)
                    )
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        SubtitleLanguageRail(
                    width = SubtitlePanelContentWidth,
                    items = languageItems,
                    selectedLanguageKey = selectedLanguageKey,
                    listState = languageListState,
                    itemFocusRequesters = languageItemRequesters,
                    focusTargetKey = pendingLanguageFocusKey,
                    focusToken = languageFocusToken,
                    onFocusRequestConsumed = {
                        pendingLanguageFocusKey = null
                    },
                    onMoveRight = null,
                    onLanguageSelected = { languageKey ->
                        Log.d(
                            SubtitleFocusTag,
                            "language_select key=$languageKey previous=$selectedLanguageKey"
                        )
                        selectedLanguageKey = languageKey
                        lastFocusedLanguageKey = languageKey
                        optionEntryLanguageKey = languageKey
                        activeRail = OverlayFocusRail.LANGUAGE
                        if (languageKey == SubtitleOffLanguageKey) {
                            selectedOptionId = null
                            revealStyleRail = false
                            onDisableSubtitles()
                        } else {
                            val nextOptions = buildSessionOptions(languageKey, selectedOptionId)
                            val nextSelectedId = selectedOptionId?.takeIf { id ->
                                nextOptions.any { it.id == id }
                            }
                            val nextTargetId = nextSelectedId
                                ?: optionFocusMemory[languageKey]?.takeIf { id ->
                                    nextOptions.any { it.id == id }
                                }
                                ?: nextOptions.firstOrNull()?.id
                            if (nextTargetId != null) {
                                optionFocusMemory = optionFocusMemory + (languageKey to nextTargetId)
                            }
                            revealStyleRail = nextSelectedId != null
                            page = SubtitlePanelPage.OPTIONS
                            if (nextTargetId == null) backHeaderFocusToken += 1
                            requestOptionFocus(
                                targetId = nextTargetId,
                                languageKey = languageKey,
                                reason = "language_select"
                            )
                        }
                    },
                    onLanguageFocused = { key ->
                        lastFocusedLanguageKey = key
                        optionEntryLanguageKey = key
                        activeRail = OverlayFocusRail.LANGUAGE
                        activeStyleFocusKey = null
                    }
                )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = NuvioTheme.spacing.xs)
                            .height(1.dp)
                            .background(Color.White.copy(alpha = 0.12f))
                    )
                    SubtitlePanelRowCard(
                        label = stringResource(R.string.subtitle_settings_entry),
                        leading = null,
                        trailing = "\u203A",
                        focusRequester = settingsEntryRequester,
                        onFocused = { activeRail = null },
                        onClick = ::openStylePage
                    )
                }

                SubtitlePanelPage.OPTIONS -> {
                    SubtitlePanelRowCard(
                        label = (languageItems.firstOrNull { it.key == selectedLanguageKey }?.label ?: "").uppercaseLabel(),
                        leading = "\u2039",
                        trailing = null,
                        focusRequester = backHeaderRequester,
                        onFocused = { activeRail = null },
                        onClick = { openLanguagesPage(focusSettings = false) }
                    )
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        SubtitleOptionsRail(
                        width = SubtitlePanelContentWidth,
                        showTitle = false,
                        selectedLanguageKey = selectedLanguageKey,
                        options = subtitleOptions,
                        hasAvailableLanguages = languageItems.size > 1,
                        isLoadingAddons = sessionIsLoadingAddons,
                        listState = optionListState,
                        itemFocusRequesters = optionItemRequesters,
                        focusTargetId = pendingOptionFocusId,
                        focusLanguageKey = pendingOptionFocusLanguageKey,
                        focusToken = optionFocusToken,
                        onFocusRequestConsumed = {
                            pendingOptionFocusId = null
                            pendingOptionFocusLanguageKey = null
                        },
                        onOptionFocused = {
                            optionFocusMemory = optionFocusMemory + (selectedLanguageKey to it)
                            styleEntryOptionId = it
                            activeOptionFocusId = it
                            activeRail = OverlayFocusRail.OPTION
                            activeStyleFocusKey = null
                        },
                        onMoveLeft = { openLanguagesPage(focusSettings = false) },
                        onMoveRight = {},
                        onInternalTrackSelected = { optionId, trackIndex ->
                            selectedOptionId = optionId
                            optionFocusMemory = optionFocusMemory + (selectedLanguageKey to optionId)
                            styleEntryOptionId = optionId
                            activeOptionFocusId = optionId
                            activeRail = OverlayFocusRail.OPTION
                            onInternalTrackSelected(trackIndex)
                            revealStyleRail = true
                        },
                        onAddonSubtitleSelected = { optionId, subtitle ->
                            selectedOptionId = optionId
                            optionFocusMemory = optionFocusMemory + (selectedLanguageKey to optionId)
                            styleEntryOptionId = optionId
                            activeOptionFocusId = optionId
                            activeRail = OverlayFocusRail.OPTION
                            onAddonSubtitleSelected(subtitle)
                            revealStyleRail = true
                        },
                        onOptionLongPressed = { optionId ->
                            activeOptionFocusId = optionId
                            activeRail = OverlayFocusRail.OPTION
                            val isSelectedAddon = optionId == selectedOptionId &&
                                subtitleOptions.firstOrNull { it.id == optionId }?.addonSubtitle != null
                            if (isSelectedAddon && autoSyncEnabled) {
                                onOpenSyncPanel()
                            }
                        }
                    )
                    }
                }

                SubtitlePanelPage.STYLE -> {
                    SubtitlePanelRowCard(
                        label = stringResource(R.string.subtitle_settings_entry).uppercaseLabel(),
                        leading = "\u2039",
                        trailing = null,
                        focusRequester = backHeaderRequester,
                        onFocused = { activeRail = null },
                        onClick = { openLanguagesPage(focusSettings = true) }
                    )
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        SubtitleStyleRail(
                        width = SubtitlePanelContentWidth,
                        showTitle = false,
                        subtitleStyle = subtitleStyle,
                        isEditingHdrStyle = isEditingHdrStyle,
                        subtitleDelayMs = subtitleDelayMs,
                        listState = styleListState,
                        onMoveLeft = { openLanguagesPage(focusSettings = true) },
                        focusRequesters = styleRequesters,
                        onStyleFocused = {
                            activeRail = OverlayFocusRail.STYLE
                            activeStyleFocusKey = it
                            pendingStyleFocusKey = null
                            lastStyleFocusKey = it
                            persistedStyleFocusKey = it
                        },
                        onEvent = onEvent,
                        isStyleDisabledByLibass = isStyleDisabledByLibass,
                        supportsAssStyleCustomization = supportsAssStyleCustomization
                    )
                    }
                }
            }
            // Only on the short languages page: on the long sub-pages it covered the list.
            if (page == SubtitlePanelPage.LANGUAGES) {
                AutoSyncStatusIndicator(subtitleUrl = selectedAddonSubtitle?.url)
            }
        }
    }
}

private enum class SubtitlePanelPage { LANGUAGES, OPTIONS, STYLE }

internal val SubtitlePanelWidth = 340.dp
internal val SubtitlePanelContentWidth = 312.dp
internal val SubtitlePanelColor = Color(0xFF15171C).copy(alpha = 0.86f)

/** A row of a player side panel (subtitles, audio): a settings entry ("›") or a sub-page's back header ("‹"). */
@Composable
internal fun SubtitlePanelRowCard(
    label: String,
    leading: String?,
    trailing: String?,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onFocused() },
        colors = overlayCardColors(selected = false),
        shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        border = overlayCardBorder(),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = NuvioTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leading != null) {
                Text(text = leading, style = MaterialTheme.typography.titleMedium, color = Color.White)
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(10.dp))
            }
            Text(
                text = label,
                style = if (leading != null) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyLarge,
                color = Color.White,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (trailing != null) {
                Text(text = trailing, style = MaterialTheme.typography.titleMedium, color = NuvioTheme.colors.TextTertiary)
            }
        }
    }
}

@Composable
private fun RailFadeIn(
    visible: Boolean,
    content: @Composable () -> Unit
) {
    if (!visible) return

    val alpha = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        alpha.snapTo(0f)
        alpha.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = RailFadeDurationMs,
                easing = FastOutLinearInEasing
            )
        )
    }

    Box(modifier = Modifier.graphicsLayer(alpha = alpha.value)) {
        content()
    }
}

@Composable
private fun SubtitleLanguageRail(
    width: Dp = 200.dp,
    items: List<SubtitleLanguageRailItem>,
    selectedLanguageKey: String,
    listState: LazyListState,
    itemFocusRequesters: Map<String, FocusRequester>,
    focusTargetKey: String?,
    focusToken: Int,
    onFocusRequestConsumed: () -> Unit,
    onMoveRight: (() -> Unit)?,
    onLanguageSelected: (String) -> Unit,
    onLanguageFocused: (String) -> Unit
) {
    LaunchedEffect(focusToken) {
        if (focusToken <= 0) return@LaunchedEffect
        val targetKey = focusTargetKey ?: return@LaunchedEffect
        val targetIndex = items.indexOfFirst { it.key == targetKey }
            .takeIf { it >= 0 }
            ?: run {
                onFocusRequestConsumed()
                return@LaunchedEffect
            }
        Log.d(
            SubtitleFocusTag,
            "language_restore_request key=$targetKey index=$targetIndex selected=$selectedLanguageKey firstVisible=${listState.firstVisibleItemIndex}"
        )
        listState.scrollItemIntoView(targetIndex)
        itemFocusRequesters[targetKey]?.requestFocusAfterFrames()
        Log.d(
            SubtitleFocusTag,
            "language_restore_complete key=$targetKey index=$targetIndex firstVisible=${listState.firstVisibleItemIndex}"
        )
        onFocusRequestConsumed()
    }

    RailColumn(width = width, title = null) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
            contentPadding = PaddingValues(top = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.sm),
            modifier = Modifier
                .heightIn(max = 720.dp)
                .dpadRepeatThrottle()
        ) {
            items(items = items, key = { item -> item.key }) { item ->
                SubtitleLanguageCard(
                    item = item,
                    isSelected = item.key == selectedLanguageKey,
                    onClick = { onLanguageSelected(item.key) },
                    focusRequester = itemFocusRequesters[item.key],
                    onMoveRight = onMoveRight,
                    onFocused = { onLanguageFocused(item.key) }
                )
            }
        }
    }
}

@Composable
private fun SubtitleOptionsRail(
    width: Dp = 300.dp,
    showTitle: Boolean = true,
    selectedLanguageKey: String,
    options: List<SubtitleOptionRailItem>,
    hasAvailableLanguages: Boolean,
    isLoadingAddons: Boolean,
    listState: LazyListState,
    itemFocusRequesters: Map<String, FocusRequester>,
    focusTargetId: String?,
    focusLanguageKey: String?,
    focusToken: Int,
    onFocusRequestConsumed: () -> Unit,
    onOptionFocused: (String) -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onInternalTrackSelected: (String, Int) -> Unit,
    onAddonSubtitleSelected: (String, Subtitle) -> Unit,
    onOptionLongPressed: (String) -> Unit
) {
    LaunchedEffect(focusToken) {
        if (focusToken <= 0) return@LaunchedEffect
        val requestLanguageKey = focusLanguageKey
            ?: run {
                onFocusRequestConsumed()
                return@LaunchedEffect
            }
        if (requestLanguageKey != selectedLanguageKey) {
            Log.d(
                SubtitleFocusTag,
                "option_restore_drop reason=language_mismatch requestLanguage=$requestLanguageKey selectedLanguage=$selectedLanguageKey target=$focusTargetId"
            )
            onFocusRequestConsumed()
            return@LaunchedEffect
        }
        val targetId = focusTargetId
            ?.takeIf { id -> options.any { it.id == id } }
            ?: run {
                onFocusRequestConsumed()
                return@LaunchedEffect
            }
        val targetIndex = options.indexOfFirst { it.id == targetId }
            .takeIf { it >= 0 }
            ?: run {
                onFocusRequestConsumed()
                return@LaunchedEffect
            }
        Log.d(
            SubtitleFocusTag,
            "option_restore_request language=$selectedLanguageKey id=$targetId index=$targetIndex firstVisible=${listState.firstVisibleItemIndex}"
        )
        listState.scrollItemIntoView(targetIndex)
        itemFocusRequesters[targetId]?.requestFocusAfterFrames()
        Log.d(
            SubtitleFocusTag,
            "option_restore_complete language=$selectedLanguageKey id=$targetId index=$targetIndex firstVisible=${listState.firstVisibleItemIndex}"
        )
        onFocusRequestConsumed()
    }

    RailColumn(width = width, title = if (showTitle) stringResource(R.string.subtitle_dialog_title) else null) {
        when {
            selectedLanguageKey == SubtitleOffLanguageKey && hasAvailableLanguages -> {
                OverlayEmptyCard(text = stringResource(R.string.subtitle_none))
            }

            options.isEmpty() && isLoadingAddons -> {
                OverlayLoadingCard()
            }

            options.isEmpty() -> {
                OverlayEmptyCard(text = stringResource(R.string.subtitle_no_subtitles_found))
            }

            else -> {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs),
                    contentPadding = PaddingValues(top = NuvioTheme.spacing.sm, bottom = NuvioTheme.spacing.sm),
                    modifier = Modifier
                        .heightIn(max = 720.dp)
                        // A held key repeats faster than a slow box moves focus here over playback, which
                        // starves frames: the list freezes, then jumps on release.
                        .dpadRepeatThrottle()
                ) {
                    items(items = options, key = { option -> option.id }) { option ->
                        SubtitleOptionCard(
                            item = option,
                            focusRequester = itemFocusRequesters[option.id],
                            onMoveLeft = onMoveLeft,
                            onMoveRight = onMoveRight,
                            onFocused = { onOptionFocused(option.id) },
                            onClick = {
                                when (option.kind) {
                                    SubtitleOptionKind.INTERNAL -> {
                                        option.internalTrackIndex?.let { trackIndex ->
                                            onInternalTrackSelected(option.id, trackIndex)
                                        }
                                    }

                                    SubtitleOptionKind.ADDON -> {
                                        option.addonSubtitle?.let { subtitle ->
                                            onAddonSubtitleSelected(option.id, subtitle)
                                        }
                                    }
                                }
                            },
                            onLongClick = { onOptionLongPressed(option.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleStyleRail(
    width: Dp = 280.dp,
    showTitle: Boolean = true,
    subtitleStyle: SubtitleStyleSettings,
    isEditingHdrStyle: Boolean,
    subtitleDelayMs: Int,
    listState: LazyListState,
    onMoveLeft: () -> Unit,
    focusRequesters: Map<String, FocusRequester>,
    onStyleFocused: (String) -> Unit,
    onEvent: (PlayerEvent) -> Unit,
    isStyleDisabledByLibass: Boolean = false,
    supportsAssStyleCustomization: Boolean = false
) {
    val isRtl = isRtlLayout()
    val moveLeftKey = if (isRtl) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT
    val dispatchStyleEvent: (PlayerEvent) -> Unit = { event ->
        if (!isStyleDisabledByLibass) {
            onEvent(event)
        }
    }
    val styleCardModifier = if (isStyleDisabledByLibass) {
        Modifier
            .alpha(0.35f)
            .focusGroup()
            .focusProperties {
                canFocus = false
                onEnter = { cancelFocusChange() }
            }
    } else {
        Modifier
    }
    RailColumn(
        width = width,
        title = if (showTitle) stringResource(R.string.subtitle_style_title) else null
    ) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = NuvioTheme.spacing.sm),
            modifier = Modifier
                .heightIn(max = 720.dp)
        ) {
            item {
                Card(
                    onClick = { onEvent(PlayerEvent.OnShowSubtitleDelayOverlay) },
                    colors = overlayCardColors(selected = false),
                    shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(requireNotNull(focusRequesters[StyleFocusKey.DelaySet]))
                        .onPreviewKeyEvent { event ->
                            when (event.nativeKeyEvent.keyCode) {
                                moveLeftKey -> {
                                    when (event.nativeKeyEvent.action) {
                                        android.view.KeyEvent.ACTION_DOWN -> {
                                            onMoveLeft()
                                            true
                                        }

                                        android.view.KeyEvent.ACTION_UP -> true
                                        else -> false
                                    }
                                }

                                else -> false
                            }
                        }
                        .onFocusChanged { if (it.isFocused) onStyleFocused(StyleFocusKey.DelaySet) },
                    scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = NuvioTheme.spacing.md, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.subtitle_tab_delay),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                        Text(
                            text = formatSubtitleDelay(subtitleDelayMs).keepLtr(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }
            }
            if (supportsAssStyleCustomization) {
                item {
                    OverlaySectionCard(
                        title = stringResource(R.string.subtitle_style_customize_ass)
                    ) {
                        ToggleChip(
                            label = if (subtitleStyle.customizeAss) stringResource(R.string.subtitle_style_on) else stringResource(R.string.subtitle_style_off),
                            isEnabled = subtitleStyle.customizeAss,
                            onMoveLeft = onMoveLeft,
                            focusRequester = focusRequesters[StyleFocusKey.CustomizeAss],
                            focusKey = StyleFocusKey.CustomizeAss,
                            onFocused = onStyleFocused,
                            onClick = { onEvent(PlayerEvent.OnSetSubtitleCustomizeAss(!subtitleStyle.customizeAss)) }
                        )
                    }
                }
            }
            item {
                OverlaySectionCard(
                    title = stringResource(R.string.subtitle_style_font_size)
                ) {
                    StepperRow(
                        value = "${subtitleStyle.size}%",
                        onDecrease = { onEvent(PlayerEvent.OnSetSubtitleSize(subtitleStyle.size - 10)) },
                        onIncrease = { onEvent(PlayerEvent.OnSetSubtitleSize(subtitleStyle.size + 10)) },
                        onMoveLeft = onMoveLeft,
                        decrementFocusRequester = focusRequesters[StyleFocusKey.FontSizeDecrease],
                        incrementFocusRequester = focusRequesters[StyleFocusKey.FontSizeIncrease],
                        decrementFocusKey = StyleFocusKey.FontSizeDecrease,
                        incrementFocusKey = StyleFocusKey.FontSizeIncrease,
                        onFocusChanged = onStyleFocused
                    )
                }
            }
            item {
                SubtitleFontStyleCard(
                    subtitleStyle = subtitleStyle,
                    focusRequesters = focusRequesters,
                    onMoveLeft = onMoveLeft,
                    onFocused = onStyleFocused,
                    onEvent = dispatchStyleEvent,
                    modifier = styleCardModifier
                )
            }
            item {
                OverlaySectionCard(
                    title = stringResource(R.string.subtitle_style_bold),
                    modifier = styleCardModifier
                ) {
                    ToggleChip(
                        label = if (subtitleStyle.bold) stringResource(R.string.subtitle_style_on) else stringResource(R.string.subtitle_style_off),
                        isEnabled = subtitleStyle.bold,
                        onMoveLeft = onMoveLeft,
                        focusRequester = focusRequesters[StyleFocusKey.Bold],
                        focusKey = StyleFocusKey.Bold,
                        onFocused = onStyleFocused,
                        onClick = { dispatchStyleEvent(PlayerEvent.OnSetSubtitleBold(!subtitleStyle.bold)) }
                    )
                }
            }
            item {
                OverlaySectionCard(
                    title = if (isEditingHdrStyle) {
                        stringResource(R.string.subtitle_style_text_color_hdr)
                    } else {
                        stringResource(R.string.subtitle_style_text_color)
                    },
                    modifier = styleCardModifier
                ) {
                    ColorChipRow(
                        colors = SubtitleTextColorPresets,
                        selectedColor = subtitleStyle.textColor,
                        onMoveLeft = onMoveLeft,
                        focusRequesters = focusRequesters,
                        focusKeyPrefix = StyleFocusKey.TextColorPrefix,
                        onFocused = onStyleFocused,
                        onColorSelected = { color -> dispatchStyleEvent(PlayerEvent.OnSetSubtitleTextColor(color)) }
                    )
                }
            }
            item {
                OverlaySectionCard(
                    title = if (isEditingHdrStyle) {
                        stringResource(R.string.subtitle_style_text_opacity_hdr)
                    } else {
                        stringResource(R.string.subtitle_style_text_opacity)
                    },
                    modifier = styleCardModifier
                ) {
                    val currentColor = Color(subtitleStyle.textColor)
                    val currentAlphaPercent = (currentColor.alpha * 100f).roundToInt().coerceIn(0, 100)
                    StepperRow(
                        value = "$currentAlphaPercent%",
                        onDecrease = {
                            val newAlpha = (currentAlphaPercent - 10).coerceAtLeast(0) / 100f
                            dispatchStyleEvent(PlayerEvent.OnSetSubtitleTextColor(currentColor.copy(alpha = newAlpha).toArgb()))
                        },
                        onIncrease = {
                            val newAlpha = (currentAlphaPercent + 10).coerceAtMost(100) / 100f
                            dispatchStyleEvent(PlayerEvent.OnSetSubtitleTextColor(currentColor.copy(alpha = newAlpha).toArgb()))
                        },
                        onMoveLeft = onMoveLeft,
                        decrementFocusRequester = focusRequesters[StyleFocusKey.OpacityDecrease],
                        incrementFocusRequester = focusRequesters[StyleFocusKey.OpacityIncrease],
                        decrementFocusKey = StyleFocusKey.OpacityDecrease,
                        incrementFocusKey = StyleFocusKey.OpacityIncrease,
                        onFocusChanged = onStyleFocused
                    )
                }
            }
            if (isEditingHdrStyle) {
                item {
                    OverlaySectionCard(
                        title = stringResource(R.string.subtitle_style_brightness_hdr),
                        modifier = styleCardModifier
                    ) {
                        StepperRow(
                            value = "${subtitleStyle.hdrBrightness}%",
                            onDecrease = {
                                dispatchStyleEvent(PlayerEvent.OnSetSubtitleHdrBrightness(subtitleStyle.hdrBrightness - 10))
                            },
                            onIncrease = {
                                dispatchStyleEvent(PlayerEvent.OnSetSubtitleHdrBrightness(subtitleStyle.hdrBrightness + 10))
                            },
                            onMoveLeft = onMoveLeft,
                            decrementFocusRequester = focusRequesters[StyleFocusKey.HdrBrightnessDecrease],
                            incrementFocusRequester = focusRequesters[StyleFocusKey.HdrBrightnessIncrease],
                            decrementFocusKey = StyleFocusKey.HdrBrightnessDecrease,
                            incrementFocusKey = StyleFocusKey.HdrBrightnessIncrease,
                            onFocusChanged = onStyleFocused
                        )
                    }
                }
            }
            item {
                SubtitleBackgroundStyleCard(
                    subtitleStyle = subtitleStyle,
                    focusRequesters = focusRequesters,
                    onMoveLeft = onMoveLeft,
                    onFocused = onStyleFocused,
                    onEvent = dispatchStyleEvent,
                    modifier = styleCardModifier
                )
            }
            item {
                OverlaySectionCard(
                    title = stringResource(R.string.subtitle_style_outline),
                    modifier = styleCardModifier
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)) {
                        ToggleChip(
                            label = if (subtitleStyle.outlineEnabled) stringResource(R.string.subtitle_style_on) else stringResource(R.string.subtitle_style_off),
                            isEnabled = subtitleStyle.outlineEnabled,
                            onMoveLeft = onMoveLeft,
                            focusRequester = focusRequesters[StyleFocusKey.OutlineToggle],
                            focusKey = StyleFocusKey.OutlineToggle,
                            onFocused = onStyleFocused,
                            onClick = { dispatchStyleEvent(PlayerEvent.OnSetSubtitleOutlineEnabled(!subtitleStyle.outlineEnabled)) }
                        )
                        ColorChipRow(
                            colors = SubtitleOutlineColorPresets,
                            selectedColor = subtitleStyle.outlineColor,
                            enabled = subtitleStyle.outlineEnabled,
                            onMoveLeft = onMoveLeft,
                            focusRequesters = focusRequesters,
                            focusKeyPrefix = StyleFocusKey.OutlineColorPrefix,
                            onFocused = onStyleFocused,
                            onColorSelected = { color ->
                                if (!subtitleStyle.outlineEnabled) {
                                    dispatchStyleEvent(PlayerEvent.OnSetSubtitleOutlineEnabled(true))
                                }
                                dispatchStyleEvent(PlayerEvent.OnSetSubtitleOutlineColor(color))
                            }
                        )
                    }
                }
            }
            item {
                SubtitleShadowStyleCard(
                    subtitleStyle = subtitleStyle,
                    focusRequesters = focusRequesters,
                    onMoveLeft = onMoveLeft,
                    onFocused = onStyleFocused,
                    onEvent = dispatchStyleEvent,
                    modifier = styleCardModifier
                )
            }
            item {
                OverlaySectionCard(
                    title = stringResource(R.string.subtitle_style_bottom_offset),
                    modifier = styleCardModifier
                ) {
                    StepperRow(
                        value = subtitleStyle.verticalOffset.toString(),
                        onDecrease = { dispatchStyleEvent(PlayerEvent.OnSetSubtitleVerticalOffset(subtitleStyle.verticalOffset - 5)) },
                        onIncrease = { dispatchStyleEvent(PlayerEvent.OnSetSubtitleVerticalOffset(subtitleStyle.verticalOffset + 5)) },
                        onMoveLeft = onMoveLeft,
                        decrementFocusRequester = focusRequesters[StyleFocusKey.OffsetDecrease],
                        incrementFocusRequester = focusRequesters[StyleFocusKey.OffsetIncrease],
                        decrementFocusKey = StyleFocusKey.OffsetDecrease,
                        incrementFocusKey = StyleFocusKey.OffsetIncrease,
                        onFocusChanged = onStyleFocused
                    )
                }
            }
            item {
                Card(
                    onClick = { dispatchStyleEvent(PlayerEvent.OnResetSubtitleDefaults) },
                    colors = overlayCardColors(selected = false),
                    shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
                    modifier = Modifier
                        .then(styleCardModifier)
                        .focusRequester(requireNotNull(focusRequesters[StyleFocusKey.Reset]))
                        .onPreviewKeyEvent { event ->
                            when (event.nativeKeyEvent.keyCode) {
                                moveLeftKey -> {
                                    when (event.nativeKeyEvent.action) {
                                        android.view.KeyEvent.ACTION_DOWN -> {
                                            onMoveLeft()
                                            true
                                        }

                                        android.view.KeyEvent.ACTION_UP -> true
                                        else -> false
                                    }
                                }

                                else -> false
                            }
                        }
                        .onFocusChanged { if (it.isFocused) onStyleFocused(StyleFocusKey.Reset) },
                    scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
                ) {
                    Text(
                        text = stringResource(R.string.subtitle_reset_defaults),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RailColumn(
    width: androidx.compose.ui.unit.Dp,
    title: String?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier.width(width),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = NuvioTheme.colors.TextTertiary
            )
        }
        content()
    }
}

@Composable
private fun SubtitleLanguageCard(
    item: SubtitleLanguageRailItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester?,
    onMoveRight: (() -> Unit)?,
    onFocused: () -> Unit
) {
    val textColor = if (isSelected) NuvioTheme.colors.OnSecondary else Color.White
    val isRtl = isRtlLayout()
    val moveToOptionsKey = if (isRtl) android.view.KeyEvent.KEYCODE_DPAD_LEFT else android.view.KeyEvent.KEYCODE_DPAD_RIGHT

    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent { event ->
                when (event.nativeKeyEvent.keyCode) {
                    moveToOptionsKey -> {
                        val moveRight = onMoveRight ?: return@onPreviewKeyEvent false
                        when (event.nativeKeyEvent.action) {
                            android.view.KeyEvent.ACTION_DOWN -> {
                                moveRight()
                                true
                            }

                            android.view.KeyEvent.ACTION_UP -> true
                            else -> false
                        }
                    }

                    else -> false
                }
            }
            .onFocusChanged {
                if (it.isFocused) {
                    Log.d(
                        SubtitleFocusTag,
                        "language_focused key=${item.key} label=${item.label}"
                    )
                    onFocused()
                }
            },
        colors = overlayCardColors(selected = isSelected),
        shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        border = overlayCardBorder(),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = NuvioTheme.spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.label,
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (item.count > 0) {
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(6.dp))
                CountBadge(count = item.count, selected = isSelected)
            }
        }
    }
}

@Composable
private fun SubtitleOptionCard(
    item: SubtitleOptionRailItem,
    focusRequester: FocusRequester?,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val titleColor = if (item.isSelected) NuvioTheme.colors.OnSecondary else Color.White
    val metaColor = if (item.isSelected) {
        NuvioTheme.colors.OnSecondary.copy(alpha = 0.72f)
    } else {
        NuvioTheme.colors.TextTertiary
    }
    val isRtl = isRtlLayout()
    val moveLeftKey = if (isRtl) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT
    val moveRightKey = if (isRtl) android.view.KeyEvent.KEYCODE_DPAD_LEFT else android.view.KeyEvent.KEYCODE_DPAD_RIGHT

    Card(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.RadioButton
                this.selected = item.isSelected
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent { event ->
                when (event.nativeKeyEvent.keyCode) {
                    moveLeftKey -> {
                        when (event.nativeKeyEvent.action) {
                            android.view.KeyEvent.ACTION_DOWN -> {
                                onMoveLeft()
                                true
                            }

                            android.view.KeyEvent.ACTION_UP -> true
                            else -> false
                        }
                    }

                    moveRightKey -> {
                        when (event.nativeKeyEvent.action) {
                            android.view.KeyEvent.ACTION_DOWN -> {
                                onMoveRight()
                                true
                            }

                            android.view.KeyEvent.ACTION_UP -> true
                            else -> false
                        }
                    }

                    else -> false
                }
            }
            .onFocusChanged {
                if (it.isFocused) {
                    Log.d(
                        SubtitleFocusTag,
                        "option_focused id=${item.id} title=${item.title} selected=${item.isSelected}"
                    )
                    onFocused()
                }
            },
        colors = overlayCardColors(selected = item.isSelected),
        shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        border = overlayCardBorder(),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NuvioTheme.spacing.md, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row( // AutoSync hook: room for the "Auto synced" chip beside the source
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SourceChip(
                        label = item.sourceLabel,
                        selected = item.isSelected,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    item.addonSubtitle?.let { AutoSyncedChip(it.url, item.isSelected) } // AutoSync hook
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = titleColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    item.formatBadge?.let { badge ->
                        SubtitleFormatBadge(label = badge, selected = item.isSelected)
                    }
                }
                if (!item.meta.isNullOrBlank()) {
                    Text(
                        text = item.meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = metaColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (item.isSelected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = NuvioTheme.colors.OnSecondary
                )
            }
        }
    }
}

@Composable
private fun CountBadge(
    count: Int,
    selected: Boolean
) {
    Box(
        modifier = Modifier
            .background(
                color = if (selected) {
                    NuvioTheme.colors.OnSecondary.copy(alpha = 0.18f)
                } else {
                    NuvioTheme.colors.Secondary.copy(alpha = 0.85f)
                },
                shape = RoundedCornerShape(999.dp)
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = 3.dp)
    ) {
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = NuvioTheme.colors.OnSecondary
        )
    }
}

@Composable
private fun SourceChip(label: String, selected: Boolean = false, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(
                if (selected) {
                    NuvioTheme.colors.OnSecondary.copy(alpha = 0.14f)
                } else {
                    Color.White.copy(alpha = 0.08f)
                },
                RoundedCornerShape(999.dp)
            )
            .then(
                if (selected) {
                    Modifier.border(
                        width = NuvioTheme.spacing.hairline,
                        color = NuvioTheme.colors.OnSecondary.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(999.dp)
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) {
                NuvioTheme.colors.OnSecondary.copy(alpha = 0.9f)
            } else {
                Color.White.copy(alpha = 0.78f)
            },
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SubtitleFormatBadge(label: String, selected: Boolean) {
    Box(
        modifier = Modifier
            .background(
                if (selected) {
                    NuvioTheme.colors.OnSecondary.copy(alpha = 0.14f)
                } else {
                    Color.White.copy(alpha = 0.08f)
                },
                RoundedCornerShape(999.dp)
            )
            .padding(horizontal = NuvioTheme.spacing.sm, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) {
                NuvioTheme.colors.OnSecondary.copy(alpha = 0.9f)
            } else {
                Color.White.copy(alpha = 0.78f)
            },
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun OverlayLoadingCard() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        LoadingIndicator(modifier = Modifier.size(NuvioTheme.spacing.xl))
    }
}

@Composable
private fun OverlayEmptyCard(text: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 10.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextTertiary
        )
    }
}

@Composable
internal fun OverlaySectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White
        )
        content()
    }
}

@Composable
internal fun StepperRow(
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    valueWidth: Dp = 84.dp,
    valueFontFamily: FontFamily? = null,
    onMoveLeft: (() -> Unit)? = null,
    decrementFocusRequester: FocusRequester? = null,
    incrementFocusRequester: FocusRequester? = null,
    decrementFocusKey: String? = null,
    incrementFocusKey: String? = null,
    onFocusChanged: ((String) -> Unit)? = null
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StepperButton(
            icon = Icons.Default.Remove,
            contentDescription = stringResource(R.string.cd_decrease),
            onClick = onDecrease,
            onMoveLeft = onMoveLeft,
            focusRequester = decrementFocusRequester,
            focusKey = decrementFocusKey,
            onFocused = onFocusChanged
        )
        Box(
            modifier = Modifier
                .width(valueWidth)
                .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(NuvioTheme.radii.md))
                .padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                fontFamily = valueFontFamily,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        StepperButton(
            icon = Icons.Default.Add,
            contentDescription = stringResource(R.string.cd_increase),
            onClick = onIncrease,
            focusRequester = incrementFocusRequester,
            focusKey = incrementFocusKey,
            onFocused = onFocusChanged
        )
    }
}

@Composable
private fun StepperButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    onMoveLeft: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    focusKey: String? = null,
    onFocused: ((String) -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val isRtl = isRtlLayout()
    val moveLeftKey = if (isRtl) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT

    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent { event ->
                when (event.nativeKeyEvent.keyCode) {
                    moveLeftKey -> {
                        val moveLeft = onMoveLeft ?: return@onPreviewKeyEvent false
                        when (event.nativeKeyEvent.action) {
                            android.view.KeyEvent.ACTION_DOWN -> {
                                moveLeft()
                                true
                            }

                            android.view.KeyEvent.ACTION_UP -> true
                            else -> false
                        }
                    }

                    else -> false
                }
            }
            .then(
                if (isFocused) {
                    Modifier.border(
                        NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                        RoundedCornerShape(NuvioTheme.radii.md)
                    )
                } else {
                    Modifier
                }
            )
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused && focusKey != null) {
                    onFocused?.invoke(focusKey)
                }
            },
        colors = IconButtonDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f),
            focusedContainerColor = Color.White.copy(alpha = 0.14f),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        shape = IconButtonDefaults.shape(shape = RoundedCornerShape(NuvioTheme.radii.md)),
        scale = IconButtonDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

@Composable
internal fun ToggleChip(
    label: String,
    isEnabled: Boolean,
    onMoveLeft: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    focusKey: String? = null,
    onFocused: ((String) -> Unit)? = null,
    onClick: () -> Unit
) {
    val isRtl = isRtlLayout()
    val moveLeftKey = if (isRtl) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT
    val switchSemantics = Modifier.semantics {
        role = Role.Switch
        toggleableState = if (isEnabled) ToggleableState.On else ToggleableState.Off
    }
    Card(
        onClick = onClick,
        modifier = if (focusRequester != null) {
            Modifier
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    when (event.nativeKeyEvent.keyCode) {
                        moveLeftKey -> {
                            val moveLeft = onMoveLeft ?: return@onPreviewKeyEvent false
                            when (event.nativeKeyEvent.action) {
                                android.view.KeyEvent.ACTION_DOWN -> {
                                    moveLeft()
                                    true
                                }

                                android.view.KeyEvent.ACTION_UP -> true
                                else -> false
                            }
                        }

                        else -> false
                    }
                }
                .onFocusChanged {
                    if (it.isFocused && focusKey != null) onFocused?.invoke(focusKey)
                }
                .then(switchSemantics)
        } else {
            Modifier
                .onPreviewKeyEvent { event ->
                    when (event.nativeKeyEvent.keyCode) {
                        moveLeftKey -> {
                            val moveLeft = onMoveLeft ?: return@onPreviewKeyEvent false
                            when (event.nativeKeyEvent.action) {
                                android.view.KeyEvent.ACTION_DOWN -> {
                                    moveLeft()
                                    true
                                }

                                android.view.KeyEvent.ACTION_UP -> true
                                else -> false
                            }
                        }

                        else -> false
                    }
                }
                .onFocusChanged {
                    if (it.isFocused && focusKey != null) onFocused?.invoke(focusKey)
                }
                .then(switchSemantics)
        },
        colors = overlayCardColors(selected = isEnabled),
        shape = CardDefaults.shape(RoundedCornerShape(NuvioTheme.radii.md)),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (isEnabled) NuvioTheme.colors.OnSecondary else Color.White,
            modifier = Modifier.padding(horizontal = NuvioTheme.spacing.md, vertical = NuvioTheme.spacing.sm)
        )
    }
}

@Composable
internal fun ColorChipRow(
    colors: List<Color>,
    selectedColor: Int,
    enabled: Boolean = true,
    onMoveLeft: (() -> Unit)? = null,
    focusRequesters: Map<String, FocusRequester>,
    focusKeyPrefix: String,
    onFocused: ((String) -> Unit)? = null,
    onColorSelected: (Int) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(colors) { color ->
            val focusKey = "$focusKeyPrefix:${color.toArgb()}"
            ColorChip(
                color = if (enabled) color else color.copy(alpha = 0.35f),
                isSelected = color.toArgb() == selectedColor,
                enabled = enabled,
                onMoveLeft = if (color == colors.firstOrNull()) onMoveLeft else null,
                focusRequester = focusRequesters[focusKey],
                focusKey = focusKey,
                onFocused = onFocused,
                onClick = { onColorSelected(color.toArgb()) }
            )
        }
    }
}

@Composable
private fun ColorChip(
    color: Color,
    isSelected: Boolean,
    enabled: Boolean,
    onMoveLeft: (() -> Unit)? = null,
    focusRequester: FocusRequester? = null,
    focusKey: String? = null,
    onFocused: ((String) -> Unit)? = null,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val isRtl = isRtlLayout()
    val moveLeftKey = if (isRtl) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT

    val swatchLabel = stringResource(R.string.cd_color_swatch, overlaySwatchColorLabel(color))
    Card(
        onClick = { if (enabled) onClick() },
        colors = CardDefaults.colors(
            containerColor = color,
            focusedContainerColor = color
        ),
        modifier = Modifier
            .size(NuvioTheme.spacing.xxl)
            .clearAndSetSemantics {
                contentDescription = swatchLabel
                role = Role.RadioButton
                this.selected = isSelected
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onPreviewKeyEvent { event ->
                when (event.nativeKeyEvent.keyCode) {
                    moveLeftKey -> {
                        val moveLeft = onMoveLeft ?: return@onPreviewKeyEvent false
                        when (event.nativeKeyEvent.action) {
                            android.view.KeyEvent.ACTION_DOWN -> {
                                moveLeft()
                                true
                            }

                            android.view.KeyEvent.ACTION_UP -> true
                            else -> false
                        }
                    }

                    else -> false
                }
            }
            .then(
                when {
                    isSelected -> Modifier.border(NuvioTheme.spacing.xxs, Color.White, CircleShape)
                    isFocused -> Modifier.border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), CircleShape)
                    else -> Modifier
                }
            )
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused && focusKey != null) {
                    onFocused?.invoke(focusKey)
                }
            },
        shape = CardDefaults.shape(CircleShape)
        ,
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {}
}

@Composable
private fun overlayCardColors(selected: Boolean) = CardDefaults.colors(
    containerColor = if (selected) NuvioTheme.colors.Secondary else Color.Transparent,
    focusedContainerColor = if (selected) NuvioTheme.colors.Secondary else NuvioTheme.colors.Secondary.copy(alpha = 0.16f)
)

@Composable
private fun overlayCardBorder() = CardDefaults.border(
    border = Border(
        border = BorderStroke(NuvioTheme.spacing.xxs, Color.Transparent),
        shape = RoundedCornerShape(NuvioTheme.radii.md)
    ),
    focusedBorder = Border(
        border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
        shape = RoundedCornerShape(NuvioTheme.radii.md)
    )
)

/** Accessible name for a colour swatch: its own RGB value, as that is the only colour
 *  description available on this screen (there are no per-colour name resources). */
private fun overlaySwatchColorLabel(color: Color): String {
    val rgb = color.toArgb() and 0xFFFFFF
    return "#" + rgb.toString(16).padStart(6, '0').uppercase()
}

internal object StyleFocusKey {
    const val CustomizeAss = "customize_ass"
    const val FontSizeDecrease = "font_size_decrease"
    const val FontSizeIncrease = "font_size_increase"
    const val Bold = "bold"
    const val OutlineToggle = "outline_toggle"
    const val OffsetDecrease = "offset_decrease"
    const val OffsetIncrease = "offset_increase"
    const val DelaySet = "delay_set"
    const val Reset = "reset"
    const val TextColorPrefix = "text_color"
    const val OpacityDecrease = "opacity_decrease"
    const val OpacityIncrease = "opacity_increase"
    const val HdrBrightnessDecrease = "hdr_brightness_decrease"
    const val HdrBrightnessIncrease = "hdr_brightness_increase"
    const val OutlineColorPrefix = "outline_color"
    const val FontDecrease = "font_decrease"
    const val FontIncrease = "font_increase"
    const val BackgroundColorPrefix = "background_color"
    const val BackgroundOpacityDecrease = "background_opacity_decrease"
    const val BackgroundOpacityIncrease = "background_opacity_increase"
    const val RoundnessDecrease = "roundness_decrease"
    const val RoundnessIncrease = "roundness_increase"
    const val ShadowToggle = "shadow_toggle"
    const val ShadowOpacityDecrease = "shadow_opacity_decrease"
    const val ShadowOpacityIncrease = "shadow_opacity_increase"
    const val ShadowSizeDecrease = "shadow_size_decrease"
    const val ShadowSizeIncrease = "shadow_size_increase"
}

private enum class OverlayFocusRail {
    LANGUAGE,
    OPTION,
    STYLE
}

private fun String.isHdrBrightnessFocusKey(): Boolean =
    this == StyleFocusKey.HdrBrightnessDecrease || this == StyleFocusKey.HdrBrightnessIncrease

private fun String.isAssAlwaysEnabledFocusKey(supportsAssStyleCustomization: Boolean): Boolean =
    this == StyleFocusKey.DelaySet ||
        this == StyleFocusKey.FontSizeDecrease ||
        this == StyleFocusKey.FontSizeIncrease ||
        (supportsAssStyleCustomization && this == StyleFocusKey.CustomizeAss)

/** Optional ASS toggle sits after delay, and HDR brightness sits right after opacity. */
private fun styleListIndexForFocusKey(
    focusKey: String,
    hasHdrBrightnessItem: Boolean,
    hasCustomizeAssItem: Boolean
): Int {
    if (focusKey == StyleFocusKey.DelaySet) return 0
    if (focusKey == StyleFocusKey.CustomizeAss) return if (hasCustomizeAssItem) 1 else 0
    val customizeOffset = if (hasCustomizeAssItem) 1 else 0
    if (focusKey.isHdrBrightnessFocusKey()) return 6 + customizeOffset
    val index = styleListIndexForFocusKey(focusKey)
    val hdrOffset = if (hasHdrBrightnessItem && index >= 6) 1 else 0
    return index + customizeOffset + hdrOffset
}

private fun styleListIndexForFocusKey(focusKey: String): Int {
    return when {
        focusKey == StyleFocusKey.DelaySet -> 0
        focusKey == StyleFocusKey.FontSizeDecrease || focusKey == StyleFocusKey.FontSizeIncrease -> 1
        focusKey == StyleFocusKey.FontDecrease || focusKey == StyleFocusKey.FontIncrease -> 2
        focusKey == StyleFocusKey.Bold -> 3
        focusKey.startsWith("${StyleFocusKey.TextColorPrefix}:") -> 4
        focusKey == StyleFocusKey.OpacityDecrease || focusKey == StyleFocusKey.OpacityIncrease -> 5
        focusKey.startsWith("${StyleFocusKey.BackgroundColorPrefix}:") ||
            focusKey == StyleFocusKey.BackgroundOpacityDecrease || focusKey == StyleFocusKey.BackgroundOpacityIncrease ||
            focusKey == StyleFocusKey.RoundnessDecrease || focusKey == StyleFocusKey.RoundnessIncrease -> 6
        focusKey == StyleFocusKey.OutlineToggle || focusKey.startsWith("${StyleFocusKey.OutlineColorPrefix}:") -> 7
        focusKey == StyleFocusKey.ShadowToggle ||
            focusKey == StyleFocusKey.ShadowOpacityDecrease || focusKey == StyleFocusKey.ShadowOpacityIncrease ||
            focusKey == StyleFocusKey.ShadowSizeDecrease || focusKey == StyleFocusKey.ShadowSizeIncrease -> 8
        focusKey == StyleFocusKey.OffsetDecrease || focusKey == StyleFocusKey.OffsetIncrease -> 9
        focusKey == StyleFocusKey.Reset -> 10
        else -> 0
    }
}

@Composable
private fun rememberFocusRequesterMap(keys: List<String>): Map<String, FocusRequester> {
    return remember(keys) { keys.associateWith { FocusRequester() } }
}

@Composable
private fun rememberStyleFocusRequesters(): Map<String, FocusRequester> {
    return remember {
        listOf(
            StyleFocusKey.CustomizeAss,
            StyleFocusKey.FontSizeDecrease,
            StyleFocusKey.FontSizeIncrease,
            StyleFocusKey.Bold,
            StyleFocusKey.OpacityDecrease,
            StyleFocusKey.OpacityIncrease,
            StyleFocusKey.HdrBrightnessDecrease,
            StyleFocusKey.HdrBrightnessIncrease,
            StyleFocusKey.OutlineToggle,
            StyleFocusKey.OffsetDecrease,
            StyleFocusKey.OffsetIncrease,
            StyleFocusKey.DelaySet,
            StyleFocusKey.Reset,
            StyleFocusKey.FontDecrease,
            StyleFocusKey.FontIncrease,
            StyleFocusKey.BackgroundOpacityDecrease,
            StyleFocusKey.BackgroundOpacityIncrease,
            StyleFocusKey.RoundnessDecrease,
            StyleFocusKey.RoundnessIncrease,
            StyleFocusKey.ShadowToggle,
            StyleFocusKey.ShadowOpacityDecrease,
            StyleFocusKey.ShadowOpacityIncrease,
            StyleFocusKey.ShadowSizeDecrease,
            StyleFocusKey.ShadowSizeIncrease
        ).associateWith { FocusRequester() } +
            SubtitleTextColorPresets.associate { color ->
                "${StyleFocusKey.TextColorPrefix}:${color.toArgb()}" to FocusRequester()
            } +
            SubtitleOutlineColorPresets.associate { color ->
                "${StyleFocusKey.OutlineColorPrefix}:${color.toArgb()}" to FocusRequester()
            } +
            SubtitleBackgroundColorPresets.associate { color ->
                "${StyleFocusKey.BackgroundColorPrefix}:${color.toArgb()}" to FocusRequester()
            }
    }
}

private suspend fun androidx.compose.foundation.lazy.LazyListState.scrollItemIntoView(
    targetIndex: Int,
    contextItemsBefore: Int = 1
) {
    if (layoutInfo.visibleItemsInfo.any { it.index == targetIndex }) return
    scrollToItem((targetIndex - contextItemsBefore).coerceAtLeast(0))
}

private fun preferredVisibleStartIndex(targetIndex: Int): Int {
    if (targetIndex < 0) return 0
    return (targetIndex - 1).coerceAtLeast(0)
}

private data class SubtitleLanguageRailItem(
    val key: String,
    val label: String,
    val count: Int
)

private enum class SubtitleOptionKind {
    INTERNAL,
    ADDON
}

private data class SubtitleOptionRailItem(
    val id: String,
    val kind: SubtitleOptionKind,
    val title: String,
    val sourceLabel: String,
    val meta: String?,
    val isSelected: Boolean,
    val formatBadge: String? = null,
    val internalTrackIndex: Int? = null,
    val addonSubtitle: Subtitle? = null
)

/**
 * Some addons re-serve another addon's file under their own name (Türkçe Altyazı+ wraps
 * OpenSubtitles v3 files in a base64 JSON path segment carrying `subUrl`). The panel shows each
 * source file once: the copy from the addon listed first in the user's addon order.
 */
private fun dedupeSameSourceSubtitles(
    subtitles: List<Subtitle>,
    addonOrder: List<String>
): List<Subtitle> {
    if (subtitles.size < 2) return subtitles
    val orderIndex = addonOrder.withIndex().associate { (index, name) -> name to index }
    val keeperBySource = HashMap<String, Subtitle>()
    subtitles.forEach { subtitle ->
        if (subtitle.isStreamProvided) return@forEach
        val source = subtitleSourceKey(subtitle)
        val current = keeperBySource[source]
        if (current == null ||
            (orderIndex[subtitle.addonName] ?: Int.MAX_VALUE) < (orderIndex[current.addonName] ?: Int.MAX_VALUE)
        ) {
            keeperBySource[source] = subtitle
        }
    }
    val keepers = keeperBySource.values.toHashSet()
    return subtitles.filter { it.isStreamProvided || it in keepers }
}

/** The file a subtitle really points at: the wrapped `subUrl` when an addon proxies one, else its URL. */
private fun subtitleSourceKey(subtitle: Subtitle): String {
    val lang = normalizeOverlayLanguageKey(subtitle.lang)
    val segment = subtitle.url.substringBefore('?').trimEnd('/').substringAfterLast('/').substringBefore('.')
    val wrapped = if (segment.length >= 16) {
        runCatching {
            val text = String(
                android.util.Base64.decode(
                    segment,
                    android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
                ),
                Charsets.UTF_8
            )
            if (text.startsWith("{")) org.json.JSONObject(text).optString("subUrl").takeIf { it.isNotBlank() } else null
        }.getOrNull()
    } else {
        null
    }
    return "$lang|${wrapped ?: subtitle.url}"
}

private fun buildSubtitleLanguageRailItems(
    internalTracks: List<TrackInfo>,
    addonSubtitles: List<Subtitle>,
    preferredLanguage: String,
    secondaryPreferredLanguage: String?,
    showOnlyPreferredLanguages: Boolean,
    currentLanguageKey: String,
    noneLabel: String,
    unknownLabel: String
): List<SubtitleLanguageRailItem> {
    val counts = linkedMapOf<String, Int>()
    internalTracks.forEach { track ->
        val key = normalizeOverlayLanguageKeyForTrack(track)
        counts[key] = (counts[key] ?: 0) + 1
    }
    addonSubtitles.forEach { subtitle ->
        val key = normalizeOverlayLanguageKey(subtitle.lang)
        counts[key] = (counts[key] ?: 0) + 1
    }

    val preferredOrder = preferredOverlayLanguageOrder(
        preferredLanguage = preferredLanguage,
        secondaryPreferredLanguage = secondaryPreferredLanguage
    )

    val languageEntries = if (showOnlyPreferredLanguages) {
        val preferredKeys = preferredOrder.toSet()
        counts.entries.filter { entry ->
            entry.key in preferredKeys ||
                entry.key == currentLanguageKey ||
                entry.key == SubtitleUnknownLanguageKey
        }
    } else {
        counts.entries
    }

    val sortedItems = languageEntries
        .sortedWith(
            compareBy<Map.Entry<String, Int>>(
                { entry ->
                    val preferredIndex = preferredOrder.indexOf(entry.key)
                    if (preferredIndex >= 0) preferredIndex else Int.MAX_VALUE
                },
                { entry -> subtitleLanguageSortLabel(entry.key) }
            )
        )
        .map { (key, count) ->
            SubtitleLanguageRailItem(
                key = key,
                label = subtitleLanguageLabel(key, unknownLabel),
                count = count
            )
        }

    return listOf(
        SubtitleLanguageRailItem(
            key = SubtitleOffLanguageKey,
            label = noneLabel,
            count = 0
        )
    ) + sortedItems
}

private fun preferredOverlayLanguageOrder(
    preferredLanguage: String,
    secondaryPreferredLanguage: String?
): List<String> {
    fun toOverlayLanguageKey(language: String?): String? {
        if (language.isNullOrBlank()) return null
        val normalized = PlayerSubtitleUtils.normalizeLanguageCode(language)
        if (normalized == "none" || normalized == SUBTITLE_LANGUAGE_FORCED) return null
        return normalizeOverlayLanguageKey(language)
            .takeUnless { it == SubtitleUnknownLanguageKey }
    }

    return listOfNotNull(
        toOverlayLanguageKey(preferredLanguage),
        toOverlayLanguageKey(secondaryPreferredLanguage)
    ).distinct()
}

private fun buildSubtitleOptionRailItems(
    selectedLanguageKey: String,
    internalTracks: List<TrackInfo>,
    addonSubtitles: List<Subtitle>,
    installedAddonOrder: List<String>,
    selectedOptionId: String?,
    builtInLabel: String,
    forcedLabel: String,
    unknownLabel: String
): List<SubtitleOptionRailItem> {
    if (selectedLanguageKey == SubtitleOffLanguageKey) return emptyList()

    val addonOrderMap = installedAddonOrder.withIndex().associate { (index, name) -> name to index }
    fun toAddonItem(subtitle: Subtitle): SubtitleOptionRailItem {
        val optionId = addonSubtitleOptionId(subtitle)
        return SubtitleOptionRailItem(
            id = optionId,
            kind = SubtitleOptionKind.ADDON,
            title = subtitle.label ?: if (subtitle.isStreamProvided) {
                streamProvidedSubtitleTitle(subtitle)
            } else {
                Subtitle.languageCodeToName(PlayerSubtitleUtils.normalizeLanguageCode(subtitle.lang))
            },
            sourceLabel = if (subtitle.isStreamProvided) builtInLabel else subtitle.addonName,
            meta = subtitle.id.takeIf { it.isNotBlank() && it != subtitle.lang && it != subtitle.url },
            isSelected = optionId == selectedOptionId,
            formatBadge = subtitle.subtitleFormatBadge(),
            addonSubtitle = subtitle
        )
    }

    val matchingAddonSubtitles = addonSubtitles
        .filter { normalizeOverlayLanguageKey(it.lang) == selectedLanguageKey }
        .distinctBy { addonSubtitleOptionId(it) }

    val streamProvidedItems = matchingAddonSubtitles
        .filter { it.isStreamProvided }
        .map(::toAddonItem)

    val internalItems = internalTracks
        .filter { normalizeOverlayLanguageKeyForTrack(it) == selectedLanguageKey }
        .map { track ->
            SubtitleOptionRailItem(
                id = "internal:${track.index}",
                kind = SubtitleOptionKind.INTERNAL,
                title = internalSubtitleTitle(track, selectedLanguageKey, unknownLabel),
                sourceLabel = builtInLabel,
                meta = if (track.isForced) forcedLabel else null,
                isSelected = "internal:${track.index}" == selectedOptionId,
                formatBadge = track.subtitleFormatBadge(),
                internalTrackIndex = track.index
            )
        }

    val addonFetchedItems = matchingAddonSubtitles
        .filter { !it.isStreamProvided }
        .withIndex()
        .sortedWith(
            compareBy(
                { (_, subtitle) -> addonOrderMap[subtitle.addonName] ?: Int.MAX_VALUE },
                { (index, _) -> index }
            )
        )
        .map { (_, subtitle) -> toAddonItem(subtitle) }

    return internalItems + streamProvidedItems + addonFetchedItems
}

/**
 * The language marked in the panel. Only the player's own choice counts: a track can still carry
 * [TrackInfo.isSelected] from before subtitles were switched off.
 */
internal fun selectedSubtitleLanguageKey(
    internalTracks: List<TrackInfo>,
    selectedInternalIndex: Int,
    selectedAddonSubtitle: Subtitle?
): String {
    val selectedAddonKey = selectedAddonSubtitle?.let { normalizeOverlayLanguageKey(it.lang) }
    if (selectedAddonKey != null) return selectedAddonKey

    val selectedInternalKey = internalTracks
        .firstOrNull { it.index == selectedInternalIndex }
        ?.let { normalizeOverlayLanguageKeyForTrack(it) }
    if (selectedInternalKey != null) return selectedInternalKey

    return SubtitleOffLanguageKey
}

internal fun selectedSubtitleOptionId(
    internalTracks: List<TrackInfo>,
    selectedInternalIndex: Int,
    selectedAddonSubtitle: Subtitle?
): String? {
    selectedAddonSubtitle?.let { subtitle ->
        return addonSubtitleOptionId(subtitle)
    }

    internalTracks
        .firstOrNull { it.index == selectedInternalIndex }
        ?.let { track ->
            return "internal:${track.index}"
        }

    return null
}

private fun internalSubtitleTitle(track: TrackInfo, languageKey: String, unknownLabel: String): String {
    track.name.takeUnless { it.isBlank() || it.equals(track.language, ignoreCase = true) }?.let { return it }
    return languageKey
        .takeUnless { track.language.isNullOrBlank() || it == SubtitleUnknownLanguageKey || it == "und" }
        ?.let { Subtitle.languageCodeToName(it) }
        ?: unknownLabel
}

private fun TrackInfo.subtitleFormatBadge(): String? =
    when (codec?.trim()?.lowercase(java.util.Locale.US)) {
        "ass", "ssa" -> "ASS"
        "pgs", "hdmv_pgs_subtitle", "pgssub" -> "PGS"
        "vobsub", "dvd_subtitle", "dvdsub" -> "VobSub"
        "dvb", "dvb_subtitle", "dvbsub" -> "DVB"
        else -> null
    }

private fun Subtitle.subtitleFormatBadge(): String? =
    if (PlayerSubtitleUtils.mimeTypeFromUrl(url) == androidx.media3.common.MimeTypes.TEXT_SSA) "ASS" else null

private fun addonSubtitleOptionId(subtitle: Subtitle): String {
    return "addon:${subtitle.addonName}:${subtitle.id}:${subtitle.url}"
}

private fun streamProvidedSubtitleTitle(subtitle: Subtitle): String {
    val name = subtitle.addonName.trim()
    if (name.isNotBlank() && !name.equals("Plugin", ignoreCase = true)) {
        return name
    }
    return subtitle.lang
}

private fun normalizeOverlayLanguageKey(language: String?): String {
    if (language == null || PlayerSubtitleUtils.isUnknownLanguage(language)) return SubtitleUnknownLanguageKey
    val normalized = PlayerSubtitleUtils.normalizeLanguageCode(language)
    return when (normalized) {
        "pt-br", "es-419", "sr-me" -> normalized
        else -> normalized
            .substringBefore('-')
            .substringBefore('_')
            .ifBlank { SubtitleUnknownLanguageKey }
    }
}

/**
 * Variant-aware language key for embedded tracks. Inspects name/label/trackId
 * to detect regional accents (e.g. Brazilian Portuguese, Latin American Spanish)
 * even when the language field is generic ("por", "spa").
 */
private fun normalizeOverlayLanguageKeyForTrack(track: TrackInfo): String {
    val variant = PlayerSubtitleUtils.detectTrackLanguageVariant(
        language = track.language,
        name = track.name,
        trackId = track.trackId
    )
    if (PlayerSubtitleUtils.isUnknownLanguage(variant)) return SubtitleUnknownLanguageKey
    return when (variant) {
        "pt-br", "es-419", "sr-me" -> variant
        else -> variant
            .substringBefore('-')
            .substringBefore('_')
            .ifBlank { SubtitleUnknownLanguageKey }
    }
}

private fun subtitleLanguageLabel(key: String, unknownLabel: String): String {
    return when (key) {
        SubtitleOffLanguageKey -> Subtitle.languageCodeToName("none")
        SubtitleUnknownLanguageKey -> unknownLabel
        else -> Subtitle.languageCodeToName(key)
    }
}

private fun subtitleLanguageSortLabel(key: String): String = when (key) {
    SubtitleUnknownLanguageKey -> "\uFFFF"
    SubtitleOffLanguageKey -> Subtitle.languageCodeToName("none").lowercase()
    else -> Subtitle.languageCodeToName(key).lowercase()
}

private fun formatSubtitleDelay(delayMs: Int): String {
    return when {
        delayMs > 0 -> "+${delayMs}ms"
        delayMs < 0 -> "${delayMs}ms"
        else -> "0ms"
    }
}
