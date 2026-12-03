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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gautam.infusory.R
import com.gautam.infusory.core.ui.messageRes
import com.gautam.infusory.features.models.domain.model.ModelEntry
import com.gautam.infusory.features.models.presentation.viewer.components.ModelPickerSheet
import com.gautam.infusory.features.models.presentation.viewer.components.ModelSceneView
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun ModelViewerScreen(viewModel: ModelViewerViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ModelViewerContent(
        state = state,
        onContainerSized = viewModel::onContainerSized,
        onAddModelClick = viewModel::onAddModelClick,
        onModelPicked = viewModel::onModelPicked,
        onPickerDismissed = viewModel::onPickerDismissed,
        onModelFailed = viewModel::onModelFailed,
        onErrorShown = viewModel::onErrorShown,
    )
}

/** Stateless: draws [state], reports events up. Kept separate so it can be previewed/tested. */
@Composable
private fun ModelViewerContent(
    state: ModelViewerUiState,
    onContainerSized: (width: Int, height: Int) -> Unit,
    onAddModelClick: () -> Unit,
    onModelPicked: (ModelEntry) -> Unit,
    onPickerDismissed: () -> Unit,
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { onContainerSized(it.width, it.height) },
    ) {
        ModelSceneView(
            boxes = state.boxes,
            onModelFailed = onModelFailed,
            modifier = Modifier.fillMaxSize(),
        )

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
