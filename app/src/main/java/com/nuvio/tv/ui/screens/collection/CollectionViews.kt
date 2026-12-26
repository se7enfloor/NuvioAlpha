package com.nuvio.tv.ui.screens.collection

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.accentFocusBorder
import kotlinx.coroutines.flow.distinctUntilChanged
import java.util.Locale

/**
 * How a collection lays out its titles, as in Nuvio Legacy. SHOWCASE is the home screen in
 * miniature (hero on top, one row per catalog) and uses the folder's home layout.
 */
enum class CollectionViewStyle { GRID, TIMELINE, COVERFLOW, RANKING, SAGA, DECADES, MURAL, SHOWCASE }

/** Remembers the view picked for each folder on this device. */
internal object CollectionViewPrefs {
    private const val PREFS = "collection_view"
    private const val KEY = "style"
    private const val FOLDER_PREFIX = "folder:"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun parse(name: String?): CollectionViewStyle? = when (name) {
        null -> null
        "TOP10" -> CollectionViewStyle.RANKING
        "MOSAIC" -> CollectionViewStyle.MURAL
        else -> CollectionViewStyle.entries.firstOrNull { it.name == name }
    }

    /** The view of folders nobody picked one for (the last one chosen before views became per folder). */
    fun get(context: Context): CollectionViewStyle =
        parse(prefs(context).getString(KEY, null))?.takeIf { it != CollectionViewStyle.SHOWCASE }
            ?: CollectionViewStyle.GRID

    fun forFolder(context: Context, folderKey: String): CollectionViewStyle? =
        parse(prefs(context).getString(FOLDER_PREFIX + folderKey, null))

    fun setForFolder(context: Context, folderKey: String, style: CollectionViewStyle?) {
        prefs(context).edit().apply {
            if (style == null) remove(FOLDER_PREFIX + folderKey) else putString(FOLDER_PREFIX + folderKey, style.name)
        }.apply()
    }

    fun sortByDate(context: Context): Boolean = prefs(context).getBoolean(KEY_SORT, false)

    fun setSortByDate(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_SORT, enabled).apply()
    }

    private const val KEY_SORT = "sort_by_date"
}

private val YEAR = Regex("""(19|20)\d{2}""")

internal fun MetaPreview.yearOrNull(): Int? =
    (releaseInfo?.let { YEAR.find(it)?.value } ?: released?.let { YEAR.find(it)?.value })?.toIntOrNull()

/**
 * Right-hand panel with the focused title (Nuvio Legacy): logo or name, year · runtime,
 * type · genres, IMDb and the plot, in Legacy's small type.
 */
