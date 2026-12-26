package com.nuvio.tv.ui.components

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.core.layout.RowSize
import com.nuvio.tv.core.layout.RowSizes
import com.nuvio.tv.ui.components.glass.QuickRow
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.launch

/**
 * Small / medium / large for the cards of one home row, as a line of its long-press menu. It names
 * the current size like any other line; OK opens the pill in its place, left and right slide between
 * the sizes, and OK or Back closes it again. Applies at once, so the row behind the menu shows the
 * new size while it is still open.
 */
@Composable
fun RowSizeSelector(
    rowKey: String,
    modifier: Modifier = Modifier,
    /** In a menu whose other lines have one, so that the names line up. */
    icon: ImageVector? = null
) {
    val sizes by RowSizes.state.collectAsState()
    val current = sizes[rowKey] ?: RowSize.MEDIUM
    val scope = rememberCoroutineScope()
    val options = RowSize.entries
    fun pick(size: RowSize) {
        if (size != RowSizes.of(rowKey)) scope.launch { RowSizes.save(rowKey, size) }
    }
    val value = stringResource(current.label)
    var open by remember { mutableStateOf(false) }
    // Ahead of the window's own Back.
    BackHandler(enabled = open) { open = false }
    QuickRow(
        label = stringResource(R.string.row_size_title),
        onClick = { open = !open },
        accent = NuvioTheme.colors.Secondary,
        endPadding = if (open) PillRowEnd else 12.dp,
        showsFocus = !open,
        modifier = modifier
            .onPreviewKeyEvent { event ->
                if (!open) return@onPreviewKeyEvent false
                val native = event.nativeKeyEvent
                val step = when (native.keyCode) {
                    KeyEvent.KEYCODE_DPAD_LEFT -> -1
                    KeyEvent.KEYCODE_DPAD_RIGHT -> 1
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> 0
                    else -> return@onPreviewKeyEvent false
                }
                if (native.action == KeyEvent.ACTION_DOWN && step != 0 && native.repeatCount == 0) {
                    options.getOrNull(RowSizes.of(rowKey).ordinal + step)?.let { pick(it) }
                }
                true
            },
        leading = icon?.let {
            {
                Icon(
                    imageVector = it,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        trailing = { color, focused ->
            if (!open) {
                Text(
                    text = "$value ›",
                    color = color.copy(alpha = if (focused) 1f else 0.6f),
                    fontSize = 13.sp,
                    maxLines = 1
                )
            } else SlidingPill(
                count = options.size,
                selected = current.ordinal,
                focused = true,
                ringed = true,
                width = 194.dp,
                height = 30.dp,
                modifier = Modifier.clearAndSetSemantics { contentDescription = value }
            ) { index, color, chosen ->
                Text(
                    text = stringResource(options[index].label),
                    color = color,
                    fontSize = 13.sp,
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    )
}

private val RowSize.label: Int
    @StringRes get() = when (this) {
        RowSize.SMALL -> R.string.row_size_small
        RowSize.MEDIUM -> R.string.row_size_medium
        RowSize.LARGE -> R.string.row_size_large
    }
