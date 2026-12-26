@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.core.poster.CustomPosterScreen
import com.nuvio.tv.domain.model.CardDepthStyle
import com.nuvio.tv.domain.model.CardDepthSurface
import com.nuvio.tv.domain.model.CardLightStyle
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.domain.model.ContinueWatchingClickAction
import com.nuvio.tv.domain.model.ContinueWatchingSortMode
import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.domain.model.HomeLayout
import com.nuvio.tv.ui.components.CardCwStylePreview
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.components.PosterCwStylePreview
import com.nuvio.tv.ui.components.WideCwStylePreview

@Composable
internal fun LayoutContinueWatchingSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    var showSortModeDialog by rememberSaveable { mutableStateOf(false) }
    var showClickActionDialog by rememberSaveable { mutableStateOf(false) }

    SettingsToggleRow(
        title = stringResource(R.string.layout_cw_enabled),
        subtitle = stringResource(R.string.layout_cw_enabled_sub),
        checked = uiState.continueWatchingEnabled,
        onToggle = { onEvent(LayoutSettingsEvent.SetContinueWatchingEnabled(!uiState.continueWatchingEnabled)) }
    )

    if (uiState.continueWatchingEnabled) {
        val firstStyleFocusRequester = remember { FocusRequester() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .settingsOptionRow(firstStyleFocusRequester),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            listOf(
                ContinueWatchingCardStyle.CARD,
                ContinueWatchingCardStyle.WIDE,
                ContinueWatchingCardStyle.POSTER
            ).forEachIndexed { index, style ->
                CwStyleCard(
                    style = style,
                    isSelected = uiState.continueWatchingCardStyle == style,
                    onClick = { onEvent(LayoutSettingsEvent.SetContinueWatchingCardStyle(style)) },
                    modifier = Modifier
                        .weight(1f)
                        .then(if (index == 0) Modifier.focusRequester(firstStyleFocusRequester) else Modifier)
                )
            }
        }

        val episodeThumbnailsApply = uiState.continueWatchingCardStyle != ContinueWatchingCardStyle.POSTER
        SettingsToggleRow(
            title = stringResource(
                if (episodeThumbnailsApply) R.string.layout_use_episode_thumbnails_cw else R.string.layout_use_episode_thumbnails_calendar
            ),
            subtitle = stringResource(
                if (episodeThumbnailsApply) R.string.layout_use_episode_thumbnails_cw_sub else R.string.layout_use_episode_thumbnails_calendar_sub
            ),
            checked = uiState.useEpisodeThumbnailsInCw,
            onToggle = { onEvent(LayoutSettingsEvent.SetUseEpisodeThumbnailsInCw(!uiState.useEpisodeThumbnailsInCw)) }
        )
        if (uiState.useEpisodeThumbnailsInCw) {
            SettingsToggleRow(
                title = stringResource(
                    if (episodeThumbnailsApply) R.string.layout_blur_cw_next_up else R.string.layout_blur_calendar
                ),
                subtitle = stringResource(
                    if (episodeThumbnailsApply) R.string.layout_blur_cw_next_up_sub else R.string.layout_blur_calendar_sub
                ),
                checked = uiState.blurContinueWatchingNextUp,
                onToggle = { onEvent(LayoutSettingsEvent.SetBlurContinueWatchingNextUp(!uiState.blurContinueWatchingNextUp)) }
            )
        }
        SettingsToggleRow(
            title = stringResource(R.string.layout_next_up_furthest_episode),
            subtitle = stringResource(R.string.layout_next_up_furthest_episode_sub),
            checked = uiState.nextUpFromFurthestEpisode,
            onToggle = { onEvent(LayoutSettingsEvent.SetNextUpFromFurthestEpisode(!uiState.nextUpFromFurthestEpisode)) }
        )
        SettingsToggleRow(
            title = stringResource(R.string.layout_show_unaired_next_up),
            subtitle = stringResource(R.string.layout_show_unaired_next_up_sub),
            checked = uiState.showUnairedNextUp,
            onToggle = { onEvent(LayoutSettingsEvent.SetShowUnairedNextUp(!uiState.showUnairedNextUp)) }
        )
        SettingsToggleRow(
            title = stringResource(R.string.layout_show_premieres_in_cw),
            subtitle = stringResource(R.string.layout_show_premieres_in_cw_sub),
            checked = uiState.showPremieresInCw,
            onToggle = { onEvent(LayoutSettingsEvent.SetShowPremieresInCw(!uiState.showPremieresInCw)) }
        )
        SettingsActionRow(
            title = stringResource(R.string.layout_cw_click_action),
            subtitle = stringResource(R.string.layout_cw_click_action_sub),
            value = when (uiState.continueWatchingClickAction) {
                ContinueWatchingClickAction.STREAM -> stringResource(R.string.layout_cw_click_stream)
                ContinueWatchingClickAction.DETAILS -> stringResource(R.string.layout_cw_click_details)
                ContinueWatchingClickAction.DETAILS_FOR_UPCOMING -> stringResource(R.string.layout_cw_click_details_upcoming)
            },
            onClick = { showClickActionDialog = true }
        )
        SettingsActionRow(
            title = stringResource(R.string.layout_cw_sort_mode),
            subtitle = stringResource(R.string.layout_cw_sort_mode_sub),
            value = when (uiState.continueWatchingSortMode) {
                ContinueWatchingSortMode.DEFAULT -> stringResource(R.string.layout_cw_sort_default)
                ContinueWatchingSortMode.STREAMING_STYLE -> stringResource(R.string.layout_cw_sort_streaming)
                ContinueWatchingSortMode.SPLIT_UPCOMING -> stringResource(R.string.layout_cw_sort_split_upcoming)
            },
            onClick = { showSortModeDialog = true }
        )
    }

    if (showClickActionDialog) {
        ContinueWatchingClickActionDialog(
            currentAction = uiState.continueWatchingClickAction,
            onActionSelected = { action ->
                onEvent(LayoutSettingsEvent.SetContinueWatchingClickAction(action))
                showClickActionDialog = false
            },
            onDismiss = { showClickActionDialog = false }
        )
    }

    if (showSortModeDialog) {
        ContinueWatchingSortModeDialog(
            currentMode = uiState.continueWatchingSortMode,
            onModeSelected = { mode ->
                onEvent(LayoutSettingsEvent.SetContinueWatchingSortMode(mode))
                showSortModeDialog = false
            },
            onDismiss = { showSortModeDialog = false }
        )
    }
}

