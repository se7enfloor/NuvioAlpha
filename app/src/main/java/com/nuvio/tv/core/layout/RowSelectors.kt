package com.nuvio.tv.core.layout

import com.nuvio.tv.domain.model.HomeRowDecoration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What moves when focus goes along a home row. Names are stored in preferences: never rename an entry. */
enum class RowSelector {
    /** The frame walks across the cards; the row scrolls only when the next card does not fit. */
    MOVING,
    /** The frame stays at the row's start and the cards slide into it. */
    PINNED;

    companion object {
        fun fromName(name: String?): RowSelector? = entries.firstOrNull { it.name == name }

        /** What a row style starts with until its row is given another one. */
        fun defaultFor(decoration: HomeRowDecoration): RowSelector = when (decoration) {
            HomeRowDecoration.EXPAND, HomeRowDecoration.SPOTLIGHT -> PINNED
            else -> MOVING
        }
    }
}

/** The selectors chosen per row and style, mirrored from the layout preferences of the active profile. */
object RowSelectors {
    private val _state = MutableStateFlow<Map<String, RowSelector>>(emptyMap())
    val state: StateFlow<Map<String, RowSelector>> = _state.asStateFlow()

    fun update(selectors: Map<String, RowSelector>) {
        _state.value = selectors
    }

    /** Portrait and landscape are one style here, as in the menu. */
    fun key(rowKey: String, decoration: HomeRowDecoration) = "$rowKey#style:${decoration.name}"

    fun of(rowKey: String, decoration: HomeRowDecoration): RowSelector =
        _state.value[key(rowKey, decoration)] ?: RowSelector.defaultFor(decoration)

    /** Saves to the profile's layout preferences; set by MainActivity. */
    @Volatile
    var writer: (suspend (String, RowSelector) -> Unit)? = null

    suspend fun save(rowKey: String, decoration: HomeRowDecoration, selector: RowSelector) {
        if (of(rowKey, decoration) == selector) return
        val key = key(rowKey, decoration)
        _state.value = _state.value + (key to selector)
        writer?.invoke(key, selector)
    }
}
