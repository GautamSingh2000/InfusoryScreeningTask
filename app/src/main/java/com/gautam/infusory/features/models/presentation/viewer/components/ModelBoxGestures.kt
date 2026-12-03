package com.gautam.infusory.features.models.presentation.viewer.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import com.gautam.infusory.features.models.presentation.viewer.ModelBox
import com.gautam.infusory.features.models.presentation.viewer.ModelBoxMode

/** What a gesture turned into. Decided once, then fixed until every finger lifts. */
private enum class ModelBoxGestureKind { Undecided, Drag, Pinch }

/**
 * Touch handling for ALL boxes, installed once on the layer that contains them.
 *
 * Why one handler and not one per box: Android gives each finger to whatever is under it when
 * it lands. With a handler per box, a pinch whose 2nd finger landed outside the box was seen
 * by the box as a 1-finger drag (rotate instead of zoom), and if it landed on ANOTHER box,
 * that box moved: two boxes, two modes, one gesture. Here the FIRST finger picks the box, and
 * every finger after it, anywhere on screen, belongs to that box until all fingers are up.
 *
 * One gesture, step by step:
 * 1. First finger down: the topmost box under it ([boxAt]) is the gesture's box; it comes to
 *    the front ([onTouched]). Background (no box) -> the whole gesture is ignored.
 * 2. The box's buttons get a look at that same touch. If one took it, it's a button tap:
 *    this gesture is over.
 * 3. Otherwise the box's mode is read ONCE and locked for the whole gesture (toggling the mode
 *    mid-gesture can't switch a drag from "move" to "rotate").
 * 4. Every later event is consumed FIRST (this layer is the boxes' parent, so it sees events
 *    before them, in the Initial pass): no other box and no button can react to a 2nd finger.
 * 5. Counting fingers: 1 -> [onDrag] (after the touch slop, so a tap doesn't jiggle);
 *    2+ -> [onPinch] with the zoom factor, finger movement ignored. Once a pinch, always a
 *    pinch until all fingers lift, so lifting fingers one by one can't become a drag.
 *
 * What the gesture DOES (move vs rotate, resize vs zoom) is decided by the mode, in
 * ModelBox.dragged / pinched. Not `detectTransformGestures`: it reports pan and zoom together.
 */
internal suspend fun PointerInputScope.detectModelBoxGestures(
    boxAt: (position: Offset) -> ModelBox?,
    onTouched: (boxId: Long) -> Unit,
    onDrag: (boxId: Long, mode: ModelBoxMode, dx: Float, dy: Float) -> Unit,
    onPinch: (boxId: Long, mode: ModelBoxMode, zoom: Float) -> Unit,
) = awaitEachGesture {
    // 1. Initial pass: we see the first finger before the boxes' buttons do.
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    // No box under it: ignore everything until all fingers are up (awaitEachGesture waits).
    val box = boxAt(down.position) ?: return@awaitEachGesture
    onTouched(box.id)

    // 2. The same event again, after the children (Main pass): did one of the box's buttons
    //    take it? Then the button owns this touch.
    val afterChildren = awaitPointerEvent(PointerEventPass.Main)
    if (afterChildren.isConsumed(down.id)) return@awaitEachGesture

    // 3. This gesture belongs to this box, in this mode, until every finger lifts.
    val boxId = box.id
    val mode = box.mode
    var kind = ModelBoxGestureKind.Undecided
    var movementBeforeSlop = Offset.Zero

    while (true) {
        // 4. Initial pass: we see every finger before the boxes and buttons do.
        val event = awaitPointerEvent(PointerEventPass.Initial)
        val pressedCount = event.pressedCount()
        if (pressedCount == 0) break // all fingers up: gesture over

        // 5. Count fingers. Read the movement BEFORE consuming: positionChange() of a consumed
        //    event is zero.
        if (pressedCount >= 2) {
            kind = ModelBoxGestureKind.Pinch
            // Ratio of finger spread now vs last event. Fingers that just landed or lifted
            // are left out by calculateZoom, so the box doesn't jump when the count changes.
            val zoom = event.calculateZoom()
            if (zoom != 1f) onPinch(boxId, mode, zoom)
        } else if (kind != ModelBoxGestureKind.Pinch) {
            val delta = event.firstPressed()?.positionChange() ?: Offset.Zero
            if (kind == ModelBoxGestureKind.Undecided) {
                movementBeforeSlop += delta
                if (movementBeforeSlop.getDistance() > viewConfiguration.touchSlop) {
                    kind = ModelBoxGestureKind.Drag
                    // Include the slop distance, so the box stays exactly under the finger.
                    onDrag(boxId, mode, movementBeforeSlop.x, movementBeforeSlop.y)
                }
            } else if (delta != Offset.Zero) {
                onDrag(boxId, mode, delta.x, delta.y)
            }
        }
        // Every finger is this gesture's: no other box and no button may react to it.
        event.consumeAll()
    }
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

private fun PointerEvent.isConsumed(pointer: PointerId): Boolean {
    for (i in changes.indices) if (changes[i].id == pointer && changes[i].isConsumed) return true
    return false
}

private fun PointerEvent.consumeAll() {
    for (i in changes.indices) changes[i].consume()
}
