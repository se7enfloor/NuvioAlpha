package com.nuvio.tv.ui.screens.player

import com.nuvio.tv.data.local.SubtitleStyleSettings
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

class EmbeddedSubtitleStartTest {

    private val english = TrackInfo(index = 0, name = "English", language = "en", isSelected = true)
    private val turkishAudio = TrackInfo(index = 0, name = "Türkçe", language = "tr", isSelected = true)
    private val turkishSub = TrackInfo(index = 0, name = "Türkçe", language = "tur")

    private fun decide(
        subtitles: List<TrackInfo>,
        audio: TrackInfo = english,
        startWithEmbedded: Boolean = true,
        preferred: String = "tr",
        scanned: Boolean = true
    ): EmbeddedSubtitleStart {
        val state = PlayerUiState(
            audioTracks = listOf(audio),
            selectedAudioTrackIndex = 0,
            subtitleTracks = subtitles,
            subtitleStyle = SubtitleStyleSettings(
                preferredLanguage = preferred,
                secondaryPreferredLanguage = "en",
                startWithEmbedded = startWithEmbedded
            )
        )
        val controller = mockk<PlayerRuntimeController>(relaxed = true)
        every { controller._uiState } returns MutableStateFlow(state)
        every { controller.hasScannedTextTracksOnce } returns scanned
        return controller.embeddedSubtitleStart(state)
    }

    @Test
    fun `embedded subtitle in the preferred language is used`() {
        assertEquals(EmbeddedSubtitleStart.USE, decide(listOf(english, turkishSub)))
    }

    @Test
    fun `waits until the file's tracks are known`() {
        assertEquals(EmbeddedSubtitleStart.WAIT, decide(emptyList(), scanned = false))
    }

    @Test
    fun `only the preferred language counts, not the secondary one`() {
        assertEquals(EmbeddedSubtitleStart.NONE, decide(listOf(english)))
    }

    @Test
    fun `a forced track is not a subtitle to start with`() {
        assertEquals(EmbeddedSubtitleStart.NONE, decide(listOf(turkishSub.copy(isForced = true))))
    }

    @Test
    fun `audio already in the preferred language keeps the remembered subtitle`() {
        assertEquals(EmbeddedSubtitleStart.NONE, decide(listOf(turkishSub), audio = turkishAudio))
    }

    @Test
    fun `off, or no preferred language, changes nothing`() {
        assertEquals(EmbeddedSubtitleStart.NONE, decide(listOf(turkishSub), startWithEmbedded = false))
        assertEquals(EmbeddedSubtitleStart.NONE, decide(listOf(turkishSub), preferred = "none"))
    }

    private fun controller(
        audio: List<TrackInfo>,
        enabled: Boolean = true,
        picked: PlayerRuntimeController.RememberedSubtitleSelection? = null
    ): Pair<PlayerRuntimeController, PlayerUiState> {
        val state = PlayerUiState(
            audioTracks = audio,
            selectedAudioTrackIndex = if (audio.isEmpty()) -1 else 0,
            subtitleStyle = SubtitleStyleSettings(preferredLanguage = "tr", startWithoutWhenAudioMatches = enabled)
        )
        val controller = mockk<PlayerRuntimeController>(relaxed = true)
        every { controller._uiState } returns MutableStateFlow(state)
        every { controller.hasScannedTextTracksOnce } returns false
        every { controller.loadedTrackPreference } returns null
        every { controller.rememberedTrackPreference } returns PlayerRuntimeController.TrackPreference(subtitle = picked)
        return controller to state
    }

    @Test
    fun `starts without a subtitle only when the audio is in the preferred language`() {
        fun decide(audio: List<TrackInfo>, enabled: Boolean = true) =
            controller(audio, enabled).let { (controller, state) -> controller.startsWithoutSubtitle(state) }
        assertEquals(true, decide(listOf(turkishAudio)))
        assertEquals(false, decide(listOf(english)))
        assertEquals(false, decide(listOf(turkishAudio), enabled = false))
        assertEquals(null, decide(emptyList()))
    }

    @Test
    fun `a remembered subtitle in the audio language is skipped unless picked now`() {
        fun remembered(language: String) = PlayerRuntimeController.RememberedSubtitleSelection.Internal(
            PlayerRuntimeController.RememberedTrackSelection(language = language, name = null)
        )
        fun decide(language: String, picked: PlayerRuntimeController.RememberedSubtitleSelection? = null) =
            controller(listOf(turkishAudio), picked = picked).let { (controller, state) ->
                controller.skipsRememberedSubtitle(remembered(language), state)
            }
        assertEquals(true, decide("tur"))
        assertEquals(false, decide("en"))
        assertEquals(false, decide("tur", picked = remembered("tur")))
    }

    @Test
    fun `the add-on search shows only while an add-on subtitle can still be chosen`() {
        fun searching(
            subtitles: List<TrackInfo> = emptyList(),
            selected: Int = -1,
            audio: TrackInfo = english,
            scanned: Boolean = true,
            pickedByUser: Boolean = false,
            loading: Boolean = true
        ): Boolean {
            val (controller, base) = controller(listOf(audio))
            every { controller.hasScannedTextTracksOnce } returns scanned
            every { controller.isUserExplicitSubtitleSelection } returns pickedByUser
            return controller.isSearchingAddonSubtitle(
                base.copy(
                    subtitleTracks = subtitles,
                    selectedSubtitleTrackIndex = selected,
                    isLoadingAddonSubtitles = loading
                )
            )
        }
        assertEquals(true, searching())
        assertEquals(false, searching(loading = false))
        assertEquals(false, searching(scanned = false))
        assertEquals(false, searching(audio = turkishAudio))
        assertEquals(false, searching(listOf(english, turkishSub), selected = 1))
        // Another language only stands in until the add-ons answer, unless the user chose it.
        assertEquals(true, searching(listOf(english, turkishSub), selected = 0))
        assertEquals(false, searching(listOf(english, turkishSub), selected = 0, pickedByUser = true))
    }
}
