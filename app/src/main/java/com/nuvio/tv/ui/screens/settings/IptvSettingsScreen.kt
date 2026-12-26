@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import android.widget.Toast
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.style.TextAlign
import com.nuvio.tv.ui.components.glass.Button
import androidx.tv.material3.ButtonDefaults
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.core.server.IptvAccountServer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.iptv.XtreamAccount
import com.nuvio.tv.data.iptv.XtreamFailure
import com.nuvio.tv.livetv.data.playlistOf
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.livetv.ui.LiveTvSettingsViewModel
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.screens.account.InputField
import com.nuvio.tv.ui.theme.NuvioTheme
import java.text.DateFormat
import java.util.Date

/**
 * What Settings › IPTV adds to Live TV's settings to make them one page. A login and the Live TV
 * playlist made from it are one source here, with one window.
 */
internal class IptvPage(
    /** The dialog open on the page, so the sources at the top can open Live TV's own ones. */
    val dialog: MutableState<LiveDialog?>,
    /** The login a playlist belongs to, or null for a playlist of its own (M3U, Stalker, add-on). */
    val accountOf: (PlaylistSource) -> XtreamAccount?,
    val onLoginEdited: (XtreamAccount, PlaylistSource) -> Unit,
    /** Back from a playlist's options. */
    val onBack: (PlaylistSource) -> Unit,
    val items: LazyListScope.() -> Unit
)

