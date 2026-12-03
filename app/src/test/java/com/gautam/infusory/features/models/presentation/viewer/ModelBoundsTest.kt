package com.gautam.infusory.features.models.presentation.viewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ModelBoundsTest {

    // A portrait phone: 1000 x 2000 px, boxes at least 200 px.
    private val area = ModelArea(width = 1000f, height = 2000f, minBoxSide = 200f)
    private val box = ModelBounds(left = 300f, top = 800f, width = 400f, height = 400f)

    @Test
    fun `drag moves the box`() {
        assertBounds(ModelBounds(350f, 750f, 400f, 400f), box.movedBy(50f, -50f, area))
    }

    @Test
    fun `drag stops at the screen edge`() {
        assertBounds(ModelBounds(0f, 1600f, 400f, 400f), box.movedBy(-5000f, 5000f, area))
    }

    @Test
    fun `pinch out grows the box around its centre`() {
        assertBounds(ModelBounds(200f, 700f, 600f, 600f), box.scaledBy(1.5f, area))
    }

    @Test
    fun `pinch in stops at the minimum side`() {
        assertBounds(ModelBounds(400f, 900f, 200f, 200f), box.scaledBy(0.1f, area))
    }

    @Test
    fun `pinch out stops at the screen width`() {
        val result = box.scaledBy(10f, area)
        assertEquals(1000f, result.width, DELTA)
        assertEquals(1000f, result.height, DELTA)
        assertEquals(0f, result.left, DELTA)
    }

    @Test
    fun `rotation to landscape shrinks and pulls a box back inside`() {
        val landscape = ModelArea(width = 2000f, height = 1000f, minBoxSide = 200f)
        val tall = ModelBounds(left = 0f, top = 900f, width = 1000f, height = 1000f)
        assertBounds(ModelBounds(0f, 0f, 1000f, 1000f), tall.keptInside(landscape))
    }

    @Test
    fun `nothing changes before the screen is measured`() {
        assertSame(box, box.movedBy(10f, 10f, ModelArea.Empty))
        assertSame(box, box.scaledBy(2f, ModelArea.Empty))
    }

    private fun assertBounds(expected: ModelBounds, actual: ModelBounds) {
        assertEquals(expected.left, actual.left, DELTA)
        assertEquals(expected.top, actual.top, DELTA)
        assertEquals(expected.width, actual.width, DELTA)
        assertEquals(expected.height, actual.height, DELTA)
    }

    private companion object {
        const val DELTA = 0.01f
    }
}
