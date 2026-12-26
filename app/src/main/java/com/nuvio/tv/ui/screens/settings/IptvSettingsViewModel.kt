package com.nuvio.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.iptv.XtreamAccount
import com.nuvio.tv.livetv.data.XtreamAccountBridge
import com.nuvio.tv.livetv.model.PlaylistSource
import com.nuvio.tv.data.iptv.XtreamAccountInfo
import com.nuvio.tv.data.iptv.XtreamException
import com.nuvio.tv.data.iptv.XtreamFailure
import com.nuvio.tv.data.iptv.IptvChannelPreferences
import com.nuvio.tv.data.iptv.IptvChannelChoices
import com.nuvio.tv.data.iptv.VodPosition
import com.nuvio.tv.data.iptv.VodStatus
import com.nuvio.tv.data.iptv.XtreamVodRepository
import com.nuvio.tv.data.iptv.XtreamRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class IptvSignInState(
    val connecting: Boolean = false,
    val error: XtreamFailure? = null
)

data class IptvAccountStatus(
    val checking: Boolean = false,
    val info: XtreamAccountInfo? = null,
    val error: XtreamFailure? = null
)

@HiltViewModel
class IptvSettingsViewModel @Inject constructor(
    private val repository: XtreamRepository,
    private val channelChoices: IptvChannelPreferences,
    private val vod: XtreamVodRepository,
    private val bridge: XtreamAccountBridge
) : ViewModel() {

    val vodStatus: StateFlow<VodStatus> = vod.status
    val choices: StateFlow<IptvChannelChoices> = channelChoices.choices

    fun setVodInStreams(on: Boolean) = channelChoices.setVodInStreams(on)

    /** By resolution → first → after the first addon → last → by resolution. */
    fun cycleVodPosition() {
        val next = when (channelChoices.choices.value.vodPosition) {
            VodPosition.FIRST -> VodPosition.AFTER_FIRST
            VodPosition.AFTER_FIRST -> VodPosition.LAST
            VodPosition.LAST -> VodPosition.BY_RESOLUTION
            else -> VodPosition.FIRST
        }
        channelChoices.setVodPosition(next)
    }

    /** Every login's movies and series, or only [accountId]'s. */
    fun refreshVod(accountId: String? = null) = vod.refreshNow(accountId)

    val accounts: StateFlow<List<XtreamAccount>> = repository.accounts

    private val _signIn = MutableStateFlow(IptvSignInState())
    val signIn: StateFlow<IptvSignInState> = _signIn.asStateFlow()

    /** Status of the login whose dialog is open. */
    private val _status = MutableStateFlow(IptvAccountStatus())
    val status: StateFlow<IptvAccountStatus> = _status.asStateFlow()

    fun resetSignIn() {
        _signIn.value = IptvSignInState()
    }

    fun connect(server: String, username: String, password: String, onConnected: () -> Unit) {
        if (_signIn.value.connecting) return
        _signIn.value = IptvSignInState(connecting = true)
        viewModelScope.launch {
            repository.addAccount(server, username, password)
                .onSuccess { account ->
                    bridge.loginAdded(account)
                    _signIn.value = IptvSignInState()
                    onConnected()
                }
                .onFailure { error -> _signIn.value = IptvSignInState(error = error.failure()) }
        }
    }

    fun checkStatus(accountId: String) {
        _status.value = IptvAccountStatus(checking = true)
        viewModelScope.launch {
            repository.accountInfo(accountId)
                .onSuccess { info -> _status.value = IptvAccountStatus(info = info) }
                .onFailure { error -> _status.value = IptvAccountStatus(error = error.failure()) }
        }
    }

    /** The login as a whole: its channels, movies and series. */
    fun setUsed(account: XtreamAccount, used: Boolean) {
        viewModelScope.launch {
            // Both or neither, also when Settings is left right away.
            withContext(NonCancellable) {
                repository.setEnabled(account.id, used)
                if (used) bridge.turnOnChannels(account) else bridge.turnOffChannels(account)
            }
        }
    }

    fun rename(account: XtreamAccount, name: String) {
        viewModelScope.launch {
            repository.rename(account.id, name)
            bridge.rename(account, name.trim().ifBlank { account.host() })
        }
    }

    fun setStreamFormat(account: XtreamAccount, format: String) {
        viewModelScope.launch {
            repository.setStreamFormat(account.id, format)
            bridge.setStreamFormat(account, format)
        }
    }

    /** The login's playlist was edited: the account follows. */
    fun loginEdited(account: XtreamAccount, playlist: PlaylistSource) {
        viewModelScope.launch {
            withContext(NonCancellable) {
                bridge.saveLogin(playlist)
                repository.updateLogin(account.id, playlist.name, playlist.xtreamServer, playlist.xtreamUsername, playlist.xtreamPassword)
            }
            val now = repository.accounts.value.firstOrNull { it.id == account.id } ?: return@launch
            if (now.base() != account.base() || now.username != account.username || now.password != account.password) vod.refreshNow(account.id)
        }
    }

    fun remove(account: XtreamAccount) {
        viewModelScope.launch {
            // Both or neither, also when Settings is left right away.
            withContext(NonCancellable) {
                repository.removeAccount(account.id)
                bridge.removed(account)
            }
        }
    }

    private fun Throwable.failure(): XtreamFailure =
        (this as? XtreamException)?.failure ?: XtreamFailure.UNREACHABLE
}
