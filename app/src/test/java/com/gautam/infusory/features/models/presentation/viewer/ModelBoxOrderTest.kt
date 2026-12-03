package com.gautam.infusory.features.models.presentation.viewer

import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.nio.ByteBuffer

class ModelBoxOrderTest {

    private val data = ModelData(ByteBuffer.allocate(0))
    private val entry = ModelEntry(id = "Bulb.glb", displayName = "Bulb", assetPath = "models/Bulb.glb")
    private val boxes = listOf(box(1), box(2), box(3)) // box 3 is on top

    @Test
    fun `touched box moves to the top, others keep their order`() {
        assertEquals(listOf(1L, 3L, 2L), boxes.withBoxOnTop(2).map { it.id })
    }

    @Test
    fun `bottom box can come to the top`() {
        assertEquals(listOf(2L, 3L, 1L), boxes.withBoxOnTop(1).map { it.id })
    }

    @Test
    fun `touching the top box returns the same list, so nothing redraws`() {
        assertSame(boxes, boxes.withBoxOnTop(3))
    }

    @Test
    fun `unknown box id returns the same list`() {
        assertSame(boxes, boxes.withBoxOnTop(99))
    }

    private fun box(id: Long) = ModelBox(id, entry, data, ModelBounds(0f, 0f, 100f, 100f))
}
