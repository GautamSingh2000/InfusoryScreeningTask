package com.gautam.infusory.features.models.presentation.viewer

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelOrbitTest {

    @Test
    fun `rotation adds up`() {
        val orbit = ModelOrbit().rotatedBy(30f, 10f).rotatedBy(15f, 5f)
        assertEquals(45f, orbit.yawDegrees, DELTA)
        assertEquals(15f, orbit.pitchDegrees, DELTA)
    }

    @Test
    fun `left-right rotation wraps around instead of growing forever`() {
        assertEquals(-170f, ModelOrbit(yawDegrees = 170f).rotatedBy(20f, 0f).yawDegrees, DELTA)
        assertEquals(10f, ModelOrbit().rotatedBy(370f, 0f).yawDegrees, DELTA)
    }

    @Test
    fun `up-down rotation stops before straight above or below`() {
        assertEquals(ModelOrbit.MAX_PITCH_DEGREES, ModelOrbit().rotatedBy(0f, 500f).pitchDegrees, DELTA)
        assertEquals(-ModelOrbit.MAX_PITCH_DEGREES, ModelOrbit().rotatedBy(0f, -500f).pitchDegrees, DELTA)
    }

    @Test
    fun `zoom stays within its limits`() {
        assertEquals(ModelOrbit.MAX_ZOOM, ModelOrbit().zoomedBy(100f).zoom, DELTA)
        assertEquals(ModelOrbit.MIN_ZOOM, ModelOrbit().zoomedBy(0.01f).zoom, DELTA)
        assertEquals(1.5f, ModelOrbit().zoomedBy(1.5f).zoom, DELTA)
    }

    private companion object {
        const val DELTA = 0.001f
    }
}
