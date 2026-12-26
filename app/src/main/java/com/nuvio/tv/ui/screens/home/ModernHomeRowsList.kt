package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.domain.model.catalogRowLegacyKey
import com.nuvio.tv.ui.theme.NuvioTheme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.compose.ui.ExperimentalComposeUiApi
import coil3.imageLoader
import coil3.request.ImageRequest
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.isPlaceholder
import com.nuvio.tv.ui.util.StableList
import com.nuvio.tv.ui.util.StableMap
import com.nuvio.tv.ui.util.StableRef
import com.nuvio.tv.ui.util.dpadVerticalFastScroll
import com.nuvio.tv.ui.util.recompositionHighlighter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext

@OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalTvMaterial3Api::class,
    ExperimentalComposeUiApi::class,
    kotlinx.coroutines.FlowPreview::class
)
@Composable
internal fun ModernHomeRowsList(
    isVerticalRowsScrollingState: State<Boolean>,
    carouselRows: StableList<HeroCarouselRow>,
    verticalRowListState: LazyListState,
    focusedItemByRow: StableRef<MutableMap<String, Int>>,
    rowListStates: StableRef<MutableMap<String, LazyListState>>,
    loadMoreRequestedTotals: StableRef<MutableMap<String, Int>>,
    focusState: HomeScreenFocusState,
    activeRowKey: State<String?>,
    activeItemIndex: State<Int>,
    isFastScrolling: State<Boolean>,
    onFastScrollingChanged: (Boolean) -> Unit,
    contentFocusRequester: FocusRequester,
    rowsViewportHeight: Dp,
    /** Height of the rows list. It never changes with focus: a resize would move the rows on a
     *  second clock beside the scroll spring (that was the jump between hero and expand rows). */
    listHeight: () -> Dp = { rowsViewportHeight },
    /** The band at the top of the list that the hero owns: rows rest below it and are cut at it. */
    heroBand: Dp = 0.dp,
    /** 0 = hero shown, 1 = a hero-hiding row (expanding / spotlight) holds focus. Animated with
     *  the same spring as the scroll; it cross-fades the hero band (hero out, rows in), Legacy's one clock. */
    expandProgress: () -> Float = { 0f },
    catalogBottomPadding: Dp,
    verticalRowBringIntoViewSpec: BringIntoViewSpec,
    onRowItemFocusedInternal: (String, Int, Boolean) -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit,
    onNavigateToFolderDetail: (String, String) -> Unit,
    onLoadMoreCatalog: (String, String, String) -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onContinueWatchingOptions: (ContinueWatchingItem) -> Unit,
    onRequestLazyCatalogLoad: (String) -> Unit,
    onBackdropInteraction: () -> Unit,
    onExpandedCatalogFocusKeyChange: (String?) -> Unit,
    onShowAllFocused: () -> Unit = {},
    isCatalogItemWatched: (MetaPreview) -> Boolean,
    onCatalogItemLongPress: (MetaPreview, String) -> Unit,
    onCatalogRowLongPress: (String) -> Unit = {},
    onItemFocus: (MetaPreview) -> Unit,
    onPreloadAdjacentItem: (MetaPreview) -> Unit,
    enrichedCardArtStore: EnrichedCardArtStore,
    targetFocusStore: TargetFocusStore,
    onRapidHorizontalNavChange: (Boolean) -> Unit,
    trailerPreviewUrls: StableMap<String, String>,
    trailerPreviewAudioUrls: StableMap<String, String>,
    useLandscapePosters: Boolean,
    alwaysShowLandscapeClearlogo: Boolean = false,
    showLabels: Boolean,
    posterCardCornerRadius: Dp,
    focusedPosterBackdropTrailerMuted: Boolean,
    posterExpandEnabled: Boolean,
    effectiveAutoplayEnabled: Boolean,
    /** Spotlight and expanding-poster rows play trailers in their cards. */
    rowStyleTrailersEnabled: Boolean,
    trailerPlaybackTarget: FocusedPosterTrailerPlaybackTarget,
    expandedCatalogFocusKey: State<String?>,
    expandedTrailerPreviewUrl: () -> String?,
    expandedTrailerPreviewAudioUrl: () -> String?,
    portraitCatalogCardWidth: Dp,
    portraitCatalogCardHeight: Dp,
    landscapeCatalogCardWidth: Dp,
    landscapeCatalogCardHeight: Dp,
    continueWatchingCardWidth: Dp,
    continueWatchingCardHeight: Dp,
    blurUnwatchedEpisodes: Boolean,
    useEpisodeThumbnails: Boolean,
    continueWatchingCardStyle: ContinueWatchingCardStyle,
    continueWatchingCornerRadius: Dp,
    pendingRowFocusKey: State<String?>,
    pendingRowFocusIndex: State<Int?>,
    pendingRowFocusNonce: State<Int>,
    onPendingRowFocusCleared: () -> Unit,
    onActiveRowKeyChange: (String?) -> Unit,
    onActiveItemIndexChange: (Int) -> Unit,
    lastHeroNavigationAtMs: State<Long>,
    onLastHeroNavigationAtMsChange: (Long) -> Unit,
    onHeroFocusSettleDelayChange: (Long) -> Unit,
    lastFocusedContinueWatchingIndex: State<Int>,
    onLastFocusedContinueWatchingIndexChange: (Int) -> Unit,
    focusedCatalogSelection: State<FocusedCatalogSelection?>,
    onFocusedCatalogSelectionChange: (FocusedCatalogSelection?) -> Unit,
    focusedHeroMediaNonce: State<Int>,
    onFocusedHeroMediaNonceChange: (Int) -> Unit,
    onExpansionInteractionNonceChange: (Int) -> Unit,
    blockLeftOnFirstExpandedItem: Boolean = false,
    onUpFromFirstRow: (() -> Boolean)? = null,
    modifier: Modifier = Modifier
) {
    // Unwrap StableRef wrappers for internal use (not passed to child composables)
    val focusedItemByRowMap = focusedItemByRow.value
    val rowListStatesMap = rowListStates.value
    val loadMoreRequestedTotalsMap = loadMoreRequestedTotals.value

    val latestOnActiveRowKeyChange = rememberUpdatedState(onActiveRowKeyChange)
    val latestOnActiveItemIndexChange = rememberUpdatedState(onActiveItemIndexChange)

    val rowFocusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    val stableItemFocusRequestersByRow = remember { mutableMapOf<String, StableRef<MutableMap<Int, FocusRequester>>>() }

    val rowLanding = remember { RowLanding() }

    val density = LocalDensity.current
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    val verticalPrefetchImageLoader = context.imageLoader
    val latestCarouselRowsForImagePrefetch = rememberUpdatedState(carouselRows)

    LaunchedEffect(
        verticalPrefetchImageLoader,
        verticalRowListState,
        density,
        useLandscapePosters,
        alwaysShowLandscapeClearlogo,
        portraitCatalogCardWidth,
        portraitCatalogCardHeight,
        landscapeCatalogCardWidth,
        landscapeCatalogCardHeight
    ) {
        val prefetchAheadRows = 1
        val prefetchItemsPerRow = 1
        snapshotFlow {
            verticalRowListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
        }
            .distinctUntilChanged()
            .debounce(240L) // VERTICAL_PREFETCH_DEBOUNCE_MS
            .collect { lastVisibleRowIndex ->
                withContext(Dispatchers.IO) {
                    for (rowOffset in 1..prefetchAheadRows) {
                        val row = latestCarouselRowsForImagePrefetch.value.list
                            .getOrNull(lastVisibleRowIndex + rowOffset) ?: continue
                        for (i in 0 until minOf(prefetchItemsPerRow, row.items.list.size)) {
                            val item = row.items.list[i]
                            val url = item.imageUrl ?: continue
                            val rowLandscape = row.useLandscapePosters ?: useLandscapePosters
                            val metrics = item.catalogCardRequestMetrics(
                                useLandscapePosters = rowLandscape,
                                portraitCardWidth = portraitCatalogCardWidth,
                                portraitCardHeight = portraitCatalogCardHeight,
                                landscapeCardWidth = landscapeCatalogCardWidth,
                                landscapeCardHeight = landscapeCatalogCardHeight
                            )
                            val wPx = with(density) { metrics.width.roundToPx() }
                            val hPx = with(density) { metrics.height.roundToPx() }
                            if (wPx <= 0 || hPx <= 0) continue
                            val landscapeCustomPoster = rowLandscape && !alwaysShowLandscapeClearlogo &&
                                !item.metaPreview?.landscapePoster.isNullOrBlank()
                            val cacheKey = cardImageMemoryCacheKey(url, wPx, hPx, item.cardImageFallbackUrl(landscapeCustomPoster))
                            if (verticalPrefetchImageLoader.memoryCache?.get(cacheKey) != null) continue
                            verticalPrefetchImageLoader.enqueue(
                                ImageRequest.Builder(context)
                                    .data(url)
                                    .memoryCacheKey(cacheKey)
                                    .size(width = wPx, height = hPx)
                                    .scale(coil3.size.Scale.FILL)
                                    .build()
                            )
                        }
                    }
                }
            }
    }

    val latestOnRequestLazyCatalogLoad = rememberUpdatedState(onRequestLazyCatalogLoad)
    val latestCarouselRowsForLazy = rememberUpdatedState(carouselRows)
    LaunchedEffect(verticalRowListState) {
        val prefetchAheadForLazy = 2
        snapshotFlow {
            val info = verticalRowListState.layoutInfo
            val firstVisible = info.visibleItemsInfo.firstOrNull()?.index ?: -1
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            firstVisible to lastVisible
        }.collectLatest { (firstVisible, lastVisible) ->
            if (lastVisible < 0) return@collectLatest
            // Debounce: restarts on every new emission during rapid scroll.
            // Only fires when visible indices stabilize for 240ms.
            delay(240)
            val rows = latestCarouselRowsForLazy.value
            for (idx in firstVisible.coerceAtLeast(0)..(lastVisible + prefetchAheadForLazy)) {
                val row = rows.list.getOrNull(idx) ?: continue
                if (row.isLoading && row.items.list.firstOrNull()?.imageUrl.isPlaceholder()) {
                    val legacyKey = catalogRowLegacyKey(
                        row.addonId ?: continue,
                        row.apiType ?: continue,
                        row.catalogId ?: continue
                    )
                    latestOnRequestLazyCatalogLoad.value(legacyKey)
                }
            }
        }
    }

    val focusRestorerRequester = remember(activeRowKey) {
        {
            activeRowKey.value?.let { rowFocusRequesters[it] } ?: FocusRequester.Default
        }
    }

    val defaultBringIntoViewSpec = LocalBringIntoViewSpec.current

    // Only run the shared shimmer while a row on screen actually draws it.
    // Observing layoutInfo inside snapshotFlow (instead of derivedStateOf in composition)
    // avoids invalidating ModernHomeRowsList on every vertical scroll frame, and keeping a
    // permanent MutableFloatState sink avoids recomposing rows/cards when shimmer toggles.
    val needsPlaceholderShimmer = remember { mutableStateOf(false) }
    val sharedPlaceholderShimmerOffsetState = remember { mutableFloatStateOf(-1f) }
    LaunchedEffect(verticalRowListState) {
        snapshotFlow {
            val rows = latestCarouselRowsForLazy.value.list
            verticalRowListState.layoutInfo.visibleItemsInfo.any { visibleRow ->
                rows.getOrNull(visibleRow.index)?.showsPlaceholderShimmer() == true
            }
        }
            .distinctUntilChanged()
            .collect { needsPlaceholderShimmer.value = it }
    }
    SharedPlaceholderShimmerDriver(
        enabledState = needsPlaceholderShimmer,
        targetOffset = sharedPlaceholderShimmerOffsetState
    )
    val lastRapidNavRowKeyRef = remember { arrayOfNulls<String>(1) }
    val rowSizes by com.nuvio.tv.core.layout.RowSizes.state.collectAsState()
    val rowSelectors by com.nuvio.tv.core.layout.RowSelectors.state.collectAsState()
    val rowSizeKeyPrefix = LocalRowSizeKeyPrefix.current
    val rowFadeDistancePx = with(LocalDensity.current) { 160.dp.toPx() }
    val heroBandPx = with(LocalDensity.current) { heroBand.toPx() }
    val heroBandPaint = remember { androidx.compose.ui.graphics.Paint() }
    val screenHeightDp = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp

    CompositionLocalProvider(
        LocalBringIntoViewSpec provides verticalRowBringIntoViewSpec,
        LocalFastScrollActive provides isFastScrolling,
        LocalVerticalRowsScrolling provides isVerticalRowsScrollingState
    ) {
        LazyColumn(
            state = verticalRowListState,
            modifier = modifier
                .fillMaxWidth()
                .recompositionHighlighter()
                .layout { measurable, constraints ->
                    val heightPx = listHeight().roundToPx()
                    val placeable = measurable.measure(
                        constraints.copy(minHeight = heightPx, maxHeight = heightPx)
                    )
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                .padding(bottom = catalogBottomPadding)
                .clipToBounds()
                // The hero band is cross-faded, never wiped: below the band the rows are drawn
                // as they are; inside it they fade in as the hero fades out (same spring). A
                // moving cut line read as the hero sliding in from the top and tore rows apart.
                .drawWithContent {
                    // A large timeline row's title reaches a little into the band; that strip is
                    // empty in the hero.
                    val band = (heroBandPx - LARGE_TIMELINE_ROW_LIFT.toPx()).coerceAtLeast(0f)
                    val progress = expandProgress().coerceIn(0f, 1f)
                    clipRect(top = band) { this@drawWithContent.drawContent() }
                    if (progress > 0.001f && band > 0f) {
                        clipRect(bottom = band) {
                            drawIntoCanvas { canvas ->
                                heroBandPaint.alpha = progress
                                canvas.saveLayer(Rect(0f, 0f, size.width, band), heroBandPaint)
                                this@drawWithContent.drawContent()
                                canvas.restore()
                            }
                        }
                    }
                }
                .focusRequester(contentFocusRequester)
                .focusProperties {
                    onEnter = {
                        focusRestorerRequester().takeIf { it != FocusRequester.Default }?.requestFocus()
                    }
                }
                .onPreviewKeyEvent { event ->
                    val firstRowKey = carouselRows.list.firstOrNull()?.key
                    val lastRowKey = carouselRows.list.lastOrNull()?.key
                    if (event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionUp &&
                        onUpFromFirstRow != null &&
                        (activeRowKey.value ?: firstRowKey) == firstRowKey &&
                        onUpFromFirstRow()
                    ) return@onPreviewKeyEvent true
                    if (event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionUp &&
                        posterExpandEnabled &&
                        expandedCatalogFocusKey.value != null &&
                        activeRowKey.value == firstRowKey
                    ) return@onPreviewKeyEvent true
                    if (event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionDown &&
                        posterExpandEnabled &&
                        expandedCatalogFocusKey.value != null &&
                        activeRowKey.value == lastRowKey
                    ) return@onPreviewKeyEvent true
                    val blockKey = if (layoutDirection == LayoutDirection.Rtl)
                        Key.DirectionRight else Key.DirectionLeft
                    if (blockLeftOnFirstExpandedItem &&
                        event.type == KeyEventType.KeyDown &&
                        event.key == blockKey &&
                        posterExpandEnabled &&
                        expandedCatalogFocusKey.value != null &&
                        activeItemIndex.value == 0
                    ) return@onPreviewKeyEvent true
                    false
                }
                .dpadVerticalFastScroll(
                    scrollableState = verticalRowListState,
                    onFastScrollingChanged = onFastScrollingChanged,
                    shouldHaltForward = {
                        val info = verticalRowListState.layoutInfo
                        val lastIdx = carouselRows.list.size - 1
                        val lastVisible = info.visibleItemsInfo.lastOrNull { it.index == lastIdx }
                        lastIdx >= 0 && lastVisible != null &&
                            lastVisible.offset + lastVisible.size <= info.viewportEndOffset
                    },
                    resolveVerticalLanding = { sign ->
                        val layoutInfo = verticalRowListState.layoutInfo
                        val visibleItems = layoutInfo.visibleItemsInfo
                        val lastIdx = carouselRows.list.size - 1
                        val viewportEnd = layoutInfo.viewportEndOffset
                        val lastRowAtBottom = lastIdx >= 0 &&
                            visibleItems.lastOrNull { it.index == lastIdx }?.let {
                                it.offset + it.size <= viewportEnd
                            } == true
                        val upwardTopRow: LazyListItemInfo? = if (sign < 0) {
                            visibleItems.firstOrNull()?.takeIf {
                                it.offset > -it.size / 2
                            }
                        } else null
                        val targetRowIndex = when {
                            lastRowAtBottom -> lastIdx
                            upwardTopRow != null -> upwardTopRow.index
                            else ->
                                visibleItems.firstOrNull { it.offset >= 0 }?.index
                                    ?: visibleItems.firstOrNull()?.index
                                    ?: verticalRowListState.firstVisibleItemIndex
                        }
                        val targetRow = carouselRows.list.getOrNull(targetRowIndex)
                        if (targetRow == null) null
                        else {
                            val savedIdx = (rowLanding.landOn(targetRow.key) ?: focusedItemByRowMap[targetRow.key] ?: 0)
                                .coerceIn(0, (targetRow.items.list.size - 1).coerceAtLeast(0))
                            latestOnActiveRowKeyChange.value(targetRow.key)
                            latestOnActiveItemIndexChange.value(savedIdx)

                            val targetItemKey = targetRow.items.list.getOrNull(savedIdx)?.key
                                ?: "${targetRow.key}_$savedIdx"
                            targetItemKey
                        }
                    },
                ),
            contentPadding = PaddingValues(top = heroBand, bottom = rowsViewportHeight),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xl)
        ) {
            itemsIndexed(
                items = carouselRows.list,
                key = { index, row -> "${row.key}_$index" },
                contentType = { _, row ->
                    when {
                        row.key == MODERN_CONTINUE_WATCHING_ROW_KEY || row.key == MODERN_UPCOMING_ROW_KEY -> "modern_cw_row"
                        row.items.list.firstOrNull()?.payload is ModernPayload.CollectionFolder -> "modern_collection_row"
                        else -> "modern_catalog_row"
                    }
                }
            ) { _, row ->
                val stableOnContinueWatchingOptions = remember(onContinueWatchingOptions) {
                    { item: ContinueWatchingItem -> onContinueWatchingOptions(item) }
                }
                val stableOnRowItemFocused = remember {
                    { rowKey: String, index: Int, isContinueWatchingRow: Boolean ->
                        val rowBecameActive = activeRowKey.value != rowKey
                        val itemChanged = activeItemIndex.value != index
                        
                        if (rowBecameActive || itemChanged) {
                            val now = System.currentTimeMillis()
                            val prevNavAtMs = lastHeroNavigationAtMs.value
                            val timeSinceLastHeroNav = now - prevNavAtMs
                            val isSameRowRapid = prevNavAtMs != 0L &&
                                timeSinceLastHeroNav in 1..300L &&
                                lastRapidNavRowKeyRef[0] == rowKey
                            lastRapidNavRowKeyRef[0] = rowKey
                            onHeroFocusSettleDelayChange(
                                if (prevNavAtMs != 0L &&
                                    timeSinceLastHeroNav in 1 until 130L // MODERN_HERO_RAPID_NAV_THRESHOLD_MS
                                ) 400L // MODERN_HERO_RAPID_NAV_SETTLE_MS
                                else 450L // MODERN_HERO_FOCUS_DEBOUNCE_MS
                            )
                            onLastHeroNavigationAtMsChange(now)
                            onRapidHorizontalNavChange(isSameRowRapid)
                            onActiveRowKeyChange(rowKey)
                            onActiveItemIndexChange(index)
                        }

                        // Always keep the focusedItemByRow map in sync for ALL rows
                        if (focusedItemByRowMap[rowKey] != index) {
                            focusedItemByRowMap[rowKey] = index
                        }

                        if (isContinueWatchingRow) {
                            if (lastFocusedContinueWatchingIndex.value != index) {
                                onLastFocusedContinueWatchingIndexChange(index)
                            }
                            if (focusedCatalogSelection.value != null) {
                                onFocusedCatalogSelectionChange(null)
                            }
                        }
                        onRowItemFocusedInternal(rowKey, index, isContinueWatchingRow)
                    }
                }
                val isActiveRowLambda = remember(row.key) {
                    { row.key == activeRowKey.value }
                }
                val stableOnCatalogSelectionFocused = remember {
                    { selection: FocusedCatalogSelection ->
                        val isCollectionFolder = selection.payload is ModernPayload.CollectionFolder
                        if (focusedCatalogSelection.value != selection || isCollectionFolder) {
                            onFocusedCatalogSelectionChange(selection)
                            if (isCollectionFolder) {
                                onFocusedHeroMediaNonceChange(focusedHeroMediaNonce.value + 1)
                            }
                        }
                    }
                }
                // Small / medium / large, picked from the row's long-press menu.
                val rowSize = row.previewSize ?: rowSizes[rowSizeKeyPrefix + row.key]
                val rowSizeScale = rowSize?.scale ?: 1f
                // Portrait cards are the tallest: large ones grow only as far as the screen has room
                // under them, a timeline's line and years included.
                val isLargeTimeline = row.isLargePortraitTimeline(rowSize, useLandscapePosters)
                val portraitSizeScale = if (rowSizeScale > 1f) {
                    val below = if (isLargeTimeline) {
                        TIMELINE_COMPACT_STRIP_HEIGHT + LARGE_TIMELINE_BOTTOM_MARGIN - LARGE_TIMELINE_ROW_LIFT
                    } else {
                        LARGE_ROW_BOTTOM_MARGIN
                    }
                    val room = screenHeightDp - heroBand - MODERN_ROW_HEADER_FOCUS_INSET - below
                    minOf(rowSizeScale, room / portraitCatalogCardHeight).coerceAtLeast(1f)
                } else {
                    rowSizeScale
                }
                val isExpandRow = row.decoration == com.nuvio.tv.domain.model.HomeRowDecoration.EXPAND
                val expandCardHeight = screenHeightDp * EXPAND_ROW_CARD_HEIGHT_FRACTION
                val cardExpansion = homeCardExpansion(
                    decoration = row.decoration,
                    isLandscape = row.useLandscapePosters ?: useLandscapePosters,
                    expandEnabled = posterExpandEnabled,
                    trailerEnabled = effectiveAutoplayEnabled,
                    rowStyleTrailersEnabled = rowStyleTrailersEnabled,
                    trailerTarget = trailerPlaybackTarget
                )
                val isSpotlightRow = row.decoration == com.nuvio.tv.domain.model.HomeRowDecoration.SPOTLIGHT
                val spotlightCardHeight = screenHeightDp * SPOTLIGHT_ROW_CARD_HEIGHT_FRACTION
                val rowBottomPx = remember { mutableFloatStateOf(Float.MAX_VALUE) }
                Box(
                    modifier = Modifier
                        .onPlaced { rowBottomPx.floatValue = it.positionInParent().y + it.size.height }
                        .graphicsLayer {
                            val progress = expandProgress()
                            val visible = ((rowBottomPx.floatValue - heroBandPx) / rowFadeDistancePx).coerceIn(0f, 1f)
                            alpha = visible * visible + (1f - visible * visible) * progress
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                        }
                ) {
                    ModernRowSection(
                        row = row,
                        isActiveRow = isActiveRowLambda,
                        rowFocusRequester = rowFocusRequesters.getOrPut(row.key) { FocusRequester() },
                        rowTitleBottom = 14.dp, // rowTitleBottom
                        defaultBringIntoViewSpec = defaultBringIntoViewSpec,
                        focusStateCatalogRowScrollIndex = focusState.catalogRowScrollStates[row.key] ?: 0,
                        focusStateCatalogRowScrollAnchor = focusState.catalogRowScrollAnchors[row.key],
                        focusedItemByRow = focusedItemByRow,
                        rowListStates = rowListStates,
                        loadMoreRequestedTotals = loadMoreRequestedTotals,
                        pendingRowFocusKey = pendingRowFocusKey,
                        pendingRowFocusIndex = pendingRowFocusIndex,
                        pendingRowFocusNonce = pendingRowFocusNonce,
                        onPendingRowFocusCleared = onPendingRowFocusCleared,
                        onRowItemFocused = stableOnRowItemFocused,
                        // Spotlight cards use the landscape treatment (art + logo + genres), cut to 4:5.
                        useLandscapePosters = when {
                            isExpandRow -> false
                            isSpotlightRow -> true
                            else -> row.useLandscapePosters ?: useLandscapePosters
                        },
                        alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo,
                        showLabels = showLabels,
                        posterCardCornerRadius = posterCardCornerRadius,
                        focusedPosterBackdropTrailerMuted = focusedPosterBackdropTrailerMuted,
                        // Expanding-poster rows always widen; their trailer plays in the card. Spotlight
                        // cards play it inside the card too (both only with rowStyleTrailersEnabled); their "expanded" width is their own, so they
                        // do not grow.
                        effectiveExpandEnabled = cardExpansion.isActive,
                        effectiveAutoplayEnabled = if (isExpandRow || isSpotlightRow) rowStyleTrailersEnabled else effectiveAutoplayEnabled,
                        trailerPlaybackTarget = if (cardExpansion.trailerInCard) {
                            FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD
                        } else {
                            FocusedPosterTrailerPlaybackTarget.HERO_MEDIA
                        },
                        expandedCatalogFocusKey = expandedCatalogFocusKey,
                        expandedTrailerPreviewUrl = expandedTrailerPreviewUrl,
                        expandedTrailerPreviewAudioUrl = expandedTrailerPreviewAudioUrl,
                        portraitCatalogCardWidth = if (isExpandRow) {
                            expandCardHeight * EXPAND_ROW_POSTER_ASPECT
                        } else {
                            portraitCatalogCardWidth * portraitSizeScale
                        },
                        portraitCatalogCardHeight = if (isExpandRow) expandCardHeight else portraitCatalogCardHeight * portraitSizeScale,
                        compactTimeline = isLargeTimeline,
                        pinnedFrame = row.selectorIn(rowSelectors, rowSizeKeyPrefix) ==
                            com.nuvio.tv.core.layout.RowSelector.PINNED,
                        landscapeCatalogCardWidth = if (isSpotlightRow) spotlightCardHeight * SPOTLIGHT_CARD_ASPECT else landscapeCatalogCardWidth * rowSizeScale,
                        landscapeCatalogCardHeight = if (isSpotlightRow) spotlightCardHeight else landscapeCatalogCardHeight * rowSizeScale,
                        continueWatchingCardWidth = continueWatchingCardWidth * rowSizeScale,
                        continueWatchingCardHeight = continueWatchingCardHeight * rowSizeScale,
                        blurUnwatchedEpisodes = blurUnwatchedEpisodes,
                        useEpisodeThumbnails = useEpisodeThumbnails,
                        continueWatchingCardStyle = continueWatchingCardStyle,
                        continueWatchingCornerRadius = continueWatchingCornerRadius,
                        onContinueWatchingClick = onContinueWatchingClick,
                        onContinueWatchingOptions = stableOnContinueWatchingOptions,
                        isCatalogItemWatched = isCatalogItemWatched,
                        onCatalogItemLongPress = onCatalogItemLongPress,
                        onCatalogRowLongPress = onCatalogRowLongPress,
                        onItemFocus = onItemFocus,
                        onPreloadAdjacentItem = onPreloadAdjacentItem,
                        enrichedCardArtStore = enrichedCardArtStore,
                        targetFocusStore = targetFocusStore,
                        onCatalogSelectionFocused = stableOnCatalogSelectionFocused,
                        onNavigateToDetail = onNavigateToDetail,
                        onNavigateToFolderDetail = onNavigateToFolderDetail,
                        onLoadMoreCatalog = onLoadMoreCatalog,
                        onBackdropInteraction = onBackdropInteraction,
                        onExpandedCatalogFocusKeyChange = onExpandedCatalogFocusKeyChange,
                        // No title behind it: drop the selection (no expansion, no trailer).
                        onShowAllFocused = {
                            onShowAllFocused()
                            onFocusedCatalogSelectionChange(null)
                            onExpandedCatalogFocusKeyChange(null)
                        },
                        sharedPlaceholderShimmerOffsetState = sharedPlaceholderShimmerOffsetState,
                        isVerticalRowsScrollingState = isVerticalRowsScrollingState,
                        rowLanding = rowLanding,
                        itemFocusRequesters = stableItemFocusRequestersByRow.getOrPut(row.key) {
                            StableRef(mutableMapOf())
                        }
                    )
                }
            }
        }
    }
}

/** The row's selector: the one being tried, else the one saved for its style, else the style's own. */
private fun HeroCarouselRow.selectorIn(
    saved: Map<String, com.nuvio.tv.core.layout.RowSelector>,
    keyPrefix: String
): com.nuvio.tv.core.layout.RowSelector = when {
    // "Default" has no settings of its own.
    !styled -> com.nuvio.tv.core.layout.RowSelector.MOVING
    else -> previewSelector
        ?: saved[com.nuvio.tv.core.layout.RowSelectors.key(keyPrefix + key, decoration)]
        ?: com.nuvio.tv.core.layout.RowSelector.defaultFor(decoration)
}

/** A timeline row of portrait cards set to large: it is drawn tighter and sits a little higher. */
internal fun HeroCarouselRow.isLargePortraitTimeline(
    size: com.nuvio.tv.core.layout.RowSize?,
    defaultLandscape: Boolean
): Boolean = decoration == com.nuvio.tv.domain.model.HomeRowDecoration.TIMELINE &&
    size == com.nuvio.tv.core.layout.RowSize.LARGE &&
    !(useLandscapePosters ?: defaultLandscape)
