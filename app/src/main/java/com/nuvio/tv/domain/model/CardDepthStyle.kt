package com.nuvio.tv.domain.model

const val DEFAULT_CARD_DEPTH_EDGE_STRENGTH = 28
/** Strength of the focus light (Legacy "Reflexo"): 100 %, as Legacy 2.0.5 sets it. */
const val DEFAULT_CARD_DEPTH_SHEEN_STRENGTH = 100
const val DEFAULT_CARD_DEPTH_EDGE_COVERAGE = 0

enum class CardDepthSurface {
    POSTERS,
    CONTINUE_WATCHING,
    EPISODE_CARDS,
    CAST,
    TRAILERS
}

/** How the light moves over the focused card. */
enum class CardLightStyle {
    /** A soft beam from the bottom-left corner that stops in the middle (Nuvio Legacy). */
    STAGE,

    /** Light crossing a pane of glass from left to right, with a lit rim (Stremio Origin). */
    GLASS;

    companion object {
        fun fromName(name: String?): CardLightStyle = entries.firstOrNull { it.name == name } ?: STAGE
    }
}

data class CardDepthStyle(
    val enabled: Boolean = true,
    val lightStyle: CardLightStyle = CardLightStyle.STAGE,
    val edgeStrength: Int = DEFAULT_CARD_DEPTH_EDGE_STRENGTH,
    val sheenStrength: Int = DEFAULT_CARD_DEPTH_SHEEN_STRENGTH,
    val edgeCoverage: Int = DEFAULT_CARD_DEPTH_EDGE_COVERAGE,
    val postersEnabled: Boolean = true,
    val continueWatchingEnabled: Boolean = true,
    val episodeCardsEnabled: Boolean = true,
    val castEnabled: Boolean = true,
    val trailersEnabled: Boolean = true
) {
    fun isEnabledFor(surface: CardDepthSurface): Boolean = enabled && isSurfaceEnabled(surface)

    fun isSurfaceEnabled(surface: CardDepthSurface): Boolean = when (surface) {
        CardDepthSurface.POSTERS -> postersEnabled
        CardDepthSurface.CONTINUE_WATCHING -> continueWatchingEnabled
        CardDepthSurface.EPISODE_CARDS -> episodeCardsEnabled
        CardDepthSurface.CAST -> castEnabled
        CardDepthSurface.TRAILERS -> trailersEnabled
    }
}
