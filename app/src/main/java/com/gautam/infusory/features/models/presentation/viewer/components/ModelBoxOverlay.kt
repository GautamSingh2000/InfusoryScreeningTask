package com.gautam.infusory.features.models.presentation.viewer.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.gautam.infusory.features.models.presentation.viewer.ModelBounds
import kotlin.math.roundToInt

private val BorderColor = Color.White.copy(alpha = 0.35f)

/**
 * The touchable "box" of one model. It is transparent: the 3D model is drawn underneath by
 * the SurfaceView, in exactly the same rectangle. This layer only shows the outline and
 * catches the fingers.
 */
@Composable
internal fun ModelBoxOverlay(
    bounds: ModelBounds,
    onTouched: () -> Unit,
    onDrag: (dx: Float, dy: Float) -> Unit,
    onPinch: (zoom: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    // pointerInput(Unit) starts its coroutine once and keeps it for the whole gesture life
    // of the box. rememberUpdatedState lets it always call the LATEST callbacks without
    // restarting (a restart would cancel a drag in progress).
    val currentOnTouched by rememberUpdatedState(onTouched)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnPinch by rememberUpdatedState(onPinch)

    Box(
        modifier
            .placedAt(bounds)
            .border(1.dp, BorderColor)
            .pointerInput(Unit) { detectModelBoxTouchDown { currentOnTouched() } }
            .pointerInput(Unit) {
                detectModelBoxGestures(
                    onDrag = { dx, dy -> currentOnDrag(dx, dy) },
                    onPinch = { zoom -> currentOnPinch(zoom) },
                )
            },
    )
}

/**
 * Sizes and places the box in exact pixels, rounded the same way as the 3D viewport, so the
 * outline and the model's rectangle line up to the pixel. (Going through dp would round twice
 * and could be one pixel off.)
 */
private fun Modifier.placedAt(bounds: ModelBounds): Modifier = layout { measurable, _ ->
    val width = bounds.width.roundToInt()
    val height = bounds.height.roundToInt()
    val placeable = measurable.measure(Constraints.fixed(width, height))
    layout(width, height) {
        placeable.place(bounds.left.roundToInt(), bounds.top.roundToInt())
    }
}