internal fun LayoutSettingsUiState.focusedPosterHasOptions(): Boolean {
    // Only the expand-on-focus options live here now; the trailer ones are in "Fragmanlar". They stay
    // with landscape posters too: single rows can still be set to portrait.
    return selectedLayout != HomeLayout.GRID
}

@Composable
internal fun LayoutFocusedPosterSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    SettingsToggleRow(
        title = stringResource(R.string.layout_expand_poster),
        subtitle = stringResource(
            if (uiState.selectedLayout == HomeLayout.MODERN) R.string.layout_expand_poster_sub_modern
            else R.string.layout_expand_poster_sub
        ),
        checked = uiState.focusedPosterBackdropExpandEnabled,
        onToggle = {
            onEvent(LayoutSettingsEvent.SetFocusedPosterBackdropExpandEnabled(!uiState.focusedPosterBackdropExpandEnabled))
        }
    )
    if (uiState.focusedPosterBackdropExpandEnabled) {
        SliderSettingsItem(
            title = stringResource(R.string.layout_expand_delay),
            subtitle = stringResource(R.string.layout_expand_delay_sub),
            value = uiState.focusedPosterBackdropExpandDelaySeconds,
            valueText = "${uiState.focusedPosterBackdropExpandDelaySeconds}s",
            minValue = 0,
            maxValue = 10,
            step = 1,
            onValueChange = { seconds ->
                onEvent(LayoutSettingsEvent.SetFocusedPosterBackdropExpandDelaySeconds(seconds))
            }
        )
    }
}

