@file:OptIn(ExperimentalFoundationApi::class, kotlinx.coroutines.FlowPreview::class)

package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.ui.theme.UiEffects
import com.nuvio.tv.domain.model.HomeRowDecoration
import com.nuvio.tv.domain.model.RankFormat
import com.nuvio.tv.ui.theme.NuvioTheme

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.constrain
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.tv.material3.Border
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Glow
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.Image
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.imageLoader
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import coil3.request.crossfade
import coil3.request.transformations
import com.nuvio.tv.core.image.collectionCover
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.FocusedPosterTrailerPlaybackTarget
import com.nuvio.tv.domain.model.CardDepthSurface
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.domain.model.PLACEHOLDER_IMAGE_URL
import com.nuvio.tv.domain.model.isPlaceholder
import com.nuvio.tv.ui.components.spotlightLogoShade
import com.nuvio.tv.ui.components.CardNetworkLogo
import com.nuvio.tv.ui.components.ContinueWatchingCard
import com.nuvio.tv.ui.components.continueWatchingArtworkWidth
import com.nuvio.tv.ui.components.continueWatchingImageCacheKey
import com.nuvio.tv.ui.components.posterTitleStyle
import com.nuvio.tv.ui.components.continueWatchingImageModel
import com.nuvio.tv.ui.components.continueWatchingShouldBlur
import com.nuvio.tv.ui.components.continueWatchingUsesEpisodeThumbnails
import com.nuvio.tv.ui.components.LocalCardDepthStyle
import com.nuvio.tv.ui.components.MonochromePosterPlaceholder
import com.nuvio.tv.ui.components.TrailerPlayer
import com.nuvio.tv.ui.components.LibraryMarker
import com.nuvio.tv.ui.components.LocalLibraryMembershipLookup
import com.nuvio.tv.ui.components.WatchedMarker
import com.nuvio.tv.ui.components.placeholderCardShimmer
import com.nuvio.tv.ui.components.nuvioCardDepth
import com.nuvio.tv.ui.components.LightweightBoxCard
import com.nuvio.tv.ui.components.rememberArtworkBackedFocusGlow
import com.nuvio.tv.ui.components.rememberPlaceholderShimmerOffsetState
import com.nuvio.tv.LocalSidebarExpanded
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.nuvio.tv.ui.util.recompositionHighlighter
import com.nuvio.tv.ui.util.StableRef
import com.nuvio.tv.ui.util.asStable
import com.nuvio.tv.ui.util.contentTextDirection
import com.nuvio.tv.ui.util.rememberLongPressKeyTracker
import com.nuvio.tv.ui.util.shortGenres
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.debounce

private const val MODERN_HORIZONTAL_FOCUS_DEBOUNCE_MS = 140L
private const val POSTER_PREFETCH_DISTANCE = 1
private const val NESTED_PREFETCH_COUNT = 2

internal val LocalVerticalRowsScrolling = compositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/**
 * True while the user is actively "fast-scrolling" — i.e. holding DPAD_LEFT/RIGHT or
 * DPAD_UP/DOWN and the LazyColumn-level key handler has taken over to drag the list
 * programmatically instead of letting [androidx.compose.ui.focus.FocusManager.moveFocus]
 * pull focus card-by-card. Cards use this to suppress their focus chrome (border / glow /
 * GIF) during the drag; the chrome snaps back onto whichever card focus lands on when
 * the user releases the key. Defaults to `false`, so any card used outside a modern
 * home row keeps its normal focus visuals.
 */
internal val LocalFastScrollActive = compositionLocalOf<State<Boolean>> { mutableStateOf(false) }

/** Set by a collection page: its rows keep card sizes apart from the same catalog's row on home. */
internal val LocalRowSizeKeyPrefix = androidx.compose.runtime.staticCompositionLocalOf { "" }

