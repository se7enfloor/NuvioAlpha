package com.nuvio.tv.data.simkl

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.nuvio.tv.core.profile.ProfileScopedCredentialStore
import dagger.hilt.android.qualifiers.ApplicationContext
import com.nuvio.tv.data.local.ProfileDataStore
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
class AndroidSimklAuthStorage @Inject constructor(
    @ApplicationContext context: Context,
    profileDataStore: ProfileDataStore
) : SimklAuthStorage, ProfileScopedCredentialStore {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(SimklAuthState())
    private val stateLock = Any()
    @Volatile
    private var activeCredentials = ActiveCredentials(profileId = 1, generation = 0L, accessToken = null)

    override val state: StateFlow<SimklAuthState> = _state.asStateFlow()

    init {
        load(1)
        scope.launch {
            profileDataStore.activeProfileId
                .distinctUntilChanged()
                .collect { profileId ->
                    if (profileId != currentScope().profileId) load(profileId)
                }
        }
    }

    override fun currentScope(): SimklAuthScope = activeCredentials.scope()

    override fun isCurrent(scope: SimklAuthScope): Boolean = activeCredentials.scope() == scope

    override fun authorization(): SimklAuthorization? {
        val current = activeCredentials
        val token = current.accessToken?.takeIf(String::isNotBlank) ?: return null
        return SimklAuthorization(
            scope = current.scope(),
            accessToken = token,
            refreshToken = current.refreshToken,
            expiresAtEpochMs = current.expiresAtEpochMs
        )
    }

    override fun savePinSession(session: SimklPinSession, scope: SimklAuthScope): Boolean =
        mutate(scope) { current ->
            val metadata = metadata().copy(pinSession = session)
            saveMetadata(metadata, current.profileId)
            publish(metadata = metadata)
        }

    override fun clearPinSession(error: SimklAuthError?, scope: SimklAuthScope): Boolean =
        mutate(scope) { current ->
            val metadata = metadata().copy(pinSession = null)
            saveMetadata(metadata, current.profileId)
            publish(metadata = metadata, error = error)
        }

    override fun completePinAuthorization(token: String, scope: SimklAuthScope): Boolean =
        saveGrant(SimklTokenGrant(token), scope)

    override fun saveGrant(grant: SimklTokenGrant, scope: SimklAuthScope): Boolean {
        val token = grant.accessToken.trim().takeIf(String::isNotBlank) ?: return false
        return mutate(scope) { current ->
            storeCredentials(
                current.copy(
                    accessToken = token,
                    refreshToken = grant.refreshToken,
                    expiresAtEpochMs = grant.expiresAtEpochMs,
                    grantScope = grant.scope
                )
            ) { it.copy(pinSession = null) }
        }
    }

    override fun replaceGrant(previous: SimklAuthorization, grant: SimklTokenGrant): Boolean =
        synchronized(stateLock) {
            val current = activeCredentials
            if (current.scope() != previous.scope || current.accessToken != previous.accessToken) {
                return@synchronized false
            }
            storeCredentials(
                current.copy(
                    accessToken = grant.accessToken,
                    refreshToken = grant.refreshToken ?: current.refreshToken,
                    expiresAtEpochMs = grant.expiresAtEpochMs,
                    grantScope = grant.scope ?: current.grantScope
                )
            )
            true
        }

    override fun markReadOnly(authorization: SimklAuthorization): Boolean = synchronized(stateLock) {
        val current = activeCredentials
        if (current.scope() != authorization.scope || current.accessToken != authorization.accessToken) {
            return@synchronized false
        }
        if (current.grantScope != SIMKL_READ_SCOPE) {
            activeCredentials = current.copy(grantScope = SIMKL_READ_SCOPE)
            val metadata = metadata()
            saveMetadata(metadata, current.profileId)
            publish(metadata = metadata, error = _state.value.error)
        }
        true
    }

    private fun storeCredentials(
        credentials: ActiveCredentials,
        change: (SimklStoredAuthMetadata) -> SimklStoredAuthMetadata = { it }
    ) {
        activeCredentials = credentials
        saveEncrypted(TOKEN_KEY, credentials.accessToken, credentials.profileId)
        saveEncrypted(REFRESH_TOKEN_KEY, credentials.refreshToken, credentials.profileId)
        val metadata = change(metadata())
        saveMetadata(metadata, credentials.profileId)
        publish(metadata = metadata)
    }

    override fun saveIdentity(
        username: String?,
        accountId: Long?,
        accountType: String?,
        settingsActivityWatermark: String?,
        scope: SimklAuthScope
    ): Boolean = mutate(scope) { current ->
        val stored = metadata()
        val metadata = stored.copy(
            username = username,
            accountId = accountId,
            accountType = accountType ?: stored.accountType,
            hasFetchedUserSettings = true,
            settingsActivityWatermark = settingsActivityWatermark ?: stored.settingsActivityWatermark
        )
        saveMetadata(metadata, current.profileId)
        publish(metadata = metadata)
    }

    override fun recordSettingsActivityWatermark(
        watermark: String,
        scope: SimklAuthScope
    ): Boolean = mutate(scope) { current ->
        val metadata = metadata().copy(settingsActivityWatermark = watermark)
        saveMetadata(metadata, current.profileId)
        publish(metadata = metadata)
    }

    override fun clearAuth(
        error: SimklAuthError?,
        scope: SimklAuthScope,
        expectedAccessToken: String?
    ): Boolean = synchronized(stateLock) {
        val current = activeCredentials
        if (current.scope() != scope) return@synchronized false
        if (expectedAccessToken != null && current.accessToken != expectedAccessToken) {
            return@synchronized false
        }
        activeCredentials = current.signedOut()
        saveEncrypted(TOKEN_KEY, null, current.profileId)
        saveEncrypted(REFRESH_TOKEN_KEY, null, current.profileId)
        val metadata = SimklStoredAuthMetadata()
        saveMetadata(metadata, current.profileId)
        publish(metadata = metadata, error = error)
        true
    }

    override fun removeProfile(profileId: Int) {
        preferences.edit()
            .remove(profileKey(METADATA_KEY, profileId))
            .remove(profileKey(TOKEN_KEY, profileId))
            .remove(profileKey(REFRESH_TOKEN_KEY, profileId))
            .apply()
        synchronized(stateLock) {
            val current = activeCredentials
            if (profileId == current.profileId) {
                activeCredentials = current.signedOut()
                publish(metadata = SimklStoredAuthMetadata())
            }
        }
    }

    override fun clearAllProfiles() {
        preferences.edit().clear().apply()
        synchronized(stateLock) {
            val current = activeCredentials
            activeCredentials = current.signedOut()
            publish(metadata = SimklStoredAuthMetadata())
        }
    }

    private fun load(profileId: Int) {
        val metadata = preferences.getString(profileKey(METADATA_KEY, profileId), null)
            ?.let { runCatching { json.decodeFromString<SimklStoredAuthMetadata>(it) }.getOrNull() }
            ?: SimklStoredAuthMetadata()
        val accessToken = loadEncrypted(TOKEN_KEY, profileId)
        val refreshToken = loadEncrypted(REFRESH_TOKEN_KEY, profileId)
        synchronized(stateLock) {
            val current = activeCredentials
            val generation = if (profileId == current.profileId) {
                current.generation
            } else {
                current.generation + 1L
            }
            activeCredentials = ActiveCredentials(
                profileId = profileId,
                generation = generation,
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochMs = metadata.tokenExpiresAtEpochMs,
                grantScope = metadata.grantScope
            )
            publish(metadata = metadata)
        }
    }

    private fun metadata(): SimklStoredAuthMetadata = SimklStoredAuthMetadata(
        username = _state.value.username,
        accountId = _state.value.accountId,
        accountType = _state.value.accountType,
        hasFetchedUserSettings = _state.value.hasFetchedUserSettings,
        settingsActivityWatermark = _state.value.settingsActivityWatermark,
        pinSession = _state.value.pinSession,
        grantScope = activeCredentials.grantScope,
        tokenExpiresAtEpochMs = activeCredentials.expiresAtEpochMs
    )

    private fun publish(
        metadata: SimklStoredAuthMetadata = metadata(),
        error: SimklAuthError? = null
    ) {
        _state.value = SimklAuthState(
            isAuthenticated = !activeCredentials.accessToken.isNullOrBlank(),
            username = metadata.username,
            accountId = metadata.accountId,
            accountType = metadata.accountType,
            hasFetchedUserSettings = metadata.hasFetchedUserSettings,
            settingsActivityWatermark = metadata.settingsActivityWatermark,
            pinSession = metadata.pinSession,
            error = error,
            needsReconnect = isSimklGrantReadOnly(activeCredentials.accessToken, activeCredentials.grantScope)
        )
    }

    private fun saveMetadata(metadata: SimklStoredAuthMetadata, profileId: Int) {
        preferences.edit()
            .putString(profileKey(METADATA_KEY, profileId), json.encodeToString(metadata))
            .apply()
    }

    private fun loadEncrypted(key: String, profileId: Int): String? {
        val scopedKey = profileKey(key, profileId)
        val stored = preferences.getString(scopedKey, null) ?: return null
        return runCatching { decrypt(stored) }
            .onFailure { preferences.edit().remove(scopedKey).apply() }
            .getOrNull()
    }

    private fun saveEncrypted(key: String, value: String?, profileId: Int) {
        val scopedKey = profileKey(key, profileId)
        val editor = preferences.edit()
        if (value.isNullOrBlank()) editor.remove(scopedKey) else editor.putString(scopedKey, encrypt(value))
        editor.apply()
    }

    private fun mutate(
        scope: SimklAuthScope,
        block: (ActiveCredentials) -> Unit
    ): Boolean = synchronized(stateLock) {
        val current = activeCredentials
        if (current.scope() != scope) return@synchronized false
        block(current)
        true
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        return "${cipher.iv.toBase64()}.${cipher.doFinal(value.toByteArray()).toBase64()}"
    }

    private fun decrypt(value: String): String {
        val separator = value.indexOf('.')
        require(separator > 0 && separator < value.lastIndex)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            getOrCreateSecretKey(),
            GCMParameterSpec(GCM_TAG_BITS, value.substring(0, separator).fromBase64())
        )
        return cipher.doFinal(value.substring(separator + 1).fromBase64()).toString(Charsets.UTF_8)
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER).run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build()
            )
            generateKey()
        }
    }

    private fun profileKey(key: String, profileId: Int): String = "$key.p$profileId"

    private fun ByteArray.toBase64(): String = Base64.encodeToString(this, Base64.NO_WRAP)

    private fun String.fromBase64(): ByteArray = Base64.decode(this, Base64.NO_WRAP)

    private data class ActiveCredentials(
        val profileId: Int,
        val generation: Long,
        val accessToken: String?,
        val refreshToken: String? = null,
        val expiresAtEpochMs: Long? = null,
        val grantScope: String? = null
    ) {
        fun scope() = SimklAuthScope(profileId = profileId, generation = generation)

        fun signedOut() = ActiveCredentials(profileId, generation + 1L, accessToken = null)
    }

    private companion object {
        const val PREFERENCES_NAME = "nuvio_simkl_auth"
        const val METADATA_KEY = "metadata"
        const val TOKEN_KEY = "access_token"
        const val REFRESH_TOKEN_KEY = "refresh_token"
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "com.nuvio.tv.simkl.credentials.v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
