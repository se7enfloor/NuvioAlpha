package com.nuvio.tv.ui.screens.home

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.domain.model.HomeRowDecoration

/**
 * What the focused card of a row does. Widening and trailers are separate settings: the trailer
 * never decides whether a card widens.
 */
internal data class HomeCardExpansion(
    /** The focused portrait poster widens into its landscape art. */
    val widens: Boolean,
    /** The trailer plays inside the card; otherwise it plays in the hero. */
    val trailerInCard: Boolean
) {
    val isActive: Boolean get() = widens || trailerInCard
}

internal fun homeCardExpansion(
    decoration: HomeRowDecoration,
    isLandscape: Boolean,
    expandEnabled: Boolean,
    trailerEnabled: Boolean,
    rowStyleTrailersEnabled: Boolean,
    trailerTarget: FocusedPosterTrailerPlaybackTarget
): HomeCardExpansion {
    // These two styles have their own wide cards and their own trailer setting.
    if (decoration == HomeRowDecoration.EXPAND || decoration == HomeRowDecoration.SPOTLIGHT) {
        return HomeCardExpansion(widens = true, trailerInCard = rowStyleTrailersEnabled)
    }
    val widens = expandEnabled && !isLandscape && decoration == HomeRowDecoration.NONE
    return HomeCardExpansion(
        widens = widens,
        // A narrow portrait card has no room for a trailer: it plays in the hero then.
        trailerInCard = trailerEnabled && trailerTarget == FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD &&
            (isLandscape || widens)
    )
}

/** Focus key of the plain-row card whose own trailer may play, once "Trailer Delay" has passed. */
internal val LocalCardTrailerFocusKey = staticCompositionLocalOf<MutableState<String?>> { mutableStateOf(null) }