@Composable
internal fun LayoutPosterCardSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    val widthOptions = listOf(
        PresetOption(stringResource(R.string.row_size_small), 104),
        PresetOption(stringResource(R.string.row_size_medium), 126),
        PresetOption(stringResource(R.string.row_size_large), 140)
    )
    val radiusOptions = listOf(
        PresetOption(stringResource(R.string.layout_preset_sharp), 0),
        PresetOption(stringResource(R.string.layout_preset_standard), 12),
        PresetOption(stringResource(R.string.layout_preset_rounded), 16)
    )

    OptionRow(
        title = stringResource(R.string.layout_card_width),
        // A width saved from the older, finer list keeps its size and shows as the nearest option.
        selectedValue = widthOptions.minBy { kotlin.math.abs(it.value - uiState.posterCardWidthDp) }.value,
        options = widthOptions,
        onSelected = { width -> onEvent(LayoutSettingsEvent.SetPosterCardWidth(width)) }
    )
    OptionRow(
        title = stringResource(R.string.layout_card_radius),
        // Same for a radius (4 or 8) saved from the older list.
        selectedValue = radiusOptions.minBy { kotlin.math.abs(it.value - uiState.posterCardCornerRadiusDp) }.value,
        options = radiusOptions,
        onSelected = { radius -> onEvent(LayoutSettingsEvent.SetPosterCardCornerRadius(radius)) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.layout_landscape_posters),
        subtitle = stringResource(R.string.layout_landscape_posters_sub),
        checked = uiState.modernLandscapePostersEnabled,
        onToggle = {
            onEvent(LayoutSettingsEvent.SetModernLandscapePostersEnabled(!uiState.modernLandscapePostersEnabled))
        }
    )
    if (uiState.selectedLayout == HomeLayout.MODERN && uiState.customRowOrientationCount > 0) {
        SettingsActionRow(
            title = stringResource(R.string.layout_row_orientations_reset),
            subtitle = stringResource(R.string.layout_row_orientations_reset_sub, uiState.customRowOrientationCount),
            onClick = { onEvent(LayoutSettingsEvent.ClearRowPosterOrientations) }
        )
    }
    // Light mode, clock, page transitions, description lengths and "exit to home" moved to
    // Gelişmiş, Görünüm, Ana sayfa / Detay and Oynatma; the accent colour lives in Görünüm.
    SettingsToggleRow(
        title = stringResource(R.string.layout_always_show_landscape_clearlogo),
        subtitle = stringResource(R.string.layout_always_show_landscape_clearlogo_sub),
        checked = uiState.alwaysShowLandscapeClearlogo,
        onToggle = { onEvent(LayoutSettingsEvent.SetAlwaysShowLandscapeClearlogo(!uiState.alwaysShowLandscapeClearlogo)) }
    )
    SettingsToggleRow(
        title = stringResource(R.string.layout_show_library_badge),
        subtitle = stringResource(R.string.layout_show_library_badge_sub),
        checked = uiState.showLibraryBadge,
        onToggle = { onEvent(LayoutSettingsEvent.SetShowLibraryBadge(!uiState.showLibraryBadge)) }
    )
    SettingsResetButton(
        text = stringResource(R.string.layout_reset_default),
        onClick = { onEvent(LayoutSettingsEvent.ResetPosterCardStyle) }
    )
    SettingsSectionLabel(text = stringResource(R.string.settings_card_depth_title))
    LayoutCardDepthSection(uiState, onEvent)
}

@Composable
internal fun LayoutCardDepthSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    CardDepthStyleControls(
        style = uiState.cardDepthStyle,
        onEnabledChange = { enabled -> onEvent(LayoutSettingsEvent.SetCardDepthEnabled(enabled)) },
        onLightStyleChange = { light -> onEvent(LayoutSettingsEvent.SetCardDepthLightStyle(light)) },
        onStrengthChange = { strength -> onEvent(LayoutSettingsEvent.SetCardDepthSheenStrength(strength)) },
        onSurfaceEnabledChange = { surface, enabled ->
            onEvent(LayoutSettingsEvent.SetCardDepthSurfaceEnabled(surface, enabled))
        },
        onReset = { onEvent(LayoutSettingsEvent.ResetCardDepthStyle) }
    )
}

