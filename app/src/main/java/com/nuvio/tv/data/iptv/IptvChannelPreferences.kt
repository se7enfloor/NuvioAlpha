package com.nuvio.tv.data.iptv

import android.content.Context
import com.nuvio.tv.core.profile.ProfileManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The profile's IPTV choices for films and series. Live TV keeps its own settings
 * (com.nuvio.tv.livetv, Canlı TV ayarları).
 */
data class IptvChannelChoices(
    /** Provider movies / episodes offered in the stream list next to the addons. */
    val vodInStreams: Boolean = true,
    /** Where the IPTV group goes in the stream list: [VodPosition]. */
    val vodPosition: String = VodPosition.BY_RESOLUTION
)

object VodPosition {
    /** Each copy among the addons' sources, by its resolution. */
    const val BY_RESOLUTION = "BY_RESOLUTION"
    const val FIRST = "FIRST"
    const val AFTER_FIRST = "AFTER_FIRST"
    const val LAST = "LAST"
}

/** The IPTV film and series choices, kept per profile on the device. */
@Singleton
class IptvChannelPreferences @Inject constructor(
    @ApplicationContext private val context: Context,
    private val profileManager: ProfileManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _choices = MutableStateFlow(IptvChannelChoices())
    val choices: StateFlow<IptvChannelChoices> = _choices.asStateFlow()

    init {
        scope.launch {
            profileManager.activeProfileId.collect { _choices.value = read(it) }
        }
    }

    fun setVodInStreams(on: Boolean) = change { it.copy(vodInStreams = on) }

    fun setVodPosition(position: String) = change { it.copy(vodPosition = position) }

    private fun change(transform: (IptvChannelChoices) -> IptvChannelChoices) {
        val profileId = profileManager.activeProfileId.value
        _choices.update(transform)
        val saved = _choices.value
        scope.launch { write(profileId, saved) }
    }

    private fun prefs(profileId: Int) =
        context.getSharedPreferences("iptv_channels_p$profileId", Context.MODE_PRIVATE)

    private fun read(profileId: Int): IptvChannelChoices = prefs(profileId).run {
        IptvChannelChoices(
            vodInStreams = getBoolean(KEY_VOD_IN_STREAMS, true),
            vodPosition = getString(KEY_VOD_POSITION, null) ?: VodPosition.BY_RESOLUTION
        )
    }

    private fun write(profileId: Int, c: IptvChannelChoices) {
        prefs(profileId).edit()
            .putBoolean(KEY_VOD_IN_STREAMS, c.vodInStreams)
            .putString(KEY_VOD_POSITION, c.vodPosition)
            .apply()
    }

    private companion object {
        const val KEY_VOD_IN_STREAMS = "vod_in_streams"
        const val KEY_VOD_POSITION = "vod_position"
    }
}
