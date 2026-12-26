package com.nuvio.tv.ui.screens.account

import androidx.annotation.PluralsRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.ProfileAvatarCircle
import com.nuvio.tv.ui.screens.party.PartySettingsRow
import com.nuvio.tv.ui.screens.party.PartyViewModel
import com.nuvio.tv.ui.screens.profile.ProfileAction
import com.nuvio.tv.ui.screens.profile.ProfileOptionsDialog
import com.nuvio.tv.ui.screens.profile.ProfileSelectionViewModel
import com.nuvio.tv.ui.screens.settings.SettingsActionRow
import com.nuvio.tv.ui.screens.settings.SettingsDetailHeader
import com.nuvio.tv.ui.screens.settings.SettingsGroupCard
import com.nuvio.tv.ui.screens.settings.SettingsNote
import com.nuvio.tv.ui.screens.settings.SettingsRowContentInset
import com.nuvio.tv.ui.screens.settings.SettingsVerticalScrollIndicators
import com.nuvio.tv.ui.theme.NuvioTheme
import java.text.NumberFormat

private val ProfileAvatarSize = 36.dp

private const val ROW_SIGN_IN = "sign_in"
private const val ROW_PARTY = "party"
private const val ROW_ADD_PROFILE = "add_profile"
private fun profileRow(id: Int) = "profile_$id"

/** The counts worth showing for a profile, in order: what it has none of is left out. */
internal fun profileStatParts(stats: ProfileSyncStats): List<Pair<Int, Int>> = listOf(
    R.plurals.account_profile_addons to stats.addons,
    R.plurals.account_profile_plugins to stats.plugins,
    R.plurals.account_profile_library to stats.library,
    R.plurals.account_profile_progress to stats.watchProgress,
    R.plurals.account_profile_watched to stats.watchedItems
).filter { (_, count) -> count > 0 }

