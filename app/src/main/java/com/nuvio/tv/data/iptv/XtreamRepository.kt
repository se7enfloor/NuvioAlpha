package com.nuvio.tv.data.iptv

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.profile.ProtectedProfilePreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class StoredXtreamAccounts(val accounts: List<XtreamAccount> = emptyList()) {
    override fun toString(): String = "StoredXtreamAccounts(${accounts.size})"
}

/**
 * The profile's Xtream logins, used for the provider's films and series (the "IPTV" group in the
 * stream list) and copied once into Live TV's own playlists. The logins (passwords included) live
 * only in [ProtectedProfilePreferences]: encrypted on the device, never synced, never logged.
 */
@Singleton
class XtreamRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager,
    private val vodDatabase: IptvVodDatabase
) {
    private val storage = ProtectedProfilePreferences(context, "iptv_xtream_accounts", "com.nuvio.tv.iptv.v2")
    private val downloader = XtreamDownloader()
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val accountsMutex = Mutex()

    private val _accounts = MutableStateFlow<List<XtreamAccount>>(emptyList())
    val accounts: StateFlow<List<XtreamAccount>> = _accounts.asStateFlow()

    private val _accountsLoaded = MutableStateFlow(false)
    val accountsLoaded: StateFlow<Boolean> = _accountsLoaded.asStateFlow()

    init {
        scope.launch {
            profileManager.activeProfileId.collect { profileId ->
                _accounts.value = readAccounts(profileId)
                _accountsLoaded.value = true
            }
        }
    }

    /**
     * Signs in against the panel and adds the login only if that works. [serverInput] may be a
     * whole pasted link (".../get.php?username=a&password=b"): blank username and password are
     * then taken from it.
     */
    suspend fun addAccount(serverInput: String, username: String, password: String): Result<XtreamAccount> {
        val fromLink = XtreamAccount.credentialsFromLink(serverInput)
        val server = XtreamAccount.cleanXtreamServer(serverInput)
        val user = username.trim().ifBlank { fromLink?.first.orEmpty() }
        val pass = password.ifBlank { fromLink?.second.orEmpty() }
        if (server.isBlank()) return Result.failure(XtreamException(XtreamFailure.UNREACHABLE))
        if (user.isBlank() || pass.isBlank()) return Result.failure(XtreamException(XtreamFailure.AUTH_FAILED))
        val host = runCatching { java.net.URI(server).host }.getOrNull() ?: server
        val draft = XtreamAccount(
            id = UUID.randomUUID().toString(),
            name = host,
            server = server,
            username = user,
            password = pass
        )
        return runCatching {
            downloader.checkAccount(draft)
            updateAccounts { list ->
                // The same login again replaces the old one (keeps its settings).
                val existing = list.firstOrNull { it.base() == draft.base() && it.username == draft.username }
                if (existing != null) {
                    list.map { if (it.id == existing.id) it.copy(password = pass, enabled = true, lastError = null) else it }
                } else {
                    list + draft
                }
            }
            _accounts.value.first { it.base() == draft.base() && it.username == draft.username }
        }
    }

    suspend fun setEnabled(id: String, enabled: Boolean) {
        updateAccounts { list -> list.map { if (it.id == id) it.copy(enabled = enabled) else it } }
    }

    /** NuvioTV fork (Canlı TV yedek dosyası): this profile's accounts, logins included. */
    fun exportForBackup(): String =
        encodeAccountBackup(_accounts.value)

    /**
     * NuvioTV fork: adds the accounts of a backup ([exportForBackup]) to this profile. The same login
     * (server and username) already here takes the backup's name, password and choices.
     */
    fun parseBackup(raw: String): List<XtreamAccount> = decodeAccountBackup(raw)

    suspend fun importFromBackup(incoming: List<XtreamAccount>) {
        if (incoming.isEmpty()) return
        updateAccounts { list -> mergeAccounts(list, incoming) }
    }

    /** NuvioTV fork: the account's name on sources and in settings. Blank: back to the server's host. */
    suspend fun rename(id: String, name: String) {
        updateAccounts { list ->
            list.map { if (it.id == id) it.copy(name = name.trim().ifBlank { it.host() }) else it }
        }
    }

    /** The login was edited (Settings > IPTV > account > Edit): its movies and series use the new one too. */
    suspend fun updateLogin(id: String, name: String, server: String, username: String, password: String) {
        updateAccounts { list ->
            list.map {
                if (it.id != id) it
                else it.copy(name = name.trim().ifBlank { it.host() }, server = server, username = username, password = password, lastError = null)
            }
        }
    }

    /** Whether another profile has the same login (Live TV's playlists are shared by every profile). */
    suspend fun otherProfileHas(account: XtreamAccount): Boolean = withContext(Dispatchers.IO) {
        val active = profileManager.activeProfileId.value
        profileManager.profiles.value.any { profile ->
            profile.id != active && readAccounts(profile.id).any { it.base() == account.base() && it.username == account.username }
        }
    }

    /** "auto", "ts" or "m3u8". */
    suspend fun setStreamFormat(id: String, format: String) {
        updateAccounts { list -> list.map { if (it.id == id) it.copy(streamFormat = format) else it } }
    }

    suspend fun removeAccount(id: String) {
        updateAccounts { list -> list.filterNot { it.id == id } }
        withContext(Dispatchers.IO) {
            // Files the old Live TV kept for this login, if still there.
            accountFile(id, ".m3u.gz").delete()
            accountFile(id, ".xmltv.gz").delete()
            runCatching { vodDatabase.forget(id) }
        }
    }

    suspend fun accountInfo(id: String): Result<XtreamAccountInfo> {
        val account = _accounts.value.firstOrNull { it.id == id }
            ?: return Result.failure(XtreamException(XtreamFailure.AUTH_FAILED))
        return runCatching { downloader.checkAccount(account) }
    }

    private suspend fun updateAccounts(transform: (List<XtreamAccount>) -> List<XtreamAccount>) {
        accountsMutex.withLock {
            val profileId = profileManager.activeProfileId.value
            val updated = transform(_accounts.value)
            withContext(Dispatchers.IO) {
                storage.write(
                    profileId,
                    if (updated.isEmpty()) null else json.encodeToString(StoredXtreamAccounts.serializer(), StoredXtreamAccounts(updated))
                )
            }
            _accounts.value = updated
        }
    }

    private fun readAccounts(profileId: Int): List<XtreamAccount> = runCatching {
        storage.read(profileId)?.let { json.decodeFromString(StoredXtreamAccounts.serializer(), it).accounts }
    }.getOrNull().orEmpty()

    /** A file kept for one of the profile's logins. */
    internal fun accountFile(accountId: String, suffix: String): File =
        File(context.filesDir, "iptv/p${profileManager.activeProfileId.value}/$accountId$suffix")
}

private val backupJson = Json { ignoreUnknownKeys = true }

internal fun encodeAccountBackup(accounts: List<XtreamAccount>): String =
    backupJson.encodeToString(StoredXtreamAccounts.serializer(), StoredXtreamAccounts(accounts))

/** The accounts of a backup, without what the other device last saw of them. */
internal fun decodeAccountBackup(raw: String): List<XtreamAccount> =
    backupJson.decodeFromString(StoredXtreamAccounts.serializer(), raw).accounts
        .map { it.copy(lastUpdatedMs = 0L, lastError = null, channelCount = 0) }

/** [incoming] over [current]: the same login (server and username) keeps its id here and takes the rest. */
internal fun mergeAccounts(current: List<XtreamAccount>, incoming: List<XtreamAccount>): List<XtreamAccount> {
    val merged = current.toMutableList()
    for (a in incoming) {
        val i = merged.indexOfFirst { it.base() == a.base() && it.username == a.username }
        if (i >= 0) merged[i] = a.copy(id = merged[i].id) else merged += a
    }
    return merged
}
