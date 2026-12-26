package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.ui.components.AutoScrollingText
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.nuvio.tv.R
import com.nuvio.tv.core.poster.CustomPosterUrlResolver
import com.nuvio.tv.core.util.formatRuntimeMinutes
import com.nuvio.tv.ui.components.glass.GlassShape
import com.nuvio.tv.ui.components.glass.overlayGlass
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.theme.UiEffects
import com.nuvio.tv.ui.util.keepLtr
import com.nuvio.tv.ui.util.localizeEpisodeTitle
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat

/** What the info panel shows of the source playing now. */
data class PlayerInfoPanelData(
    val stream: StreamInfoData,
    val poster: String?,
    /** The addon, or for an IPTV copy the account. */
    val sourceName: String?,
    val durationMs: Long,
    /** Shown when [poster] cannot be loaded. */
    val posterFallback: String? = null
)

/**
 * The title's poster for the panel, best first: from the custom poster source when the panel
 * [useCustom], then the title's own. [opened] is what the screen before the player showed; it may
 * itself be from that source, so it only stands in when it is not.
 */
internal fun infoPanelPosters(
    pattern: String,
    useCustom: Boolean,
    contentId: String?,
    imdbId: String?,
    contentType: String?,
    original: String?,
    opened: String?
): List<String> {
    val custom = if (pattern.isBlank() || contentId.isNullOrBlank()) {
        null
    } else {
        CustomPosterUrlResolver.resolve(
            pattern = pattern,
            ids = CustomPosterUrlResolver.extractIds(contentId, explicitImdbId = imdbId),
            type = if (contentType.equals("movie", ignoreCase = true)) "movie" else "series"
        )
    }
    val openedOwn = opened?.takeUnless { pattern.isNotBlank() && hostOf(it) == hostOf(pattern) }
    return listOfNotNull(custom.takeIf { useCustom }, original ?: openedOwn).filter { it.isNotBlank() }.distinct()
}

private fun hostOf(url: String): String =
    url.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore(':').lowercase()

/** One fact of the panel's last line. When the line is too long, the lowest [dropOrder] goes first; null stays. */
internal data class InfoPanelFact(val text: String, val dropOrder: Int? = null)

internal fun infoPanelFacts(
    data: PlayerInfoPanelData,
    detailed: Boolean,
    durationLabel: String?,
    sizeLabel: String?
): List<InfoPanelFact> {
    val stream = data.stream
    val channels = when (stream.audioChannels) {
        "Mono" -> "1.0"
        "Stereo" -> "2.0"
        else -> stream.audioChannels
    }
    val resolution = if (stream.videoWidth != null && stream.videoHeight != null) {
        resolutionLabel(stream.videoWidth, stream.videoHeight)
    } else {
        null
    }
    val source = data.sourceName?.trim()
    val facts = if (detailed) {
        listOf(
            durationLabel to null,
            resolution to null,
            stream.videoCodec to 5,
            stream.videoHdr to null,
            stream.videoFrameRate?.let { "${plainNumber(it.toDouble())} fps" } to 2,
            (stream.videoBitrate ?: stream.fileBitrate)?.let { formatBitrate(it) } to 4,
            listOfNotNull(stream.audioCodec, channels).joinToString(" ") to null,
            stream.audioSampleRate?.takeIf { it > 0 }?.let { "${plainNumber(it / 1000.0)} kHz" } to 1,
            sizeLabel to 3,
            source to null
        )
    } else {
        listOf(durationLabel to null, resolution to null, channels to null, source to null)
    }
    return facts.mapNotNull { (text, order) -> text?.takeIf { it.isNotBlank() }?.let { InfoPanelFact(it, order) } }
}

/** [facts] without the least important ones, until what is left [fits]. */
internal fun factsThatFit(facts: List<InfoPanelFact>, fits: (List<InfoPanelFact>) -> Boolean): List<InfoPanelFact> {
    var left = facts
    while (!fits(left)) {
        val next = left.filter { it.dropOrder != null }.minByOrNull { it.dropOrder!! } ?: return left
        left = left - next
    }
    return left
}