/** Settings › IPTV: every source in one list, then movies and series, then Live TV's own settings. */
@Composable
fun IptvSettingsContent(
    viewModel: IptvSettingsViewModel = hiltViewModel(),
    liveTv: LiveTvSettingsViewModel = hiltViewModel(),
    initialFocusRequester: FocusRequester? = null
) {
    val accounts by viewModel.accounts.collectAsStateWithLifecycle()
    val vodStatus by viewModel.vodStatus.collectAsStateWithLifecycle()
    val channelChoices by viewModel.choices.collectAsStateWithLifecycle()
    val playlists by liveTv.playlists.collectAsStateWithLifecycle()
    val playlistAccounts by liveTv.accounts.collectAsStateWithLifecycle()
    val liveStatus by liveTv.status.collectAsStateWithLifecycle()
    val updatingPlaylists by liveTv.updatingPlaylists.collectAsStateWithLifecycle()
    val hiddenByProfile by liveTv.hiddenPlaylistsByProfile.collectAsStateWithLifecycle()
    val activeProfile by liveTv.activeProfileId.collectAsStateWithLifecycle()
    val pageDialog = remember { mutableStateOf<LiveDialog?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var showSignIn by remember { mutableStateOf(false) }
    var openAccountId by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val hidden = hiddenByProfile[activeProfile].orEmpty()
    val sources = accounts.map { account ->
        val playlist = playlists.playlistOf(account)
        AccountSource(
            account = account,
            playlist = playlist,
            channelsOn = playlist != null && playlist.liveEnabled && playlist.id !in hidden,
            channelsUpdating = playlist != null && playlist.id in updatingPlaylists,
            vod = vodStatus.byAccount[account.id],
            vodUpdating = account.id in vodStatus.updating
        )
    }
    val accountPlaylists = sources.mapNotNull { source -> source.playlist?.let { it.id to source.account } }.toMap()
    val otherPlaylists = playlists.filter { it.id !in accountPlaylists }
    val startModifier = initialFocusRequester?.let { Modifier.focusRequester(it) } ?: Modifier

    LiveTvSettingsContent(
        viewModel = liveTv,
        iptv = IptvPage(
            dialog = pageDialog,
            accountOf = { accountPlaylists[it.id] },
            onLoginEdited = viewModel::loginEdited,
            onBack = { playlist -> openAccountId = accountPlaylists[playlist.id]?.id }
        ) {
            item(key = "iptv_sources") {
                SettingsGroupCard(title = stringResource(R.string.iptv_sources_title)) {
                    sources.forEachIndexed { index, source ->
                        androidx.compose.runtime.key(source.account.id) {
                            SettingsActionRow(
                                title = source.account.name,
                                subtitle = source.summary(),
                                value = stringResource(if (source.used) R.string.iptv_settings_on else R.string.iptv_account_disabled),
                                leadingIcon = Icons.Default.LiveTv,
                                onClick = { openAccountId = source.account.id },
                                modifier = if (index == 0) startModifier else Modifier
                            )
                        }
                    }
                    otherPlaylists.forEachIndexed { index, playlist ->
                        androidx.compose.runtime.key(playlist.id) {
                            PlaylistSourceRow(
                                pl = playlist,
                                account = playlistAccounts[playlist.id],
                                onClick = { pageDialog.value = LiveDialog.PlaylistActions(playlist) },
                                modifier = if (index == 0 && sources.isEmpty()) startModifier else Modifier,
                                subtitlePrefix = if (playlist.hasCatalog || playlist.isAddon) "" else "M3U · "
                            )
                        }
                    }
                    SettingsActionRow(
                        title = stringResource(R.string.iptv_add_source),
                        subtitle = stringResource(R.string.iptv_add_source_subtitle),
                        leadingIcon = Icons.Default.Add,
                        onClick = { showAdd = true },
                        modifier = if (sources.isEmpty() && otherPlaylists.isEmpty()) startModifier else Modifier
                    )
                    if (sources.isNotEmpty() || otherPlaylists.isNotEmpty()) {
                        val updating = liveStatus.loading || vodStatus.updating.isNotEmpty()
                        val last = maxOf(vodStatus.lastUpdatedMs, playlists.maxOfOrNull { it.lastUpdatedMs } ?: 0L)
                        SettingsActionRow(
                            title = stringResource(R.string.iptv_update_all),
                            subtitle = when {
                                updating -> stringResource(R.string.iptv_settings_updating)
                                last > 0L -> updatedAtLabel(context, last)
                                else -> stringResource(R.string.iptv_update_all_subtitle)
                            },
                            leadingIcon = Icons.Default.Refresh,
                            onClick = {
                                if (!updating) {
                                    liveTv.refreshAll()
                                    viewModel.refreshVod()
                                }
                            }
                        )
                    }
                }
            }
            if (accounts.any { it.enabled }) {
                item(key = "iptv_vod") {
                    SettingsGroupCard(title = stringResource(R.string.iptv_vod_title)) {
                        SettingsToggleRow(
                            title = stringResource(R.string.iptv_vod_in_streams),
                            subtitle = stringResource(R.string.iptv_vod_in_streams_subtitle),
                            checked = channelChoices.vodInStreams,
                            onToggle = { viewModel.setVodInStreams(!channelChoices.vodInStreams) }
                        )
                        if (channelChoices.vodInStreams) {
                            SettingsActionRow(
                                title = stringResource(R.string.iptv_vod_position),
                                subtitle = stringResource(R.string.iptv_vod_position_subtitle),
                                value = stringResource(
                                    when (channelChoices.vodPosition) {
                                        com.nuvio.tv.data.iptv.VodPosition.AFTER_FIRST -> R.string.iptv_vod_position_after_first
                                        com.nuvio.tv.data.iptv.VodPosition.LAST -> R.string.iptv_vod_position_last
                                        com.nuvio.tv.data.iptv.VodPosition.FIRST -> R.string.iptv_vod_position_first
                                        else -> R.string.iptv_vod_position_by_resolution
                                    }
                                ),
                                onClick = { viewModel.cycleVodPosition() }
                            )
                        }
                    }
                }
            }
        }
    )

    if (showAdd) {
        AddSourceDialog(
            onDismiss = { showAdd = false },
            onXtream = { showAdd = false; showSignIn = true },
            onLiveTv = { showAdd = false; pageDialog.value = it }
        )
    }
    if (showSignIn) {
        IptvSignInDialog(
            viewModel = viewModel,
            onConnected = { showSignIn = false },
            onDismiss = { showSignIn = false }
        )
    }
    sources.firstOrNull { it.account.id == openAccountId }?.let { source ->
        IptvAccountDialog(
            source = source,
            viewModel = viewModel,
            onUpdate = {
                if (!source.updating) {
                    if (source.channelsOn) source.playlist?.let { liveTv.updatePlaylistNow(it) }
                    if (source.account.enabled) viewModel.refreshVod(source.account.id)
                }
            },
            onMore = { playlist ->
                openAccountId = null
                pageDialog.value = LiveDialog.PlaylistActions(playlist)
            },
            onDismiss = { openAccountId = null }
        )
    }
}

/** A login with everything that comes from it: its channels (a Live TV playlist), movies and series. */
private class AccountSource(
    val account: XtreamAccount,
    val playlist: PlaylistSource?,
    val channelsOn: Boolean,
    val channelsUpdating: Boolean,
    val vod: com.nuvio.tv.data.iptv.VodAccountStatus?,
    val vodUpdating: Boolean
) {
    val used: Boolean get() = account.enabled || channelsOn
    val updating: Boolean get() = channelsUpdating || vodUpdating

    /** The newest download of what is turned on. */
    val lastUpdatedMs: Long
        get() = maxOf(
            playlist?.lastUpdatedMs?.takeIf { channelsOn } ?: 0L,
            vod?.lastUpdatedMs?.takeIf { account.enabled } ?: 0L
        )
}

/** "Xtream · 2.400 kanal · 12.000 film · 3.100 dizi · 26.12.2026 21:43", or what is going on or wrong. */
@Composable
private fun AccountSource.summary(): String {
    val parts = mutableListOf("Xtream")
    if (updating) {
        parts += stringResource(R.string.iptv_settings_updating)
    } else {
        if (channelsOn && playlist != null) {
            parts += if (playlist.lastError != null && playlist.channelCount == 0) stringResource(R.string.iptv_settings_error_1_s, playlist.lastError)
            else stringResource(R.string.iptv_count_channels, grouped(playlist.channelCount))
        }
        if (account.enabled && vod != null) parts += vodText(vod)
        if (lastUpdatedMs > 0L) parts += updatedAtTime(LocalContext.current, lastUpdatedMs)
    }
    return parts.joinToString(" · ")
}

@Composable
private fun vodText(vod: com.nuvio.tv.data.iptv.VodAccountStatus): String =
    if (vod.failure != null && vod.movies + vod.series == 0) vod.failure.message()
    else stringResource(R.string.iptv_count_movies, grouped(vod.movies)) + " · " +
        stringResource(R.string.iptv_count_series, grouped(vod.series))

/** What went wrong with the last update, else what an update brings. */
@Composable
private fun AccountSource.updateText(): String = when {
    updating -> stringResource(R.string.iptv_settings_updating)
    channelsOn && playlist?.lastError != null -> stringResource(R.string.iptv_settings_error_1_s, playlist.lastError)
    account.enabled && vod?.failure != null -> vod.failure.message()
    else -> stringResource(R.string.iptv_source_xtream_subtitle)
}

@Composable
private fun grouped(count: Int): String =
    java.text.NumberFormat.getIntegerInstance(LocalContext.current.settingsLocale).format(count)

@Composable
private fun AddSourceDialog(
    onDismiss: () -> Unit,
    onXtream: () -> Unit,
    onLiveTv: (LiveDialog) -> Unit
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(80)
        runCatching { first.requestFocus() }
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.iptv_add_source),
        subtitle = stringResource(R.string.iptv_add_source_prompt),
        width = 560.dp
    ) {
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
        ) {
            SettingsActionRow(
                title = stringResource(R.string.iptv_source_xtream),
                subtitle = stringResource(R.string.iptv_source_xtream_subtitle),
                onClick = onXtream,
                modifier = Modifier.focusRequester(first)
            )
            SettingsActionRow(
                title = stringResource(R.string.iptv_settings_add_m3u_playlist),
                subtitle = stringResource(R.string.iptv_settings_a_channel_list_from_the_m3u_link_your),
                onClick = { onLiveTv(LiveDialog.AddM3u) }
            )
            SettingsActionRow(
                title = stringResource(R.string.iptv_settings_add_stalker_ministra_portal),
                subtitle = stringResource(R.string.iptv_settings_use_the_portal_url_and_mac_address_supplied),
                onClick = { onLiveTv(LiveDialog.AddStalker) }
            )
            SettingsActionRow(
                title = stringResource(R.string.iptv_addon_add_title),
                subtitle = stringResource(R.string.iptv_addon_add_subtitle),
                onClick = { onLiveTv(LiveDialog.AddFromAddon) }
            )
        }
    }
}

