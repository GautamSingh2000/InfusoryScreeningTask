package com.gautam.infusory.features.models.presentation.viewer

import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer

class ModelBoxHitTest {

    private val data = ModelData(ByteBuffer.allocate(0))

    private fun box(id: Long, left: Float, top: Float, size: Float) =
        ModelBox(id, ModelEntry("m$id", "Model $id", "models/m$id.glb"), data, ModelBounds(left, top, size, size))

    @Test
    fun `where boxes overlap, the one drawn last (on top) is hit`() {
        val boxes = listOf(box(1, 0f, 0f, 100f), box(2, 50f, 50f, 100f))
        assertEquals(2L, boxes.topmostAt(75f, 75f)?.id)
        assertEquals(1L, boxes.reversed().topmostAt(75f, 75f)?.id) // reorder = other box on top
    }

    @Test
    fun `a point covered by only one box hits that box`() {
        val boxes = listOf(box(1, 0f, 0f, 100f), box(2, 50f, 50f, 100f))
        assertEquals(1L, boxes.topmostAt(10f, 10f)?.id)
        assertEquals(2L, boxes.topmostAt(140f, 140f)?.id)
    }

    @Test
    fun `the background hits nothing`() {
        val boxes = listOf(box(1, 0f, 0f, 100f))
        assertNull(boxes.topmostAt(150f, 10f))
        assertNull(emptyList<ModelBox>().topmostAt(0f, 0f))
    }

    @Test
    fun `left and top edges are inside, right and bottom edges are not`() {
        val bounds = ModelBounds(10f, 20f, 100f, 50f)
        assertEquals(true, bounds.contains(10f, 20f))
        assertEquals(false, bounds.contains(110f, 30f))
        assertEquals(false, bounds.contains(50f, 70f))
    }
}
