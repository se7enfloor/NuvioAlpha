package com.nuvio.tv.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.data.local.ThemeDataStore
import com.nuvio.tv.data.repository.MemberAccessRepository
import com.nuvio.tv.domain.model.AppFont
import com.nuvio.tv.domain.model.AppIconOption
import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.domain.model.CosmeticEntitlements
import com.nuvio.tv.domain.model.CustomThemeColors
import com.nuvio.tv.domain.model.GlassTone
import com.nuvio.tv.domain.model.SettingsUiStyle
import com.nuvio.tv.domain.model.availableAppThemes
import com.nuvio.tv.domain.model.resolveAppTheme
import com.nuvio.tv.domain.model.resolveCustomThemeColors
import com.nuvio.tv.launcher.AppIconManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ThemeSettingsUiState(
    val themesLoaded: Boolean = false,
    val selectedTheme: AppTheme = AppTheme.WHITE,
    val customThemeColors: CustomThemeColors = CustomThemeColors.solid(CustomThemeColors.Default.second),
    val customThemeGradientEnabled: Boolean = false,
    val availableThemes: List<AppTheme> = availableAppThemes(CosmeticEntitlements.None),
    val selectedFont: AppFont = AppFont.INTER,
    /** Imported font in use instead of [selectedFont], if any. */
    val customFontId: String? = null,
    val availableFonts: List<AppFont> = AppFont.entries.toList(),
    val amoledMode: Boolean = false,
    val amoledSurfacesMode: Boolean = false,
    val settingsUiStyle: SettingsUiStyle = SettingsUiStyle.CLASSIC,
    val availableSettingsUiStyles: List<SettingsUiStyle> = SettingsUiStyle.entries.toList(),
    val glassTone: GlassTone = GlassTone.DARK,
    /** "Vurgu rengi" theme: take the accent from a coloured logo first, else from the poster. */
    val accentLogoFirst: Boolean = true,
    val showClockEnabled: Boolean = true,
    val wideHeroEnabled: Boolean = true,
    val heroGrowEnabled: Boolean = true,
    val quickRowsEnabled: Boolean = false,
    val pageTransitionsEnabled: Boolean = true
)

sealed class ThemeSettingsEvent {
    data class SelectTheme(val theme: AppTheme) : ThemeSettingsEvent()
    data class SaveCustomTheme(val colors: CustomThemeColors) : ThemeSettingsEvent()
    data class SelectFont(val font: AppFont) : ThemeSettingsEvent()
    data class SelectCustomFont(val id: String?) : ThemeSettingsEvent()
    data class ToggleAmoledMode(val enabled: Boolean) : ThemeSettingsEvent()
    data class ToggleAmoledSurfacesMode(val enabled: Boolean) : ThemeSettingsEvent()
    data class SelectSettingsUiStyle(val style: SettingsUiStyle) : ThemeSettingsEvent()
    data class SelectGlassTone(val tone: GlassTone) : ThemeSettingsEvent()
    data object DismissAppIconFailure : ThemeSettingsEvent()
    data class SetAccentLogoFirst(val enabled: Boolean) : ThemeSettingsEvent()
    data class SetShowClockEnabled(val enabled: Boolean) : ThemeSettingsEvent()
    data class SetWideHeroEnabled(val enabled: Boolean) : ThemeSettingsEvent()
    data class SetHeroGrowEnabled(val enabled: Boolean) : ThemeSettingsEvent()
    data class SetQuickRowsEnabled(val enabled: Boolean) : ThemeSettingsEvent()
    data class SetPageTransitionsEnabled(val enabled: Boolean) : ThemeSettingsEvent()
}

