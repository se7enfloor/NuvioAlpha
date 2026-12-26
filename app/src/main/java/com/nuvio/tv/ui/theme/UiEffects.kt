package com.nuvio.tv.ui.theme

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App-wide look switches mirrored from the layout settings, readable anywhere
 * without threading them through every screen.
 */
object UiEffects {
    private val _lightMode = MutableStateFlow(false)
    /**
     * Light mode: no ambient light, no poster glow or grow, no panel animations, no moving
     * loading placeholders, and pictures and pages switch without a fade or zoom.
     */
    val lightMode: StateFlow<Boolean> = _lightMode.asStateFlow()

    private val _pageTransitions = MutableStateFlow(true)
    /** Animated transition from a poster into its details page. */
    val pageTransitions: StateFlow<Boolean> = _pageTransitions.asStateFlow()

    private val _showClock = MutableStateFlow(true)
    val showClock: StateFlow<Boolean> = _showClock.asStateFlow()

    private val _wideHero = MutableStateFlow(true)
    /** A larger hero picture whose shade is softer and ends sooner. Off is the smaller, older hero. */
    val wideHero: StateFlow<Boolean> = _wideHero.asStateFlow()

    private val _heroGrow = MutableStateFlow(true)
    /** The wide hero's picture grows into the details page. Off is the usual fade and zoom. */
    val heroGrow: StateFlow<Boolean> = _heroGrow.asStateFlow()

    private val _quickRows = MutableStateFlow(false)
    /** Home rows reach the focused card in about half the time. Off is the usual speed. */
    val quickRows: StateFlow<Boolean> = _quickRows.asStateFlow()

    private val _alignedRows = MutableStateFlow(false)
    /** Up and down on Home land on the poster at the same place. Off is always the row's first one. */
    val alignedRows: StateFlow<Boolean> = _alignedRows.asStateFlow()

    fun updateHome(wideHero: Boolean, heroGrow: Boolean, quickRows: Boolean, alignedRows: Boolean) {
        _alignedRows.value = alignedRows
        _heroGrow.value = heroGrow
        _wideHero.value = wideHero
        _quickRows.value = quickRows
    }

    fun update(lightMode: Boolean, pageTransitions: Boolean, showClock: Boolean) {
        _lightMode.value = lightMode
        _pageTransitions.value = pageTransitions
        _showClock.value = showClock
    }
}
