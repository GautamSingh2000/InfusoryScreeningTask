package com.gautam.infusory.core.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderScaleGovernorTest {

    private fun governor() = RenderScaleGovernor(
        levels = floatArrayOf(1f, 0.85f, 0.7f),
        windowSize = 10,
        lateFramesToStepDown = 3,
    )

    @Test
    fun `a fast phone keeps full resolution`() {
        val governor = governor()
        repeat(1_000) { assertFalse(governor.onContinuousFrame(late = it % 10 == 0)) } // 1 late in 10
        assertEquals(1f, governor.scale)
    }

    @Test
    fun `too many late frames in a window step the scale down once`() {
        val governor = governor()
        repeat(9) { governor.onContinuousFrame(late = it < 3) }
        assertTrue(governor.onContinuousFrame(late = false)) // 10th frame closes the window
        assertEquals(0.85f, governor.scale)
    }

    @Test
    fun `never goes below the lowest level and never back up`() {
        val governor = governor()
        repeat(100) { governor.onContinuousFrame(late = true) }
        assertEquals(0.7f, governor.scale)
        repeat(100) { governor.onContinuousFrame(late = false) }
        assertEquals(0.7f, governor.scale)
    }

    @Test
    fun `a pause throws away a half-filled window`() {
        val governor = governor()
        repeat(5) { governor.onContinuousFrame(late = true) } // e.g. slow frames while loading
        governor.onPause()
        repeat(10) { governor.onContinuousFrame(late = false) }
        assertEquals(1f, governor.scale)
    }
}