/** Account and profiles on one page: the profiles, then the account, which leads while signed out. */
@Composable
internal fun AccountSettingsContent(
    onNavigateToAuthQrSignIn: () -> Unit,
    onManageProfile: (ProfileAction, Int?) -> Unit,
    onNavigateToWatchParty: () -> Unit,
    initialFocusRequester: FocusRequester? = null,
    accountViewModel: AccountViewModel = hiltViewModel(),
    profileViewModel: ProfileSelectionViewModel = hiltViewModel(),
    partyViewModel: PartyViewModel = hiltViewModel()
) {
    val uiState by accountViewModel.uiState.collectAsStateWithLifecycle()
    val profiles by profileViewModel.profiles.collectAsStateWithLifecycle()
    val pinEnabled by profileViewModel.profilePinEnabled.collectAsStateWithLifecycle()
    // Avatar addresses come from the catalog; collecting it redraws the rows once it is loaded.
    val avatarCatalog by profileViewModel.avatarCatalog.collectAsStateWithLifecycle()
    val partyAvailable by partyViewModel.party.available.collectAsStateWithLifecycle()
    val signedOut = uiState.authState is AuthState.SignedOut
    val account = uiState.authState as? AuthState.FullAccount

    var optionsProfile by remember { mutableStateOf<UserProfile?>(null) }
    var showSignOutConfirmation by remember { mutableStateOf(false) }
    // The row that opened another screen, so coming back lands on it.
    var leftFrom by rememberSaveable { mutableStateOf<String?>(null) }

    val rows = buildList {
        if (signedOut) add(ROW_SIGN_IN)
        profiles.forEach { add(profileRow(it.id)) }
        if (profileViewModel.canAddProfile) add(ROW_ADD_PROFILE)
        if (partyAvailable) add(ROW_PARTY)
    }
    val entryRow = leftFrom?.takeIf { it in rows } ?: rows.firstOrNull()
    val rowModifier: (String) -> Modifier = { row ->
        if (initialFocusRequester != null && row == entryRow) Modifier.focusRequester(initialFocusRequester) else Modifier
    }

    val profilesGroup = @Composable {
        SettingsGroupCard(title = stringResource(R.string.settings_profiles)) {
            profiles.forEach { profile ->
                val avatarImageUrl = remember(profile, avatarCatalog) {
                    profile.avatarUrl?.takeIf { it.isNotBlank() } ?: profileViewModel.getAvatarImageUrl(profile.avatarId)
                }
                SettingsActionRow(
                    title = profile.name,
                    subtitle = if (account == null) null else {
                        val stats = uiState.syncOverview?.perProfile?.firstOrNull { it.profileId == profile.id }
                        when {
                            stats != null -> profileStatsText(stats)
                            uiState.isSyncOverviewLoading -> stringResource(R.string.account_loading_sync)
                            else -> null
                        }
                    },
                    titleBadge = if (profile.isPrimary) stringResource(R.string.account_profile_primary) else null,
                    titleTrailingIcon = if (pinEnabled[profile.id] == true) Icons.Default.Lock else null,
                    titleTrailingIconTint = NuvioTheme.colors.TextSecondary,
                    leadingContent = {
                        ProfileAvatarCircle(
                            name = profile.name,
                            colorHex = profile.avatarColorHex,
                            size = ProfileAvatarSize,
                            avatarImageUrl = avatarImageUrl
                        )
                    },
                    onClick = { optionsProfile = profile },
                    modifier = rowModifier(profileRow(profile.id))
                )
            }
            if (profileViewModel.canAddProfile) {
                SettingsActionRow(
                    title = stringResource(R.string.profile_add),
                    subtitle = null,
                    leadingContent = {
                        Box(
                            modifier = Modifier
                                .size(ProfileAvatarSize)
                                .background(NuvioTheme.colors.TextPrimary.copy(alpha = 0.1f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = null,
                                tint = NuvioTheme.colors.TextPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    onClick = {
                        leftFrom = ROW_ADD_PROFILE
                        onManageProfile(ProfileAction.CREATE, null)
                    },
                    modifier = rowModifier(ROW_ADD_PROFILE)
                )
            }
        }
    }
    val accountGroup = @Composable {
        SettingsGroupCard(title = stringResource(R.string.settings_account)) {
            if (account != null) {
                SignedInRow(account.email)
            } else if (signedOut) {
                val byEmail = accountViewModel.usesEmailPasswordLogin
                SettingsActionRow(
                    title = stringResource(if (byEmail) R.string.account_signin_email_title else R.string.account_signin_qr_title),
                    subtitle = stringResource(R.string.account_sync_description),
                    leadingIcon = Icons.Default.VpnKey,
                    onClick = {
                        leftFrom = null
                        onNavigateToAuthQrSignIn()
                    },
                    modifier = rowModifier(ROW_SIGN_IN)
                )
            } else {
                SettingsNote(text = stringResource(R.string.account_loading))
            }
            // Above the rows: nothing below the last one takes focus, so the page would not scroll to it.
            SettingsNote(text = stringResource(R.string.account_sync_restart_note))
            if (partyAvailable) {
                PartySettingsRow(
                    onOpen = {
                        leftFrom = ROW_PARTY
                        onNavigateToWatchParty()
                    },
                    modifier = rowModifier(ROW_PARTY),
                    viewModel = partyViewModel
                )
            }
            if (account != null) {
                SettingsActionRow(
                    title = stringResource(R.string.account_sign_out),
                    subtitle = null,
                    titleColor = NuvioTheme.colors.Error,
                    leadingIcon = Icons.AutoMirrored.Filled.Logout,
                    onClick = { showSignOutConfirmation = true }
                )
            }
        }
    }

    val scrollState = rememberScrollState()
    Box(modifier = Modifier.fillMaxSize()) {
        // Every row stays composed, so the one to return to can always take focus.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
        ) {
            SettingsDetailHeader(
                title = stringResource(R.string.settings_account_profiles),
                subtitle = stringResource(R.string.settings_account_profiles_subtitle)
            )
            if (signedOut) {
                accountGroup()
                profilesGroup()
            } else {
                profilesGroup()
                accountGroup()
            }
        }
        SettingsVerticalScrollIndicators(state = scrollState)
    }

    optionsProfile?.let { profile ->
        ProfileOptionsDialog(
            profile = profile,
            title = profile.name,
            hasPin = pinEnabled[profile.id] == true,
            canCopySettings = profiles.size > 1,
            onDismiss = { optionsProfile = null },
            onAction = { action ->
                optionsProfile = null
                leftFrom = profileRow(profile.id)
                onManageProfile(action, profile.id)
            }
        )
    }
    if (showSignOutConfirmation) {
        AccountSignOutConfirmationDialog(
            onConfirm = {
                leftFrom = null
                accountViewModel.signOut()
                showSignOutConfirmation = false
            },
            onDismiss = { showSignOutConfirmation = false }
        )
    }
}

@Composable
private fun SignedInRow(email: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = SettingsRowContentInset),
        horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.account_signed_in_label),
            style = MaterialTheme.typography.bodyLarge,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = email,
            style = MaterialTheme.typography.bodyMedium,
            color = NuvioTheme.colors.TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun profileStatsText(stats: ProfileSyncStats): String {
    val numbers = NumberFormat.getIntegerInstance()
    val parts = mutableListOf<String>()
    for ((label, count) in profileStatParts(stats)) {
        parts += statText(label, count, numbers.format(count))
    }
    return parts.joinToString(" · ")
}

@Composable
private fun statText(@PluralsRes label: Int, count: Int, formatted: String): String =
    pluralStringResource(label, count, formatted)
