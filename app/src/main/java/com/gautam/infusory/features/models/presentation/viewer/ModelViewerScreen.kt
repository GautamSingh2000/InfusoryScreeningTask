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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { onContainerSized(it.width, it.height, minBoxSidePx) },
    ) {
        // Layer 1: all the 3D, in one SurfaceView.
        ModelSceneView(
            boxes = state.boxes,
            onModelFailed = onModelFailed,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 2: one transparent touch box per model, exactly over its 3D rectangle. Same
        // order as the 3D draw order, so the box drawn on top is also the one that gets touched.
        for (box in state.boxes) {
            // key(): each box keeps its own gesture state even when the list changes. When a
            // box is brought to the front, Compose MOVES its node instead of rebuilding it,
            // so a drag that started the reorder keeps going.
            key(box.id) {
                ModelBoxOverlay(
                    modelName = box.entry.displayName,
                    bounds = box.bounds,
                    mode = box.mode,
                    areLabelsVisible = box.areLabelsVisible,
                    onTouched = { onBoxTouched(box.id) },
                    onDrag = { mode, dx, dy -> onBoxDragged(box.id, mode, dx, dy) },
                    onPinch = { mode, zoom -> onBoxPinched(box.id, mode, zoom) },
                    onModeToggled = { onBoxModeToggled(box.id) },
                    onLabelsToggled = { onBoxLabelsToggled(box.id) },
                    onClose = { onBoxClosed(box.id) },
                )
            }
        }

        // Layer 3: controls, above the boxes, so a box can never cover them.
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
