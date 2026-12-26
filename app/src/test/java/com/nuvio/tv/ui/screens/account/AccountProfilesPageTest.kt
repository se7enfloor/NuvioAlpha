package com.nuvio.tv.ui.screens.account

import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.profile.ProfileAction
import com.nuvio.tv.ui.screens.profile.profileActions
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountProfilesPageTest {

    @Test
    fun `counts of zero are left out`() {
        val stats = ProfileSyncStats(2, "Two", "#fff", addons = 12, library = 45, watchedItems = 310)
        assertEquals(
            listOf(
                R.plurals.account_profile_addons to 12,
                R.plurals.account_profile_library to 45,
                R.plurals.account_profile_watched to 310
            ),
            profileStatParts(stats)
        )
    }

    @Test
    fun `the primary profile cannot be deleted`() {
        assertEquals(
            listOf(ProfileAction.EDIT, ProfileAction.SET_PIN),
            profileActions(isPrimary = true, hasPin = false, canCopySettings = false)
        )
    }

    @Test
    fun `a locked profile can lose its pin`() {
        assertEquals(
            listOf(
                ProfileAction.EDIT, ProfileAction.COPY_SETTINGS, ProfileAction.SET_PIN,
                ProfileAction.REMOVE_PIN, ProfileAction.DELETE
            ),
            profileActions(isPrimary = false, hasPin = true, canCopySettings = true)
        )
    }
}
