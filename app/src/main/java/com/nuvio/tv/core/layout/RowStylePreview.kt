package com.nuvio.tv.core.layout

import com.nuvio.tv.domain.model.HomeRowStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The look the row style menu is trying on a row. The row behind the menu shows it; nothing is saved
 * until OK, and letting go of it gives the row its saved look back.
 */
object RowStylePreview {
    /** Row keys of a folder's page start with this; the home page's do not. */
    const val FOLDER_PREFIX = "folder:"

    data class Look(
        /** The row's key in [RowSizes], its page's prefix included. */
        val rowKey: String,
        /** Null follows the general settings. */
        val style: HomeRowStyle?,
        /** Null leaves the row's saved size. */
        val size: RowSize?,
        val selector: RowSelector?
    )

    private val _look = MutableStateFlow<Look?>(null)
    val look: StateFlow<Look?> = _look.asStateFlow()

    /** Asks the row to step to the next card and back, so that its selector can be seen. */
    data class Demo(val rowKey: String, val selector: RowSelector)

    private val _demo = MutableStateFlow<Demo?>(null)
    val demo: StateFlow<Demo?> = _demo.asStateFlow()

    /** Null gives the row its saved look back. */
    fun show(look: Look?) {
        _look.value = look
    }

    /** The row the menu is open on. [picked]: OK was pressed, so the row keeps the place it has now. */
    data class Menu(val rowKey: String, val picked: Boolean = false)

    private val _menu = MutableStateFlow<Menu?>(null)
    val menu: StateFlow<Menu?> = _menu.asStateFlow()

    fun openMenu(rowKey: String) {
        _menu.value = Menu(rowKey)
    }

    fun menuPicked(rowKey: String) {
        _menu.value = Menu(rowKey, picked = true)
    }

    /** Left without picking: the row goes back to where it stood when the menu opened. */
    fun leaveMenu() {
        _menu.value = null
    }

    fun demonstrate(demo: Demo?) {
        _demo.value = demo
    }

    fun clear() {
        _look.value = null
        _demo.value = null
    }
}