/** Opens the row style menu of a collection's row (row key); provided by ModernHomeContent. */
internal val LocalRowStyleRequest =
    androidx.compose.runtime.staticCompositionLocalOf<(String) -> Unit> { {} }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ModernContinueWatchingRowItem(
    payload: ModernPayload.ContinueWatching,
    rowKey: String,
    itemIndex: Int,
    requester: FocusRequester,
    targetFocusStore: TargetFocusStore,
    cardWidth: Dp,
    imageHeight: Dp,
    blurUnwatchedEpisodes: Boolean,
    useEpisodeThumbnails: Boolean,
    continueWatchingCardStyle: ContinueWatchingCardStyle,
    continueWatchingCornerRadius: Dp,
    onFocused: () -> Unit,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onShowOptions: (ContinueWatchingItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val item = payload.item
    val onClick = remember(item) { { onContinueWatchingClick(item) } }
    val onLongPress = remember(item) { { onShowOptions(item) } }
    var isCardFocused by remember { mutableStateOf(false) }
    val isCardFocusedRef = remember { booleanArrayOf(false) }
    val latestOnFocused = rememberUpdatedState(onFocused)

    FocusTargetClaimEffect(
        store = targetFocusStore,
        rowKey = rowKey,
        index = itemIndex,
        requester = requester,
        isCardFocusedRef = isCardFocusedRef
    )

    if (isCardFocused) {
        val artwork = when (item) {
            is ContinueWatchingItem.InProgress -> item.originalPoster ?: item.progress.poster ?: item.progress.backdrop
            is ContinueWatchingItem.NextUp -> item.originalPoster ?: item.info.poster ?: item.info.backdrop
        }
        val logo = when (item) {
            is ContinueWatchingItem.InProgress -> item.progress.logo
            is ContinueWatchingItem.NextUp -> item.info.logo
        }
        com.nuvio.tv.ui.theme.PosterAccentEffect(imageUrl = artwork, settleMillis = 0L, logoUrl = logo)
    }
    ContinueWatchingCard(
        item = item,
        onClick = onClick,
        onLongPress = onLongPress,
        cardWidth = cardWidth,
        imageHeight = imageHeight,
        blurUnwatchedEpisodes = blurUnwatchedEpisodes,
        useEpisodeThumbnails = useEpisodeThumbnails,
        cardStyle = continueWatchingCardStyle,
        cornerRadius = continueWatchingCornerRadius,
        isFocused = isCardFocused,
        modifier = modifier
            .focusRequester(requester)
            .onFocusChanged {
                isCardFocusedRef[0] = it.isFocused
                isCardFocused = it.isFocused
                if (it.isFocused) {
                    latestOnFocused.value()
                }
            }
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ModernCatalogRowItem(
    item: ModernCarouselItem,
    payload: ModernPayload,
    rowKey: String,
    itemIndex: Int,
    requester: FocusRequester,
    targetFocusStore: TargetFocusStore,
    useLandscapePosters: Boolean,
    alwaysShowLandscapeClearlogo: Boolean = false,
    showLabels: Boolean,
    placeholderShimmerOffsetState: State<Float>?,
    posterCardCornerRadius: Dp,
    portraitCatalogCardWidth: Dp,
    portraitCatalogCardHeight: Dp,
    landscapeCatalogCardWidth: Dp,
    landscapeCatalogCardHeight: Dp,
    focusedPosterBackdropTrailerMuted: Boolean,
    effectiveExpandEnabled: Boolean,
    effectiveAutoplayEnabled: Boolean,
    trailerPlaybackTarget: FocusedPosterTrailerPlaybackTarget,
    isBackdropExpanded: () -> Boolean,
    expandedTrailerPreviewUrl: () -> String?,
    expandedTrailerPreviewAudioUrl: () -> String?,
    isCatalogItemWatched: (MetaPreview) -> Boolean,
    onFocused: () -> Unit,
    onItemFocus: (MetaPreview) -> Unit,
    onPreloadAdjacentItem: () -> Unit,
    onCatalogSelectionFocused: (FocusedCatalogSelection) -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit,
    onNavigateToFolderDetail: (String, String) -> Unit,
    onLongPress: () -> Unit,
    onBackdropInteraction: () -> Unit,
    onExpandedCatalogFocusKeyChange: (String?) -> Unit,
    enrichedCardArtStore: EnrichedCardArtStore,
    modifier: Modifier = Modifier,
    /** Titled strip: genres line under the logo, inside the card. */
    stripCaption: Boolean = false,
    /** Expanding-poster rows: the trailer waits for the "Trailer Delay" setting. */
    delayTrailerStart: Boolean = false,
    /** Expanding-poster rows: the card that has focus, or would get it. It is always wide. */
    isRowLead: Boolean = false,
    /** Fetches the logo and facts of a lead card that is wide before it was ever focused. */
    onPreloadLead: (MetaPreview) -> Unit = {},
    /** Spotlight rows: a year and IMDb line under the genres. */
    captionFacts: Boolean = false,
    /** The row draws one fixed focus frame; the card draws none of its own. */
    rowDrawsFrame: Boolean = false,
    /** Ranking rows with the corner format: the card's place, written in its corner. */
    cornerRank: Int? = null
) {
    val focusKey = when (payload) {
        is ModernPayload.Catalog -> payload.focusKey
        is ModernPayload.CollectionFolder -> payload.focusKey
        is ModernPayload.ContinueWatching -> error("Unsupported payload for ModernCatalogRowItem")
    }

    val metaPreview = item.metaPreview
    val isWatched = metaPreview?.let { isCatalogItemWatched(it) } ?: false
    val libraryMembershipLookup = LocalLibraryMembershipLookup.current.value
    val isInLibrary = metaPreview?.let { libraryMembershipLookup.contains(it.id, it.apiType) } ?: false
    val catalogItemId = (payload as? ModernPayload.Catalog)?.itemId
    val enrichedArtState = if (catalogItemId != null) {
        val state = remember(enrichedCardArtStore, catalogItemId) {
            mutableStateOf(enrichedCardArtStore.currentArt(catalogItemId))
        }
        DisposableEffect(enrichedCardArtStore, catalogItemId) {
            enrichedCardArtStore.register(catalogItemId, state)
            onDispose { enrichedCardArtStore.unregister(catalogItemId, state) }
        }
        state
    } else {
        null
    }
    val enrichedArt = enrichedArtState?.value
    val enrichedLogoUrl = enrichedArt?.logo
    val enrichedBackdropUrl = enrichedArt?.backdropUrl

    val isCardFocusedRef = remember { booleanArrayOf(false) }
    val isCardFocusedState = remember { mutableStateOf(false) }
    val focusJobRef = remember { arrayOfNulls<Job>(1) }
    val cardCoroutineScope = rememberCoroutineScope()
    val latestItem = rememberUpdatedState(item)
    val latestPayload = rememberUpdatedState(payload)
    val latestFocusKey = rememberUpdatedState(focusKey)
    val latestOnFocused = rememberUpdatedState(onFocused)
    val latestOnItemFocus = rememberUpdatedState(onItemFocus)
    val latestOnPreloadAdjacentItem = rememberUpdatedState(onPreloadAdjacentItem)
    val latestOnCatalogSelectionFocused = rememberUpdatedState(onCatalogSelectionFocused)

    val scheduleSettledFocus = remember(cardCoroutineScope) {
        {
            focusJobRef[0]?.cancel()
            focusJobRef[0] = cardCoroutineScope.launch {
                delay(MODERN_HORIZONTAL_FOCUS_DEBOUNCE_MS)
                if (!isCardFocusedRef[0]) return@launch
                latestItem.value.metaPreview?.let { latestOnItemFocus.value(it) }
                latestOnPreloadAdjacentItem.value()
                when (val currentPayload = latestPayload.value) {
                    is ModernPayload.Catalog -> {
                        if (!currentPayload.itemId.startsWith("__placeholder_")) {
                            latestOnCatalogSelectionFocused.value(
                                FocusedCatalogSelection(
                                    focusKey = latestFocusKey.value,
                                    payload = currentPayload
                                )
                            )
                        }
                    }
                    is ModernPayload.CollectionFolder -> {
                        latestOnCatalogSelectionFocused.value(
                            FocusedCatalogSelection(
                                focusKey = latestFocusKey.value,
                                payload = currentPayload
                            )
                        )
                    }
                    is ModernPayload.ContinueWatching -> Unit
                }
            }
        }
    }

    // Re-fire settled-focus callbacks when the focused slot swaps in place
    // (e.g. a pinned loading placeholder replaced by real catalog data).
    LaunchedEffect(focusKey) {
        if (isCardFocusedRef[0]) {
            latestOnFocused.value()
            scheduleSettledFocus()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            focusJobRef[0]?.cancel()
            focusJobRef[0] = null
        }
    }

    FocusTargetClaimEffect(
        store = targetFocusStore,
        rowKey = rowKey,
        index = itemIndex,
        requester = requester,
        isCardFocusedRef = isCardFocusedRef
    )

    // Expansion is armed from a parent-level focusKey timer that can outlive real
    // card focus (e.g. user moves left into the sidebar or onto a placeholder row).
    // Checking isBackdropExpanded() first short-circuits non-candidate cards so
    // ordinary focus moves still do not subscribe to or recompose on isCardFocusedState (#2815).
    // In an expanding-poster row the lead card is always wide, with or without focus.
    val wideExpandRowKey = LocalWideExpandRowKey.current
    val inWideExpandRow = delayTrailerStart && wideExpandRowKey.value == rowKey
    val alwaysWideLead = delayTrailerStart && payload is ModernPayload.Catalog
    val effectiveBackdropExpanded = if (alwaysWideLead) {
        isRowLead
    } else if (effectiveExpandEnabled) {
        val state = remember(isBackdropExpanded, inWideExpandRow) {
            derivedStateOf { (inWideExpandRow || isBackdropExpanded()) && isCardFocusedState.value }
        }
        state.value
    } else {
        false
    }

    val expandedCardTrailerArmed =
        effectiveAutoplayEnabled &&
            trailerPlaybackTarget == FocusedPosterTrailerPlaybackTarget.EXPANDED_CARD &&
            effectiveBackdropExpanded &&
            (!alwaysWideLead || isCardFocusedState.value) &&
            !LocalSidebarExpanded.current &&
            !com.nuvio.tv.ui.components.OpenWindows.anyOpen
    if (alwaysWideLead) {
        // A refresh can move the focused card without a focus event: the lead moves with it.
        LaunchedEffect(itemIndex) {
            if (isCardFocusedRef[0]) latestOnFocused.value()
        }
        val latestOnPreloadLead = rememberUpdatedState(onPreloadLead)
        LaunchedEffect(isRowLead, catalogItemId) {
            if (!isRowLead || catalogItemId?.startsWith("__placeholder_") != false) return@LaunchedEffect
            // Tried again a few times: requests are refused right after start, and another card's
            // preload can replace this one.
            repeat(LEAD_PRELOAD_ATTEMPTS) { attempt ->
                delay(LEAD_PRELOAD_DELAY_MS * (attempt + 1))
                if (isCardFocusedRef[0] || enrichedArtState?.value?.logo != null) return@LaunchedEffect
                latestItem.value.metaPreview?.let { latestOnPreloadLead.value(it) }
            }
        }
    }
    val cardTrailerFocusKey = LocalCardTrailerFocusKey.current
    val playTrailerInExpandedCard = if (delayTrailerStart) {
        val trailerDelayMs = LocalExpandRowTrailerDelayMs.current
        var trailerDelayDone by remember { mutableStateOf(false) }
        LaunchedEffect(expandedCardTrailerArmed, trailerDelayMs) {
            trailerDelayDone = false
            if (expandedCardTrailerArmed) {
                delay(trailerDelayMs.coerceAtLeast(0L))
                trailerDelayDone = true
            }
        }
        expandedCardTrailerArmed && trailerDelayDone
    } else {
        expandedCardTrailerArmed &&
            cardTrailerFocusKey.value == (payload as? ModernPayload.Catalog)?.focusKey
    }
    val trailerPreviewUrl = if (playTrailerInExpandedCard) {
        expandedTrailerPreviewUrl()
    } else {
        null
    }
    val trailerPreviewAudioUrl = if (playTrailerInExpandedCard) {
        expandedTrailerPreviewAudioUrl()
    } else {
        null
    }
    val cardMetrics = remember(
        item,
        useLandscapePosters,
        portraitCatalogCardWidth,
        portraitCatalogCardHeight,
        landscapeCatalogCardWidth,
        landscapeCatalogCardHeight
    ) {
        item.catalogCardMetrics(
            useLandscapePosters = useLandscapePosters,
            portraitCardWidth = portraitCatalogCardWidth,
            portraitCardHeight = portraitCatalogCardHeight,
            landscapeCardWidth = landscapeCatalogCardWidth,
            landscapeCardHeight = landscapeCatalogCardHeight
        )
    }

    ModernCarouselCard(
        item = item,
        useLandscapeOverlayTreatment = useLandscapePosters,
        alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo,
        showLabels = showLabels,
        placeholderShimmerOffsetState = placeholderShimmerOffsetState,
        cardCornerRadius = posterCardCornerRadius,
        cardWidth = cardMetrics.width,
        cardHeight = cardMetrics.height,
        modifier = modifier,
        stripCaption = stripCaption,
        captionFacts = captionFacts,
        rowDrawsFrame = rowDrawsFrame,
        cornerRank = cornerRank,
        expandRowCaption = delayTrailerStart,
        startWide = alwaysWideLead,
        prefetchWideArt = inWideExpandRow,
        focusedPosterBackdropExpandEnabled = effectiveExpandEnabled,
        isBackdropExpanded = effectiveBackdropExpanded,
        playTrailerInExpandedCard = playTrailerInExpandedCard,
        focusedPosterBackdropTrailerMuted = focusedPosterBackdropTrailerMuted,
        trailerPreviewUrl = trailerPreviewUrl,
        trailerPreviewAudioUrl = trailerPreviewAudioUrl,
        isWatched = isWatched,
        isInLibrary = isInLibrary,
        enrichedLogoUrl = enrichedLogoUrl,
        enrichedBackdropUrl = enrichedBackdropUrl,
        networkLogo = enrichedArt?.networkLogo ?: metaPreview?.networkLogo,
        networkLogoIsIcon = if (enrichedArt?.networkLogo != null) {
            enrichedArt.networkLogoIsIcon
        } else {
            metaPreview?.networkLogoIsIcon == true
        },
        focusRequester = requester,
        onFocused = remember(scheduleSettledFocus) {
            {
                latestOnFocused.value()
                scheduleSettledFocus()
            }
        },
        onFocusStateChanged = remember {
            { focused: Boolean ->
                isCardFocusedRef[0] = focused
                isCardFocusedState.value = focused
                if (!focused) {
                    focusJobRef[0]?.cancel()
                    focusJobRef[0] = null
                }
            }
        },
        onClick = {
            onFocused()
            item.metaPreview?.let { onItemFocus(it) }
            when (payload) {
                is ModernPayload.Catalog -> {
                    if (!payload.itemId.startsWith("__placeholder_")) {
                        onNavigateToDetail(
                            payload.itemId,
                            payload.itemType,
                            payload.addonBaseUrl
                        )
                    }
                }
                is ModernPayload.CollectionFolder -> {
                    onNavigateToFolderDetail(
                        payload.collectionId,
                        payload.folderId
                    )
                }
                is ModernPayload.ContinueWatching -> Unit
            }
        },
        onLongPress = onLongPress,
        onBackdropInteraction = onBackdropInteraction,
        onTrailerEnded = {
            cardTrailerFocusKey.value = null
            // A poster that widened stays wide; its trailer only stops.
            if (delayTrailerStart || useLandscapePosters) onExpandedCatalogFocusKeyChange(null)
        }
    )
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ModernRowSection(
    row: HeroCarouselRow,
    isActiveRow: () -> Boolean,
    rowFocusRequester: FocusRequester,
    isVerticalRowsScrollingState: State<Boolean>,
    rowTitleBottom: Dp,
    defaultBringIntoViewSpec: BringIntoViewSpec,
    focusStateCatalogRowScrollIndex: Int,
    focusStateCatalogRowScrollAnchor: RowScrollAnchor?,
    focusedItemByRow: StableRef<MutableMap<String, Int>>,
    rowListStates: StableRef<MutableMap<String, LazyListState>>,
    loadMoreRequestedTotals: StableRef<MutableMap<String, Int>>,
    pendingRowFocusKey: State<String?>,
    pendingRowFocusIndex: State<Int?>,
    pendingRowFocusNonce: State<Int>,
    onPendingRowFocusCleared: () -> Unit,
    onRowItemFocused: (String, Int, Boolean) -> Unit,
    useLandscapePosters: Boolean,
    alwaysShowLandscapeClearlogo: Boolean = false,
    showLabels: Boolean,
    posterCardCornerRadius: Dp,
    focusedPosterBackdropTrailerMuted: Boolean,
    effectiveExpandEnabled: Boolean,
    effectiveAutoplayEnabled: Boolean,
    trailerPlaybackTarget: FocusedPosterTrailerPlaybackTarget,
    expandedCatalogFocusKey: State<String?>,
    expandedTrailerPreviewUrl: () -> String?,
    expandedTrailerPreviewAudioUrl: () -> String?,
    portraitCatalogCardWidth: Dp,
    portraitCatalogCardHeight: Dp,
    /** Large portrait timeline: the line and the years sit closer to the cards. */
    compactTimeline: Boolean = false,
    /** The focus frame stays at the row's start and the cards slide into it. */
    pinnedFrame: Boolean = false,
    landscapeCatalogCardWidth: Dp,
    landscapeCatalogCardHeight: Dp,
    continueWatchingCardWidth: Dp,
    continueWatchingCardHeight: Dp,
    blurUnwatchedEpisodes: Boolean,
    useEpisodeThumbnails: Boolean,
    continueWatchingCardStyle: ContinueWatchingCardStyle,
    continueWatchingCornerRadius: Dp,
    onContinueWatchingClick: (ContinueWatchingItem) -> Unit,
    onContinueWatchingOptions: (ContinueWatchingItem) -> Unit,
    isCatalogItemWatched: (MetaPreview) -> Boolean,
    onCatalogItemLongPress: (MetaPreview, String) -> Unit,
    onCatalogRowLongPress: (String) -> Unit = {},
    onItemFocus: (MetaPreview) -> Unit,
    onPreloadAdjacentItem: (MetaPreview) -> Unit,
    enrichedCardArtStore: EnrichedCardArtStore,
    targetFocusStore: TargetFocusStore,
    onCatalogSelectionFocused: (FocusedCatalogSelection) -> Unit,
    onNavigateToDetail: (String, String, String) -> Unit,
    onNavigateToFolderDetail: (String, String) -> Unit,
    onLoadMoreCatalog: (String, String, String) -> Unit,
    onBackdropInteraction: () -> Unit,
    onExpandedCatalogFocusKeyChange: (String?) -> Unit,
    sharedPlaceholderShimmerOffsetState: State<Float>?,
    itemFocusRequesters: StableRef<MutableMap<Int, FocusRequester>> = StableRef(mutableMapOf()),
    rowLanding: RowLanding,
    /** The row's "Show all" card took focus: it is no title, so the hero must let go of the last one. */
    onShowAllFocused: () -> Unit = {}
) {
    // Unwrap StableRef wrappers
    @Suppress("NAME_SHADOWING") val focusedItemByRow = focusedItemByRow.value
    @Suppress("NAME_SHADOWING") val rowListStates = rowListStates.value
    @Suppress("NAME_SHADOWING") val loadMoreRequestedTotals = loadMoreRequestedTotals.value
    @Suppress("NAME_SHADOWING") val itemFocusRequesters = itemFocusRequesters.value
    val rowKey = row.key

    // Blocks vertical focus exit during placeholder→data transition.
    val blockingFocusExit = remember { mutableStateOf(false) }

    // Item keys carry item identity, which the placeholder the ring sits on loses when real data
    // arrives: its key changes and Compose tears the focused node down. Lend that one card a
    // positional key for as long as the ring can be on it, so the node is reused instead.
    //
    // Armed from the item id, not a loading flag: a lazily loaded catalog composes its row
    // before loading starts and would never see the flag go up.
    val firstCardKey = remember(rowKey) { "${rowKey}__first" }
    val firstIsPlaceholder = (row.items.list.firstOrNull()?.payload as? ModernPayload.Catalog)
        ?.itemId?.startsWith("__placeholder_") == true
    val pinFirstCard = remember(rowKey) { mutableStateOf(firstIsPlaceholder) }
    val pinSpent = remember(rowKey) { mutableStateOf(false) }
    // Lent to the card, not the slot: slot 0 would hand the key to whatever lands there.
    val pinnedItemKey = remember(rowKey) { mutableStateOf<String?>(null) }
    if (firstIsPlaceholder && !pinSpent.value) pinFirstCard.value = true
    // Released once the ring has left the row: swapping the node earlier is visible for nothing.
    // Release inactive rows synchronously without subscribing to activeRowKey so card 0 composes
    // directly under item.key; observe via snapshotFlow only while this row is active.
    if (pinFirstCard.value && !firstIsPlaceholder && Snapshot.withoutReadObservation { !isActiveRow() }) {
        pinFirstCard.value = false
        pinnedItemKey.value = null
        pinSpent.value = true
    }
    if (pinFirstCard.value && !firstIsPlaceholder && pinnedItemKey.value == null) {
        pinnedItemKey.value = row.items.list.firstOrNull()?.key
    }
    if (pinFirstCard.value && !firstIsPlaceholder) {
        LaunchedEffect(rowKey, isActiveRow) {
            snapshotFlow { isActiveRow() }
                .collect { active ->
                    if (!active) {
                        pinFirstCard.value = false
                        pinnedItemKey.value = null
                        pinSpent.value = true
                    }
                }
        }
    }
    Column(
        modifier = Modifier.then(
            if (blockingFocusExit.value) {
                Modifier.focusProperties {
                    up = FocusRequester.Cancel
                    down = FocusRequester.Cancel
                }
            } else Modifier
        )
    ) {
        val titleMediumStyle = MaterialTheme.typography.titleMedium
        val rowTitleStyle = remember(titleMediumStyle) {
            titleMediumStyle.copy(fontWeight = FontWeight.SemiBold)
        }
        val rowTitle = row.title
        val textColor = NuvioTheme.colors.TextPrimary
        val textModifier = remember(rowTitleBottom) {
            Modifier.padding(start = 52.dp, bottom = rowTitleBottom)
        }
        val rowTitleStyleWithDir = remember(rowTitle, rowTitleStyle) {
            rowTitleStyle.copy(textDirection = rowTitle.contentTextDirection())
        }
        // Position in the row, shown while the row has focus ("4 / 20").
        val rowCounterIndex = remember(row.key) { mutableIntStateOf(-1) }
        // Timeline rows: where the accent line ends. Expanding-poster rows: the card that is wide. It keeps the last focus position when focus
        // leaves sideways (details, sidebar) and follows it with a spring (Legacy tempoCol).
        val isTimelineRow = row.decoration == HomeRowDecoration.TIMELINE
        val timelineLeadIndex = remember(row.key) { mutableIntStateOf(focusedItemByRow[row.key] ?: 0) }
        val timelineHead = remember(row.key) {
            androidx.compose.animation.core.Animatable(timelineLeadIndex.intValue.toFloat())
        }
        // The line draws itself in when the row comes on screen (in columns, from the left gap
        // of the first card to the right edge of the last); the years feed the dots' labels and
        // the header's counting year.
        val timelineReveal = remember(row.key) { androidx.compose.animation.core.Animatable(0f) }
        val timelineYears = remember(row.items, isTimelineRow) {
            if (isTimelineRow) {
                row.items.list.map { item -> item.metaPreview?.let { timelineYear(it.releaseInfo, it.released) } }
            } else {
                emptyList()
            }
        }
        val timelineYearNumbers = remember(timelineYears) { timelineYears.map { it?.toIntOrNull() } }
        val timelineRevealColumn: () -> Float = {
            val n = row.items.list.size
            if (timelineReveal.value >= 1f) Float.MAX_VALUE else -0.5f + timelineReveal.value * n
        }
        if (isTimelineRow) {
            LaunchedEffect(timelineReveal) {
                timelineReveal.animateTo(1f, TIMELINE_REVEAL_SPEC)
            }
        }
        if (isTimelineRow) {
            LaunchedEffect(timelineHead) {
                snapshotFlow { timelineLeadIndex.intValue to (rowCounterIndex.intValue >= 0) }
                    .collect { (lead, rowHasFocus) ->
                        if (rowHasFocus) {
                            launch { timelineHead.animateTo(lead.toFloat(), TIMELINE_HEAD_SPRING) }
                        } else {
                            timelineHead.snapTo(lead.toFloat())
                        }
                    }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NuvioFastText(
                text = rowTitle,
                style = rowTitleStyleWithDir,
                color = textColor,
                modifier = textModifier
            )
            ModernRowTitleAccent(
                indexState = rowCounterIndex,
                bottomPadding = rowTitleBottom
            )
            ModernRowCounter(
                indexState = rowCounterIndex,
                total = row.items.list.size,
                hasMore = row.hasMore,
                bottomPadding = rowTitleBottom,
                beforeCounter = if (isTimelineRow) {
                    {
                        ModernTimelineYearCounter(
                            indexState = rowCounterIndex,
                            years = timelineYearNumbers,
                            style = rowTitleStyle,
                            bottomPadding = rowTitleBottom
                        )
                    }
                } else {
                    null
                }
            )
        }

        val rowListState = rowListStates.getOrPut(row.key) {
            // Resolved when the row is built, so a refresh that already moved the card is seen.
            val anchorIndex = focusStateCatalogRowScrollAnchor
                ?.let { anchor -> row.items.list.indexOfFirst { it.key == anchor.itemKey } }
                ?.takeIf { it >= 0 }
            LazyListState(
                firstVisibleItemIndex = anchorIndex ?: focusStateCatalogRowScrollIndex,
                // Without it the row came back with that card whole and another one cut at the end.
                firstVisibleItemScrollOffset = if (anchorIndex != null) focusStateCatalogRowScrollAnchor.offset else 0,
                prefetchStrategy = LazyListPrefetchStrategy(nestedPrefetchItemCount = NESTED_PREFETCH_COUNT)
            )
        }

        val firstItemKey = row.items.list.firstOrNull()?.key

        // When placeholder items are replaced by real data and this row
        // is the active row, re-request focus on the first real item.
        val firstItemImageUrl = row.items.list.firstOrNull()?.imageUrl
        val wasPlaceholderRef = remember { mutableStateOf(row.isLoading && firstItemImageUrl.isPlaceholder()) }
        val needsFocusRestore = remember { mutableStateOf(false) }
        
        LaunchedEffect(row.isLoading, firstItemImageUrl, isActiveRow) {
            val wasPlaceholder = wasPlaceholderRef.value
            val isNowReal = !row.isLoading || !firstItemImageUrl.isPlaceholder()
            if (wasPlaceholder && isNowReal && isActiveRow()) {
                needsFocusRestore.value = true
                blockingFocusExit.value = true
            }
            wasPlaceholderRef.value = row.isLoading && firstItemImageUrl.isPlaceholder()
        }

        // Restore focus after placeholder→data transition.
        LaunchedEffect(needsFocusRestore.value, row.key) {
            if (!needsFocusRestore.value) return@LaunchedEffect
            needsFocusRestore.value = false
            blockingFocusExit.value = false
        }

        val isRowScrollingState = remember(rowListState) {
            derivedStateOf { rowListState.isScrollInProgress }
        }
        val currentRowState = rememberUpdatedState(row)
        val loadMoreCatalogId = row.catalogId
        val loadMoreAddonId = row.addonId
        val loadMoreApiType = row.apiType
        // A row cut at the limit stops paging: the rest is behind its "Show all" card.
        val canObserveLoadMore = row.supportsSkip &&
            row.hasMore &&
            !row.showAllCard &&
            !loadMoreCatalogId.isNullOrBlank() &&
            !loadMoreAddonId.isNullOrBlank() &&
            !loadMoreApiType.isNullOrBlank()

        LaunchedEffect(row.key, pendingRowFocusNonce.value) {
            if (pendingRowFocusKey.value != row.key) return@LaunchedEffect
            val targetIndex = (pendingRowFocusIndex.value ?: 0)
                .coerceIn(0, (row.items.list.size - 1).coerceAtLeast(0))
            withFrameNanos { } // the row is measured at the place it was restored to by now
            // Already on screen: focus brings it in by as little as it needs, which is nothing when the
            // row came back to where it was left. Scrolling here put the card at the row's start.
            if (rowListState.layoutInfo.visibleItemsInfo.any { it.index == targetIndex }) return@LaunchedEffect
            if (!rowListState.isScrollInProgress) {
                runCatching { rowListState.scrollToItem(targetIndex) }
            }
        }

        if (canObserveLoadMore) {
            LaunchedEffect(
                row.key,
                rowListState,
                canObserveLoadMore
            ) {
                snapshotFlow {
                    val layoutInfo = rowListState.layoutInfo
                    val total = layoutInfo.totalItemsCount
                    val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    lastVisible to total
                }
                    .distinctUntilChanged()
                    .collect { (lastVisible, total) ->
                        if (total <= 0) return@collect
                        val rowState = currentRowState.value
                        val isNearEnd = lastVisible >= total - 4
                        if (!isNearEnd) {
                            loadMoreRequestedTotals.remove(rowState.key)
                            return@collect
                        }
                        val lastRequestedTotal = loadMoreRequestedTotals[rowState.key]
                        if (rowState.hasMore &&
                            !rowState.isLoading &&
                            lastRequestedTotal != total
                        ) {
                            loadMoreRequestedTotals[rowState.key] = total
                            onLoadMoreCatalog(
                                loadMoreCatalogId,
                                loadMoreAddonId,
                                loadMoreApiType
                            )
                        }
                    }
            }
        }

        val density = LocalDensity.current
        val rowStartPadding = 52.dp
        val context = LocalContext.current
        val imageLoader = context.imageLoader

        val rowItemCount = row.items.list.size
        LaunchedEffect(
            row.key,
            isActiveRow,
            isVerticalRowsScrollingState,
            rowItemCount,
            portraitCatalogCardWidth,
            portraitCatalogCardHeight,
            landscapeCatalogCardWidth,
            landscapeCatalogCardHeight,
            continueWatchingCardWidth,
            continueWatchingCardHeight,
            useEpisodeThumbnails,
            blurUnwatchedEpisodes
        ) {
            if (!isActiveRow() || isVerticalRowsScrollingState.value) return@LaunchedEffect
            delay(150) // Wait before spamming image requests to survive rapid vertical D-pad scrolls!
            val cwWidthPx = with(density) {
                continueWatchingArtworkWidth(
                    continueWatchingCardStyle, continueWatchingCardWidth, continueWatchingCardHeight
                ).roundToPx()
            }
            val cwHeightPx = with(density) { continueWatchingCardHeight.roundToPx() }
            fun imageUrlAndKey(item: ModernCarouselItem): Pair<String, MemoryCache.Key>? {
                return when (val payload = item.payload) {
                    is ModernPayload.Catalog -> {
                        val url = item.imageUrl ?: return null
                        val metrics = item.catalogCardMetrics(
                            useLandscapePosters = useLandscapePosters,
                            portraitCardWidth = portraitCatalogCardWidth,
                            portraitCardHeight = portraitCatalogCardHeight,
                            landscapeCardWidth = landscapeCatalogCardWidth,
                            landscapeCardHeight = landscapeCatalogCardHeight
                        )
                        val widthPx = with(density) { metrics.width.roundToPx() }
                        val heightPx = with(density) { metrics.height.roundToPx() }
                        val landscapeCustomPoster = useLandscapePosters && !alwaysShowLandscapeClearlogo &&
                            !item.metaPreview?.landscapePoster.isNullOrBlank()
                        url to cardImageMemoryCacheKey(url, widthPx, heightPx, item.cardImageFallbackUrl(landscapeCustomPoster))
                    }
                    is ModernPayload.CollectionFolder -> {
                        val url = item.imageUrl ?: return null
                        val metrics = item.catalogCardMetrics(
                            useLandscapePosters = useLandscapePosters,
                            portraitCardWidth = portraitCatalogCardWidth,
                            portraitCardHeight = portraitCatalogCardHeight,
                            landscapeCardWidth = landscapeCatalogCardWidth,
                            landscapeCardHeight = landscapeCatalogCardHeight
                        )
                        val widthPx = with(density) { metrics.width.roundToPx() }
                        val heightPx = with(density) { metrics.height.roundToPx() }
                        val landscapeCustomPoster = useLandscapePosters && !alwaysShowLandscapeClearlogo &&
                            !item.metaPreview?.landscapePoster.isNullOrBlank()
                        url to cardImageMemoryCacheKey(url, widthPx, heightPx, item.cardImageFallbackUrl(landscapeCustomPoster))
                    }
                    is ModernPayload.ContinueWatching -> {
                        // Use the same model and cache key the card computes so the prefetch warms the entry the card actually reads.
                        val model = continueWatchingImageModel(
                            payload.item, continueWatchingUsesEpisodeThumbnails(continueWatchingCardStyle, useEpisodeThumbnails),
                            continueWatchingCardStyle != ContinueWatchingCardStyle.CARD
                        ) ?: return null
                        val blur = continueWatchingShouldBlur(
                            payload.item, blurUnwatchedEpisodes, continueWatchingUsesEpisodeThumbnails(continueWatchingCardStyle, useEpisodeThumbnails),
                            continueWatchingCardStyle != ContinueWatchingCardStyle.CARD
                        )
                        model to MemoryCache.Key(continueWatchingImageCacheKey(model, cwWidthPx, cwHeightPx, blur))
                    }
                }
            }
            fun enqueueIfNeeded(item: ModernCarouselItem, widthPx: Int, heightPx: Int) {
                if (widthPx <= 0 || heightPx <= 0) return
                val (url, cacheKey) = imageUrlAndKey(item) ?: return
                if (imageLoader.memoryCache?.get(cacheKey) != null) return
                val payload = item.payload
                val blur = payload is ModernPayload.ContinueWatching &&
                    continueWatchingShouldBlur(
                        payload.item, blurUnwatchedEpisodes, continueWatchingUsesEpisodeThumbnails(continueWatchingCardStyle, useEpisodeThumbnails),
                            continueWatchingCardStyle != ContinueWatchingCardStyle.CARD
                    )
                imageLoader.enqueue(
                    ImageRequest.Builder(context)
                        .data(url)
                        .memoryCacheKey(cacheKey)
                        .size(width = widthPx, height = heightPx)
                        .scale(coil3.size.Scale.FILL)
                        .apply {
                            if (blur) transformations(com.nuvio.tv.ui.util.BlurTransformation())
                            if (payload is ModernPayload.CollectionFolder) collectionCover()
                        }
                        .build()
                )
            }
            // Prefetch just beyond the currently visible cards (avoids duplicating decodes
            // for index 0..lastVisible that are already loading on screen).
            snapshotFlow {
                rowListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            }
                .distinctUntilChanged()
                .collect { lastVisibleIndex ->
                    if (lastVisibleIndex < 0) return@collect
                    val currentItems = currentRowState.value.items.list
                    withContext(Dispatchers.IO) {
                        for (i in (lastVisibleIndex + 1)..(lastVisibleIndex + POSTER_PREFETCH_DISTANCE)) {
                            val item = currentItems.getOrNull(i) ?: continue
                            val (wPx, hPx) = when (item.payload) {
                                is ModernPayload.Catalog -> {
                                    val metrics = item.catalogCardMetrics(
                                        useLandscapePosters = useLandscapePosters,
                                        portraitCardWidth = portraitCatalogCardWidth,
                                        portraitCardHeight = portraitCatalogCardHeight,
                                        landscapeCardWidth = landscapeCatalogCardWidth,
                                        landscapeCardHeight = landscapeCatalogCardHeight
                                    )
                                    with(density) { metrics.width.roundToPx() } to with(density) { metrics.height.roundToPx() }
                                }
                                is ModernPayload.CollectionFolder -> {
                                    val metrics = item.catalogCardMetrics(
                                        useLandscapePosters = useLandscapePosters,
                                        portraitCardWidth = portraitCatalogCardWidth,
                                        portraitCardHeight = portraitCatalogCardHeight,
                                        landscapeCardWidth = landscapeCatalogCardWidth,
                                        landscapeCardHeight = landscapeCatalogCardHeight
                                    )
                                    with(density) { metrics.width.roundToPx() } to with(density) { metrics.height.roundToPx() }
                                }
                                is ModernPayload.ContinueWatching -> cwWidthPx to cwHeightPx
                            }
                            enqueueIfNeeded(item, wPx, hPx)
                        }
                    }
                }
        }

        val layoutDirection = LocalLayoutDirection.current
        val isRtl = layoutDirection == LayoutDirection.Rtl
        // Width the focused card can take beside its own: the 16:9 width an expanding poster
        // opens to. Reserved up front, so the one
        // scroll that brings the card in already leaves room for it (Legacy sobraDireitaFoco)
        // and no second scroll has to chase the card while it widens.
        val expandedCardWidthPx = with(density) {
            if (useLandscapePosters) {
                landscapeCatalogCardWidth.toPx()
            } else {
                (portraitCatalogCardHeight * (16f / 9f)).toPx()
            }
        }
        val edgeMarginPx = with(density) { 15.dp.toPx() }
        // The card the frame is around ("Show all" included), or -1 while the row has no focus.
        val pinnedFrameIndex = remember(row.key) { mutableIntStateOf(-1) }
        val windowWidthPx = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.width
        val pinnedRowWidthPx = remember(windowWidthPx) { mutableIntStateOf(windowWidthPx) }
        // Room after the last card, so that it can reach the frame too.
        val rowEndPadding = if (pinnedFrame) {
            (with(density) { pinnedRowWidthPx.intValue.toDp() } - rowStartPadding).coerceAtLeast(rowStartPadding)
        } else {
            rowStartPadding
        }
        // Wide and outline ranking numbers. While a key is held the wide ones stay under their cards.
        val sidewaysKeyHeld = remember(row.key) { mutableStateOf(false) }
        val rankSpacing = NuvioTheme.spacing.md
        val rankCardHeight = if (useLandscapePosters) landscapeCatalogCardHeight else portraitCatalogCardHeight
        val rankContext = LocalContext.current
        val rankNumbers = remember(row.decoration, row.rankFormat, useLandscapePosters, rankCardHeight, rankSpacing, density, pinnedFrame) {
            if (row.decoration == HomeRowDecoration.RANK &&
                (row.rankFormat == RankFormat.WIDE || row.rankFormat == RankFormat.OUTLINE)
            ) {
                RankNumbers(rankContext, row.rankFormat, useLandscapePosters, rankCardHeight, rankSpacing, density, pinnedFrame)
            } else {
                null
            }
        }
        // Under a pinned frame every number gets the same room, so the frame never moves.
        val classicRankSlot = if (pinnedFrame && row.decoration == HomeRowDecoration.RANK &&
            row.rankFormat == RankFormat.CLASSIC
        ) {
            rememberClassicRankSlot(rankCardHeight)
        } else {
            null
        }
        val rankSlotPx = if (pinnedFrame) rankNumbers?.slot ?: classicRankSlot?.widthPx ?: 0 else 0
        val numberedCards = if (rankSlotPx > 0) minOf(rowItemCount, MODERN_RANK_LIMIT) else 0
        // An expanding-poster row of titles, and how wide its cards are while they are posters.
        val isExpandRow = row.decoration == HomeRowDecoration.EXPAND &&
            row.items.list.firstOrNull()?.payload is ModernPayload.Catalog
        val expandPosterWidthPx = with(density) {
            (row.items.list.firstOrNull()?.catalogCardMetrics(
                useLandscapePosters = useLandscapePosters,
                portraitCardWidth = portraitCatalogCardWidth,
                portraitCardHeight = portraitCatalogCardHeight,
                landscapeCardWidth = landscapeCatalogCardWidth,
                landscapeCardHeight = landscapeCatalogCardHeight
            )?.width ?: portraitCatalogCardWidth).roundToPx()
        }
        val quickRows by com.nuvio.tv.ui.theme.UiEffects.quickRows.collectAsState()
        // Expanding-poster rows: the card that is wide follows the focus through a short shade, so the
        // change of width is never seen. Focus and frame do not wait for it.
        val wideIndex = remember(row.key, isExpandRow) { mutableIntStateOf(timelineLeadIndex.intValue) }
        val shade = remember(row.key) { androidx.compose.animation.core.Animatable(0f) }
        val shadedIndexes = remember(row.key) { mutableStateOf(emptySet<Int>()) }
        val shadeColors = NuvioTheme.colors
        val rowScrollContext = LocalContext.current
        val horizontalBringIntoViewSpec = remember(
            quickRows, wideIndex, shade, rowScrollContext,
            rankNumbers, isExpandRow, rowListState, rowItemCount, expandPosterWidthPx,
            density, rowStartPadding, isRtl, effectiveExpandEnabled, pinnedFrame,
            expandedCardWidthPx, edgeMarginPx, rankSlotPx
        ) {
            val parentStartOffsetPx = with(density) { rowStartPadding.roundToPx() }
            @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
            object : BringIntoViewSpec {
                // Every row slides the same way as in Nuvio Legacy.
                override val scrollAnimationSpec: AnimationSpec<Float> =
                    if (isExpandRow) {
                        steadyRowScrollSpring(rowScrollContext, quickRows) {
                            // With a key held down the row glides on.
                            !sidewaysKeyHeld.value && !com.nuvio.tv.ui.theme.UiEffects.lightMode.value &&
                                pinnedFrameIndex.intValue >= 0 &&
                                timelineLeadIndex.intValue != wideIndex.intValue &&
                                shade.value < EXPAND_ROW_SHADE * EXPAND_ROW_HOLD_UNTIL
                        }
                    } else if (quickRows) {
                        steadyRowScrollSpring(rowScrollContext, quick = true)
                    } else {
                        LEGACY_ROW_SCROLL_SPRING
                    }

                override fun calculateScrollDistance(
                    offset: Float,
                    size: Float,
                    containerSize: Float
                ): Float {
                    val childSize = abs(size)
                    // A wide card before the focused one is about to become a poster again: aim at
                    // the place the focused card will have then.
                    val narrowing = if (isExpandRow && pinnedFrameIndex.intValue < rowItemCount) {
                        Snapshot.withoutReadObservation { rowListState.layoutInfo }.visibleItemsInfo.sumOf { card ->
                            if (card.index < pinnedFrameIndex.intValue && card.size > expandPosterWidthPx + 1) {
                                card.size - expandPosterWidthPx
                            } else {
                                0
                            }
                        }.toFloat()
                    } else {
                        0f
                    }
                    // A wide or outline number comes on screen with its card.
                    val focusedIndex = pinnedFrameIndex.intValue
                    val numberRoom = if (pinnedFrame) {
                        rankSlotPx.toFloat()
                    } else if (rankNumbers != null && focusedIndex in 0 until minOf(rowItemCount, MODERN_RANK_LIMIT)) {
                        rankNumbers.placed(focusedIndex + 1).room
                    } else {
                        0f
                    }
                    if (isRtl) {
                        val childSmallerThanParent = childSize <= containerSize
                        val initialTarget = containerSize - parentStartOffsetPx.toFloat()
                        val targetForTrailingEdge =
                            if (childSmallerThanParent && initialTarget < childSize) {
                                childSize
                            } else {
                                initialTarget
                            }
                        val distance = (offset + size + numberRoom + narrowing) - targetForTrailingEdge
                        return if (abs(distance) < 1f) 0f else distance
                    }
                    // Legacy (alvoScrollFil): the row stays still while the selector walks
                    // across it, and scrolls only by as much as the focused card needs to fit,
                    // never further than putting it at the row's start.
                    val start = parentStartOffsetPx.toFloat()
                    val from = offset - narrowing
                    if (pinnedFrame) {
                        val toFrame = from - numberRoom - start
                        return if (abs(toFrame) < 1f) 0f else toFrame
                    }
                    val width = when {
                        effectiveExpandEnabled -> maxOf(childSize, expandedCardWidthPx)
                        else -> childSize
                    }
                    val end = from + width + edgeMarginPx
                    val distance = when {
                        from - numberRoom < start -> from - numberRoom - start
                        end > containerSize -> minOf(end - containerSize, from - numberRoom - start)
                        else -> 0f
                    }
                    return if (abs(distance) < 1f) 0f else distance
                }
            }
        }

        // Kept for the expansion lambda below; the extra expansion scroll is gone (see above).
        val isExpansionScrollActive = false

        // A style or size picked while the row has focus moves no focus, so nothing else would scroll
        // the row to its new place: it stayed under the hero, or with its title off the screen.
        val rowPlace = remember(row.key) { androidx.compose.foundation.relocation.BringIntoViewRequester() }
        val rowShape = listOf(
            row.decoration, row.rankFormat, useLandscapePosters, compactTimeline,
            portraitCatalogCardHeight, landscapeCatalogCardHeight, pinnedFrame
        )
        val placedShape = remember(row.key) { arrayOf(rowShape) }
        val demoKey = LocalRowSizeKeyPrefix.current + rowKey
        // Where the row stood when its style menu opened. A look being tried moves the row; without
        // this, leaving the menu without OK left another card at the row's start.
        val placeBeforeMenu = remember(row.key) { arrayOf<RowPlaceBeforeMenu?>(null) }
        val currentShape = rememberUpdatedState(rowShape)
        LaunchedEffect(demoKey) {
            com.nuvio.tv.core.layout.RowStylePreview.menu.collectLatest { menu ->
                if (menu?.rowKey == demoKey) {
                    placeBeforeMenu[0] = if (menu.picked) null else RowPlaceBeforeMenu(
                        shape = currentShape.value,
                        itemKey = currentRowState.value.items.list.getOrNull(rowListState.firstVisibleItemIndex)?.key,
                        index = rowListState.firstVisibleItemIndex,
                        offset = rowListState.firstVisibleItemScrollOffset
                    )
                    return@collectLatest
                }
                val place = placeBeforeMenu[0] ?: return@collectLatest
                // Still in the look that was tried: the effect below returns the row with its old one.
                if (currentShape.value != place.shape) return@collectLatest
                placeBeforeMenu[0] = null
                withFrameNanos { } // focus is back on the card by now
                rowListState.returnTo(place, currentRowState.value, rowScrollSpring(quickRows))
            }
        }
        LaunchedEffect(row.key, rowShape) {
            if (placedShape[0] == rowShape) return@LaunchedEffect
            placedShape[0] = rowShape
            if (!isActiveRow()) return@LaunchedEffect
            // A timeline puts the titles in another order: the frame and the counter go with the
            // card that has focus, whose new place the page has already noted.
            val movedTo = focusedItemByRow[rowKey]
            if (movedTo != null && pinnedFrameIndex.intValue in 0 until rowItemCount) {
                pinnedFrameIndex.intValue = movedTo
                rowCounterIndex.intValue = movedTo
                timelineLeadIndex.intValue = movedTo
            }
            withFrameNanos { } // the new cards are measured by now
            // Up or down as when focus arrives: by the page's own rule, from the cards' top edge.
            launch { rowPlace.bringIntoView() }
            val before = placeBeforeMenu[0]
            if (before != null && before.shape == rowShape) {
                // Kept while the menu is open: another look may be tried.
                if (com.nuvio.tv.core.layout.RowStylePreview.menu.value?.rowKey != demoKey) placeBeforeMenu[0] = null
                rowListState.returnTo(before, currentRowState.value, rowScrollSpring(quickRows))
                return@LaunchedEffect
            }
            // Sideways: into the pinned frame, or just far enough for the focused card to fit.
            val index = pinnedFrameIndex.intValue.takeIf { it >= 0 } ?: focusedItemByRow[rowKey] ?: 0
            val layout = rowListState.layoutInfo
            val card = layout.visibleItemsInfo.firstOrNull { it.index == index }
            // A card without a number still leaves the numbers' room before the frame.
            val lead = if (index < numberedCards) 0 else rankSlotPx
            if (card == null) {
                rowListState.scrollToItem(index, -lead)
            } else {
                val width = if (effectiveExpandEnabled) maxOf(card.size.toFloat(), expandedCardWidthPx) else card.size.toFloat()
                val overflow = card.offset + width + edgeMarginPx - layout.viewportEndOffset
                val distance = when {
                    pinnedFrame || card.offset < 0 -> (card.offset - lead).toFloat()
                    overflow > 0f -> minOf(overflow, card.offset.toFloat())
                    else -> 0f
                }
                if (abs(distance) >= 1f) rowListState.animateScrollBy(distance, rowScrollSpring(quickRows))
            }
        }

        // The row style menu is on the selector: focus steps to the next card and back, which is the
        // only time the two selectors look different.
        val demoHome = remember(row.key) { intArrayOf(-1) }
        LaunchedEffect(demoKey, pinnedFrame) {
            com.nuvio.tv.core.layout.RowStylePreview.demo.collectLatest { demo ->
                if (demo?.rowKey != demoKey ||
                    (demo.selector == com.nuvio.tv.core.layout.RowSelector.PINNED) != pinnedFrame
                ) return@collectLatest
                delay(ROW_SELECTOR_DEMO_DELAY_MS)
                // A demo cut short may not have come back yet.
                val home = demoHome[0].takeIf { it >= 0 }
                    ?: pinnedFrameIndex.intValue.takeIf { it >= 0 }
                    ?: focusedItemByRow[rowKey]
                    ?: 0
                val away = if (home + 1 < rowItemCount) home + 1 else home - 1
                if (home !in 0 until rowItemCount || away < 0) return@collectLatest
                demoHome[0] = home
                try {
                    runCatching { itemFocusRequesters[away]?.requestFocus() }
                    delay(ROW_SELECTOR_DEMO_HOLD_MS)
                } finally {
                    runCatching { itemFocusRequesters[home]?.requestFocus() }
                    demoHome[0] = -1
                }
            }
        }

        if (isExpandRow) {
            LaunchedEffect(wideIndex) {
                var wideKey = currentRowState.value.items.list.getOrNull(wideIndex.intValue)?.key
                snapshotFlow { timelineLeadIndex.intValue }.collectLatest { lead ->
                    val leadKey = currentRowState.value.items.list.getOrNull(lead)?.key
                    if (lead != wideIndex.intValue) {
                        // Nothing to hide when the row was left, or when a refresh moved the same card.
                        val inPlace = pinnedFrameIndex.intValue < 0 || leadKey == wideKey ||
                            com.nuvio.tv.ui.theme.UiEffects.lightMode.value
                        if (!inPlace) {
                            shadedIndexes.value = shadedIndexes.value + wideIndex.intValue + lead
                            // A key pressed again on the way down does not start the shade over.
                            val left = (1f - shade.value / EXPAND_ROW_SHADE).coerceAtLeast(0f)
                            shade.animateTo(EXPAND_ROW_SHADE, tween((EXPAND_ROW_SHADE_IN_MS * left).toInt()))
                        }
                        wideIndex.intValue = lead
                    }
                    wideKey = leadKey
                    if (shade.value > 0f) shade.animateTo(0f, tween(EXPAND_ROW_SHADE_OUT_MS))
                    shadedIndexes.value = emptySet()
                }
            }
        }

        androidx.compose.runtime.SideEffect {
            rowLanding.rows[rowKey] = { edge ->
                val firstPayload = row.items.list.firstOrNull()?.payload as? ModernPayload.Catalog
                if (pinnedFrame || firstPayload?.itemId?.startsWith("__placeholder_") == true) {
                    null // entered at the first card, as always
                } else {
                    val layout = rowListState.layoutInfo
                    var narrowing = 0
                    val cards = layout.visibleItemsInfo.filter { it.index < rowItemCount }.map { card ->
                        // The wide card of an expanding-poster row is a poster again once another has focus.
                        val start = card.offset - narrowing
                        val poster = if (isExpandRow) minOf(card.size, expandPosterWidthPx) else card.size
                        narrowing += card.size - poster
                        // With the room it takes when it widens, so the row need not scroll.
                        val room = if (effectiveExpandEnabled) maxOf(poster, expandedCardWidthPx.roundToInt()) else poster
                        LandingCard(card.index, start, room)
                    }
                    nearestLandingCard(edge, cards, (layout.viewportEndOffset - edgeMarginPx).roundToInt())
                }
            }
        }
        val rowResetScope = rememberCoroutineScope()
        val leavingRowVertically = remember(row.key) { booleanArrayOf(false) }
        // "Show all" has no place in focusedItemByRow; coming back from its page returns to it.
        val leftFromShowAll = androidx.compose.runtime.saveable.rememberSaveable(row.key) { mutableStateOf(false) }
        // On that return the page hands focus to the last poster it knows of. The first poster to get
        // it passes it on to "Show all".
        val returningToShowAll = remember(row.key) { booleanArrayOf(leftFromShowAll.value) }
        val showAllRequester = remember(row.key) { FocusRequester() }
        CompositionLocalProvider(LocalBringIntoViewSpec provides horizontalBringIntoViewSpec) {
            val usesPlaceholderShimmer = row.showsPlaceholderShimmer()
            val placeholderShimmerOffsetState = if (usesPlaceholderShimmer) {
                sharedPlaceholderShimmerOffsetState
            } else {
                null
            }

            Box(
                modifier = if (pinnedFrame) {
                    Modifier.fillMaxWidth().onSizeChanged { pinnedRowWidthPx.intValue = it.width }
                } else {
                    Modifier
                }
            ) {
            LazyRow(
                state = rowListState,
                modifier = Modifier
                    .recompositionHighlighter()
                    .bringIntoViewRequester(rowPlace)
                    .focusRequester(rowFocusRequester)
                    // Leaving a row up or down sends it back to its first card, so every row is
                    // entered at its start (and the row being entered needs no sideways scroll
                    // while the page moves). Other exits (details, sidebar) keep the position.
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown) {
                            leavingRowVertically[0] = event.key == Key.DirectionUp || event.key == Key.DirectionDown
                            if (leavingRowVertically[0]) {
                                val index = pinnedFrameIndex.intValue
                                rowListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
                                    ?.let { rowLanding.leaveFrom(rowKey, index, it.offset) }
                            }
                        }
                        sidewaysKeyHeld.value = event.type == KeyEventType.KeyDown &&
                            (event.key == Key.DirectionLeft || event.key == Key.DirectionRight) &&
                            event.nativeKeyEvent.repeatCount > 0
                        false
                    }
                    .onFocusChanged { state ->
                        if (!state.hasFocus) {
                            rowCounterIndex.intValue = -1
                            pinnedFrameIndex.intValue = -1
                            sidewaysKeyHeld.value = false
                            if (leavingRowVertically[0]) {
                                leavingRowVertically[0] = false
                                leftFromShowAll.value = false
                                focusedItemByRow[rowKey] = 0
                                timelineLeadIndex.intValue = 0
                                rowResetScope.launch { runCatching { rowListState.scrollToItem(0) } }
                            }
                        }
                    }
                    // Not focusRestorer: it remembers the card the row was left from, and so undoes
                    // the return to the first card above. The place kept in focusedItemByRow decides,
                    // read at the moment focus comes in.
                    .focusProperties {
                        onExit = { rowFocusRequester.saveFocusedChild() }
                        onEnter = {
                            val vertical = requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Up ||
                                requestedFocusDirection == androidx.compose.ui.focus.FocusDirection.Down
                            val aligned = if (vertical) rowLanding.landOn(rowKey) else null
                            if (aligned != null) {
                                itemFocusRequesters.getOrPut(aligned) { FocusRequester() }.requestFocus()
                            } else if (!leftFromShowAll.value || !rowFocusRequester.restoreFocusedChild()) {
                                itemFocusRequesters.getOrPut(focusedItemByRow[rowKey] ?: 0) { FocusRequester() }
                                    .requestFocus()
                            }
                        }
                    }
                    .focusGroup(),
                contentPadding = PaddingValues(start = rowStartPadding, end = rowEndPadding),
                horizontalArrangement = Arrangement.spacedBy(
                    if (row.decoration == HomeRowDecoration.EXPAND) EXPAND_ROW_CARD_SPACING else NuvioTheme.spacing.md
                )
            ) {
                itemsIndexed(
                    items = row.items.list,
                    key = { index, item ->
                        val pinned = pinnedItemKey.value
                        when {
                            !pinFirstCard.value -> item.key
                            pinned != null -> if (item.key == pinned) firstCardKey else item.key
                            index == 0 -> firstCardKey
                            else -> item.key
                        }
                    },
                    contentType = { _, item ->
                        when (val payload = item.payload) {
                            is ModernPayload.ContinueWatching -> "modern_cw_card"
                            is ModernPayload.Catalog -> if (payload.itemId.startsWith("__placeholder_")) "placeholder" else "modern_catalog_card"
                            is ModernPayload.CollectionFolder -> "modern_collection_folder_card"
                        }
                    }
                ) { index, item ->
                    val requester = itemFocusRequesters.getOrPut(index) { FocusRequester() }
                    val isContinueWatchingRow = row.key == MODERN_CONTINUE_WATCHING_ROW_KEY || row.key == MODERN_UPCOMING_ROW_KEY
                    val onFocused = remember(row.key, index, isContinueWatchingRow) {
                        {
                            rowCounterIndex.intValue = index
                            timelineLeadIndex.intValue = index
                            pinnedFrameIndex.intValue = index
                            leftFromShowAll.value = false
                            onRowItemFocused(row.key, index, isContinueWatchingRow)
                            if (pendingRowFocusKey.value == row.key && (pendingRowFocusIndex.value ?: 0) == index) {
                                onPendingRowFocusCleared()
                            }
                            if (returningToShowAll[0]) {
                                returningToShowAll[0] = false
                                rowResetScope.launch {
                                    withFrameNanos { }
                                    runCatching { showAllRequester.requestFocus() }
                                }
                            }
                        }
                    }

                    when (val payload = item.payload) {
                        is ModernPayload.ContinueWatching -> {
                            ModernContinueWatchingRowItem(
                                payload = payload,
                                rowKey = row.key,
                                itemIndex = index,
                                requester = requester,
                                targetFocusStore = targetFocusStore,
                                cardWidth = continueWatchingCardWidth,
                                imageHeight = continueWatchingCardHeight,
                                blurUnwatchedEpisodes = blurUnwatchedEpisodes,
                                useEpisodeThumbnails = useEpisodeThumbnails,
                                continueWatchingCardStyle = continueWatchingCardStyle,
                                continueWatchingCornerRadius = continueWatchingCornerRadius,
                                onFocused = onFocused,
                                onContinueWatchingClick = onContinueWatchingClick,
                                onShowOptions = onContinueWatchingOptions
                            )
                        }

                        is ModernPayload.Catalog,
                        is ModernPayload.CollectionFolder -> {
                            val nextCatalogItem = row.items.list.getOrNull(index + 1)?.metaPreview
                            val prevCatalogItem = row.items.list.getOrNull(index - 1)?.metaPreview
                            val metaPreview = item.metaPreview
                            val isPlaceholder = payload is ModernPayload.Catalog &&
                                payload.itemId.startsWith("__placeholder_")
                            val onLongPress: () -> Unit = when {
                                payload is ModernPayload.Catalog && metaPreview != null -> remember(metaPreview, payload.addonBaseUrl, row.key) {
                                    {
                                        onCatalogRowLongPress(row.key)
                                        onCatalogItemLongPress(metaPreview, payload.addonBaseUrl)
                                        Unit
                                    }
                                }
                                // A collection card has no title menu: its long press opens the row style menu.
                                payload is ModernPayload.CollectionFolder -> {
                                    val requestRowStyle = LocalRowStyleRequest.current
                                    remember(row.key, requestRowStyle) {
                                        { requestRowStyle(row.key) }
                                    }
                                }
                                else -> remember(Unit) { {} }
                            }
                            val expandedFocusKey = when (payload) {
                                is ModernPayload.Catalog -> payload.focusKey
                                is ModernPayload.CollectionFolder -> payload.focusKey
                            }
                            val isBackdropExpandedLambda = remember(
                                effectiveExpandEnabled,
                                isRowScrollingState,
                                expandedCatalogFocusKey,
                                expandedFocusKey
                            ) {
                                {
                                    effectiveExpandEnabled &&
                                        expandedCatalogFocusKey.value == expandedFocusKey &&
                                        // An expanding-poster row stays wide while it scrolls.
                                        (!isRowScrollingState.value || isExpansionScrollActive ||
                                            row.decoration == HomeRowDecoration.EXPAND)
                                }
                            }
                            val placeholderFocusBlock = isPlaceholder && index > 0
                            val showRank = row.decoration == HomeRowDecoration.RANK && index < MODERN_RANK_LIMIT
                            val isStrip = row.decoration == HomeRowDecoration.STRIP
                            // Spotlight cards show the art with logo and genres, like a titled strip.
                            val showsCaption = isStrip || row.decoration == HomeRowDecoration.SPOTLIGHT
                            val rowLandscapeWidth = if (isStrip) landscapeCatalogCardWidth * MODERN_STRIP_SCALE else landscapeCatalogCardWidth
                            val rowLandscapeHeight = if (isStrip) landscapeCatalogCardHeight * MODERN_STRIP_SCALE else landscapeCatalogCardHeight
                            val rankedCardHeight = if (useLandscapePosters) landscapeCatalogCardHeight else portraitCatalogCardHeight
                            val rowPortraitWidth = portraitCatalogCardWidth
                            val rowPortraitHeight = portraitCatalogCardHeight
                            val isRowLead = isExpandRow && remember(index, wideIndex, rowItemCount) {
                                // A refresh can leave fewer cards than the lead's old place.
                                derivedStateOf { wideIndex.intValue.coerceAtMost(rowItemCount - 1) == index }
                            }.value
                            val catalogCard: @Composable () -> Unit = { ModernCatalogRowItem(
                                item = item,
                                payload = payload,
                                rowKey = row.key,
                                itemIndex = index,
                                requester = requester,
                                targetFocusStore = targetFocusStore,
                                useLandscapePosters = useLandscapePosters,
                                alwaysShowLandscapeClearlogo = alwaysShowLandscapeClearlogo || showsCaption,
                                showLabels = showLabels,
                                placeholderShimmerOffsetState = placeholderShimmerOffsetState,
                                posterCardCornerRadius = posterCardCornerRadius,
                                focusedPosterBackdropTrailerMuted = focusedPosterBackdropTrailerMuted,
                                effectiveExpandEnabled = effectiveExpandEnabled,
                                effectiveAutoplayEnabled = effectiveAutoplayEnabled,
                                trailerPlaybackTarget = trailerPlaybackTarget,
                                isBackdropExpanded = isBackdropExpandedLambda,
                                expandedTrailerPreviewUrl = expandedTrailerPreviewUrl,
                                expandedTrailerPreviewAudioUrl = expandedTrailerPreviewAudioUrl,
                                portraitCatalogCardWidth = rowPortraitWidth,
                                portraitCatalogCardHeight = rowPortraitHeight,
                                landscapeCatalogCardWidth = rowLandscapeWidth,
                                landscapeCatalogCardHeight = rowLandscapeHeight,
                                isCatalogItemWatched = isCatalogItemWatched,
                                onFocused = onFocused,
                                onItemFocus = onItemFocus,
                                onPreloadAdjacentItem = remember(nextCatalogItem, prevCatalogItem, onPreloadAdjacentItem) {
                                     {
                                         nextCatalogItem?.let(onPreloadAdjacentItem)
                                         prevCatalogItem?.let(onPreloadAdjacentItem)
                                     }
                                },
                                onCatalogSelectionFocused = onCatalogSelectionFocused,
                                onNavigateToDetail = onNavigateToDetail,
                                onNavigateToFolderDetail = onNavigateToFolderDetail,
                                onLongPress = onLongPress,
                                onBackdropInteraction = onBackdropInteraction,
                                onExpandedCatalogFocusKeyChange = onExpandedCatalogFocusKeyChange,
                                enrichedCardArtStore = enrichedCardArtStore,
                                modifier = if (placeholderFocusBlock) {
                                    Modifier.focusProperties { canFocus = false }
                                } else if (isExpandRow) {
                                    // A layer of its own: only this card is drawn again while it changes.
                                    Modifier.graphicsLayer().drawWithContent {
                                        drawContent()
                                        val alpha = if (index in shadedIndexes.value) shade.value else 0f
                                        if (alpha > 0f) {
                                            drawRoundRect(
                                                color = androidx.compose.ui.graphics.lerp(shadeColors.Background, shadeColors.Secondary, EXPAND_ROW_SHADE_TINT),
                                                size = androidx.compose.ui.geometry.Size(size.width, minOf(size.height, rowPortraitHeight.toPx())),
                                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(posterCardCornerRadius.toPx()),
                                                alpha = alpha
                                            )
                                        }
                                    }
                                } else {
                                    Modifier
                                },
                                stripCaption = showsCaption,
                                delayTrailerStart = row.decoration == HomeRowDecoration.EXPAND,
                                isRowLead = isRowLead,
                                onPreloadLead = onPreloadAdjacentItem,
                                captionFacts = row.decoration == HomeRowDecoration.SPOTLIGHT,
                                rowDrawsFrame = pinnedFrame,
                                cornerRank = if (showRank && row.rankFormat == RankFormat.CORNER) index + 1 else null
                            ) }
                            when {
                                showRank && row.rankFormat == RankFormat.CORNER -> catalogCard()
                                showRank && rankNumbers != null -> ModernRankFormatCard(
                                    rank = index + 1,
                                    numbers = rankNumbers,
                                    cardHeight = rankedCardHeight,
                                    raised = { rowCounterIndex.intValue == index && !sidewaysKeyHeld.value },
                                    card = catalogCard
                                )
                                showRank -> ModernRankedCard(
                                    rank = index + 1,
                                    cardHeight = rankedCardHeight,
                                    itemSpacing = NuvioTheme.spacing.md,
                                    slot = classicRankSlot,
                                    card = catalogCard
                                )
                                row.decoration == HomeRowDecoration.TIMELINE -> ModernTimelineCard(
                                    year = timelineYears.getOrNull(index),
                                    previousYear = timelineYears.getOrNull(index - 1),
                                    itemSpacing = NuvioTheme.spacing.md,
                                    index = index,
                                    isLast = index == rowItemCount - 1,
                                    headColumn = { timelineHead.value },
                                    revealColumn = timelineRevealColumn,
                                    rowFocused = { rowCounterIndex.intValue >= 0 },
                                    compact = compactTimeline,
                                    card = catalogCard
                                )
                                else -> catalogCard()
                            }
                        }
                    }
                }
                val showAllAddonId = row.addonId
                val showAllApiType = row.apiType
                val showAllCatalogId = row.catalogId
                if (row.showAllCard && !showAllAddonId.isNullOrBlank() &&
                    !showAllApiType.isNullOrBlank() && !showAllCatalogId.isNullOrBlank()
                ) {
                    item(key = "__show_all__", contentType = "modern_show_all_card") {
                        val isStripRow = row.decoration == HomeRowDecoration.STRIP
                        val cardWidth = when {
                            !useLandscapePosters -> portraitCatalogCardWidth
                            isStripRow -> landscapeCatalogCardWidth * MODERN_STRIP_SCALE
                            else -> landscapeCatalogCardWidth
                        }
                        val cardHeight = when {
                            !useLandscapePosters -> portraitCatalogCardHeight
                            isStripRow -> landscapeCatalogCardHeight * MODERN_STRIP_SCALE
                            else -> landscapeCatalogCardHeight
                        }
                        ModernShowAllCard(
                            width = cardWidth,
                            height = cardHeight,
                            cornerRadius = posterCardCornerRadius,
                            rowDrawsFrame = pinnedFrame,
                            focusRequester = showAllRequester,
                            onFocused = {
                                returningToShowAll[0] = false
                                pinnedFrameIndex.intValue = rowItemCount
                                leftFromShowAll.value = true
                                onShowAllFocused()
                            },
                            onClick = {
                                onNavigateToFolderDetail(
                                    com.nuvio.tv.ui.screens.collection.HomeRowFolder.COLLECTION_ID,
                                    com.nuvio.tv.ui.screens.collection.HomeRowFolder.folderId(
                                        addonId = showAllAddonId,
                                        type = showAllApiType,
                                        catalogId = showAllCatalogId,
                                        title = row.title
                                    )
                                )
                            }
                        )
                    }
                }
            }
            if (pinnedFrame) {
                val frameScale = if (row.decoration == HomeRowDecoration.STRIP) MODERN_STRIP_SCALE else 1f
                ModernPinnedRowFrame(
                    focusedIndex = pinnedFrameIndex,
                    listState = rowListState,
                    startPadding = rowStartPadding,
                    // A collection row's tiles have their own shape.
                    cardHeight = row.items.list.firstOrNull()?.catalogCardMetrics(
                        useLandscapePosters = useLandscapePosters,
                        portraitCardWidth = portraitCatalogCardWidth,
                        portraitCardHeight = portraitCatalogCardHeight,
                        landscapeCardWidth = landscapeCatalogCardWidth * frameScale,
                        landscapeCardHeight = landscapeCatalogCardHeight * frameScale
                    )?.height ?: portraitCatalogCardHeight,
                    cornerRadius = posterCardCornerRadius,
                    numberSlotPx = rankSlotPx,
                    numberedCards = numberedCards,
                    // The frame does not wait for the card under it to widen.
                    wideCards = if (isExpandRow) rowItemCount else 0,
                    gap = if (row.decoration == HomeRowDecoration.EXPAND) EXPAND_ROW_FRAME_GAP else null,
                    modifier = Modifier.matchParentSize()
                )
            }
            }
        }
    }
}


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ModernCarouselCard(
    item: ModernCarouselItem,
    useLandscapeOverlayTreatment: Boolean,
    alwaysShowLandscapeClearlogo: Boolean = false,
    showLabels: Boolean,
    placeholderShimmerOffsetState: State<Float>? = null,
    cardCornerRadius: Dp,
    cardWidth: Dp,
    cardHeight: Dp,
    focusedPosterBackdropExpandEnabled: Boolean,
    isBackdropExpanded: Boolean,
    playTrailerInExpandedCard: Boolean,
    focusedPosterBackdropTrailerMuted: Boolean,
    trailerPreviewUrl: String?,
    trailerPreviewAudioUrl: String?,
    isWatched: Boolean,
    isInLibrary: Boolean,
    enrichedLogoUrl: String? = null,
    enrichedBackdropUrl: String? = null,
    /** Shown in a corner of the card in focus, in spotlight and expanding-poster rows. */
    networkLogo: String? = null,
    networkLogoIsIcon: Boolean = false,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onFocusStateChanged: (Boolean) -> Unit = {},
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onBackdropInteraction: () -> Unit,
    onTrailerEnded: () -> Unit,
    modifier: Modifier = Modifier,
    /** Titled strip: genres line under the logo, inside the card. */
    stripCaption: Boolean = false,
    /** Spotlight: a year and IMDb line under the genres. */
    captionFacts: Boolean = false,
    /** Expanding-poster row: once widened, a smaller logo with a genres line under it. */
    expandRowCaption: Boolean = false,
    /** Expanding-poster rows: the card widens without the grow animation. */
    startWide: Boolean = false,
    /** Focus is in this expanding-poster row: load the wide art before the card needs it. */
    prefetchWideArt: Boolean = false,
    /** The row draws one fixed focus frame; the card draws none of its own. */
    rowDrawsFrame: Boolean = false,
    /** The card's place in its row, written in its top start corner. */
    cornerRank: Int? = null
) {
    // Artwork picked by hand on the details page goes before everything the catalog or TMDB gives.
    val artworkChoice = com.nuvio.tv.core.artwork.rememberArtworkChoice(item.metaPreview?.id)
    val pickedLogo = artworkChoice?.logo?.takeIf { it.isNotBlank() }
    val pickedBackdrop = artworkChoice?.backdrop?.takeIf { it.isNotBlank() }
    @Suppress("NAME_SHADOWING")
    val item = remember(item, artworkChoice) { item.withArtworkChoice(artworkChoice) }
    val cardShape = remember(cardCornerRadius) { RoundedCornerShape(cardCornerRadius) }
    val cardDepthStyle = LocalCardDepthStyle.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val expandedCardWidth = if (useLandscapeOverlayTreatment) {
        cardWidth
    } else {
        cardHeight * (16f / 9f)
    }
    val targetCardWidth = if (focusedPosterBackdropExpandEnabled && isBackdropExpanded) {
        expandedCardWidth
    } else {
        cardWidth
    }
    val payload = item.payload as? ModernPayload.CollectionFolder
    val isCollectionFolder = item.payload is ModernPayload.CollectionFolder
    val posterGlowEnabled by com.nuvio.tv.ui.theme.PosterAccentController.enabled.collectAsState()
    val catalogGlowActive = posterGlowEnabled && item.payload is ModernPayload.Catalog
    val lightModeActive by com.nuvio.tv.ui.theme.UiEffects.lightMode.collectAsState()
    // Focus state is also tracked for catalog posters while the poster glow is on.
    val collectionFocusedState = if (isCollectionFolder || catalogGlowActive) {
        remember { mutableStateOf(false) }
    } else {
        null
    }
    val cardFocusedRef = remember { booleanArrayOf(false) }
    // Lazily allocate width Animatable starting from cardWidth only once this card actually
    // expands, matching dev's animateDpAsState (Dp.VisibilityThreshold spring while focused,
    // snapping back to cardWidth when unfocused and collapsed) with zero non-expanded focus state.
    val widthAnimatableRef = remember { arrayOfNulls<Animatable<Dp, AnimationVector1D>>(1) }
    if (!isBackdropExpanded && !cardFocusedRef[0]) {
        widthAnimatableRef[0] = null
    }
    val activeWidthAnim = widthAnimatableRef[0] ?: if (focusedPosterBackdropExpandEnabled && isBackdropExpanded) {
        // In an expanding-poster row that is already wide, the next card arrives wide.
        Animatable(if (startWide) targetCardWidth else cardWidth, Dp.VectorConverter, visibilityThreshold = Dp.VisibilityThreshold)
            .also { widthAnimatableRef[0] = it }
    } else {
        null
    }
    if (activeWidthAnim != null) {
        LaunchedEffect(activeWidthAnim, targetCardWidth) {
            if (activeWidthAnim.targetValue != targetCardWidth) {
                activeWidthAnim.animateTo(
                    targetValue = targetCardWidth,
                    animationSpec = spring(visibilityThreshold = Dp.VisibilityThreshold)
                )
            }
        }
    }
    val animatedCardWidthState: State<Dp> = activeWidthAnim?.asState() ?: rememberUpdatedState(cardWidth)
    // Freeze the logo URL for row cards - enrichment updates must not cause flickering.
    // Plain non-snapshot ref avoids composition-phase MutableState writes.
    val dataFrozenLogo = item.heroPreview.frozenLogoUrl?.takeIf { !it.isPlaceholder() }
    val frozenLogoUrlRef = remember(item.key) { arrayOf(dataFrozenLogo ?: item.heroPreview.logo?.takeIf { !it.isPlaceholder() }) }
    if ((frozenLogoUrlRef[0].isNullOrBlank() || frozenLogoUrlRef[0].isPlaceholder()) &&
        !item.heroPreview.logo.isNullOrBlank() && !item.heroPreview.logo.isPlaceholder()) {
        frozenLogoUrlRef[0] = item.heroPreview.logo
    }
    if (!enrichedLogoUrl.isNullOrBlank() && frozenLogoUrlRef[0] != enrichedLogoUrl) {
        if (!useLandscapeOverlayTreatment || frozenLogoUrlRef[0].isNullOrBlank()) {
            frozenLogoUrlRef[0] = enrichedLogoUrl
        }
    }
    val effectiveLogoUrl = pickedLogo ?: frozenLogoUrlRef[0]?.takeIf { !it.isPlaceholder() }
    // Freeze the backdrop URL for landscape cards - prevents image reload when enrichment updates backdrop.
    val dataFrozenBackdrop = item.heroPreview.frozenBackdropUrl?.takeIf { !it.isPlaceholder() }
    val frozenBackdropUrlRef = remember(item.key) { arrayOf(dataFrozenBackdrop ?: item.heroPreview.backdrop?.takeIf { !it.isPlaceholder() }) }
    if ((frozenBackdropUrlRef[0].isNullOrBlank() || frozenBackdropUrlRef[0].isPlaceholder()) &&
        !item.heroPreview.backdrop.isNullOrBlank() && !item.heroPreview.backdrop.isPlaceholder()) {
        frozenBackdropUrlRef[0] = item.heroPreview.backdrop
    }
    if (!useLandscapeOverlayTreatment && !enrichedBackdropUrl.isNullOrBlank() && frozenBackdropUrlRef[0] != enrichedBackdropUrl) {
        frozenBackdropUrlRef[0] = enrichedBackdropUrl
    }
    val effectiveBackdropUrl = pickedBackdrop ?: frozenBackdropUrlRef[0]?.takeIf { !it.isPlaceholder() }
    val effectiveIgnoreLandscapePoster = alwaysShowLandscapeClearlogo
    val useLandscapeAsExpanded = focusedPosterBackdropExpandEnabled && isBackdropExpanded &&
        !alwaysShowLandscapeClearlogo &&
        !item.metaPreview?.landscapePoster.isNullOrBlank()
    val baseImageUrl = if (focusedPosterBackdropExpandEnabled && isBackdropExpanded) {
        if (useLandscapeOverlayTreatment) {
            if (effectiveIgnoreLandscapePoster) {
                effectiveBackdropUrl ?: item.heroPreview.backdrop ?: item.imageUrl ?: item.heroPreview.poster
            } else {
                item.metaPreview?.landscapePoster ?: effectiveBackdropUrl ?: item.heroPreview.backdrop ?: item.imageUrl ?: item.heroPreview.poster
            }
        } else if (useLandscapeAsExpanded) {
            item.metaPreview?.landscapePoster
        } else {
            item.heroPreview.backdrop ?: item.imageUrl ?: item.heroPreview.poster
        }
    } else if (useLandscapeOverlayTreatment && !isCollectionFolder) {
        if (effectiveIgnoreLandscapePoster) {
            effectiveBackdropUrl ?: item.heroPreview.poster
        } else {
            item.metaPreview?.landscapePoster ?: effectiveBackdropUrl ?: item.heroPreview.poster
        }
    } else if (isCollectionFolder && !payload?.coverEmoji.isNullOrBlank()) {
        // Emoji cover folders: never fall back to backdrop for the card poster
        item.imageUrl
    } else {
        item.imageUrl ?: item.heroPreview.poster ?: item.heroPreview.backdrop
    }
    // Spotlight cards: art chosen and cut for their upright shape; null until it is worked out.
    val spotlightMeta = item.metaPreview?.takeIf {
        captionFacts && !isCollectionFolder && !item.imageUrl.isPlaceholder() && !baseImageUrl.isNullOrBlank()
    }
    val spotlightArt = if (spotlightMeta != null && baseImageUrl != null) {
        com.nuvio.tv.core.artwork.rememberSpotlightArt(spotlightMeta, baseImageUrl)
    } else {
        null
    }
    val imageAlignment = remember(spotlightArt) {
        BiasAlignment(spotlightArt?.biasX ?: 0f, spotlightArt?.biasY ?: 0f)
    }
    val imageUrl = when {
        spotlightMeta != null -> spotlightArt?.url
        payload == null -> baseImageUrl
        !payload.focusGifEnabled -> baseImageUrl
        else -> baseImageUrl
    }
    // GIF overlay: shown on top of the base image only when focused and loaded
    val focusGifUrl = when {
        payload == null -> null
        !payload.focusGifEnabled -> null
        collectionFocusedState?.value == true -> payload.focusGifUrl
        else -> null
    }
    val imageContentScale = when (item.payload) {
        is ModernPayload.CollectionFolder -> ContentScale.FillBounds
        else -> ContentScale.Crop
    }
    val maxRequestCardWidth = if (focusedPosterBackdropExpandEnabled) {
        maxOf(cardWidth, expandedCardWidth)
    } else {
        cardWidth
    }
    val imageRequestCardWidth = if (focusedPosterBackdropExpandEnabled && isBackdropExpanded) {
        maxRequestCardWidth
    } else {
        cardWidth
    }
    val requestWidthPx = remember(imageRequestCardWidth, density) {
        with(density) { imageRequestCardWidth.roundToPx() }.coerceAtLeast(1)
    }
    val requestHeightPx = remember(cardHeight, density) {
        with(density) { cardHeight.roundToPx() }.coerceAtLeast(1)
    }

    val revalidationKey = com.nuvio.tv.core.image.rememberImageRevalidationKey(imageUrl)
    // The portrait poster this card shows before it widens: already in memory, so a widening card
    // shows it (cropped) while its wide art loads, instead of a grey box.
    val collapsedPosterUrl = item.imageUrl ?: item.heroPreview.poster ?: item.heroPreview.backdrop
    val collapsedPosterRevalidationKey = com.nuvio.tv.core.image.rememberImageRevalidationKey(collapsedPosterUrl)
    val collapsedPosterWidthPx = remember(cardWidth, density) {
        with(density) { cardWidth.roundToPx() }.coerceAtLeast(1)
    }
    val collapsedPosterMemoryKey = if (
        focusedPosterBackdropExpandEnabled && isBackdropExpanded &&
        !useLandscapeOverlayTreatment && !isCollectionFolder && collapsedPosterUrl != null
    ) {
        cardImageMemoryCacheKey(
            collapsedPosterUrl,
            collapsedPosterWidthPx,
            requestHeightPx,
            item.cardImageFallbackUrl(false),
            collapsedPosterRevalidationKey
        )
    } else {
        null
    }
    var customPosterLoadFailed by remember(imageUrl) { mutableStateOf(false) }
    val imageModel = remember(context, imageUrl, requestWidthPx, requestHeightPx, revalidationKey, isCollectionFolder, collapsedPosterMemoryKey) {
        imageUrl?.let {
            val isLandscapeCustomPoster = useLandscapeOverlayTreatment && !effectiveIgnoreLandscapePoster && !item.metaPreview?.landscapePoster.isNullOrBlank()
            val fallbackUrl = item.cardImageFallbackUrl(isLandscapeCustomPoster)
            val builder = ImageRequest.Builder(context)
                .data(it)
                .crossfade(!UiEffects.lightMode.value)
                .memoryCacheKey(cardImageMemoryCacheKey(it, requestWidthPx, requestHeightPx, fallbackUrl, revalidationKey))
                .size(width = requestWidthPx, height = requestHeightPx)
            if (isCollectionFolder) builder.collectionCover()
            if (revalidationKey > 0) {
                builder.placeholderMemoryCacheKey(
                    cardImageMemoryCacheKey(it, requestWidthPx, requestHeightPx, fallbackUrl, revalidationKey - 1)
                )
            } else if (collapsedPosterMemoryKey != null) {
                builder.placeholderMemoryCacheKey(collapsedPosterMemoryKey)
            }
            builder.build()
        }
    }
    var landscapeLogoLoadFailed by remember(effectiveLogoUrl) { mutableStateOf(false) }
    val shouldPlayTrailerInCard = playTrailerInExpandedCard && !trailerPreviewUrl.isNullOrBlank()
    var trailerFirstFrameRendered by remember(trailerPreviewUrl) { mutableStateOf(false) }

    // A widened expanding-poster row: every card in view loads its wide art and logo ahead, under
    // the same cache keys it will ask for, so moving along the row shows them at once.
    if (expandRowCaption && prefetchWideArt && !isCollectionFolder) {
        val landscapePoster = item.metaPreview?.landscapePoster
        val wideUrl = if (!alwaysShowLandscapeClearlogo && !landscapePoster.isNullOrBlank()) {
            landscapePoster
        } else {
            item.heroPreview.backdrop ?: item.imageUrl ?: item.heroPreview.poster
        }
        val wideRevalidationKey = com.nuvio.tv.core.image.rememberImageRevalidationKey(wideUrl)
        val wideWidthPx = remember(maxRequestCardWidth, density) {
            with(density) { maxRequestCardWidth.roundToPx() }.coerceAtLeast(1)
        }
        val wideLogoHeightPx = remember(cardHeight, density) {
            with(density) { (cardHeight * EXPAND_ROW_LOGO_HEIGHT_FRACTION).roundToPx() }.coerceAtLeast(1)
        }
        val wideLogoWidthPx = remember(maxRequestCardWidth, density) {
            with(density) { (maxRequestCardWidth * 0.62f).roundToPx() }.coerceAtLeast(1)
        }
        val prefetchLogoUrl = effectiveLogoUrl
        LaunchedEffect(wideUrl, wideRevalidationKey, wideWidthPx, requestHeightPx, prefetchLogoUrl, wideLogoWidthPx, wideLogoHeightPx) {
            val loader = context.imageLoader
            if (wideUrl != null) {
                loader.enqueue(
                    ImageRequest.Builder(context)
                        .data(wideUrl)
                        .memoryCacheKey(
                            cardImageMemoryCacheKey(
                                wideUrl,
                                wideWidthPx,
                                requestHeightPx,
                                item.cardImageFallbackUrl(false),
                                wideRevalidationKey
                            )
                        )
                        .size(width = wideWidthPx, height = requestHeightPx)
                        .build()
                )
            }
            if (!prefetchLogoUrl.isNullOrBlank()) {
                loader.enqueue(
                    ImageRequest.Builder(context)
                        .data(prefetchLogoUrl)
                        .memoryCacheKey("${prefetchLogoUrl}_${wideLogoWidthPx}x${wideLogoHeightPx}")
                        .size(width = wideLogoWidthPx, height = wideLogoHeightPx)
                        .build()
                )
            }
        }
    }

    // Use the image model directly — Coil's memory cache handles repeated
    // requests efficiently without needing scroll-aware request swapping.
    val hasImage = !imageUrl.isNullOrBlank() || spotlightMeta != null
    val showExpandRowCaption = expandRowCaption && isBackdropExpanded
    val stripCaptionText = if (stripCaption || showExpandRowCaption) {
        item.metaPreview?.genres?.let(::shortGenres)?.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    } else {
        null
    }
    // Year · IMDb under the genres: spotlight, titled strip and an expanded expanding-poster card.
    val captionFactsText = if (captionFacts || stripCaption || showExpandRowCaption) {
        item.metaPreview?.let { meta ->
            listOfNotNull(
                timelineYear(meta.releaseInfo, meta.released),
                meta.imdbRating?.takeIf { it > 0f }?.let { "IMDb " + String.format("%.1f", it) }
            ).joinToString("  ·  ").takeIf { it.isNotEmpty() }
        }
    } else {
        null
    }
    val captionFactsLift = if (captionFactsText != null) 18.dp else 0.dp
    val stripCaptionLift = (if (stripCaptionText != null) 18.dp else 0.dp) + captionFactsLift
    val hasLandscapeLogo =
        (useLandscapeOverlayTreatment || isBackdropExpanded) &&
            !isCollectionFolder &&
            !effectiveLogoUrl.isNullOrBlank() &&
            !landscapeLogoLoadFailed &&
            !(useLandscapeAsExpanded && !trailerFirstFrameRendered) &&
            (effectiveIgnoreLandscapePoster || isBackdropExpanded || item.metaPreview?.landscapePoster.isNullOrBlank() || customPosterLoadFailed)
    val logoHeightFraction = if (showExpandRowCaption) EXPAND_ROW_LOGO_HEIGHT_FRACTION else 0.34f
    val logoModel = if (hasLandscapeLogo) {
        val logoHeight = cardHeight * logoHeightFraction
        val logoHeightPx = remember(logoHeight, density) {
            with(density) { logoHeight.roundToPx() }.coerceAtLeast(1)
        }
        val maxLogoWidthPx = remember(maxRequestCardWidth, density) {
            with(density) { (maxRequestCardWidth * 0.62f).roundToPx() }.coerceAtLeast(1)
        }
        remember(context, effectiveLogoUrl, maxLogoWidthPx, logoHeightPx) {
            ImageRequest.Builder(context)
                .data(effectiveLogoUrl)
                .crossfade(!UiEffects.lightMode.value)
                .memoryCacheKey("${effectiveLogoUrl}_${maxLogoWidthPx}x${logoHeightPx}")
                .size(width = maxLogoWidthPx, height = logoHeightPx)
                .build()
        }
    } else {
        null
    }
    var longPressTriggered by remember { mutableStateOf(false) }
    val longPressKeyTracker = rememberLongPressKeyTracker()
    // Kept for the long-press quick look, which grows out of this card's rectangle.
    val cardCoordinates = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
    val backgroundCardColor = NuvioTheme.colors.BackgroundCard
    val ringWidth = NuvioTheme.spacing.xxs
    // Only the focused card reads the live accent, so an accent change redraws one
    // card instead of every card on screen.
    val accentFollowsFocus = posterGlowEnabled && (catalogGlowActive || isCollectionFolder)
    val focusRingBorder = com.nuvio.tv.ui.theme.accentFocusBorder(
        ringWidth,
        accentFollowsFocus && collectionFocusedState?.value == true
    )
    val titleMedium = MaterialTheme.typography.titleMedium
    val backgroundPainter = remember(backgroundCardColor) { ColorPainter(backgroundCardColor) }
    val focusedBorder = remember(cardShape, focusRingBorder) {
        Border(
            border = focusRingBorder,
            shape = cardShape
        )
    }
    val isFastScrollingState = LocalFastScrollActive.current
    val loadedCover = if (isCollectionFolder || catalogGlowActive) {
        remember(imageModel) { mutableStateOf<Image?>(null) }
    } else {
        null
    }
    val cardFocusGlow = when {
        payload != null -> rememberArtworkBackedFocusGlow(
            cover = loadedCover?.value,
            isFocused = collectionFocusedState?.value == true,
            fallbackSeed = "${item.title}:${payload.collectionTitle}",
            enabled = payload.focusGlowEnabled
        )
        catalogGlowActive && !lightModeActive -> rememberArtworkBackedFocusGlow(
            cover = loadedCover?.value,
            isFocused = collectionFocusedState?.value == true,
            fallbackSeed = item.title,
            enabled = catalogGlowActive,
            // Posters sit close together: a soft, short glow keeps the row calm.
            elevation = 12.dp,
            strength = 0.45f
        )
        else -> Glow.None
    }
    // The accent follows the poster in focus right away; the hero catches up later
    // with the same artwork, so the colour does not change twice.
    if (accentFollowsFocus && collectionFocusedState?.value == true) {
        com.nuvio.tv.ui.theme.PosterAccentEffect(
            imageUrl = item.heroPreview.poster ?: item.heroPreview.backdrop ?: imageUrl,
            settleMillis = 0L,
            logoUrl = com.nuvio.tv.core.artwork.ArtworkChoices.forId(item.metaPreview?.id)?.logo ?: item.heroPreview.logo
        )
    }
    val titleStyle = remember(titleMedium) {
        titleMedium.copy(fontWeight = FontWeight.Medium)
    }
    val titleSmall = MaterialTheme.typography.titleSmall
    val labelTitleStyle = remember(titleSmall) { titleSmall.posterTitleStyle() }

    // Focus of this card for the focus light / dimming (Legacy GFX_CARD).
    var depthFocused by remember { mutableStateOf(false) }
    val cardBaseModifier = (if (showLabels) {
        Modifier.fillMaxWidth()
    } else {
        modifier
            .animatedWidth(animatedCardWidthState)
            .recompositionHighlighter()
    })
        .height(cardHeight)
        .onPlaced { cardCoordinates[0] = it }
        .focusRequester(focusRequester)
        .onFocusChanged {
            cardFocusedRef[0] = it.isFocused
            depthFocused = it.isFocused
            collectionFocusedState?.value = it.isFocused
            onFocusStateChanged(it.isFocused)
            if (it.isFocused) {
                onFocused()
            }
        }
        .onPreviewKeyEvent { event ->
            val native = event.nativeKeyEvent
            if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                if (focusedPosterBackdropExpandEnabled && shouldResetBackdropTimer(event.key)) {
                    onBackdropInteraction()
                }
                if (native.keyCode == AndroidKeyEvent.KEYCODE_MENU) {
                    longPressTriggered = true
                    PosterAnchor.capture(cardCoordinates[0])
                    onLongPress()
                    return@onPreviewKeyEvent true
                }
            }
            if (longPressKeyTracker.handle(native, ::isSelectKey) {
                    longPressTriggered = true
                    PosterAnchor.capture(cardCoordinates[0])
                    onLongPress()
                }
            ) {
                if (native.action == AndroidKeyEvent.ACTION_UP) {
                    longPressTriggered = false
                }
                return@onPreviewKeyEvent true
            }
            if (native.action == AndroidKeyEvent.ACTION_UP &&
                longPressTriggered &&
                (isSelectKey(native.keyCode) || native.keyCode == AndroidKeyEvent.KEYCODE_MENU)
            ) {
                longPressTriggered = false
                return@onPreviewKeyEvent true
            }
            false
        }
    val cardDepthModifier = Modifier.nuvioCardDepth(
        shape = cardShape,
        surface = CardDepthSurface.POSTERS,
        style = cardDepthStyle,
        focused = depthFocused
    )

    val renderCard: @Composable () -> Unit = {
        LightweightBoxCard(
            onClick = {
                if (longPressTriggered) {
                    longPressTriggered = false
                } else {
                    onClick()
                }
            },
            modifier = cardBaseModifier,
            shape = cardShape,
            containerColor = backgroundCardColor,
            focusedBorder = if (rowDrawsFrame) Border.None else focusedBorder,
            focusedGlow = cardFocusGlow,
            focusedScale = if (catalogGlowActive && !lightModeActive) MODERN_POSTER_FOCUS_SCALE else 1f,
            suppressFocusChrome = isFastScrollingState,
            contentModifier = cardDepthModifier
        ) {
            val isPlaceholderItem = item.imageUrl.isPlaceholder()
            val hasOverlayMedia = !focusGifUrl.isNullOrBlank() || shouldPlayTrailerInCard
            val mediaLayerModifier = remember(hasLandscapeLogo, hasOverlayMedia, captionFacts) {
                if (hasLandscapeLogo && !hasOverlayMedia && !captionFacts) {
                    Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            onDrawWithContent {
                                drawContent()
                                drawRect(brush = MODERN_LANDSCAPE_LOGO_GRADIENT, size = size)
                            }
                        }
                } else {
                    Modifier.fillMaxSize()
                }
            }

            if (isPlaceholderItem) {
                val effectivePlaceholderShimmerOffsetState =
                    placeholderShimmerOffsetState ?: rememberPlaceholderShimmerOffsetState(
                        label = "placeholderShimmer"
                    )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .placeholderCardShimmer(effectivePlaceholderShimmerOffsetState)
                )
            } else if (hasImage) {
                AsyncImage(
                    model = imageModel,
                    contentDescription = item.title,
                    modifier = mediaLayerModifier,
                    placeholder = backgroundPainter,
                    error = backgroundPainter,
                    fallback = backgroundPainter,
                    contentScale = imageContentScale,
                    alignment = imageAlignment,
                    onSuccess = loadedCover?.let { cover ->
                        { success: AsyncImagePainter.State.Success -> cover.value = success.result.image }
                    },
                    onError = {
                        if (!item.metaPreview?.landscapePoster.isNullOrBlank() || !item.metaPreview?.rawPosterUrl.isNullOrBlank()) {
                            customPosterLoadFailed = true
                        }
                    }
                )
            } else if (isCollectionFolder && !payload?.coverEmoji.isNullOrBlank()) {
                Box(
                    modifier = mediaLayerModifier,
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = payload!!.coverEmoji!!,
                        fontSize = 48.sp
                    )
                }
            } else {
                MonochromePosterPlaceholder(modifier = mediaLayerModifier)
            }

            // GIF overlay: renders on top of image or emoji, visible only once loaded
            if (!focusGifUrl.isNullOrBlank()) {
                val gifModel = remember(context, focusGifUrl, requestWidthPx, requestHeightPx) {
                    ImageRequest.Builder(context)
                        .data(focusGifUrl)
                        .memoryCacheKey("${focusGifUrl}_${requestWidthPx}x${requestHeightPx}")
                        .size(width = requestWidthPx, height = requestHeightPx)
                        .build()
                }
                var gifLoaded by remember(focusGifUrl) { mutableStateOf(false) }
                val gifAlpha by animateFloatAsState(
                    targetValue = if (gifLoaded) 1f else 0f,
                    animationSpec = tween(durationMillis = 200),
                    label = "gifFadeIn"
                )
                AsyncImage(
                    model = gifModel,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = gifAlpha },
                    contentScale = imageContentScale,
                    onSuccess = { gifLoaded = true }
                )
            }

            if (shouldPlayTrailerInCard) {
                key(trailerPreviewUrl) {
                    TrailerPlayer(
                        trailerUrl = trailerPreviewUrl,
                        trailerAudioUrl = trailerPreviewAudioUrl,
                        isPlaying = true,
                        onEnded = onTrailerEnded,
                        onFirstFrameRendered = { trailerFirstFrameRendered = true },
                        muted = focusedPosterBackdropTrailerMuted,
                        cropToFill = true,
                        overscanZoom = MODERN_TRAILER_OVERSCAN_ZOOM,
                        // Trailers of scope films carry black bars inside the 16:9 frame; find them
                        // and zoom them off.
                        autoCropLetterbox = true,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            if (captionFacts && !isPlaceholderItem) {
                com.nuvio.tv.ui.components.SpotlightShade(
                    imageUrl = imageUrl,
                    biasX = imageAlignment.horizontalBias,
                    biasY = imageAlignment.verticalBias,
                    revalidationKey = revalidationKey,
                    artHidden = shouldPlayTrailerInCard && trailerFirstFrameRendered,
                    fallback = MODERN_LANDSCAPE_LOGO_GRADIENT
                )
            }

            if (hasLandscapeLogo && hasOverlayMedia && !captionFacts) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind { drawRect(brush = MODERN_LANDSCAPE_LOGO_GRADIENT, size = size) }
                )
            }

            if (stripCaptionText != null && !captionFacts && !(hasLandscapeLogo && hasOverlayMedia)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawBehind { drawRect(brush = MODERN_LANDSCAPE_LOGO_GRADIENT, size = size) }
                )
            }

            // Spotlight cards centre the logo and facts; every other card keeps them on the left.
            val captionAlignment = if (captionFacts) Alignment.BottomCenter else Alignment.BottomStart
            if (hasLandscapeLogo) {
                var logoAspect by remember(effectiveLogoUrl) { mutableStateOf<Float?>(null) }
                AsyncImage(
                    model = logoModel,
                    contentDescription = item.title,
                    onSuccess = { success ->
                        val logo = success.result.image
                        if (captionFacts && logo.width > 0 && logo.height > 0) {
                            logoAspect = logo.width.toFloat() / logo.height
                        }
                    },
                    onError = { landscapeLogoLoadFailed = true },
                    modifier = Modifier
                        .align(captionAlignment)
                        .padding(bottom = stripCaptionLift)
                        .fillMaxWidth(0.62f)
                        .height(cardHeight * logoHeightFraction)
                        .padding(
                            start = 10.dp,
                            end = 10.dp,
                            // With a caption under it the logo sits just above the genres line:
                            // the caption starts spacing.sm up and is ~18 dp tall (stripCaptionLift).
                            bottom = if (stripCaptionText != null) NuvioTheme.spacing.sm + 6.dp else NuvioTheme.spacing.sm
                        )
                        .then(
                            if (captionFacts) Modifier.spotlightLogoShade(logoAspect) else Modifier
                        ),
                    contentScale = ContentScale.Fit,
                    // A wide logo is shorter than its box: keep it on the box's floor next to the caption.
                    alignment = when {
                        captionFacts -> Alignment.BottomCenter
                        stripCaptionText != null -> Alignment.BottomStart
                        else -> Alignment.CenterStart
                    }
                )
            } else if ((useLandscapeOverlayTreatment || isBackdropExpanded) && !isCollectionFolder && !(useLandscapeAsExpanded && !trailerFirstFrameRendered) && (effectiveIgnoreLandscapePoster || item.metaPreview?.landscapePoster.isNullOrBlank() || customPosterLoadFailed)) {
                val overlayTitleStyle = remember(item.title, titleStyle) {
                    titleStyle.copy(textDirection = item.title.contentTextDirection())
                }
                NuvioFastText(
                    text = item.title,
                    style = if (captionFacts) overlayTitleStyle.copy(textAlign = TextAlign.Center) else overlayTitleStyle,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(captionAlignment)
                        .padding(bottom = stripCaptionLift)
                        .fillMaxWidth(0.62f)
                        .padding(start = 10.dp, end = 10.dp, bottom = NuvioTheme.spacing.md)
                )
            }

            if (stripCaptionText != null) {
                Text(
                    text = stripCaptionText,
                    color = Color.White.copy(alpha = 0.82f),
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = if (captionFacts) TextAlign.Center else null,
                    modifier = Modifier
                        .align(captionAlignment)
                        .padding(bottom = captionFactsLift)
                        .fillMaxWidth(0.8f)
                        .padding(start = if (captionFacts) 10.dp else 12.dp, end = 10.dp, bottom = NuvioTheme.spacing.sm)
                )
            }
            if (captionFactsText != null) {
                Text(
                    text = captionFactsText,
                    color = Color.White.copy(alpha = 0.68f),
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .align(captionAlignment)
                        .padding(start = if (captionFacts) 10.dp else 12.dp, end = 10.dp, bottom = NuvioTheme.spacing.sm)
                )
            }

            if ((captionFacts || expandRowCaption) && !isCollectionFolder && !networkLogo.isNullOrBlank()) {
                // The hero is hidden in these rows. An expanding poster gets the logo once it is
                // wide, with its other facts; a playing trailer clears it away.
                CardNetworkLogo(
                    url = networkLogo,
                    asIcon = networkLogoIsIcon,
                    atTop = captionFacts,
                    visible = (if (expandRowCaption) isBackdropExpanded else depthFocused) &&
                        !(shouldPlayTrailerInCard && trailerFirstFrameRendered)
                )
            }

            if (cornerRank != null && !isPlaceholderItem) {
                ModernRankCornerBadge(
                    rank = cornerRank,
                    cardHeight = cardHeight,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .zIndex(2f)
                )
            }

            if (isWatched) {
                WatchedMarker(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = NuvioTheme.spacing.sm, top = NuvioTheme.spacing.sm)
                        .zIndex(2f)
                )
            } else if (isInLibrary) {
                LibraryMarker(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = NuvioTheme.spacing.sm, top = NuvioTheme.spacing.sm)
                        .zIndex(2f)
                )
            }
        }
    }

    if (showLabels) {
        Column(
            modifier = modifier
                .animatedWidth(animatedCardWidthState)
                .recompositionHighlighter()
        ) {
            renderCard()
            val reservesLabelSpace = item.imageUrl.isPlaceholder()
            if (item.title.isNotBlank() || reservesLabelSpace) {
                val resolvedLabelTitleStyle = remember(item.title, labelTitleStyle) {
                    labelTitleStyle.copy(textDirection = item.title.contentTextDirection())
                }
                val labelSmallStyle = MaterialTheme.typography.labelMedium
                val labelHorizontalPadding = NuvioTheme.spacing.xs
                NuvioFastText(
                    text = item.title,
                    style = resolvedLabelTitleStyle,
                    color = NuvioTheme.colors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        top = NuvioTheme.spacing.sm,
                        start = labelHorizontalPadding,
                        end = labelHorizontalPadding
                    )
                )
                (item.subtitle?.takeIf { it.isNotBlank() } ?: "".takeIf { reservesLabelSpace })?.let { subtitle ->
                    val resolvedSubtitleStyle = remember(subtitle, labelSmallStyle) {
                        labelSmallStyle.copy(textDirection = subtitle.contentTextDirection())
                    }
                    NuvioFastText(
                        text = subtitle,
                        style = resolvedSubtitleStyle,
                        color = NuvioTheme.colors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(
                            top = NuvioTheme.spacing.xxs,
                            start = labelHorizontalPadding,
                            end = labelHorizontalPadding
                        )
                    )
                }
            }
        }
    } else {
        renderCard()
    }
}


