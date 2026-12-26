package com.nuvio.tv.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CardDepthStyleTest {
    @Test
    fun disabledStyleDisablesEverySurface() {
        val style = CardDepthStyle(enabled = false)

        CardDepthSurface.entries.forEach { surface ->
            assertFalse(style.isEnabledFor(surface))
        }
    }

    @Test
    fun enabledStyleRespectsIndependentSurfaceToggles() {
        val style = CardDepthStyle(enabled = true, castEnabled = false)

        assertTrue(style.isEnabledFor(CardDepthSurface.POSTERS))
        assertFalse(style.isEnabledFor(CardDepthSurface.CAST))
    }

    @Test
    fun unknownLightStyleFallsBackToStage() {
        assertEquals(CardLightStyle.STAGE, CardDepthStyle().lightStyle)
        assertEquals(CardLightStyle.STAGE, CardLightStyle.fromName(null))
        assertEquals(CardLightStyle.STAGE, CardLightStyle.fromName("OLD"))
        assertEquals(CardLightStyle.GLASS, CardLightStyle.fromName("GLASS"))
    }
}
