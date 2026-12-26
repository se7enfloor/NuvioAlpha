package com.nuvio.tv.ui.screens.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.player.autosync.AutoSyncState
import com.nuvio.tv.ui.screens.player.autosync.AutoSyncSyncedSubtitle
import kotlinx.coroutines.delay

/** How long a finished subtitle status ("synced", "could not sync") stays before it fades. */
private const val SUBTITLE_STATUS_RESULT_MS = 4_000L

private sealed interface SubtitleStatus {
    data class Searching(val language: String?) : SubtitleStatus
    data object Syncing : SubtitleStatus
    data class Synced(val service: String?, val offsetMs: Long?) : SubtitleStatus
    data class AlreadyInSync(val service: String?) : SubtitleStatus
    data object Failed : SubtitleStatus
}

/**
 * The pill beside the player clock (Nuvio Legacy): "Türkçe altyazılar aranıyor…" while the
 * addon subtitles load, "Eşitleniyor…" while AutoSync works on the chosen subtitle, then
 * "✓ Altyazı senkronize edildi · service · +0,96 s", which fades after a few seconds.
 */
@Composable
internal fun SubtitleStatusPillHost(
    viewModel: PlayerViewModel,
    uiState: PlayerUiState,
    visible: Boolean
) {
    val syncStatus by AutoSyncSyncedSubtitle.status.collectAsState()
    val syncDetails by AutoSyncSyncedSubtitle.details.collectAsState()
    val selected = uiState.selectedAddonSubtitle

    val preferredLanguage = uiState.subtitleStyle.preferredLanguage
        .takeIf { it.isNotBlank() && !it.equals("none", ignoreCase = true) }
    val current: SubtitleStatus? = when {
        syncStatus != null -> {
            val run = syncStatus!!
            val service = (uiState.addonSubtitles.firstOrNull { it.url == run.url } ?: selected)
                ?.addonName?.takeIf { it.isNotBlank() }
            when (run.state) {
                AutoSyncState.IN_PROGRESS -> SubtitleStatus.Syncing
                AutoSyncState.SYNCED, AutoSyncState.PARTIAL -> SubtitleStatus.Synced(
                    service = service,
                    offsetMs = syncDetails?.takeIf { it.url == run.url && it.applied }
                        ?.offsetMsAt(viewModel.playbackTimeline.value.currentPosition)
                )
                AutoSyncState.NOT_NEEDED -> SubtitleStatus.AlreadyInSync(service)
                AutoSyncState.NO_FIT, AutoSyncState.NO_REFERENCE, AutoSyncState.FAILED -> SubtitleStatus.Failed
                AutoSyncState.DISABLED -> null
            }
        }
        // The list may still load for the subtitle window alone, with nothing being looked for.
        preferredLanguage != null && viewModel.controller.isSearchingAddonSubtitle(uiState) ->
            SubtitleStatus.Searching(com.nuvio.tv.ui.util.languageCodeToName(preferredLanguage))
        else -> null
    }

    // A finished result shows for a few seconds; the next status brings the pill back.
    val isResult = current is SubtitleStatus.Synced || current is SubtitleStatus.AlreadyInSync ||
        current is SubtitleStatus.Failed
    // Each mark is a new Status object, so the timer runs once per result, not per offset change.
    val resultRun = if (isResult) syncStatus else null
    var expiredRun by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(resultRun) {
        if (resultRun != null) {
            delay(SUBTITLE_STATUS_RESULT_MS)
            expiredRun = resultRun
        }
    }
    // Keep the last text while the pill fades out.
    var shown by remember { mutableStateOf<SubtitleStatus?>(null) }
    if (current != null) shown = current
    val pillVisible = visible && current != null && !(resultRun != null && expiredRun === resultRun)

    AnimatedVisibility(
        visible = pillVisible,
        enter = fadeIn(animationSpec = tween(220)),
        exit = fadeOut(animationSpec = tween(400))
    ) {
        shown?.let { SubtitleStatusPill(it) }
    }
}

@Composable
private fun SubtitleStatusPill(status: SubtitleStatus) {
    val text = when (status) {
        is SubtitleStatus.Searching -> stringResource(R.string.player_subtitle_status_searching, status.language.orEmpty())
        SubtitleStatus.Syncing -> stringResource(R.string.player_subtitle_status_syncing)
        is SubtitleStatus.Synced -> listOfNotNull(
            "✓ " + stringResource(R.string.player_subtitle_status_synced),
            status.service,
            status.offsetMs?.let { formatOffsetSeconds(it) }
        ).joinToString(" · ")
        is SubtitleStatus.AlreadyInSync -> listOfNotNull(
            "✓ " + stringResource(R.string.player_subtitle_status_in_sync),
            status.service
        ).joinToString(" · ")
        SubtitleStatus.Failed -> stringResource(R.string.player_subtitle_status_failed)
    }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .padding(end = 10.dp)
            .background(Color(0xFF15171C).copy(alpha = 0.55f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.12f), shape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (status is SubtitleStatus.Synced) FontWeight.SemiBold else FontWeight.Normal,
            color = Color.White.copy(alpha = 0.88f),
            maxLines = 1
        )
    }
}

/** "+0,96 s" in the current locale. */
private fun formatOffsetSeconds(offsetMs: Long): String =
    String.format(java.util.Locale.getDefault(), "%+.2f s", offsetMs / 1000.0)