/** The HDR format on screen. A Dolby Vision file played through its base layer is what that layer is. */
internal fun shownHdrFormat(dolbyVisionInfo: String?, colorTransfer: Int?): String? = when {
    dolbyVisionInfo != null -> when (dolbyVisionInfo.substringAfter("→ ", "").substringBefore(" ")) {
        "HDR10" -> "HDR10"
        "HLG" -> "HLG"
        "SDR" -> null
        else -> "Dolby Vision"
    }
    colorTransfer == C.COLOR_TRANSFER_ST2084 -> "HDR10"
    colorTransfer == C.COLOR_TRANSFER_HLG -> "HLG"
    else -> null
}

/** Up to three decimals, without empty ones: 23.976, 24, 44.1 (with the language's decimal mark). */
private fun plainNumber(value: Double): String =
    NumberFormat.getNumberInstance().apply { maximumFractionDigits = 3 }
        .format(BigDecimal(value).setScale(3, RoundingMode.HALF_UP))

private const val FACT_SEPARATOR = "  •  "

private fun factsLine(facts: List<InfoPanelFact>, durationLabel: String?): AnnotatedString = buildAnnotatedString {
    facts.forEachIndexed { index, fact ->
        if (index > 0) append(FACT_SEPARATOR)
        if (index == 0 && fact.text == durationLabel) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Color.White)) { append(fact.text.keepLtr()) }
        } else {
            append(fact.text.keepLtr())
        }
    }
}

/**
 * The panel that takes the bar's place when Down is pressed on its buttons: the poster, what is
 * playing and a line about the source. Up goes back to the bar, Down past the last button closes it.
 */