@Composable
internal fun LayoutCustomPosterSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit,
    onConfigureViaPhone: () -> Unit,
    focusRequester: FocusRequester
) {
    val pattern = uiState.customPosterUrlPattern
    val isActive = pattern.isNotBlank()

    SettingsNote(text = stringResource(R.string.layout_custom_poster_description))
    if (isActive) {
        Text(
            text = pattern,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = NuvioTheme.colors.TextSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .background(NuvioTheme.colors.BackgroundElevated, RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = NuvioTheme.spacing.md)
        )
    }
    SettingsActionRow(
        title = stringResource(R.string.layout_custom_poster_qr),
        subtitle = if (isActive) stringResource(R.string.layout_custom_poster_active) else null,
        onClick = onConfigureViaPhone,
        modifier = Modifier.focusRequester(focusRequester)
    )
    if (isActive) {
        SettingsActionRow(
            title = stringResource(R.string.layout_custom_poster_clear),
            subtitle = null,
            onClick = { onEvent(LayoutSettingsEvent.ClearCustomPosterSettings) }
        )
        SettingsSectionLabel(text = stringResource(R.string.settings_card_depth_apply_to))
        listOf(
            CustomPosterScreen.HOME to R.string.layout_custom_poster_screen_home,
            CustomPosterScreen.CONTINUE_WATCHING to R.string.layout_custom_poster_screen_continue_watching,
            CustomPosterScreen.COLLECTIONS to R.string.layout_custom_poster_screen_collections,
            CustomPosterScreen.LIBRARY to R.string.layout_custom_poster_screen_library,
            CustomPosterScreen.SEARCH to R.string.layout_custom_poster_screen_search,
            CustomPosterScreen.DETAILS to R.string.layout_custom_poster_screen_details,
            CustomPosterScreen.PLAYER_INFO_PANEL to R.string.layout_custom_poster_screen_info_panel,
            CustomPosterScreen.TV_RECOMMENDATIONS to R.string.layout_custom_poster_screen_tv_recommendations
        ).forEach { (screen, label) ->
            val enabled = screen in uiState.customPosterEnabledScreens
            SettingsToggleRow(
                title = stringResource(label),
                subtitle = null,
                checked = enabled,
                onToggle = { onEvent(LayoutSettingsEvent.SetCustomPosterScreenEnabled(screen, !enabled)) }
            )
        }
    }
}

@Composable
private fun CwStyleCard(
    style: ContinueWatchingCardStyle,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }

    Card(
        onClick = onClick,
        modifier = modifier
            .onFocusChanged { state ->
                val nowFocused = state.isFocused
                if (isFocused != nowFocused) {
                    isFocused = nowFocused
                }
            }
            .semantics {
                role = Role.RadioButton
                this.selected = isSelected
            },
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.Background,
            focusedContainerColor = NuvioTheme.colors.Background
        ),
        border = CardDefaults.border(
            border = if (isSelected) Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.hairline),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            ) else Border.None,
            focusedBorder = Border(
                border = NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs),
                shape = RoundedCornerShape(SettingsSecondaryCardRadius)
            )
        ),
        shape = CardDefaults.shape(RoundedCornerShape(SettingsSecondaryCardRadius)),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
            ) {
                when (style) {
                    ContinueWatchingCardStyle.CARD -> CardCwStylePreview(modifier = Modifier.fillMaxSize())
                    ContinueWatchingCardStyle.WIDE -> WideCwStylePreview(modifier = Modifier.fillMaxSize())
                    ContinueWatchingCardStyle.POSTER -> PosterCwStylePreview(modifier = Modifier.fillMaxSize())
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = NuvioTheme.colors.FocusRing,
                        modifier = Modifier
                            .size(NuvioTheme.spacing.lg)
                            .padding(end = 6.dp)
                    )
                }
                Text(
                    text = when (style) {
                        ContinueWatchingCardStyle.CARD -> stringResource(R.string.layout_cw_card_style_card)
                        ContinueWatchingCardStyle.WIDE -> stringResource(R.string.layout_cw_card_style_wide)
                        ContinueWatchingCardStyle.POSTER -> stringResource(R.string.layout_cw_card_style_poster)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected || isFocused) NuvioTheme.colors.TextPrimary else NuvioTheme.colors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun ContinueWatchingClickActionDialog(
    currentAction: ContinueWatchingClickAction,
    onActionSelected: (ContinueWatchingClickAction) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        SettingsPickerOption(
            ContinueWatchingClickAction.STREAM,
            stringResource(R.string.layout_cw_click_stream),
            stringResource(R.string.layout_cw_click_stream_desc)
        ),
        SettingsPickerOption(
            ContinueWatchingClickAction.DETAILS,
            stringResource(R.string.layout_cw_click_details),
            stringResource(R.string.layout_cw_click_details_desc)
        ),
        SettingsPickerOption(
            ContinueWatchingClickAction.DETAILS_FOR_UPCOMING,
            stringResource(R.string.layout_cw_click_details_upcoming),
            stringResource(R.string.layout_cw_click_details_upcoming_desc)
        )
    )

    SettingsSingleChoiceDialog(
        title = stringResource(R.string.layout_cw_click_action),
        options = options,
        selectedValue = currentAction,
        onOptionSelected = onActionSelected,
        onDismiss = onDismiss,
        width = 420.dp,
        maxHeight = 320.dp
    )
}

