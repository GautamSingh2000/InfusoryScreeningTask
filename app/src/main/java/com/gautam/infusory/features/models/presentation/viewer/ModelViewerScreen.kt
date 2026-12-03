package com.gautam.infusory.features.models.presentation.viewer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gautam.infusory.R
import com.gautam.infusory.core.ui.messageRes
import com.gautam.infusory.features.models.domain.model.ModelEntry
import com.gautam.infusory.features.models.presentation.viewer.components.ModelBoxOverlay
import com.gautam.infusory.features.models.presentation.viewer.components.ModelPickerSheet
import com.gautam.infusory.features.models.presentation.viewer.components.ModelSceneView
import com.gautam.infusory.features.models.presentation.viewer.components.detectModelBoxGestures
import org.koin.compose.viewmodel.koinViewModel

/**
 * Smallest a box can be pinched to: room for its 3 buttons (3 x 48dp touch targets + padding),
 * so they stay usable at every size.
 */
private val MinBoxSide = 160.dp

@Composable
fun ModelViewerScreen(viewModel: ModelViewerViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ModelViewerContent(
        state = state,
        onContainerSized = viewModel::onContainerSized,
        onAddModelClick = viewModel::onAddModelClick,
        onModelPicked = viewModel::onModelPicked,
        onPickerDismissed = viewModel::onPickerDismissed,
        onBoxTouched = viewModel::onBoxTouched,
        onBoxDragged = viewModel::onBoxDragged,
        onBoxPinched = viewModel::onBoxPinched,
        onBoxModeToggled = viewModel::onBoxModeToggled,
        onBoxLabelsToggled = viewModel::onBoxLabelsToggled,
        onBoxClosed = viewModel::onBoxClosed,
        onModelFailed = viewModel::onModelFailed,
        onErrorShown = viewModel::onErrorShown,
    )
}

/** Stateless: draws [state], reports events up. Kept separate so it can be previewed/tested. */
@Composable
private fun ModelViewerContent(
    state: ModelViewerUiState,
    onContainerSized: (width: Int, height: Int, minBoxSide: Float) -> Unit,
    onAddModelClick: () -> Unit,
    onModelPicked: (ModelEntry) -> Unit,
    onPickerDismissed: () -> Unit,
    onBoxTouched: (boxId: Long) -> Unit,
    onBoxDragged: (boxId: Long, mode: ModelBoxMode, dx: Float, dy: Float) -> Unit,
    onBoxPinched: (boxId: Long, mode: ModelBoxMode, zoom: Float) -> Unit,
    onBoxModeToggled: (boxId: Long) -> Unit,
    onBoxLabelsToggled: (boxId: Long) -> Unit,
    onBoxClosed: (boxId: Long) -> Unit,
    onModelFailed: (boxId: Long) -> Unit,
    onErrorShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val errorMessage = state.error?.let { stringResource(it.messageRes()) }
    LaunchedEffect(errorMessage) {
        if (errorMessage != null) {
            snackbarHostState.showSnackbar(errorMessage)
            onErrorShown()
        }
    }

    val minBoxSidePx = with(LocalDensity.current) { MinBoxSide.toPx() }

    // The gesture handler is started once (pointerInput(Unit)) and must not restart mid-gesture,
    // so it reads the LATEST boxes and callbacks through these.
    val currentBoxes by rememberUpdatedState(state.boxes)
    val currentOnBoxTouched by rememberUpdatedState(onBoxTouched)
    val currentOnBoxDragged by rememberUpdatedState(onBoxDragged)
    val currentOnBoxPinched by rememberUpdatedState(onBoxPinched)

    Box(Modifier.fillMaxSize()) {
        // Layer 1: all the 3D (one SurfaceView) and the labels. Display only: it sits UNDER
        // the box layer, which covers the whole screen, so it never receives a touch.
        ModelSceneView(
            boxes = state.boxes,
            onModelFailed = onModelFailed,
            modifier = Modifier.fillMaxSize(),
        )

        // The box layer: every box, with ONE gesture handler for all of them. As the parent
        // of every box it sees each finger first, so the first finger's box owns the whole
        // gesture, wherever the other fingers land (see detectModelBoxGestures).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { onContainerSized(it.width, it.height, minBoxSidePx) }
                .pointerInput(Unit) {
                    detectModelBoxGestures(
                        boxAt = { currentBoxes.topmostAt(it.x, it.y) },
                        onTouched = { currentOnBoxTouched(it) },
                        onDrag = { id, mode, dx, dy -> currentOnBoxDragged(id, mode, dx, dy) },
                        onPinch = { id, mode, zoom -> currentOnBoxPinched(id, mode, zoom) },
                    )
                },
        ) {
            // Layer 2: one transparent box per model (outline + buttons), exactly over its 3D
            // rectangle. Same order as the 3D draw order and as topmostAt(): the box drawn on
            // top is also the one a touch goes to.
            for (box in state.boxes) {
                // key(): when a box is brought to the front, Compose MOVES its node instead of
                // rebuilding it (no flicker, buttons keep their pressed state).
                key(box.id) {
                    ModelBoxOverlay(
                        modelName = box.entry.displayName,
                        bounds = box.bounds,
                        mode = box.mode,
                        areLabelsVisible = box.areLabelsVisible,
                        onModeToggled = { onBoxModeToggled(box.id) },
                        onLabelsToggled = { onBoxLabelsToggled(box.id) },
                        onClose = { onBoxClosed(box.id) },
                    )
                }
            }
        }

        // Layer 3: controls, OUTSIDE the box layer and above it: a box can never cover them,
        // and tapping them never touches a box.
        ExtendedFloatingActionButton(
            onClick = onAddModelClick,
            icon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
            text = { Text(stringResource(R.string.add_model)) },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(16.dp),
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }

    if (state.isPickerVisible) {
        ModelPickerSheet(
            catalog = state.catalog,
            isLoading = state.isCatalogLoading,
            onModelPicked = onModelPicked,
            onDismiss = onPickerDismissed,
        )
    }
}
