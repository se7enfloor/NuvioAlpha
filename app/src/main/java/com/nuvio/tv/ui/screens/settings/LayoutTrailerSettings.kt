package com.nuvio.tv.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.core.build.AppFeaturePolicy
import com.nuvio.tv.domain.model.HomeLayout

/**
 * Every trailer option in one place (Legacy: "Afişler ve fragmanlar"): the home screen's
 * focused-poster preview first, then the detail page's.
 */
@Composable
internal fun LayoutTrailersSection(
    uiState: LayoutSettingsUiState,
    onEvent: (LayoutSettingsEvent) -> Unit
) {
    val isModern = uiState.selectedLayout == HomeLayout.MODERN
    val showAutoplayRow = AppFeaturePolicy.inAppTrailerPlaybackEnabled &&
        uiState.selectedLayout != HomeLayout.GRID &&
        // On the modern home the trailer can play in the hero, so it does not need the wide card.
        (isModern || uiState.focusedPosterBackdropExpandEnabled)

    // Spotlight and expanding-poster rows exist only on the modern layout.
    val showRowStyleTrailers = AppFeaturePolicy.inAppTrailerPlaybackEnabled && isModern

    // One delay for every trailer: listed once, with the first group that uses it.
    val homeUsesDelay = isModern && ((showAutoplayRow && uiState.focusedPosterBackdropTrailerEnabled) ||
        (showRowStyleTrailers && uiState.rowStyleTrailersEnabled))

    if (showAutoplayRow || showRowStyleTrailers) {
        SettingsSectionLabel(text = stringResource(R.string.layout_trailers_group_home))
    }
    if (showAutoplayRow) {
        SettingsToggleRow(
            title = stringResource(
                if (isModern) R.string.layout_autoplay_trailer else R.string.layout_autoplay_trailer_expanded
            ),
            subtitle = stringResource(
                when {
                    AppFeaturePolicy.youTubeTrailerPlaybackEnabled ->
                        if (isModern) R.string.layout_autoplay_trailer_sub else R.string.layout_autoplay_trailer_expanded_sub
                    isModern -> R.string.layout_autoplay_trailer_sub_direct_only
                    else -> R.string.layout_autoplay_trailer_expanded_sub_direct_only
                }
            ),
            checked = uiState.focusedPosterBackdropTrailerEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetFocusedPosterBackdropTrailerEnabled(!uiState.focusedPosterBackdropTrailerEnabled))
            }
        )
        if (uiState.focusedPosterBackdropTrailerEnabled) {
            SettingsToggleRow(
                title = stringResource(R.string.layout_trailer_muted),
                subtitle = stringResource(
                    if (isModern) R.string.layout_trailer_muted_sub_preview else R.string.layout_trailer_muted_sub_expanded
                ),
                checked = uiState.focusedPosterBackdropTrailerMuted,
                onToggle = {
                    onEvent(LayoutSettingsEvent.SetFocusedPosterBackdropTrailerMuted(!uiState.focusedPosterBackdropTrailerMuted))
                }
            )
            SettingsToggleRow(
                title = stringResource(R.string.layout_trailer_continue_in_details),
                subtitle = stringResource(R.string.layout_trailer_continue_in_details_sub),
                checked = uiState.focusedPosterTrailerContinueInDetails,
                onToggle = {
                    onEvent(LayoutSettingsEvent.SetFocusedPosterTrailerContinueInDetails(!uiState.focusedPosterTrailerContinueInDetails))
                }
            )
            if (isModern) {
                ModernTrailerPlaybackTargetRow(
                    selectedTarget = uiState.focusedPosterBackdropTrailerPlaybackTarget,
                    onTargetSelected = { target ->
                        onEvent(LayoutSettingsEvent.SetFocusedPosterBackdropTrailerPlaybackTarget(target))
                    }
                )
            }
        }
    }

    if (showRowStyleTrailers) {
        SettingsToggleRow(
            title = stringResource(R.string.layout_row_style_trailers),
            subtitle = stringResource(R.string.layout_row_style_trailers_sub),
            checked = uiState.rowStyleTrailersEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetRowStyleTrailersEnabled(!uiState.rowStyleTrailersEnabled))
            }
        )
    }

    if (homeUsesDelay) TrailerDelayRow(uiState, onEvent)

    SettingsSectionLabel(text = stringResource(R.string.layout_section_detail))
    if (AppFeaturePolicy.inAppTrailerPlaybackEnabled) {
        SettingsToggleRow(
            title = stringResource(R.string.audio_autoplay_trailers),
            subtitle = stringResource(
                if (AppFeaturePolicy.youTubeTrailerPlaybackEnabled) R.string.audio_autoplay_trailers_sub
                else R.string.audio_autoplay_trailers_sub_direct_only
            ),
            checked = uiState.detailPageTrailerAutoplayEnabled,
            onToggle = {
                onEvent(LayoutSettingsEvent.SetDetailPageTrailerAutoplayEnabled(!uiState.detailPageTrailerAutoplayEnabled))
            }
        )
        if (uiState.detailPageTrailerAutoplayEnabled) {
            SettingsToggleRow(
                title = stringResource(R.string.layout_trailer_play_in_background),
                subtitle = stringResource(R.string.layout_trailer_play_in_background_sub),
                checked = uiState.detailPageTrailerPlayInBackground,
                onToggle = {
                    onEvent(LayoutSettingsEvent.SetDetailPageTrailerPlayInBackground(!uiState.detailPageTrailerPlayInBackground))
                }
            )
            if (uiState.detailPageTrailerPlayInBackground) {
                SettingsToggleRow(
                    title = stringResource(R.string.layout_trailer_pause_on_scroll),
                    subtitle = stringResource(R.string.layout_trailer_pause_on_scroll_sub),
                    checked = uiState.detailPageTrailerPauseOnScroll,
                    onToggle = {
                        onEvent(LayoutSettingsEvent.SetDetailPageTrailerPauseOnScroll(!uiState.detailPageTrailerPauseOnScroll))
                    }
                )
            }
            if (!homeUsesDelay) TrailerDelayRow(uiState, onEvent)
        }
        if (AppFeaturePolicy.youTubeTrailerPlaybackEnabled) {
            SettingsToggleRow(
                title = stringResource(R.string.layout_trailer_4k),
                subtitle = stringResource(R.string.layout_trailer_4k_sub),
                checked = uiState.trailer4kEnabled,
                onToggle = { onEvent(LayoutSettingsEvent.SetTrailer4kEnabled(!uiState.trailer4kEnabled)) }
            )
            SettingsToggleRow(
                title = stringResource(R.string.layout_trailer_subtitles),
                subtitle = stringResource(R.string.layout_trailer_subtitles_sub),
                checked = uiState.trailerSubtitlesEnabled,
                onToggle = { onEvent(LayoutSettingsEvent.SetTrailerSubtitlesEnabled(!uiState.trailerSubtitlesEnabled)) }
            )
        }
    }
    SettingsToggleRow(
        title = stringResource(R.string.layout_trailer_button),
        subtitle = stringResource(R.string.layout_trailer_button_sub),
        checked = uiState.detailPageTrailerButtonEnabled,
        onToggle = {
            onEvent(LayoutSettingsEvent.SetDetailPageTrailerButtonEnabled(!uiState.detailPageTrailerButtonEnabled))
        }
    )
}

@Composable
private fun TrailerDelayRow(uiState: LayoutSettingsUiState, onEvent: (LayoutSettingsEvent) -> Unit) {
    SliderSettingsItem(
        title = stringResource(R.string.audio_trailer_delay),
        value = uiState.detailPageTrailerAutoplayDelaySeconds,
        valueText = "${uiState.detailPageTrailerAutoplayDelaySeconds}s",
        minValue = 3,
        maxValue = 15,
        step = 1,
        onValueChange = { seconds ->
            onEvent(LayoutSettingsEvent.SetDetailPageTrailerAutoplayDelaySeconds(seconds))
        }
    )
}