@Composable
internal fun CollectionInfoPanel(meta: MetaPreview?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .width(LegacyInfoPanelWidth)
            .fillMaxHeight()
            .padding(end = LegacyCollectionEnd, top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (meta == null) return@Column
        var logoFailed by remember(meta.logo) { mutableStateOf(false) }
        if (!meta.logo.isNullOrBlank() && !logoFailed) {
            AsyncImage(
                model = meta.logo,
                contentDescription = meta.name,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { logoFailed = true },
                modifier = Modifier.fillMaxWidth().height(42.dp)
            )
        } else {
            Text(
                text = meta.name,
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 19.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(2.dp))
        val facts = listOfNotNull(
            meta.yearOrNull()?.toString(),
            com.nuvio.tv.ui.util.formatHeroRuntime(meta.runtime)
        ).joinToString(" · ")
        if (facts.isNotEmpty()) Text(facts, color = Color.White, fontSize = 10.5.sp)
        val typeText = if (meta.type == com.nuvio.tv.domain.model.ContentType.SERIES) {
            stringResource(R.string.type_series)
        } else {
            stringResource(R.string.type_movie)
        }
        Text(
            text = (listOf(typeText) + meta.genres.take(3)).joinToString(" · "),
            color = Color.White.copy(alpha = 0.72f),
            fontSize = 9.5.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        meta.imdbRating?.takeIf { it > 0f }?.let { rating ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "IMDb",
                    color = Color.Black,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier
                        .background(Color(0xFFF5C518), RoundedCornerShape(2.dp))
                        .padding(horizontal = 3.dp)
                )
                Text(String.format(Locale.getDefault(), "%.1f", rating), color = Color.White, fontSize = 10.sp)
            }
        }
        meta.description?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(4.dp))
            Text(
                text = it,
                color = Color.White.copy(alpha = 0.86f),
                fontSize = 10.sp,
                lineHeight = 13.5.sp,
                maxLines = 12,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Calls [onLoadMore] when the grid gets close to its end. */
@Composable
private fun LoadMoreWhenNearEnd(state: androidx.compose.foundation.lazy.grid.LazyGridState, itemCount: Int, onLoadMore: () -> Unit) {
    LaunchedEffect(state, itemCount) {
        snapshotFlow {
            (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount
        }.distinctUntilChanged().collect { (last, total) ->
            if (total > 0 && last >= total - 8) onLoadMore()
        }
    }
}

/** Calls [onLoadMore] when a list gets close to its end. */
@Composable
internal fun LoadMoreWhenNearEnd(state: androidx.compose.foundation.lazy.LazyListState, itemCount: Int, onLoadMore: () -> Unit) {
    LaunchedEffect(state, itemCount) {
        snapshotFlow {
            (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.layoutInfo.totalItemsCount
        }.distinctUntilChanged().collect { (last, total) ->
            if (total > 0 && last >= total - 3) onLoadMore()
        }
    }
}

/**
 * Mural (Legacy): blocks of five landscape tiles, one big (2x2) and four small, the big one
 * changing side every block. The big tile carries the logo and a line of facts.
 */
@Composable
internal fun CollectionMuralGrid(
    items: List<MetaPreview>,
    onOpen: (MetaPreview) -> Unit,
    onFocused: (MetaPreview) -> Unit,
    onLongPress: (MetaPreview) -> Unit,
    onLoadMore: () -> Unit
) {
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    val blocks = remember(items) { items.chunked(5) }
    LoadMoreWhenNearEnd(state, blocks.size, onLoadMore)
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val gap = NuvioTheme.spacing.md
        val start = NuvioTheme.spacing.xxxl
        val usable = maxWidth - start - NuvioTheme.spacing.md
        // Small tiles are 16:9 and the big one is exactly two small ones high, gap included.
        val smallH = (usable - gap * 2 - gap * (16f / 9f)) / (64f / 9f)
        val smallW = smallH * (16f / 9f)
        val bigH = smallH * 2 + gap
        val bigW = bigH * (16f / 9f)
        androidx.compose.foundation.lazy.LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = start, end = NuvioTheme.spacing.md, top = NuvioTheme.spacing.lg, bottom = NuvioTheme.spacing.xxxl),
            verticalArrangement = Arrangement.spacedBy(gap + 14.dp)
        ) {
            items(blocks.size, key = { b -> "mural_$b" }) { b ->
                val block = blocks[b]
                val tile: @Composable (Int, Boolean) -> Unit = { k, big ->
                    val item = block.getOrNull(k)
                    val w = if (big) bigW else smallW
                    val h = if (big) bigH else smallH
                    if (item == null) {
                        Spacer(Modifier.width(w).height(h))
                    } else {
                        MuralTile(
                            item = item,
                            big = big,
                            modifier = Modifier.width(w).height(h),
                            onClick = { onOpen(item) },
                            onLongPress = { onLongPress(item) },
                            onFocused = { onFocused(item) }
                        )
                    }
                }
                val smallPair: @Composable (Int, Int) -> Unit = { k1, k2 ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) { tile(k1, false); tile(k2, false) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    if (b % 2 == 0) {
                        tile(0, true)
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) { smallPair(1, 2); smallPair(3, 4) }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(gap)) { smallPair(0, 1); smallPair(3, 4) }
                        tile(2, true)
                    }
                }
            }
        }
    }
}

