@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.profile

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.ui.components.NuvioDialog
import com.nuvio.tv.ui.theme.NuvioTheme

enum class ProfileAction { CREATE, EDIT, COPY_SETTINGS, SET_PIN, REMOVE_PIN, DELETE }

internal fun profileActions(isPrimary: Boolean, hasPin: Boolean, canCopySettings: Boolean): List<ProfileAction> =
    listOfNotNull(
        ProfileAction.EDIT,
        ProfileAction.COPY_SETTINGS.takeIf { canCopySettings },
        ProfileAction.SET_PIN,
        ProfileAction.REMOVE_PIN.takeIf { hasPin },
        ProfileAction.DELETE.takeIf { !isPrimary }
    )

/** What can be done with one profile. The profile picker and the settings page both open it. */
@Composable
internal fun ProfileOptionsDialog(
    profile: UserProfile,
    title: String,
    hasPin: Boolean,
    canCopySettings: Boolean,
    onDismiss: () -> Unit,
    onAction: (ProfileAction) -> Unit,
    suppressFirstKeyUp: Boolean = false
) {
    val firstFocusRequester = remember(profile.id) { FocusRequester() }
    LaunchedEffect(profile.id) {
        repeat(2) { withFrameNanos { } }
        runCatching { firstFocusRequester.requestFocus() }
    }
    NuvioDialog(
        onDismiss = onDismiss,
        title = title,
        width = 360.dp,
        suppressFirstKeyUp = suppressFirstKeyUp
    ) {
        profileActions(profile.isPrimary, hasPin, canCopySettings).forEachIndexed { index, action ->
            val delete = action == ProfileAction.DELETE
            Button(
                onClick = { onAction(action) },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (index == 0) Modifier.focusRequester(firstFocusRequester) else Modifier),
                colors = if (delete) {
                    ButtonDefaults.colors(
                        containerColor = Color(0xFF4A2323),
                        contentColor = NuvioTheme.colors.TextPrimary
                    )
                } else {
                    ButtonDefaults.colors(
                        containerColor = NuvioTheme.colors.BackgroundCard,
                        contentColor = NuvioTheme.colors.TextPrimary,
                        focusedContainerColor = NuvioTheme.colors.FocusFill,
                        focusedContentColor = NuvioTheme.colors.OnFocusFill
                    )
                },
                scale = if (delete) ButtonDefaults.scale() else ButtonDefaults.scale(focusedScale = 1f)
            ) {
                Text(
                    stringResource(
                        when (action) {
                            ProfileAction.CREATE -> R.string.profile_add
                            ProfileAction.EDIT -> R.string.profile_edit_label
                            ProfileAction.COPY_SETTINGS -> R.string.profile_copy_settings_label
                            ProfileAction.SET_PIN ->
                                if (hasPin) R.string.profile_pin_change else R.string.profile_pin_set
                            ProfileAction.REMOVE_PIN -> R.string.profile_pin_remove
                            ProfileAction.DELETE -> R.string.profile_delete
                        }
                    )
                )
            }
        }
    }
}