@Composable
internal fun PlayerInfoPanel(
    visible: Boolean,
    data: PlayerInfoPanelData?,
    detailed: Boolean,
    title: String,
    season: Int?,
    episode: Int?,
    episodeTitle: String?,
    description: String?,
    hasNextEpisode: Boolean,
    playbackPaused: Boolean,
    onRestart: () -> Unit,
    onPlayNextEpisode: () -> Unit,
    onReturnToControls: () -> Unit,
    onClose: () -> Unit,
    onResetHideTimer: () -> Unit,
    modifier: Modifier = Modifier,
    panelModifier: Modifier = Modifier
) {
    // Kept for the fade out, when the state has already let go of it.
    var shown by remember { mutableStateOf(data) }
    if (data != null && data != shown) shown = data
    val lightMode by UiEffects.lightMode.collectAsState()
    AnimatedVisibility(
        visible = visible,
        enter = if (lightMode) fadeIn(tween(180)) else fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 8 },
        exit = fadeOut(tween(150)),
        modifier = modifier
    ) {
        val panel = shown ?: return@AnimatedVisibility
        val restartRequester = remember { FocusRequester() }
        val nextRequester = remember { FocusRequester() }
        var nextFocused by remember { mutableStateOf(false) }
        val open by rememberUpdatedState(visible)
        LaunchedEffect(visible) {
            if (visible) restartRequester.requestFocusAfterFrames()
        }
        Row(
            modifier = Modifier
                .padding(start = 32.dp, end = 32.dp, bottom = 28.dp)
                .then(panelModifier)
                .fillMaxWidth()
                .height(156.dp)
                .overlayGlass(GlassShape, NuvioTheme.colors.Secondary)
                .onPreviewKeyEvent { event ->
                    val key = event.nativeKeyEvent
                    if (open && key.action == KeyEvent.ACTION_DOWN) onResetHideTimer()
                    val direction = key.keyCode == KeyEvent.KEYCODE_DPAD_UP || key.keyCode == KeyEvent.KEYCODE_DPAD_DOWN ||
                        key.keyCode == KeyEvent.KEYCODE_DPAD_LEFT || key.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT
                    if (!direction) return@onPreviewKeyEvent false
                    // The press that opened the panel may still be held down.
                    if (!open || key.action != KeyEvent.ACTION_DOWN || key.repeatCount > 0) return@onPreviewKeyEvent true
                    when (key.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN ->
                            if (hasNextEpisode && !nextFocused) runCatching { nextRequester.requestFocus() } else onClose()
                        KeyEvent.KEYCODE_DPAD_UP ->
                            if (nextFocused) runCatching { restartRequester.requestFocus() } else onReturnToControls()
                    }
                    true
                }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            var postersFailed by remember(panel.poster, panel.posterFallback) { mutableStateOf(0) }
            val poster = listOfNotNull(panel.poster, panel.posterFallback).getOrNull(postersFailed)
            if (!poster.isNullOrBlank()) {
                AsyncImage(
                    model = poster,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { postersFailed++ },
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(88.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
                Spacer(Modifier.width(18.dp))
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(vertical = 2.dp)
            ) {
                val context = LocalContext.current
                val heading = if (season != null && episode != null) {
                    val code = stringResource(R.string.season_episode_format, season, episode)
                    val name = episodeTitle?.takeIf { it.isNotBlank() }?.localizeEpisodeTitle(context)
                    if (name != null) "$code - $name" else "$code - $title"
                } else {
                    title
                }
                Text(
                    text = heading,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!description.isNullOrBlank()) {
                    // A longer text scrolls as in the home hero, but only while paused: during playback
                    // the panel closes before there is time to read on.
                    AutoScrollingText(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.7f),
                        maxLines = 4,
                        autoScrollEnabled = playbackPaused && !lightMode,
                        paused = { !open },
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                InfoPanelFactsLine(panel, detailed)
            }
            Spacer(Modifier.width(18.dp))
            Column(
                modifier = Modifier.width(170.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InfoPanelButton(
                    text = stringResource(R.string.player_info_restart),
                    icon = Icons.Default.PlayArrow,
                    onClick = onRestart,
                    modifier = Modifier.focusRequester(restartRequester)
                )
                if (hasNextEpisode) {
                    InfoPanelButton(
                        text = stringResource(R.string.player_info_next_episode),
                        icon = Icons.Default.SkipNext,
                        onClick = onPlayNextEpisode,
                        modifier = Modifier
                            .focusRequester(nextRequester)
                            .onFocusChanged { nextFocused = it.isFocused }
                    )
                }
            }
        }
    }
}

@Composable
private fun InfoPanelFactsLine(panel: PlayerInfoPanelData, detailed: Boolean) {
    val durationLabel = formatRuntimeMinutes(((panel.durationMs + 30_000L) / 60_000L).toInt())
    val sizeLabel = panel.stream.fileSize?.takeIf { it > 0 }?.let { formatFileSize(it) }
    val facts = remember(panel, detailed, durationLabel, sizeLabel) {
        infoPanelFacts(panel, detailed, durationLabel, sizeLabel)
    }
    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium)
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val room = constraints.maxWidth
        val line = remember(facts, room, style) {
            factsLine(
                factsThatFit(facts) { left ->
                    measurer.measure(factsLine(left, durationLabel), style, maxLines = 1, softWrap = false).size.width <= room
                },
                durationLabel
            )
        }
        Text(
            text = line,
            style = style,
            color = Color.White.copy(alpha = 0.92f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun InfoPanelButton(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(percent = 50)
    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        colors = ButtonDefaults.colors(
            containerColor = Color.White.copy(alpha = 0.10f),
            contentColor = Color.White,
            focusedContainerColor = NuvioTheme.colors.Secondary,
            focusedContentColor = NuvioTheme.colors.OnSecondary
        ),
        shape = ButtonDefaults.shape(shape = shape),
        scale = ButtonDefaults.scale(focusedScale = 1f)
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.height(18.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp, end = 14.dp)
        )
    }
}