/** Everything about one login: its update (channels, movies and series at once), its switch, name and stream format. */
@Composable
private fun IptvAccountDialog(
    source: AccountSource,
    viewModel: IptvSettingsViewModel,
    onUpdate: () -> Unit,
    /** The playlist's other options: login, channel list, guides, shifts, order. */
    onMore: (PlaylistSource) -> Unit,
    onDismiss: () -> Unit
) {
    val account = source.account
    val playlist = source.playlist
    val status by viewModel.status.collectAsStateWithLifecycle()
    LaunchedEffect(account.id, account.password) { viewModel.checkStatus(account.id) }
    // Hesap adı (kaynak listesinde “📡 Ad” olarak görünür). Bitti’ye basınca ya da pencere kapanınca
    // kaydedilir; boş bırakılırsa sunucunun adına döner.
    var name by remember(account.id) { mutableStateOf(account.name) }
    val saveName = { if (name.trim() != account.name) viewModel.rename(account, name) }
    val close = { saveName(); onDismiss() }
    var confirmRemove by remember { mutableStateOf(false) }

    if (confirmRemove) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.iptv_remove_title),
            message = stringResource(R.string.iptv_remove_message, account.name),
            onDismiss = { confirmRemove = false },
            onConfirm = {
                viewModel.remove(account)
                onDismiss()
            },
            confirmLabel = stringResource(R.string.iptv_sign_out)
        )
        return
    }

    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(80)
        runCatching { first.requestFocus() }
    }
    // An account that is turned off has nothing to update: its switch comes first.
    val startsOnUpdate = remember { source.used }
    NuvioDialog(
        onDismiss = close,
        title = account.name,
        subtitle = "${account.displayServer()} · ${statusSubtitle(status)}",
        width = 640.dp
    ) {
        // The rows scroll, so the buttons always stay whole at the bottom.
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.sm)
        ) {
            if (source.used) {
                SettingsActionRow(
                    title = stringResource(R.string.iptv_account_update),
                    subtitle = source.updateText(),
                    leadingIcon = Icons.Default.Refresh,
                    onClick = onUpdate,
                    modifier = if (startsOnUpdate) Modifier.focusRequester(first) else Modifier
                )
            }
            SettingsToggleRow(
                title = stringResource(R.string.iptv_enabled),
                subtitle = stringResource(R.string.iptv_enabled_subtitle),
                checked = source.used,
                onToggle = { viewModel.setUsed(account, !source.used) },
                modifier = if (startsOnUpdate) Modifier else Modifier.focusRequester(first)
            )
            if (playlist != null) {
                SettingsActionRow(
                    title = stringResource(R.string.iptv_account_more),
                    subtitle = stringResource(R.string.iptv_account_more_subtitle),
                    onClick = {
                        saveName()
                        onMore(playlist)
                    }
                )
            }
            IptvField(label = stringResource(R.string.iptv_account_name)) {
                InputField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = account.host(),
                    imeAction = ImeAction.Done,
                    onImeAction = { saveName() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = stringResource(R.string.iptv_account_name_subtitle),
                style = MaterialTheme.typography.labelSmall,
                color = NuvioTheme.colors.TextSecondary
            )
            if (playlist != null) {
                IptvField(label = stringResource(R.string.iptv_stream_format)) {
                    SettingsDialogActionRow(horizontalAlignment = Alignment.Start) {
                        listOf(
                            "auto" to stringResource(R.string.iptv_stream_format_auto),
                            "ts" to "TS",
                            "m3u8" to "HLS"
                        ).forEach { (value, label) ->
                            val on = playlist.streamFormat == value
                            SettingsDialogActionButton(
                                text = if (on) "✓ $label" else label,
                                onClick = { if (!on) viewModel.setStreamFormat(account, value) },
                                primary = on
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.iptv_stream_format_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.TextSecondary
                )
            }
        }
        SettingsDialogActionRow {
            SettingsDialogActionButton(
                text = stringResource(R.string.iptv_sign_out),
                onClick = { confirmRemove = true }
            )
            SettingsDialogActionButton(
                text = stringResource(R.string.action_close),
                onClick = close,
                primary = true
            )
        }
    }
}

@Composable
private fun statusSubtitle(status: IptvAccountStatus): String {
    if (status.checking) return stringResource(R.string.iptv_status_checking)
    status.error?.let { return it.message() }
    val info = status.info ?: return stringResource(R.string.iptv_status_checking)
    val expiry = info.expiresAtEpochSec?.takeIf { it > 0 }?.let {
        stringResource(R.string.iptv_expires, DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it * 1000)))
    } ?: stringResource(R.string.iptv_no_expiry)
    val connections = info.maxConnections?.let { stringResource(R.string.iptv_max_connections, it) }
    return listOfNotNull(expiry, connections).joinToString(" · ")
}