/**
 * Keys that should collapse an expanded poster so navigation can re-arm expand.
 *
 * Select keys (Center / Enter) are intentionally excluded: holding them opens the
 * action menu / long-press options. Resetting the expand timer on those keys made
 * the Expanded Card collapse and re-expand (and restart trailers) while the menu
 * was opening (#2574).
 */
private fun shouldResetBackdropTimer(key: Key): Boolean {
    return when (key) {
        Key.DirectionUp,
        Key.DirectionDown,
        Key.DirectionLeft,
        Key.DirectionRight -> true
        else -> false
    }
}

private fun isSelectKey(keyCode: Int): Boolean {
    return keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_ENTER ||
        keyCode == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
}

/**
 * Modifier.width(width.value) that reads the width while measuring. The expand-on-focus width
 * animation then re-lays out the card on each frame instead of recomposing all of it.
 */
private fun Modifier.animatedWidth(width: State<Dp>): Modifier = this then AnimatedWidthElement(width)

private data class AnimatedWidthElement(val width: State<Dp>) : ModifierNodeElement<AnimatedWidthNode>() {
    override fun create() = AnimatedWidthNode(width)

    override fun update(node: AnimatedWidthNode) {
        node.width = width
    }
}

// Measures exactly like the node behind Modifier.width: a fixed width, coerced into the incoming
// constraints, with the incoming height constraints passed through.
private class AnimatedWidthNode(var width: State<Dp>) : LayoutModifierNode, Modifier.Node() {
    private fun Density.widthPx() = width.value.roundToPx().coerceAtLeast(0)

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val placeable = measurable.measure(constraints.constrain(Constraints.fixedWidth(widthPx())))
        return layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    }

    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = widthPx()

    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurable: IntrinsicMeasurable, height: Int) = widthPx()

    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) =
        measurable.minIntrinsicHeight(width)

    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurable: IntrinsicMeasurable, width: Int) =
        measurable.maxIntrinsicHeight(width)
}