@HiltViewModel
class ThemeSettingsViewModel @Inject constructor(
    private val themeDataStore: ThemeDataStore,
    private val memberAccessRepository: MemberAccessRepository,
    private val appIconManager: AppIconManager,
    private val layoutPreferenceDataStore: com.nuvio.tv.data.local.LayoutPreferenceDataStore
) : ViewModel() {

    private val _uiState = MutableStateFlow(ThemeSettingsUiState())
    val uiState: StateFlow<ThemeSettingsUiState> = _uiState.asStateFlow()
    val appIconState = appIconManager.state

    private var restoreStyleFocus = false

    fun consumeStyleFocusRestore(): Boolean {
        val pending = restoreStyleFocus
        restoreStyleFocus = false
        return pending
    }

    init {
        viewModelScope.launch {
            layoutPreferenceDataStore.accentLogoFirst
                .distinctUntilChanged()
                .collectLatest { enabled -> _uiState.update { it.copy(accentLogoFirst = enabled) } }
        }
        viewModelScope.launch {
            layoutPreferenceDataStore.showClockEnabled
                .distinctUntilChanged()
                .collectLatest { enabled -> _uiState.update { it.copy(showClockEnabled = enabled) } }
        }
        viewModelScope.launch {
            layoutPreferenceDataStore.wideHeroEnabled
                .distinctUntilChanged()
                .collectLatest { enabled -> _uiState.update { it.copy(wideHeroEnabled = enabled) } }
        }
        viewModelScope.launch {
            layoutPreferenceDataStore.heroGrowEnabled
                .distinctUntilChanged()
                .collectLatest { enabled -> _uiState.update { it.copy(heroGrowEnabled = enabled) } }
        }
        viewModelScope.launch {
            layoutPreferenceDataStore.quickRowsEnabled
                .distinctUntilChanged()
                .collectLatest { enabled -> _uiState.update { it.copy(quickRowsEnabled = enabled) } }
        }
        viewModelScope.launch {
            layoutPreferenceDataStore.pageTransitionsEnabled
                .distinctUntilChanged()
                .collectLatest { enabled -> _uiState.update { it.copy(pageTransitionsEnabled = enabled) } }
        }
        viewModelScope.launch {
            combine(
                themeDataStore.themeSelection,
                memberAccessRepository.access
            ) { selection, memberAccess ->
                val entitlements = memberAccess.entitlements
                Triple(
                    selection.copy(
                        theme = resolveAppTheme(selection.theme, entitlements),
                        customColors = resolveCustomThemeColors(selection.customColors, memberAccess.tier)
                    ),
                    availableAppThemes(entitlements),
                    memberAccess.tier != null
                )
            }
                .distinctUntilChanged()
                .collectLatest { (selection, availableThemes, gradientEnabled) ->
                    _uiState.update { state ->
                        state.copy(
                            themesLoaded = true,
                            selectedTheme = selection.theme ?: AppTheme.WHITE,
                            customThemeColors = selection.customColors,
                            customThemeGradientEnabled = gradientEnabled,
                            availableThemes = availableThemes
                        )
                    }
                }
        }
        viewModelScope.launch {
            themeDataStore.selectedFont
                .distinctUntilChanged()
                .collectLatest { font ->
                    _uiState.update { state ->
                        if (state.selectedFont == font) state else state.copy(selectedFont = font)
                    }
                }
        }
        viewModelScope.launch {
            themeDataStore.customFontId
                .distinctUntilChanged()
                .collectLatest { id -> _uiState.update { it.copy(customFontId = id) } }
        }
        viewModelScope.launch {
            themeDataStore.amoledMode
                .distinctUntilChanged()
                .collectLatest { enabled ->
                    _uiState.update { state ->
                        if (state.amoledMode == enabled) state else state.copy(amoledMode = enabled)
                    }
                }
        }
        viewModelScope.launch {
            themeDataStore.amoledSurfacesMode
                .distinctUntilChanged()
                .collectLatest { enabled ->
                    _uiState.update { state ->
                        if (state.amoledSurfacesMode == enabled) state else state.copy(amoledSurfacesMode = enabled)
                    }
                }
        }
        viewModelScope.launch {
            themeDataStore.glassTone
                .distinctUntilChanged()
                .collectLatest { tone -> _uiState.update { it.copy(glassTone = tone) } }
        }
        viewModelScope.launch {
            themeDataStore.settingsUiStyle
                .distinctUntilChanged()
                .collectLatest { style ->
                    _uiState.update { state ->
                        if (state.settingsUiStyle == style) state else state.copy(settingsUiStyle = style)
                    }
                }
        }
    }

    private fun currentTheme(): AppTheme {
        return _uiState.value.selectedTheme
    }

    fun onEvent(event: ThemeSettingsEvent) {
        when (event) {
            is ThemeSettingsEvent.SelectTheme -> selectTheme(event.theme)
            is ThemeSettingsEvent.SaveCustomTheme -> saveCustomTheme(event.colors)
            is ThemeSettingsEvent.SelectFont -> selectFont(event.font)
            is ThemeSettingsEvent.SelectCustomFont -> viewModelScope.launch { themeDataStore.setCustomFont(event.id) }
            is ThemeSettingsEvent.ToggleAmoledMode -> setAmoledMode(event.enabled)
            is ThemeSettingsEvent.ToggleAmoledSurfacesMode -> setAmoledSurfacesMode(event.enabled)
            is ThemeSettingsEvent.SelectSettingsUiStyle -> selectSettingsUiStyle(event.style)
            is ThemeSettingsEvent.SelectGlassTone -> viewModelScope.launch { themeDataStore.setGlassTone(event.tone) }
            ThemeSettingsEvent.DismissAppIconFailure -> appIconManager.clearFailure()
            is ThemeSettingsEvent.SetAccentLogoFirst -> viewModelScope.launch {
                layoutPreferenceDataStore.setAccentLogoFirst(event.enabled)
            }
            is ThemeSettingsEvent.SetShowClockEnabled -> viewModelScope.launch {
                layoutPreferenceDataStore.setShowClockEnabled(event.enabled)
            }
            is ThemeSettingsEvent.SetWideHeroEnabled -> viewModelScope.launch {
                layoutPreferenceDataStore.setWideHeroEnabled(event.enabled)
            }
            is ThemeSettingsEvent.SetHeroGrowEnabled -> viewModelScope.launch {
                layoutPreferenceDataStore.setHeroGrowEnabled(event.enabled)
            }
            is ThemeSettingsEvent.SetQuickRowsEnabled -> viewModelScope.launch {
                layoutPreferenceDataStore.setQuickRowsEnabled(event.enabled)
            }
            is ThemeSettingsEvent.SetPageTransitionsEnabled -> viewModelScope.launch {
                layoutPreferenceDataStore.setPageTransitionsEnabled(event.enabled)
            }
        }
    }

    fun selectAppIcon(option: AppIconOption): Boolean = appIconManager.select(option)

    private fun selectTheme(theme: AppTheme) {
        if (currentTheme() == theme) return
        viewModelScope.launch {
            val access = memberAccessRepository.access.value
            if (theme !in availableAppThemes(access.entitlements)) return@launch
            themeDataStore.setTheme(theme)
        }
    }

    private fun saveCustomTheme(colors: CustomThemeColors) {
        viewModelScope.launch {
            val access = memberAccessRepository.access.value
            themeDataStore.setCustomTheme(resolveCustomThemeColors(colors, access.tier))
        }
    }

    private fun selectFont(font: AppFont) {
        if (_uiState.value.selectedFont == font && _uiState.value.customFontId == null) return
        viewModelScope.launch {
            themeDataStore.setFont(font)
        }
    }

    private fun setAmoledMode(enabled: Boolean) {
        if (_uiState.value.amoledMode == enabled) return
        viewModelScope.launch {
            themeDataStore.setAmoledMode(enabled)
        }
    }

    private fun setAmoledSurfacesMode(enabled: Boolean) {
        if (_uiState.value.amoledSurfacesMode == enabled) return
        viewModelScope.launch {
            themeDataStore.setAmoledSurfacesMode(enabled)
        }
    }

    private fun selectSettingsUiStyle(style: SettingsUiStyle) {
        if (_uiState.value.settingsUiStyle == style) return
        restoreStyleFocus = true
        viewModelScope.launch {
            themeDataStore.setSettingsUiStyle(style)
        }
    }
}
