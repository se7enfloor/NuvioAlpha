// NuvioTV fork: bizim Ayarlar > IPTV'deki Xtream hesaplarını Canlı TV'nin listelerine bir kez aktarır.
package com.nuvio.tv.livetv.data

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.iptv.XtreamAccount
import com.nuvio.tv.data.iptv.XtreamRepository
import com.nuvio.tv.livetv.model.PlaylistSource
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Copies the Xtream logins kept in Settings > IPTV (used there for films and series) into Live
 * TV's own playlists, once each. A login is known by its server and username: one Live TV
 * already has is not added again, and one copied before is never copied again, so a playlist
 * removed in Live TV's settings stays removed. Live TV's playlists are shared by every profile;
 * each profile's logins are copied when that profile is in use. Films and series stay with
 * Settings > IPTV (the playlist is added with its On Demand import off).
 *
 * Settings > IPTV shows a login and its playlist as one source, so switching it off, renaming or
 * removing it there goes for both. Live TV's playlists are shared by every profile: one that
 * another profile still uses is only hidden on this one.
 */
@Singleton
class XtreamAccountBridge @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: XtreamRepository,
    private val liveTv: LiveTvRepository,
    private val prefs: LiveTvPreferences,
    private val profileManager: ProfileManager,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    @Volatile private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            combine(accounts.accountsLoaded, accounts.accounts) { loaded, list -> if (loaded) list else null }
                .collect { list -> if (list != null) runCatching { copyNew(list) } }
        }
    }

    private suspend fun copyNew(list: List<XtreamAccount>) = mutex.withLock {
        val store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val copied = store.getStringSet(KEY_COPIED, null).orEmpty().toMutableSet()
        val existing = prefs.currentPlaylists()
            .filter { it.xtreamServer.isNotBlank() }
            .map { loginKey(it.xtreamServer, it.xtreamUsername) }
            .toSet()
        var changed = false
        for (account in list) {
            if (!account.enabled || account.username.isBlank()) continue
            val key = loginKey(account.base(), account.username)
            if (key in copied) continue
            if (key !in existing) {
                addChannels(account)
            }
            copied += key
            changed = true
        }
        if (changed) store.edit().putStringSet(KEY_COPIED, copied).apply()
    }

    /**
     * NuvioTV fork (yedek dosyası): a restored backup already has Live TV's playlists as they were on
     * the other TV, so these logins are marked copied and never added again (one removed in Live TV
     * there stays removed here).
     */
    suspend fun markCopied(list: List<XtreamAccount>) = mutex.withLock {
        val store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val copied = store.getStringSet(KEY_COPIED, null).orEmpty().toMutableSet()
        list.filter { it.username.isNotBlank() }.forEach { copied += loginKey(it.base(), it.username) }
        store.edit().putStringSet(KEY_COPIED, copied).commit()
    }

    /** A login typed in again: its channels come back too, with the password just given. */
    suspend fun loginAdded(account: XtreamAccount) = mutex.withLock {
        val playlist = prefs.currentPlaylists().playlistOf(account)
        if (playlist == null) addChannels(account)
        else {
            show(playlist)
            if (playlist.xtreamPassword != account.password) {
                liveTv.updatePlaylist(playlist.copy(enabled = true, xtreamPassword = account.password))
            }
        }
        setCopied(account, true)
    }

    /** Switches the login's channels on, whatever kept them out: deleted, off, hidden here, or left out. */
    suspend fun turnOnChannels(account: XtreamAccount) = mutex.withLock {
        val playlist = prefs.currentPlaylists().playlistOf(account)
        if (playlist == null) addChannels(account)
        else {
            show(playlist)
            if (!playlist.importLive) liveTv.updatePlaylist(playlist.copy(enabled = true, importLive = true))
        }
        setCopied(account, true)
    }

    /** Off for this profile only when another one still shows the channels. */
    suspend fun turnOffChannels(account: XtreamAccount) = mutex.withLock {
        val playlist = prefs.currentPlaylists().playlistOf(account) ?: return@withLock
        val active = profileManager.activeProfileId.value
        val hidden = prefs.hiddenPlaylistsByProfile.first()
        val shownElsewhere = profileManager.profiles.value.any { it.id != active && playlist.id !in hidden[it.id].orEmpty() }
        if (shownElsewhere) prefs.setPlaylistShownOn(playlist.id, active, false)
        else liveTv.setPlaylistEnabled(playlist.id, false)
    }

    suspend fun rename(account: XtreamAccount, name: String) = mutex.withLock {
        prefs.currentPlaylists().playlistOf(account)?.let { liveTv.renamePlaylist(it.id, name) }
    }

    suspend fun setStreamFormat(account: XtreamAccount, format: String) = mutex.withLock {
        prefs.currentPlaylists().playlistOf(account)?.let { liveTv.updatePlaylist(it.copy(streamFormat = format)) }
    }

    /** The edited playlist is stored before the account changes, so [copyNew] finds the new login already here. */
    suspend fun saveLogin(playlist: PlaylistSource) = mutex.withLock { liveTv.updatePlaylist(playlist) }

    /** After the login itself is gone from this profile. */
    suspend fun removed(account: XtreamAccount) = mutex.withLock {
        val playlist = prefs.currentPlaylists().playlistOf(account)
        if (accounts.otherProfileHas(account)) {
            if (playlist != null) prefs.setPlaylistShownOn(playlist.id, profileManager.activeProfileId.value, false)
        } else {
            if (playlist != null) liveTv.removePlaylist(playlist.id)
            // Added again one day, its channels are copied again.
            setCopied(account, false)
        }
    }

    private suspend fun addChannels(account: XtreamAccount) {
        liveTv.addXtream(
            name = account.name,
            server = account.base(),
            username = account.username,
            password = account.password,
            importVod = false,
        )
    }

    private suspend fun show(playlist: PlaylistSource) {
        prefs.setPlaylistShownOn(playlist.id, profileManager.activeProfileId.value, true)
        if (!playlist.enabled) liveTv.setPlaylistEnabled(playlist.id, true)
    }

    private fun setCopied(account: XtreamAccount, copied: Boolean) {
        val store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = loginKey(account.base(), account.username)
        val keys = store.getStringSet(KEY_COPIED, null).orEmpty()
        store.edit().putStringSet(KEY_COPIED, if (copied) keys + key else keys - key).apply()
    }

    private companion object {
        const val PREFS = "livetv_xtream_bridge"
        const val KEY_COPIED = "copied_logins"
    }
}

/** A login as both sides know it: its server and username. */
private fun loginKey(server: String, username: String): String =
    PlaylistSource.cleanXtreamServer(server).trimEnd('/').lowercase() + "|" + username.trim()

/** Live TV's playlist of the same login as [account], if it has one. */
internal fun List<PlaylistSource>.playlistOf(account: XtreamAccount): PlaylistSource? {
    val key = loginKey(account.base(), account.username)
    return firstOrNull { it.isXtream && loginKey(it.xtreamServer, it.xtreamUsername) == key }
}