/** How much a focused poster grows while the poster glow is on. */
// Legacy shows focus with the frame alone; cards keep their size.
private const val MODERN_POSTER_FOCUS_SCALE = 1f


/**
 * The focus frame of a row whose cards slide into it: it stays at the row's start and is as wide as
 * the card in focus. It hides while the page fast-scrolls, like the cards' own frames.
 */
@Composable
private fun ModernPinnedRowFrame(
    focusedIndex: State<Int>,
    listState: LazyListState,
    startPadding: Dp,
    cardHeight: Dp,
    cornerRadius: Dp,
    /** Ranking rows: the room before every card, filled by a number on the first [numberedCards]. */
    numberSlotPx: Int = 0,
    numberedCards: Int = 0,
    /** Cards from the row's start that are framed at 16:9, whatever their width is at the moment. */
    wideCards: Int = 0,
    /** Free space between the card and a thinner line around it; null draws the line on the card's edge. */
    gap: Dp? = null,
    modifier: Modifier = Modifier
) {
    val hasFocus by remember(focusedIndex) { derivedStateOf { focusedIndex.value >= 0 } }
    if (!hasFocus) return
    val accentFollowsFocus by com.nuvio.tv.ui.theme.PosterAccentController.enabled.collectAsState()
    val border = com.nuvio.tv.ui.theme.accentFocusBorder(
        if (gap != null) EXPAND_ROW_FRAME_LINE else NuvioTheme.spacing.xxs,
        accentFollowsFocus
    )
    val hidden = LocalFastScrollActive.current
    // The card in focus can be off screen for a moment while a key is held.
    val lastWidth = remember(listState) { intArrayOf(0) }
    Box(
        // The widths are read while drawing, after the list is laid out: a card that has just
        // widened never shows a frame of its old width.
        modifier.drawBehind {
            val index = focusedIndex.value
            if (index < 0 || hidden.value) return@drawBehind
            listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.let {
                lastWidth[0] = it.size - if (index < numberedCards) numberSlotPx else 0
            }
            val width = if (index < wideCards) (cardHeight * (16f / 9f)).roundToPx().toFloat() else lastWidth[0].toFloat()
            if (width <= 0f) return@drawBehind
            val start = (startPadding.roundToPx() + numberSlotPx).toFloat()
            // From the card's edge to the middle of the line.
            val outset = if (gap != null) gap.toPx() + border.width.toPx() / 2f else 0f
            val radius = cornerRadius.toPx() + outset
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - start - width else start
            // Inset, so that the gradient spans the card and not the whole row.
            inset(
                left = left - outset,
                top = -outset,
                right = size.width - left - width - outset,
                bottom = size.height - cardHeight.roundToPx() - outset
            ) {
                drawRoundRect(
                    brush = border.brush,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(border.width.toPx())
                )
            }
        }
    )
}

