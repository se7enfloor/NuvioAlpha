package com.nuvio.tv.ui.screens.home

import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteppedAnimationSpecTest {
    private val cap = 34_000_000L
    private val zero = AnimationVector1D(0f)

    /** Walks the spring frame by frame, the way a bring-into-view scroll does. */
    private fun walk(framesMs: List<Long>): List<Float> {
        val spec = SteppedAnimationSpec(LEGACY_ROW_SCROLL_SPRING, cap).vectorize(Float.VectorConverter)
        var value = AnimationVector1D(500f)
        var velocity = zero
        return framesMs.map { ms ->
            val next = spec.getValueFromNanos(ms * 1_000_000, value, zero, velocity)
            velocity = spec.getVelocityFromNanos(ms * 1_000_000, value, zero, velocity)
            value = next
            value.value
        }
    }

    @Test
    fun `a normal frame moves as the plain spring does`() {
        val plain = LEGACY_ROW_SCROLL_SPRING.vectorize(Float.VectorConverter)
            .getValueFromNanos(16_000_000, AnimationVector1D(500f), zero, zero).value
        assertEquals(plain, walk(listOf(16)).single(), 0.001f)
    }

    @Test
    fun `a slow frame moves no further than the cap`() {
        assertEquals(walk(listOf(34)).single(), walk(listOf(200)).single(), 0.001f)
    }

    @Test
    fun `a held row only creeps, then goes on to its place`() {
        var held = true
        val spec = SteppedAnimationSpec(LEGACY_ROW_SCROLL_SPRING, cap, heldStepNanos = 4_000_000) { held }
            .vectorize(Float.VectorConverter)
        var value = AnimationVector1D(500f)
        var velocity = zero
        fun frames(count: Int) = repeat(count) {
            val next = spec.getValueFromNanos(16_000_000, value, zero, velocity)
            velocity = spec.getVelocityFromNanos(16_000_000, value, zero, velocity)
            value = next
        }
        frames(5)
        assertTrue(value.value > 480f)
        held = false
        frames(90)
        assertEquals(0f, value.value, 0.5f)
    }

    @Test
    fun `it still arrives after a slow start, without overshoot`() {
        val path = walk(listOf(0L, 130L) + List(90) { 16L })
        assertTrue(path.zipWithNext().all { (a, b) -> b <= a })
        assertTrue(path.all { it >= -0.01f })
        assertEquals(0f, path.last(), 0.5f)
    }
}