@Composable
private fun MuralTile(
    item: MetaPreview,
    big: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onFocused: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        onLongClick = onLongPress,
        modifier = modifier.onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocused()
        },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1.03f),
        colors = CardDefaults.colors(containerColor = NuvioTheme.colors.BackgroundCard),
        border = CardDefaults.border(focusedBorder = Border(accentFocusBorder(2.dp, focused), shape = shape))
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = item.background ?: item.landscapePoster ?: item.poster,
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        drawRect(
                            Brush.verticalGradient(
                                (if (big) 0.45f else 0.38f) to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.85f)
                            )
                        )
                    }
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(if (big) 18.dp else 11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                var logoFailed by remember(item.logo) { mutableStateOf(false) }
                if (big && !item.logo.isNullOrBlank() && !logoFailed) {
                    AsyncImage(
                        model = item.logo,
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        alignment = Alignment.BottomStart,
                        onError = { logoFailed = true },
                        modifier = Modifier.width(170.dp).height(52.dp)
                    )
                } else {
                    Text(
                        text = item.name,
                        color = Color.White,
                        fontSize = if (big) 22.sp else 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = if (big) 2 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (big) {
                    val facts = listOfNotNull(
                        item.yearOrNull()?.toString(),
                        com.nuvio.tv.ui.util.shortGenres(item.genres).joinToString(", ").takeIf { it.isNotBlank() }
                    ).joinToString("  ·  ")
                    if (facts.isNotEmpty()) {
                        Text(facts, color = Color.White.copy(alpha = 0.87f), fontSize = 13.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

private fun decadeLabel(decade: Int): String {
    if (Locale.getDefault().language != "tr") return "${decade}s"
    // Turkish suffix follows how the number is read: 2020 "yirmi"-ler, 2010 "on"-lar.
    val back = when (decade % 100) {
        10, 30, 40, 60, 90 -> true
        else -> false
    }
    return if (decade % 100 == 0) "$decade'ler" else "$decade'" + if (back) "lar" else "ler"
}

/** Titles grouped by decade, newest first, each under a heading with a count. */
@Composable
internal fun CollectionDecadeGrid(
    items: List<MetaPreview>,
    posterCardStyle: PosterCardStyle,
    isItemWatched: (MetaPreview) -> Boolean,
    onOpen: (MetaPreview) -> Unit,
    onFocused: (MetaPreview) -> Unit,
    onLongPress: (MetaPreview) -> Unit,
    onLoadMore: () -> Unit
) {
    val groups = remember(items) {
        items.sortedByReleaseAsc().groupBy { it.yearOrNull()?.let { year -> year / 10 * 10 } }
            .toList()
            .sortedWith(compareBy<Pair<Int?, List<MetaPreview>>> { it.first ?: Int.MAX_VALUE })
    }
    val otherLabel = stringResource(R.string.collection_decade_other)
    val state = rememberLazyGridState()
    LoadMoreWhenNearEnd(state, items.size, onLoadMore)
    // Legacy: six posters a line under each decade, the name under the poster.
    val decadeStyle = posterCardStyle.copy(width = 101.dp, height = 151.dp)
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Fixed(6),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = LegacyCollectionStart,
            end = 40.dp,
            top = 0.dp,
            bottom = NuvioTheme.spacing.xxxl
        ),
        horizontalArrangement = Arrangement.spacedBy(LegacyGridHGap),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        groups.forEach { (decade, titles) ->
            item(key = "decade_$decade", span = { GridItemSpan(maxLineSpan) }) {
                DecadeHeader(
                    label = decade?.let(::decadeLabel) ?: otherLabel,
                    count = titles.size
                )
            }
            itemsIndexed(titles, key = { index, item -> "${decade}_${item.id}_$index" }) { _, item ->
                GridContentCard(
                    item = item,
                    posterCardStyle = decadeStyle,
                    isWatched = isItemWatched(item),
                    showLabel = false,
                    onFocused = { onFocused(item) },
                    onClick = { onOpen(item) },
                    onLongPress = { onLongPress(item) }
                )
            }
        }
    }
}

@Composable
private fun DecadeHeader(label: String, count: Int) {
    val accent = NuvioTheme.colors.Secondary
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.width(3.dp).height(22.dp).background(accent, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(9.dp))
        Text(label, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(9.dp))
        Text(
            text = stringResource(R.string.collection_decade_count, count),
            color = Color.White.copy(alpha = 0.6f),
            fontSize = 10.sp
        )
        Spacer(Modifier.width(16.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
                .background(Color.White.copy(alpha = 0.15f))
        )
    }
}

/** Release date as a sortable key: the ISO date when known, else the year. */
private fun MetaPreview.dateKey(): String =
    released?.takeIf { it.length >= 10 }?.substring(0, 10)
        ?: yearOrNull()?.let { "$it-00-00" }
        ?: ""

/** Newest first; titles without a date go last. */
internal fun List<MetaPreview>.sortedByReleaseDesc(): List<MetaPreview> =
    sortedByDescending { it.dateKey() }

/** Oldest first (the chronological views); titles without a date go last. Stable for equal dates. */
internal fun List<MetaPreview>.sortedByReleaseAsc(): List<MetaPreview> =
    sortedWith(compareBy<MetaPreview> { it.dateKey().isEmpty() }.thenBy { it.dateKey() })

/** Toggle chip: sort the collection by release date, newest first. */
@Composable
internal fun CollectionSortChip(enabled: Boolean, onToggle: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(50)
    Card(
        onClick = onToggle,
        modifier = Modifier.onFocusChanged { focused = it.isFocused },
        shape = CardDefaults.shape(shape),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        colors = CardDefaults.colors(
            containerColor = if (enabled) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = if (enabled) NuvioTheme.colors.Secondary else NuvioTheme.colors.BackgroundElevated
        ),
        border = CardDefaults.border(focusedBorder = Border(accentFocusBorder(2.dp, focused), shape = shape))
    ) {
        Text(
            text = (if (enabled) "✓ " else "") + stringResource(R.string.collection_sort_by_date),
            color = if (enabled) NuvioTheme.colors.OnSecondary else NuvioTheme.colors.TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
        )
    }
}

/**
 * Ranking (Legacy): every title with a big numeral in the gap on its left, the card covering its
 * edge. The first three are in the accent.
 */
@Composable
internal fun CollectionRankingGrid(
    items: List<MetaPreview>,
    posterCardStyle: PosterCardStyle,
    isItemWatched: (MetaPreview) -> Boolean,
    onOpen: (MetaPreview) -> Unit,
    onFocused: (MetaPreview) -> Unit,
    onLongPress: (MetaPreview) -> Unit,
    onLoadMore: () -> Unit
) {
    val state = rememberLazyGridState()
    LoadMoreWhenNearEnd(state, items.size, onLoadMore)
    val accent = NuvioTheme.colors.Secondary
    // Five ranked posters a line, so a Top 10 fills two lines. As in Nuvio Legacy, each number
    // sits right-aligned in the gap left of its poster, runs under the poster's left edge, and
    // shrinks to fit that room (so "10" is smaller than "1"): the posters keep their size.
    val rankedStyle = posterCardStyle.copy(width = 109.dp, height = 163.dp)
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Fixed(5),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 14.dp,
            top = 6.dp,
            bottom = NuvioTheme.spacing.xxxl
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(items, key = { index, item -> "rank_${item.id}_$index" }) { index, item ->
            FittedRankCard(rank = index + 1, cardWidth = rankedStyle.width, cardHeight = rankedStyle.height) {
                GridContentCard(
                    item = item,
                    posterCardStyle = rankedStyle,
                    isWatched = isItemWatched(item),
                    showLabel = false,
                    onFocused = { onFocused(item) },
                    onClick = { onOpen(item) },
                    onLongPress = { onLongPress(item) }
                )
            }
        }
    }
}

/**
 * The poster at the end of its cell with the rank in the room left of it (Nuvio Legacy's ranking):
 * the number is right-aligned to 22% into the poster, which is drawn over it, and is scaled down
 * until it fits that room, never taller than most of the poster. Same colour as the home rows.
 */
@Composable
private fun FittedRankCard(
    rank: Int,
    cardWidth: androidx.compose.ui.unit.Dp,
    cardHeight: androidx.compose.ui.unit.Dp,
    card: @Composable () -> Unit
) {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val text = rank.toString()
    val baseStyle = remember {
        androidx.compose.ui.text.TextStyle(
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.06).em,
            color = Color(0xFFDADADA),
            shadow = androidx.compose.ui.graphics.Shadow(
                color = Color.Black.copy(alpha = 0.55f),
                offset = androidx.compose.ui.geometry.Offset(0f, 6f),
                blurRadius = 18f
            )
        )
    }
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().height(cardHeight)
    ) {
        val room = (maxWidth - cardWidth).coerceAtLeast(0.dp) + cardWidth * 0.22f
        val maxFont = cardHeight * 0.66f
        val style = remember(text, room, maxFont, density) {
            with(density) {
                val probe = baseStyle.copy(fontSize = 100.sp, lineHeight = 100.sp)
                val w = measurer.measure(text, probe, maxLines = 1, softWrap = false).size.width.toFloat()
                val fit = if (w > 0f) room.toPx() / w * 100f else 100f
                val size = minOf(fit, maxFont.toPx().toSp().value)
                baseStyle.copy(fontSize = size.sp, lineHeight = size.sp)
            }
        }
        Text(
            text = text,
            style = style,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .width(room)
                .wrapContentWidth(align = Alignment.End, unbounded = true)
                .offset(y = with(density) { style.fontSize.toDp() } * 0.15f)
        )
        Box(modifier = Modifier.align(Alignment.TopEnd)) { card() }
    }
}
