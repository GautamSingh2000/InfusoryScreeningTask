package com.gautam.infusory.features.models.presentation.viewer

import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.nio.ByteBuffer

/** The task's hardest rule: the two modes must never mix. */
class ModelBoxModeTest {

    private val area = ModelArea(width = 1000f, height = 2000f, minBoxSide = 200f)
    private val box = ModelBox(
        id = 1,
        entry = ModelEntry("Bulb.glb", "Bulb", "models/Bulb.glb"),
        data = ModelData(ByteBuffer.allocate(0)),
        bounds = ModelBounds(left = 300f, top = 800f, width = 400f, height = 400f),
    )

    @Test
    fun `normal drag moves the box and never rotates the model`() {
        val result = box.dragged(ModelBoxMode.Normal, 50f, 30f, area)
        assertNotEquals(box.bounds, result.bounds)
        assertEquals(box.orbit, result.orbit)
    }

    @Test
    fun `interaction drag rotates the model and never moves the box`() {
        val result = box.dragged(ModelBoxMode.Interaction, 50f, 30f, area)
        assertEquals(box.bounds, result.bounds)
        assertNotEquals(box.orbit, result.orbit)
    }

    @Test
    fun `normal pinch resizes the box and never zooms the model`() {
        val result = box.pinched(ModelBoxMode.Normal, 1.2f, area)
        assertNotEquals(box.bounds, result.bounds)
        assertEquals(box.orbit, result.orbit)
    }

    @Test
    fun `interaction pinch zooms the model and never resizes the box`() {
        val result = box.pinched(ModelBoxMode.Interaction, 1.2f, area)
        assertEquals(box.bounds, result.bounds)
        assertEquals(1.2f, result.orbit.zoom, 0.001f)
    }

    @Test
    fun `the gesture's mode wins over the box's current mode`() {
        // The box was switched to interaction mode while a drag that started in normal mode
        // was still going: that drag must keep moving the box.
        val switched = box.copy(mode = ModelBoxMode.Interaction)
        val result = switched.dragged(ModelBoxMode.Normal, 50f, 0f, area)
        assertEquals(350f, result.bounds.left, 0.001f)
        assertEquals(box.orbit, result.orbit)
    }

    @Test
    fun `dragging across the whole box width turns the model half a turn`() {
        val result = box.dragged(ModelBoxMode.Interaction, -box.bounds.width, 0f, area)
        assertEquals(180f, result.orbit.yawDegrees, 0.001f)
    }
}
