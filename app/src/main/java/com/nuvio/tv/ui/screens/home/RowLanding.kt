package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.theme.UiEffects
import kotlin.math.abs

/** A card a row could be entered on: where it starts (row content's start = 0) and the room it takes. */
internal data class LandingCard(val index: Int, val start: Int, val width: Int)

/** Of the cards that fit before [end], the one starting nearest to [edge]; the first card when none fits. */
internal fun nearestLandingCard(edge: Int, cards: List<LandingCard>, end: Int): LandingCard? =
    cards.filter { it.start >= 0 && it.start + it.width <= end }.minByOrNull { abs(it.start - edge) }
        ?: cards.firstOrNull { it.index == 0 }

/**
 * "Focus when changing rows: same position": moving up or down lands on the card that stands where
 * the last one stood on screen, without scrolling the row sideways. Off, every row is entered at its
 * first card. One per list of rows.
 */
internal class RowLanding {
    private var edge: Int? = null
    private var landedRow: String? = null
    private var landed: LandingCard? = null

    /** How each row on screen picks its card for a place; null keeps the row's usual entry. */
    val rows = HashMap<String, (edge: Int) -> LandingCard?>()

    /** Up or down was pressed on card [index] of [rowKey], which starts at [start]. */
    fun leaveFrom(rowKey: String, index: Int, start: Int) {
        val last = landed
        // Still on the card it landed on: aim at the first place again, or rows of different card
        // widths would push the focus a little further sideways each time.
        val untouched = landedRow == rowKey && last != null && last.index == index && abs(last.start - start) <= 1
        if (!untouched) edge = start
    }

    /** The card of [rowKey] to give focus to, or null for the row's usual entry. */
    fun landOn(rowKey: String): Int? {
        if (!UiEffects.alignedRows.value) return null
        val from = edge ?: return null
        val card = rows[rowKey]?.invoke(from)
        // A short row's last card is far from the place: the next row goes by that card instead.
        val near = card != null && abs(card.start - from) <= card.width / 2
        landedRow = if (near) rowKey else null
        landed = if (near) card else null
        return card?.index
    }
}
