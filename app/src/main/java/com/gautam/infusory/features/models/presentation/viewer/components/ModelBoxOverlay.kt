package com.gautam.infusory.features.models.presentation.viewer.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.gautam.infusory.R
import com.gautam.infusory.features.models.presentation.viewer.ModelBounds
import com.gautam.infusory.features.models.presentation.viewer.ModelBoxMode
import kotlin.math.roundToInt

private val NormalBorderColor = Color.White.copy(alpha = 0.35f)
private val ButtonIconSize = 20.dp

/**
 * The touchable "box" of one model. It is transparent: the 3D model is drawn underneath by
 * the SurfaceView, in exactly the same rectangle. This layer shows the outline and the three
 * always-visible buttons, and catches the fingers.
 *
 * In interaction mode the outline turns thick and coloured, so the user always sees which
 * mode a box is in.
 */
@Composable
internal fun ModelBoxOverlay(
    modelName: String,
    bounds: ModelBounds,
    mode: ModelBoxMode,
    areLabelsVisible: Boolean,
    onTouched: () -> Unit,
    onDrag: (mode: ModelBoxMode, dx: Float, dy: Float) -> Unit,
    onPinch: (mode: ModelBoxMode, zoom: Float) -> Unit,
    onModeToggled: () -> Unit,
    onLabelsToggled: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // pointerInput(Unit) starts its coroutine once and keeps it for the whole life of the box.
    // rememberUpdatedState lets it always read the LATEST values without restarting (a restart
    // would cancel a drag in progress).
    val currentMode by rememberUpdatedState(mode)
    val currentOnTouched by rememberUpdatedState(onTouched)
    val currentOnDrag by rememberUpdatedState(onDrag)
    val currentOnPinch by rememberUpdatedState(onPinch)

    val isInteracting = mode == ModelBoxMode.Interaction
    val borderWidth = if (isInteracting) 2.dp else 1.dp
    val borderColor = if (isInteracting) MaterialTheme.colorScheme.primary else NormalBorderColor

    Box(
        modifier
            .placedAt(bounds)
            .border(borderWidth, borderColor)
            .pointerInput(Unit) { detectModelBoxTouchDown { currentOnTouched() } }
            .pointerInput(Unit) {
                detectModelBoxGestures(
                    currentMode = { currentMode },
                    onDrag = { gestureMode, dx, dy -> currentOnDrag(gestureMode, dx, dy) },
                    onPinch = { gestureMode, zoom -> currentOnPinch(gestureMode, zoom) },
                )
            },
    ) {
        Row(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
            ModelBoxToggleButton(
                iconRes = R.drawable.ic_rotate,
                contentDescription = stringResource(R.string.model_box_interaction_mode),
                checked = isInteracting,
                onToggle = onModeToggled,
            )
            ModelBoxToggleButton(
                iconRes = R.drawable.ic_label,
                contentDescription = stringResource(R.string.model_box_labels),
                checked = areLabelsVisible,
                onToggle = onLabelsToggled,
            )
            FilledTonalIconButton(onClick = onClose) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.model_box_close, modelName),
                    modifier = Modifier.size(ButtonIconSize),
                )
            }
        }
    }
}

/** An on/off button: filled with the accent colour when on. TalkBack reads "on"/"off". */
@Composable
private fun ModelBoxToggleButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    FilledTonalIconToggleButton(
        checked = checked,
        onCheckedChange = { onToggle() },
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            modifier = Modifier.size(ButtonIconSize),
        )
    }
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