@Composable
private fun ContinueWatchingSortModeDialog(
    currentMode: ContinueWatchingSortMode,
    onModeSelected: (ContinueWatchingSortMode) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        SettingsPickerOption(
            ContinueWatchingSortMode.DEFAULT,
            stringResource(R.string.layout_cw_sort_default),
            stringResource(R.string.layout_cw_sort_default_desc)
        ),
        SettingsPickerOption(
            ContinueWatchingSortMode.STREAMING_STYLE,
            stringResource(R.string.layout_cw_sort_streaming),
            stringResource(R.string.layout_cw_sort_streaming_desc)
        ),
        SettingsPickerOption(
            ContinueWatchingSortMode.SPLIT_UPCOMING,
            stringResource(R.string.layout_cw_sort_split_upcoming),
            stringResource(R.string.layout_cw_sort_split_upcoming_desc)
        )
    )

    SettingsSingleChoiceDialog(
        title = stringResource(R.string.layout_cw_sort_mode),
        options = options,
        selectedValue = currentMode,
        onOptionSelected = onModeSelected,
        onDismiss = onDismiss,
        width = 420.dp,
        maxHeight = 320.dp
    )
}

@Composable
internal fun ModernTrailerPlaybackTargetRow(
    selectedTarget: FocusedPosterTrailerPlaybackTarget,
    onTargetSelected: (FocusedPosterTrailerPlaybackTarget) -> Unit
) {
    Text(
        text = stringResource(R.string.layout_trailer_location),
        style = MaterialTheme.typography.labelLarge,
        color = NuvioTheme.colors.TextSecondary
    )
    Text(
        text = stringResource(R.string.layout_trailer_location_sub),
        style = MaterialTheme.typography.bodySmall,
        color = NuvioTheme.colors.TextTertiary
    )
    val firstTrailerTargetFocusRequester = remember { FocusRequester() }
    LazyRow(
        modifier = Modifier.settingsOptionRow(firstTrailerTargetFocusRequester),
        contentPadding = PaddingValues(end = NuvioTheme.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        item(key = "trailer_target_expanded_card") {
            SettingsChoiceChip(
                modifier = Modifier.focusRequester(firstTrailerTargetFocusRequester),
                label = stringResource(R.string.layout_trailer_expanded_card),
                selected = selectedTarget == FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD,
                onClick = {
                    onTargetSelected(FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD)
                }
            )
        }
        item(key = "trailer_target_hero_media") {
            SettingsChoiceChip(
                label = stringResource(R.string.layout_trailer_hero_media),
                selected = selectedTarget == FocusedPosterTrailerPlaybackTarget.HERO_MEDIA,
                onClick = {
                    onTargetSelected(FocusedPosterTrailerPlaybackTarget.HERO_MEDIA)
                }
            )
        }
    }
}

/**
 * The focus light on the focused card: which of the two lights it is and how strong. The cards it
 * applies to stay selectable.
 */
@Composable
private fun CardDepthStyleControls(
    style: CardDepthStyle,
    onEnabledChange: (Boolean) -> Unit,
    onLightStyleChange: (CardLightStyle) -> Unit,
    onStrengthChange: (Int) -> Unit,
    onSurfaceEnabledChange: (CardDepthSurface, Boolean) -> Unit,
    onReset: () -> Unit
) {
    val surfaces = listOf(
        stringResource(R.string.settings_card_depth_surface_posters) to CardDepthSurface.POSTERS,
        stringResource(R.string.settings_card_depth_surface_continue_watching) to CardDepthSurface.CONTINUE_WATCHING,
        stringResource(R.string.settings_card_depth_surface_episodes) to CardDepthSurface.EPISODE_CARDS,
        stringResource(R.string.settings_card_depth_surface_cast) to CardDepthSurface.CAST,
        stringResource(R.string.settings_card_depth_surface_trailers) to CardDepthSurface.TRAILERS
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        SettingsToggleRow(
            title = stringResource(R.string.settings_card_depth_enabled),
            subtitle = stringResource(R.string.settings_card_depth_description),
            checked = style.enabled,
            onToggle = { onEnabledChange(!style.enabled) }
        )

        if (style.enabled) {
            OptionRow(
                title = stringResource(R.string.settings_card_light_style),
                selectedValue = style.lightStyle.ordinal,
                options = listOf(
                    PresetOption(stringResource(R.string.settings_card_light_stage), CardLightStyle.STAGE.ordinal),
                    PresetOption(stringResource(R.string.settings_card_light_glass), CardLightStyle.GLASS.ordinal)
                ),
                onSelected = { onLightStyleChange(CardLightStyle.entries[it]) }
            )
            Text(
                text = stringResource(
                    when (style.lightStyle) {
                        CardLightStyle.STAGE -> R.string.settings_card_light_stage_sub
                        CardLightStyle.GLASS -> R.string.settings_card_light_glass_sub
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary
            )
            SliderSettingsItem(
                title = stringResource(R.string.settings_card_depth_strength),
                subtitle = stringResource(R.string.settings_card_depth_strength_hint),
                value = style.sheenStrength,
                valueText = "${style.sheenStrength}%",
                minValue = 0,
                maxValue = 100,
                step = 5,
                onValueChange = onStrengthChange
            )
            SettingsSectionLabel(text = stringResource(R.string.settings_card_depth_apply_to))
            surfaces.forEach { (title, surface) ->
                SettingsToggleRow(
                    title = title,
                    subtitle = null,
                    checked = style.isSurfaceEnabled(surface),
                    onToggle = {
                        onSurfaceEnabledChange(surface, !style.isSurfaceEnabled(surface))
                    }
                )
            }
        }

        SettingsResetButton(
            text = stringResource(R.string.layout_reset_default),
            onClick = onReset
        )
    }
}

@Composable
internal fun OptionRow(
    title: String,
    selectedValue: Int,
    options: List<PresetOption>,
    onSelected: (Int) -> Unit
) {
    val selectedLabel = options.firstOrNull { it.value == selectedValue }?.label ?: stringResource(R.string.layout_custom)

    Text(
        text = "$title ($selectedLabel)",
        style = MaterialTheme.typography.labelLarge,
        color = NuvioTheme.colors.TextSecondary
    )

    val firstOptionFocusRequester = remember { FocusRequester() }
    LazyRow(
        modifier = Modifier.settingsOptionRow(firstOptionFocusRequester),
        contentPadding = PaddingValues(end = NuvioTheme.spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
    ) {
        itemsIndexed(
            items = options,
            key = { _, option -> option.value }
        ) { optionIndex, option ->
            ValueChip(
                label = option.label,
                isSelected = option.value == selectedValue,
                onClick = { onSelected(option.value) },
                modifier = if (optionIndex == 0) {
                    Modifier.focusRequester(firstOptionFocusRequester)
                } else {
                    Modifier
                }
            )
        }
    }
}

@Composable
private fun ValueChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingsChoiceChip(
        modifier = modifier,
        label = label,
        selected = isSelected,
        onClick = onClick
    )
}

internal data class PresetOption(
    val label: String,
    val value: Int
)

internal fun com.nuvio.tv.core.layout.DescriptionLength.next(): com.nuvio.tv.core.layout.DescriptionLength {
    val all = com.nuvio.tv.core.layout.DescriptionLength.entries
    return all[(ordinal + 1) % all.size]
}

@Composable
internal fun com.nuvio.tv.core.layout.DescriptionLength.label(): String = stringResource(
    when (this) {
        com.nuvio.tv.core.layout.DescriptionLength.OFF -> R.string.layout_description_off
        com.nuvio.tv.core.layout.DescriptionLength.SHORT -> R.string.layout_description_short
        com.nuvio.tv.core.layout.DescriptionLength.LONG -> R.string.layout_description_long
    }
)
