package com.gautam.infusory.features.models.presentation.viewer

import com.gautam.infusory.features.models.domain.model.ModelData
import com.gautam.infusory.features.models.domain.model.ModelEntry
import kotlin.math.min

/** What one finger / two fingers do on a box. */
enum class ModelBoxMode {
    /** 1 finger moves the box, pinch resizes the box. */
    Normal,

    /** 1 finger rotates the model, pinch zooms the 3D content. The box itself stays put. */
    Interaction,
}

/**
 * One model on screen, inside its box.
 *
 * @property id unique per box, so the same model can be added twice and still be told apart.
 * @property orbit the camera angle and zoom, changed in [ModelBoxMode.Interaction]. Kept when
 * going back to normal mode, so the model stays turned the way the user left it.
 * @property areLabelsVisible part labels on/off (hidden by default; drawn in Step 6).
 */
data class ModelBox(
    val id: Long,
    val entry: ModelEntry,
    val data: ModelData,
    val bounds: ModelBounds,
    val mode: ModelBoxMode = ModelBoxMode.Normal,
    val orbit: ModelOrbit = ModelOrbit(),
    val areLabelsVisible: Boolean = false,
) {

    /**
     * A one-finger drag of ([dx], [dy]) pixels, in the [mode] the gesture STARTED in.
     *
     * This and [pinched] are the only place that decides what a gesture does, so the two modes
     * cannot mix: normal mode only ever touches [bounds], interaction mode only ever [orbit].
     */
    fun dragged(mode: ModelBoxMode, dx: Float, dy: Float, area: ModelArea): ModelBox = when (mode) {
        ModelBoxMode.Normal -> copy(bounds = bounds.movedBy(dx, dy, area))
        ModelBoxMode.Interaction -> {
            // Dragging across the whole box width turns the model half a turn, whatever the
            // box size: the rotation feels the same in a small box and in a big one.
            val degreesPerPixel = if (bounds.width > 0f) DEGREES_PER_BOX_WIDTH / bounds.width else 0f
            copy(
                orbit = orbit.rotatedBy(
                    // Finger right -> model turns right -> camera goes round to its left.
                    yawDelta = -dx * degreesPerPixel,
                    // Finger down -> model tips towards you -> camera goes up.
                    pitchDelta = dy * degreesPerPixel,
                ),
            )
        }
    }

    /** A two-finger pinch by [zoom], in the [mode] the gesture STARTED in. See [dragged]. */
    fun pinched(mode: ModelBoxMode, zoom: Float, area: ModelArea): ModelBox = when (mode) {
        ModelBoxMode.Normal -> copy(bounds = bounds.scaledBy(zoom, area))
        ModelBoxMode.Interaction -> copy(orbit = orbit.zoomedBy(zoom))
    }

    private companion object {
        const val DEGREES_PER_BOX_WIDTH = 180f
    }
}

/**
 * This list with box [boxId] moved to the end, i.e. on top (the list order is the z-order).
 *
 * Returns the SAME list if that box is already on top or not found, so the state does not
 * change and nothing is redrawn when you touch the top box again.
 */
fun List<ModelBox>.withBoxOnTop(boxId: Long): List<ModelBox> {
    val index = indexOfFirst { it.id == boxId }
    if (index < 0 || index == lastIndex) return this
    return toMutableList().apply { add(removeAt(index)) }
}

/**
 * The box on top at screen point ([x], [y]), or null if the point is on no box. The list order
 * is the z-order (last = on top), so the search goes from the end. This decides which box a
 * gesture belongs to.
 */
fun List<ModelBox>.topmostAt(x: Float, y: Float): ModelBox? {
    for (i in lastIndex downTo 0) { // index loop: called on every touch-down, no Iterator
        if (this[i].bounds.contains(x, y)) return this[i]
    }
    return null
}

/**
 * The area the boxes live in (the whole screen), in pixels.
 *
 * @property minBoxSide the smallest a box may be pinched to. Comes from dp, so a box stays big
 * enough to touch (and, later, to hold its buttons) on every screen density.
 */
data class ModelArea(
    val width: Float,
    val height: Float,
    val minBoxSide: Float,
) {
    /** True before the screen has been measured: there is nowhere to put a box yet. */
    val isEmpty: Boolean get() = width <= 0f || height <= 0f

    companion object {
        val Empty = ModelArea(0f, 0f, 0f)
    }
}

/**
 * A box's rectangle in screen pixels, Android-style: origin at the TOP-left.
 *
 * Every function returns a new value and keeps the box fully inside the [ModelArea], so a box
 * can never be lost off-screen. Pure Kotlin, no Android: unit-tested in `ModelBoundsTest`.
 */
data class ModelBounds(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {

    /** True if the point ([x], [y]) is inside (left/top edge included, right/bottom excluded). */
    fun contains(x: Float, y: Float): Boolean =
        x >= left && x < left + width && y >= top && y < top + height

    /** Moved by a finger drag of ([dx], [dy]) pixels. */
    fun movedBy(dx: Float, dy: Float, area: ModelArea): ModelBounds {
        if (area.isEmpty) return this
        return copy(left = left + dx, top = top + dy).keptInside(area)
    }

    /**
     * Resized by a pinch: [zoom] > 1 grows, < 1 shrinks. Width and height scale together, so
     * the box keeps its shape, and it grows/shrinks around its own centre.
     *
     * Limits: no side below [ModelArea.minBoxSide], no side bigger than the screen.
     */
    fun scaledBy(zoom: Float, area: ModelArea): ModelBounds {
        if (area.isEmpty || width <= 0f || height <= 0f) return this
        val shortestSide = min(width, height)
        val minSide = min(area.minBoxSide, min(area.width, area.height))
        val maxFactor = min(area.width / width, area.height / height)
        val minFactor = min(minSide / shortestSide, maxFactor)
        val factor = zoom.coerceIn(minFactor, maxFactor)

        val newWidth = width * factor
        val newHeight = height * factor
        return ModelBounds(
            left = left + (width - newWidth) / 2f,
            top = top + (height - newHeight) / 2f,
            width = newWidth,
            height = newHeight,
        ).keptInside(area)
    }

    /**
     * Pulled back fully inside [area]. Used after every change and after the screen changes
     * shape (rotation): a box too big for the new screen shrinks around its centre first.
     */
    fun keptInside(area: ModelArea): ModelBounds {
        if (area.isEmpty || width <= 0f || height <= 0f) return this
        val fit = min(1f, min(area.width / width, area.height / height))
        val newWidth = width * fit
        val newHeight = height * fit
        val newLeft = left + (width - newWidth) / 2f
        val newTop = top + (height - newHeight) / 2f
        return ModelBounds(
            // coerceAtMost then coerceAtLeast (not coerceIn): float rounding can make
            // "area - size" a hair below 0, and coerceIn would throw on an empty range.
            left = newLeft.coerceAtMost(area.width - newWidth).coerceAtLeast(0f),
            top = newTop.coerceAtMost(area.height - newHeight).coerceAtLeast(0f),
            width = newWidth,
            height = newHeight,
        )
    }
}
