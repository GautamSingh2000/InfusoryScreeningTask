package com.gautam.infusory.features.models.presentation.viewer.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import com.gautam.infusory.features.models.presentation.viewer.ModelBounds
import com.gautam.infusory.features.models.presentation.viewer.ModelBox
import com.gautam.infusory.features.models.presentation.viewer.ModelBoxMode
import com.gautam.infusory.features.models.presentation.viewer.topmostAt
import com.gautam.infusory.features.models.presentation.viewer.withBoxOnTop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer

/**
 * "The two modes must never mix", checked with REAL multi-finger touches on a device.
 *
 * Two side-by-side boxes, A (left) and B (right), with their real buttons, under the real
 * [detectModelBoxGestures]: the same layout as the viewer screen, minus the 3D. Every test
 * starts a gesture on A and puts the other fingers where a per-box handler used to go wrong.
 */
@RunWith(AndroidJUnit4::class)
class ModelBoxGesturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private sealed interface Event {
        data class Drag(val boxId: Long, val mode: ModelBoxMode) : Event
        data class Pinch(val boxId: Long, val mode: ModelBoxMode, val zoom: Float) : Event
        data class Button(val boxId: Long, val name: String) : Event
    }

    private val events = mutableListOf<Event>()
    private val touched = mutableListOf<Long>()
    private val boxes = mutableStateOf(emptyList<ModelBox>())

    // Pixels, inside the test layer. Buttons sit in each box's top-right corner, so the
    // "box body" points below are well clear of them.
    private val boxA = ModelBounds(left = 40f, top = 200f, width = 400f, height = 400f)
    private val boxB = ModelBounds(left = 560f, top = 200f, width = 400f, height = 400f)
    private val bodyA = Offset(200f, 500f)
    private val bodyB = Offset(720f, 500f)
    private val background = Offset(500f, 1000f)

    private fun setContent(modeA: ModelBoxMode, modeB: ModelBoxMode = ModelBoxMode.Normal) {
        val data = ModelData(ByteBuffer.allocate(0))
        boxes.value = listOf(
            ModelBox(A, ModelEntry("a", "Model A", "a.glb"), data, boxA, mode = modeA),
            ModelBox(B, ModelEntry("b", "Model B", "b.glb"), data, boxB, mode = modeB),
        )
        composeRule.setContent {
            val current by rememberUpdatedState(boxes.value)
            Box(
                Modifier
                    .fillMaxSize()
                    .testTag(LAYER)
                    .pointerInput(Unit) {
                        detectModelBoxGestures(
                            boxAt = { current.topmostAt(it.x, it.y) },
                            onTouched = { id ->
                                touched += id
                                boxes.value = boxes.value.withBoxOnTop(id)
                            },
                            onDrag = { id, mode, _, _ -> events += Event.Drag(id, mode) },
                            onPinch = { id, mode, zoom -> events += Event.Pinch(id, mode, zoom) },
                        )
                    },
            ) {
                for (box in current) key(box.id) { // as in ModelViewerScreen
                    ModelBoxOverlay(
                        modelName = box.entry.displayName,
                        bounds = box.bounds,
                        mode = box.mode,
                        areLabelsVisible = box.areLabelsVisible,
                        onModeToggled = { events += Event.Button(box.id, "mode") },
                        onLabelsToggled = { events += Event.Button(box.id, "labels") },
                        onClose = { events += Event.Button(box.id, "close") },
                    )
                }
            }
        }
    }

    /** Finger 0 on A, finger 1 at [second], then they spread apart: a pinch that grows. */
    private fun pinchFromA(second: Offset) {
        composeRule.onNodeWithTag(LAYER).performTouchInput {
            down(0, bodyA)
            down(1, second)
            for (step in 1..10) {
                updatePointerTo(0, bodyA + Offset(0f, step * 8f))
                updatePointerTo(1, second - Offset(0f, step * 8f))
                move()
            }
            up(1)
            up(0)
        }
        composeRule.waitForIdle()
    }

    private fun assertOnlyPinchesOfA(mode: ModelBoxMode) {
        assertTrue("expected pinch events, got $events", events.any { it is Event.Pinch })
        assertTrue(
            "every event must be a pinch of A in $mode, got $events",
            events.all { it is Event.Pinch && it.boxId == A && it.mode == mode },
        )
        assertEquals("only A may come to the front", listOf(A), touched)
    }

    @Test
    fun interaction_pinch_with_second_finger_on_another_box_only_zooms_the_first_box() {
        setContent(modeA = ModelBoxMode.Interaction)
        pinchFromA(second = bodyB)
        assertOnlyPinchesOfA(ModelBoxMode.Interaction) // zoom, no rotate, B untouched
    }

    @Test
    fun interaction_pinch_with_second_finger_on_the_background_only_zooms() {
        setContent(modeA = ModelBoxMode.Interaction)
        pinchFromA(second = background)
        assertOnlyPinchesOfA(ModelBoxMode.Interaction)
    }

    @Test
    fun normal_pinch_with_second_finger_outside_the_box_only_resizes() {
        setContent(modeA = ModelBoxMode.Normal, modeB = ModelBoxMode.Interaction)
        pinchFromA(second = bodyB)
        assertOnlyPinchesOfA(ModelBoxMode.Normal) // resize, no move; B's mode not used
    }

    @Test
    fun second_finger_on_another_box_close_button_does_not_close_it() {
        setContent(modeA = ModelBoxMode.Normal)
        val closeB = composeRule.onNodeWithContentDescription("Model B", substring = true)
            .fetchSemanticsNode().boundsInRoot.center
        composeRule.onNodeWithTag(LAYER).performTouchInput {
            down(0, bodyA)
            down(1, closeB)
            up(1)
            up(0)
        }
        composeRule.waitForIdle()
        assertTrue("no button may react, got $events", events.none { it is Event.Button })
        assertEquals(listOf(A), touched)
    }

    @Test
    fun lifting_one_finger_of_a_pinch_does_not_turn_it_into_a_drag() {
        setContent(modeA = ModelBoxMode.Normal)
        composeRule.onNodeWithTag(LAYER).performTouchInput {
            down(0, bodyA)
            down(1, background)
            updatePointerTo(1, background + Offset(0f, 100f))
            move()
            up(1)
            for (step in 1..10) { // the remaining finger keeps moving
                updatePointerTo(0, bodyA + Offset(step * 10f, 0f))
                move()
            }
            up(0)
        }
        composeRule.waitForIdle()
        assertTrue("no drag after a pinch, got $events", events.none { it is Event.Drag })
    }

    @Test
    fun one_finger_drag_moves_in_normal_mode_and_rotates_in_interaction_mode() {
        setContent(modeA = ModelBoxMode.Normal, modeB = ModelBoxMode.Interaction)
        composeRule.onNodeWithTag(LAYER).performTouchInput { swipe(bodyA, bodyA + Offset(150f, 0f)) }
        composeRule.onNodeWithTag(LAYER).performTouchInput { swipe(bodyB, bodyB + Offset(0f, 150f)) }
        composeRule.waitForIdle()
        assertTrue(events.isNotEmpty())
        assertTrue("only drags expected, got $events", events.all { it is Event.Drag })
        assertTrue(events.contains(Event.Drag(A, ModelBoxMode.Normal)))
        assertTrue(events.contains(Event.Drag(B, ModelBoxMode.Interaction)))
    }

    @Test
    fun button_tap_works_and_does_not_move_the_box() {
        setContent(modeA = ModelBoxMode.Normal)
        composeRule.onNodeWithContentDescription("Model A", substring = true)
            .performTouchInput { click() }
        composeRule.waitForIdle()
        assertEquals(listOf<Event>(Event.Button(A, "close")), events)
    }

    private companion object {
        const val A = 1L
        const val B = 2L
        const val LAYER = "box-layer"
    }
}