/** Last card of a row cut at [MODERN_ROW_ITEM_LIMIT]: opens the whole catalog like a collection. */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun ModernShowAllCard(
    width: Dp,
    height: Dp,
    cornerRadius: Dp,
    /** The row draws one fixed focus frame; the card draws none of its own. */
    rowDrawsFrame: Boolean,
    focusRequester: FocusRequester,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(cornerRadius)
    val accent = NuvioTheme.colors.Secondary
    androidx.tv.material3.Surface(
        onClick = onClick,
        modifier = Modifier
            .width(width)
            .height(height)
            .focusRequester(focusRequester)
            .onFocusChanged { if (it.isFocused) onFocused() },
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(shape),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.08f),
            focusedContainerColor = accent.copy(alpha = 0.22f),
            contentColor = Color.White,
            focusedContentColor = Color.White
        ),
        border = androidx.tv.material3.ClickableSurfaceDefaults.border(
            border = androidx.tv.material3.Border(
                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                shape = shape
            ),
            focusedBorder = if (rowDrawsFrame) {
                Border.None
            } else {
                Border(
                    border = androidx.compose.foundation.BorderStroke(3.dp, accent),
                    shape = shape
                )
            }
        ),
        // Like the other cards in a row: focus shows as a frame, the card does not grow.
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1f)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            androidx.tv.material3.Icon(
                imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(32.dp)
            )
            Text(
                text = androidx.compose.ui.res.stringResource(com.nuvio.tv.R.string.home_row_show_all),
                modifier = Modifier.padding(top = 10.dp),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                maxLines = 2
            )
        }
    }
}