@Composable
private fun IptvSignInDialog(
    viewModel: IptvSettingsViewModel,
    onConnected: () -> Unit,
    onDismiss: () -> Unit
) {
    val state by viewModel.signIn.collectAsStateWithLifecycle()
    var server by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    // A pasted get.php link carries the login itself.
    val linkHasLogin = XtreamAccount.credentialsFromLink(server) != null
    val canConnect = !state.connecting && server.isNotBlank() &&
        (linkHasLogin || (username.isNotBlank() && password.isNotEmpty()))
    val connect = {
        if (canConnect) {
            viewModel.connect(server, username, password) {
                password = ""
                onConnected()
            }
        }
    }

    LaunchedEffect(Unit) { viewModel.resetSignIn() }

    // Typing a server address and password with the remote is a chore: a phone on the same
    // network can send them. What arrives fills the fields and connects right away.
    val context = LocalContext.current
    var phoneMode by remember { mutableStateOf(false) }
    var phoneUrl by remember { mutableStateOf<String?>(null) }
    var phoneQr by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }
    val networkError = stringResource(R.string.error_network_required)
    val portError = stringResource(R.string.error_server_ports_unavailable)
    if (phoneMode) {
        DisposableEffect(Unit) {
            val ip = DeviceIpAddress.get(context)
            val phoneServer = if (ip == null) null else IptvAccountServer.start(context, onReceived = { s, u, p ->
                mainHandler.post {
                    server = s
                    username = u
                    password = p
                    phoneMode = false
                    viewModel.connect(s, u, p) {
                        password = ""
                        onConnected()
                    }
                }
            })
            when {
                ip == null -> phoneError = networkError
                phoneServer == null -> phoneError = portError
                else -> {
                    val url = "http://$ip:${phoneServer.listeningPort}${phoneServer.path}"
                    phoneUrl = url
                    phoneQr = runCatching { QrCodeGenerator.generate(url, 420) }.getOrNull()
                    phoneError = null
                }
            }
            onDispose {
                phoneServer?.stop()
                phoneUrl = null
                phoneQr = null
            }
        }
    }

    NuvioDialog(
        onDismiss = { if (!state.connecting) onDismiss() },
        title = stringResource(R.string.iptv_sign_in_title),
        subtitle = stringResource(R.string.iptv_sign_in_subtitle),
        width = 640.dp
    ) {
        // The fields scroll, so the buttons always stay whole at the bottom.
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
        if (!phoneMode) {
        IptvField(label = stringResource(R.string.servers_address)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                InputField(
                    value = server,
                    onValueChange = { server = it },
                    placeholder = stringResource(R.string.iptv_address_hint),
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Text(
            text = stringResource(R.string.iptv_link_hint),
            style = MaterialTheme.typography.labelSmall,
            color = NuvioTheme.colors.TextSecondary
        )
        IptvField(label = stringResource(R.string.servers_username)) {
            InputField(
                value = username,
                onValueChange = { username = it },
                placeholder = stringResource(R.string.servers_username),
                imeAction = ImeAction.Next,
                modifier = Modifier.fillMaxWidth()
            )
        }
        IptvField(label = stringResource(R.string.servers_password)) {
            InputField(
                value = password,
                onValueChange = { password = it },
                placeholder = stringResource(R.string.servers_password),
                keyboardType = KeyboardType.Password,
                isPassword = true,
                imeAction = ImeAction.Done,
                onImeAction = connect,
                modifier = Modifier.fillMaxWidth()
            )
        }
        }

        Button(
            onClick = { phoneMode = !phoneMode },
            enabled = !state.connecting,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.colors(
                containerColor = NuvioTheme.colors.BackgroundElevated,
                contentColor = NuvioTheme.colors.TextPrimary
            )
        ) {
            Text(
                text = stringResource(if (phoneMode) R.string.seekr_phone_hide else R.string.seekr_phone_entry),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }

        if (phoneMode) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                phoneQr?.takeIf { phoneError == null }?.let { bitmap ->
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.seekr_phone_entry),
                        modifier = Modifier
                            .size(150.dp)
                            .background(Color.White, RoundedCornerShape(8.dp))
                            .padding(5.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }
                phoneUrl?.takeIf { phoneError == null }?.let { url ->
                    Text(
                        text = url,
                        style = MaterialTheme.typography.labelLarge,
                        color = NuvioTheme.colors.TextPrimary,
                        maxLines = 1
                    )
                }
                Text(
                    text = phoneError ?: stringResource(R.string.iptv_phone_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = NuvioTheme.colors.TextSecondary,
                    textAlign = TextAlign.Center
                )
            }
        }

        }
        state.error?.let { failure ->
            Text(
                text = failure.message(),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.Error
            )
        }
        SettingsDialogActionRow {
            SettingsDialogActionButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                enabled = !state.connecting
            )
            SettingsDialogActionButton(
                text = stringResource(if (state.connecting) R.string.servers_connecting else R.string.servers_connect),
                onClick = connect,
                primary = true,
                enabled = canConnect
            )
        }
    }
}

@Composable
private fun IptvField(label: String, field: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.xs)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = NuvioTheme.colors.TextSecondary
        )
        field()
    }
}

@Composable
internal fun XtreamFailure.message(): String = when (this) {
    XtreamFailure.AUTH_FAILED -> stringResource(R.string.iptv_error_auth)
    XtreamFailure.EXPIRED -> stringResource(R.string.iptv_error_expired)
    XtreamFailure.UNREACHABLE -> stringResource(R.string.iptv_error_unreachable)
    XtreamFailure.BAD_RESPONSE -> stringResource(R.string.iptv_error_bad_response)
    XtreamFailure.INACTIVE -> stringResource(R.string.iptv_error_inactive)
    XtreamFailure.REFUSED -> stringResource(R.string.iptv_error_refused)
    XtreamFailure.NO_CHANNELS -> stringResource(R.string.iptv_error_no_channels)
}

private val mainHandler = Handler(Looper.getMainLooper())

/** The server without scheme, e.g. "example.com:8080"; the username stays off screen. */
private fun XtreamAccount.displayServer(): String = base().substringAfter("://")
