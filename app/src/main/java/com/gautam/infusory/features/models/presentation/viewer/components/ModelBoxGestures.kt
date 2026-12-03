package com.gautam.infusory.features.models.presentation.viewer.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import com.gautam.infusory.features.models.presentation.viewer.ModelBoxMode

/** What a gesture turned into. Decided once, then fixed until every finger lifts. */
private enum class ModelBoxGestureKind { Undecided, Drag, Pinch }

/**
 * Touch handling for one box, by counting fingers:
 * - 1 finger  -> [onDrag] with the movement in pixels (after the touch slop, so a tap does
 *   not jiggle the box).
 * - 2+ fingers -> [onPinch] with the zoom factor since the last event. Movement of the
 *   fingers' centre is ignored: a pinch only resizes/zooms, it never moves.
 *
 * Once a gesture has become a pinch it stays one until all fingers are up. Lifting the
 * fingers one by one at the end of a pinch therefore can't turn into a drag.
 *
 * The box's mode is read ONCE, when the first finger lands, and passed with every event of
 * that gesture. Toggling the mode button with another finger mid-gesture can therefore not
 * switch a drag from "move the box" to "rotate the model": the two modes never mix.
 *
 * Not `detectTransformGestures`: it reports pan and zoom together, so one gesture could move
 * and resize the box at the same time.
 */
internal suspend fun PointerInputScope.detectModelBoxGestures(
    currentMode: () -> ModelBoxMode,
    onDrag: (mode: ModelBoxMode, dx: Float, dy: Float) -> Unit,
    onPinch: (mode: ModelBoxMode, zoom: Float) -> Unit,
) = awaitEachGesture {
    // Default requireUnconsumed = true: a touch a child already took (one of the box's
    // buttons) never becomes a drag.
    awaitFirstDown()
    val mode = currentMode() // locked for this whole gesture
    var kind = ModelBoxGestureKind.Undecided
    var movementBeforeSlop = Offset.Zero

    while (true) {
        val event = awaitPointerEvent()
        if (event.isConsumedByChild()) break // someone else owns this gesture now

        val pressedCount = event.pressedCount()
        if (pressedCount == 0) break // all fingers up: gesture over

        if (pressedCount >= 2) {
            kind = ModelBoxGestureKind.Pinch
            // Ratio of finger spread now vs last event. Fingers that just landed or lifted
            // are left out by calculateZoom, so the box doesn't jump when the count changes.
            val zoom = event.calculateZoom()
            if (zoom != 1f) onPinch(mode, zoom)
            event.consumeAll()
        } else if (kind != ModelBoxGestureKind.Pinch) {
            val change = event.firstPressed() ?: continue
            val delta = change.positionChange()
            if (kind == ModelBoxGestureKind.Undecided) {
                movementBeforeSlop += delta
                if (movementBeforeSlop.getDistance() > viewConfiguration.touchSlop) {
                    kind = ModelBoxGestureKind.Drag
                    // Include the slop distance, so the box stays exactly under the finger.
                    onDrag(mode, movementBeforeSlop.x, movementBeforeSlop.y)
                }
            } else {
                onDrag(mode, delta.x, delta.y)
            }
            if (kind == ModelBoxGestureKind.Drag) change.consume()
        }
    }
}

/**
 * Calls [onTouchDown] when the first finger lands anywhere on the box, and does nothing else.
 *
 * It listens in the Initial pass (parents see a touch BEFORE their children) and consumes
 * nothing. So it fires even when the finger lands on a child such as a button, and the
 * button and [detectModelBoxGestures] still get the same touch as usual.
 */
internal suspend fun PointerInputScope.detectModelBoxTouchDown(onTouchDown: () -> Unit) =
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        onTouchDown()
    }

// Index loops: these run for every touch event, so no Iterator/lambda objects are created.

private fun PointerEvent.pressedCount(): Int {
    var count = 0
    for (i in changes.indices) if (changes[i].pressed) count++
    return count
}

private fun PointerEvent.firstPressed(): PointerInputChange? {
    for (i in changes.indices) if (changes[i].pressed) return changes[i]
    return null
}

private fun PointerEvent.isConsumedByChild(): Boolean {
    for (i in changes.indices) if (changes[i].isConsumed) return true
    return false
}

private fun PointerEvent.consumeAll() {
    for (i in changes.indices) changes[i].consume()
}