/** Logo height on a widened expanding-poster card, as a share of the card height. */
private const val EXPAND_ROW_LOGO_HEIGHT_FRACTION = 0.17f

/** The selector's demo in the row style menu: the row takes its new shape first, then steps. */
private const val ROW_SELECTOR_DEMO_DELAY_MS = 450L
private const val ROW_SELECTOR_DEMO_HOLD_MS = 700L

private const val LEAD_PRELOAD_ATTEMPTS = 4
private const val LEAD_PRELOAD_DELAY_MS = 900L

/** Where a row stood when its style menu opened, and the look it had then. */
private class RowPlaceBeforeMenu(
    val shape: List<Any?>,
    /** The first card on screen, found again by key: a timeline puts the cards in another order. */
    val itemKey: String?,
    val index: Int,
    val offset: Int
)

private suspend fun LazyListState.returnTo(
    place: RowPlaceBeforeMenu,
    row: HeroCarouselRow,
    spring: androidx.compose.animation.core.AnimationSpec<Float>
) {
    val index = row.items.list.indexOfFirst { it.key == place.itemKey }.takeIf { it >= 0 } ?: place.index
    if (firstVisibleItemIndex == index && firstVisibleItemScrollOffset == place.offset) return
    val card = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    try {
        if (card != null) {
            animateScrollBy((card.offset + place.offset).toFloat(), spring)
        } else {
            animateScrollToItem(index, place.offset)
        }
    } catch (interrupted: kotlinx.coroutines.CancellationException) {
        // Focus coming back to the card stops the scroll half way; the row still has to arrive.
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        scrollToItem(index, place.offset)
    }
}
